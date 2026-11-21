package com.ganyansosyal.mp3

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache

data class Sarki(
    val id: Long,
    val baslik: String,
    val sanatci: String,
    val sure: Long,
    val albumId: Long
) {
    val uri: Uri
        get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
}

fun albumUri(albumId: Long): Uri =
    ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)

fun sarkilariTara(context: Context): List<Sarki> {
    val liste = mutableListOf<Sarki>()
    val eklenme = HashMap<Long, Long>() // uygulamadan indirilenler: id -> eklenme zamanı
    val sutunlar = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.ALBUM_ID,
        MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.DATE_ADDED
    )
    val secim = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 30000"
    context.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        sutunlar,
        secim,
        null,
        "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
    )?.use { c ->
        val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val iBaslik = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val iSanatci = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val iSure = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
        val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
        val iAd = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
        val iEklenme = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
        // Kırpılan şarkılar: orijinalin adı, sanatçısı ve kapağı (SarkiKirp.kt kaydeder)
        val ozel = context.getSharedPreferences("kirpilan", Context.MODE_PRIVATE)
        // Uygulamadan indirilen şarkılar: ad, sanatçı ve kapak (CevrimdisiIndir kaydeder)
        val indirilen = context.getSharedPreferences("indmeta", Context.MODE_PRIVATE)
        while (c.moveToNext()) {
            val id = c.getLong(iId)
            var baslik = c.getString(iBaslik) ?: ""
            var sanatci = c.getString(iSanatci) ?: ""
            if (sanatci == "<unknown>") sanatci = ""
            var album = c.getLong(iAlbum)
            val dosyaAdi = c.getString(iAd) ?: ""
            indirilen.getString(dosyaAdi, null)?.split('\u0001')?.let { k ->
                if (k.size == 3) {
                    if (k[0].isNotBlank()) baslik = k[0]
                    if (k[1].isNotBlank()) sanatci = k[1]
                    val no = CevrimdisiIndir.kapakNo(dosyaAdi)
                    if (CevrimdisiIndir.kapakDosyasi(context, no).exists()) album = no
                    eklenme[id] = c.getLong(iEklenme)
                }
            }
            ozel.getString("s$id", null)?.split('\u0001')?.let { k ->
                if (k.size == 3) {
                    baslik = k[0]
                    sanatci = k[1]
                    album = k[2].toLongOrNull() ?: album
                }
            }
            liste.add(Sarki(id = id, baslik = baslik, sanatci = sanatci, sure = c.getLong(iSure), albumId = album))
        }
    }
    // Eski sürümde "_kirpildi" ekiyle kaydedilenleri düzelt: ek silinir, orijinal bulunursa sanatçı ve kapak da alınır
    for (i in liste.indices) {
        val k = liste[i]
        if (k.baslik.endsWith("_kirpildi")) {
            val ad = k.baslik.removeSuffix("_kirpildi")
            val orijinal = liste.firstOrNull { it.baslik == ad }
            liste[i] = if (orijinal != null) k.copy(baslik = ad, sanatci = orijinal.sanatci, albumId = orijinal.albumId)
            else k.copy(baslik = ad)
        }
    }
    // Kullanıcının elle verdiği adlar en son uygulanır
    val adlar = context.getSharedPreferences("adlar", Context.MODE_PRIVATE)
    for (i in liste.indices) {
        adlar.getString("a${liste[i].id}", null)?.let { liste[i] = liste[i].copy(baslik = it) }
    }
    // İndirilenler en üstte, en yeni en başta; diğerleri alfabetik kalır
    return liste.sortedWith(
        compareByDescending<Sarki> { eklenme.containsKey(it.id) }.thenByDescending { eklenme[it.id] ?: 0L }
    )
}

/** Şarkı adını uygulamada saklar (dosyaya dokunmaz). Boş ad, özel adı kaldırır. */
fun sarkiAdiKaydet(context: Context, id: Long, ad: String) {
    val e = context.getSharedPreferences("adlar", Context.MODE_PRIVATE).edit()
    if (ad.isBlank()) e.remove("a$id") else e.putString("a$id", ad.trim())
    e.apply()
}

object KapakOnbellek {
    private val onbellek = LruCache<Long, Bitmap>(150)
    private val yok = HashSet<Long>()
    private val kilit = Any()
    // Aynı kapak için aynı anda tek çözme yapılsın
    private val cozulen = HashSet<Long>()

    /** Önbellekteyse anında döner; diske gitmez, çözme sırasında BEKLEMEZ (kaydırma takılmasını önler). */
    fun hazir(albumId: Long): Bitmap? = synchronized(kilit) { onbellek.get(albumId) }

    fun yokMu(albumId: Long): Boolean = synchronized(kilit) { yok.contains(albumId) }

    /** Kilit sadece önbellek erişiminde tutulur; disk okuma/çözme kilidin DIŞINDA yapılır. */
    fun al(context: Context, albumId: Long): Bitmap? {
        synchronized(kilit) {
            onbellek.get(albumId)?.let { return it }
            if (yok.contains(albumId)) return null
            if (!cozulen.add(albumId)) {
                // Başka iş parçacığı çözüyor; bekleme, sonra tekrar denenir
                return null
            }
        }
        var bitmap: Bitmap? = null
        try {
            if (albumId <= -1000L) {
                // Uygulamadan indirilen şarkının kapağı: uygulama klasöründeki dosya
                val f = CevrimdisiIndir.kapakDosyasi(context, albumId)
                if (f.exists()) {
                    val s1 = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(f.absolutePath, s1)
                    var o = 1
                    val e = maxOf(s1.outWidth, s1.outHeight)
                    while (e / (o * 2) >= 400) o *= 2
                    bitmap = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = o })
                }
                synchronized(kilit) {
                    cozulen.remove(albumId)
                    if (bitmap != null) onbellek.put(albumId, bitmap) else yok.add(albumId)
                }
                return bitmap
            }
            val uri = albumUri(albumId)
            val sinir = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, sinir) }
            var ornek = 1
            val en = maxOf(sinir.outWidth, sinir.outHeight)
            while (en / (ornek * 2) >= 200) ornek *= 2
            val secenek = BitmapFactory.Options().apply { inSampleSize = ornek }
            bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, secenek) }
        } catch (e: Exception) {
            bitmap = null
        }
        synchronized(kilit) {
            cozulen.remove(albumId)
            if (bitmap != null) onbellek.put(albumId, bitmap) else yok.add(albumId)
        }
        return bitmap
    }
}

fun sureYaz(ms: Long): String {
    val sn = ms / 1000
    return "%d:%02d".format(sn / 60, sn % 60)
}
