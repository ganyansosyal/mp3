package com.ganyansosyal.mp3

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import android.os.Build
import android.os.Environment
import java.io.File
import java.io.FileOutputStream

data class Sarki(
    val id: Long,
    val baslik: String,
    val sanatci: String,
    val sure: Long,
    val albumId: Long,
    /** Uygulamanın özel klasörüne inen şarkıların dosya yolu; null ise şarkı sistemin müzik veritabanından gelir. */
    val dosya: String? = null,
    /** Şarkının bulunduğu klasörün tam yolu (klasör görünümü için). */
    val klasor: String = ""
) {
    val uri: Uri
        get() = if (dosya != null) Uri.fromFile(File(dosya))
        else ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

    /** Birleştirilerek oluşturulan şarkı (BirlestirDenetleyici sanatçıyı "Mix" yazar). */
    val mixMi: Boolean get() = dosya == null && sanatci == "Mix"
}

private fun dosyaSuresi(f: File): Long = try {
    val r = android.media.MediaMetadataRetriever()
    try {
        r.setDataSource(f.absolutePath)
        r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    } finally { r.release() }
} catch (e: Exception) { 0L }

/** Uygulamanın özel klasöründeki (dosya yöneticisinde görünmeyen) indirilmiş şarkılar; ikinci değer eklenme zamanı (sn). */
private fun ozelSarkilar(context: Context): List<Pair<Sarki, Long>> {
    // Herkese açık Müzik/Mp3 içindekileri sistem zaten listeler; burada yalnızca özel klasör
    val dosyalar = File(context.filesDir, "muzik")
        .listFiles { f -> f.isFile && f.length() > 0 && f.name.endsWith(".mp3") }?.toList().orEmpty()
    if (dosyalar.isEmpty()) return emptyList()
    val meta = context.getSharedPreferences("indmeta", Context.MODE_PRIVATE)
    val sureler = context.getSharedPreferences("sureler", Context.MODE_PRIVATE)
    val duzenle = sureler.edit()
    val sonuc = dosyalar.map { f ->
        val k = meta.getString(f.name, null)?.split('\u0001')
        val baslik = k?.getOrNull(0)?.takeIf { it.isNotBlank() } ?: f.name.removeSuffix(".mp3")
        val sanatci = "" // indirilenlerde kanal adı gösterilmez
        val anahtar = "${f.name}_${f.length()}"
        var sure = sureler.getLong(anahtar, -1L)
        if (sure < 0) { sure = dosyaSuresi(f); duzenle.putLong(anahtar, sure) }
        Sarki(CevrimdisiIndir.sarkiNo(f.name), baslik, sanatci, sure, CevrimdisiIndir.kapakNo(f.name), f.absolutePath, f.parent ?: "") to (f.lastModified() / 1000)
    }
    duzenle.apply()
    return sonuc
}

fun albumUri(albumId: Long): Uri =
    ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)

/** Tüm dosyalara erişim izni var mı (Android 11+); eski sürümlerde okuma izni yeterli. */
fun tamErisimVar(): Boolean = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

private val SES_UZANTILARI = setOf("mp3", "m4a", "flac", "wav", "ogg", "aac")
private val ATLANAN_KLASORLER = setOf("Android", "Ringtones", "Notifications", "Alarms")

/** Android'in müzik listesinde olmayan (.nomedia'lı, taranmamış) klasörlerdeki şarkıları kendisi bulur. */
private fun dosyaSarkilari(context: Context, bilinen: Set<String>): List<Sarki> {
    if (!tamErisimVar()) return emptyList()
    val bulunan = ArrayList<File>()
    fun gez(d: File, derin: Int) {
        if (derin > 12) return
        val alt = d.listFiles() ?: return
        for (f in alt) {
            if (f.isDirectory) {
                if (f.name.startsWith(".") || (derin == 0 && f.name in ATLANAN_KLASORLER)) continue
                gez(f, derin + 1)
            } else if (f.length() > 0 && f.extension.lowercase() in SES_UZANTILARI && f.absolutePath !in bilinen) {
                bulunan.add(f)
            }
        }
    }
    gez(Environment.getExternalStorageDirectory(), 0)
    if (bulunan.isEmpty()) return emptyList()
    val onbellek = context.getSharedPreferences("dosyameta", Context.MODE_PRIVATE)
    val duzenle = onbellek.edit()
    val sonuc = bulunan.map { f ->
        val yol = f.absolutePath
        val anahtar = "${yol}_${f.length()}"
        var k = onbellek.getString(anahtar, null)?.split('\u0001')
        val kapakNo = CevrimdisiIndir.kapakNo(yol)
        if (k == null || k.size < 3) {
            var t = ""; var a = ""; var sure = 0L
            val r = android.media.MediaMetadataRetriever()
            try {
                r.setDataSource(yol)
                t = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE) ?: ""
                a = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: ""
                sure = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } catch (e: Exception) {
            } finally { r.release() }
            k = listOf(t, a, sure.toString())
            duzenle.putString(anahtar, k.joinToString("\u0001"))
            CevrimdisiIndir.gomuluKapagiCikar(context, Uri.fromFile(f), kapakNo)
        }
        val id = -(Math.abs(yol.hashCode().toLong()) + 5_000_000_000L)
        val sanatci = k[1].takeIf { it.isNotBlank() && it != "<unknown>" } ?: ""
        Sarki(id, k[0].ifBlank { f.nameWithoutExtension }, sanatci, k[2].toLongOrNull() ?: 0L,
            if (CevrimdisiIndir.kapakDosyasi(context, kapakNo).exists()) kapakNo else -1L, yol, f.parent ?: "")
    }
    duzenle.apply()
    return sonuc.sortedBy { it.baslik.lowercase() }
}

fun sarkilariTara(context: Context): List<Sarki> {
    val bilinen = HashSet<String>()
    val liste = mutableListOf<Sarki>()
    val eklenme = HashMap<Long, Long>() // uygulamadan indirilenler: id -> eklenme zamanı
    val eskiAdlar = HashMap<Long, String>() // kaydı kalmamış eski indirmeler: id -> dosya adı
    val sutunlar = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.ALBUM_ID,
        MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.DATE_ADDED,
        MediaStore.Audio.Media.DATA
    )
    // Kırpılan şarkılar süresi kısa olsa da listede görünsün; diğerleri için 30 sn sınırı kalır
    val kirpilanIdler = context.getSharedPreferences("kirpilan", Context.MODE_PRIVATE)
        .all.keys.filter { it.startsWith("s") }.mapNotNull { it.drop(1).toLongOrNull() }
    val idListesi = kirpilanIdler.joinToString(",")
    val secim = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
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
        val iYol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
        // Kırpılan şarkılar: orijinalin adı, sanatçısı ve kapağı (SarkiKirp.kt kaydeder)
        val ozel = context.getSharedPreferences("kirpilan", Context.MODE_PRIVATE)
        // Uygulamadan indirilen şarkılar: ad, sanatçı ve kapak (CevrimdisiIndir kaydeder)
        val indirilen = context.getSharedPreferences("indmeta", Context.MODE_PRIVATE)
        // Kırpılmış kopyalarda kalan kanal adlarını da gizlemek için
        val kanallar = indirilen.all.values.mapNotNull { (it as? String)?.split('\u0001')?.getOrNull(1) }
            .filter { it.isNotBlank() }.toSet()
        while (c.moveToNext()) {
            val id = c.getLong(iId)
            var baslik = c.getString(iBaslik) ?: ""
            var sanatci = c.getString(iSanatci) ?: ""
            if (sanatci == "<unknown>") sanatci = ""
            var album = c.getLong(iAlbum)
            val dosyaAdi = c.getString(iAd) ?: ""
            c.getString(iYol)?.let { bilinen.add(it) }
            indirilen.getString(dosyaAdi, null)?.split('\u0001')?.let { k ->
                if (k.size == 3) {
                    if (k[0].isNotBlank()) baslik = k[0]
                    sanatci = "" // indirilenlerde kanal adı gösterilmez
                    val no = CevrimdisiIndir.kapakNo(dosyaAdi)
                    if (CevrimdisiIndir.kapakDosyasi(context, no).exists()) album = no
                    eklenme[id] = c.getLong(iEklenme)
                }
            }
            // Silip yüklemeden sonra kayıt yoktur: kapak dosyanın içinden okunur.
            // Her şarkıya ayrı numara verilir, yoksa aynı klasördekiler tek kapağı paylaşır
            if (!indirilen.contains(dosyaAdi) && c.getString(iYol)?.contains("/Music/Mp3/") == true) {
                val no = CevrimdisiIndir.kapakNo(dosyaAdi)
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                if (CevrimdisiIndir.gomuluKapagiCikar(context, uri, no)) album = no
                // İçinde şarkı adı yazılı olanlar yenidir; adı dosya adıyla aynı olanlar eski
                val govde = dosyaAdi.substringBeforeLast('.')
                if (baslik == govde && govde.contains(" - ")) eskiAdlar[id] = govde
            }
            ozel.getString("s$id", null)?.split('\u0001')?.let { k ->
                if (k.size == 3) {
                    baslik = k[0]
                    sanatci = if (k[1] != "Mix" && k[1] in kanallar) "" else k[1]
                    album = k[2].toLongOrNull() ?: album
                }
            }
            KapakOnbellek.sarkiKaydet(album, id)
            liste.add(Sarki(id = id, baslik = baslik, sanatci = sanatci, sure = c.getLong(iSure), albumId = album, klasor = c.getString(iYol)?.substringBeforeLast('/', "") ?: ""))
        }
    }
    // Eski indirmeler "Kanal - Sanatçı - Şarkı" adlıdır: baştaki kanal adı ekranda gizlenir
    val artanlar = eskiAdlar.values.map { it.substringAfter(" - ") }
    for (i in liste.indices) {
        val ad = eskiAdlar[liste[i].id] ?: continue
        val bas = ad.substringBefore(" - ")
        val kalan = ad.substringAfter(" - ")
        // Baştaki ad başka şarkılarda sanatçı olarak geçiyorsa kanal değildir
        val sanatciMi = !kalan.startsWith(bas, true) && artanlar.any { it.startsWith(bas, true) }
        if (!sanatciMi) liste[i] = liste[i].copy(baslik = kalan)
    }
    // Android listesinde olmayan klasörlerdeki şarkılar (tüm dosyalara erişim izniyle)
    liste.addAll(dosyaSarkilari(context, bilinen))
    // Özel klasöre inenler (sistemin müzik veritabanında yoklar)
    for ((o, zaman) in ozelSarkilar(context)) {
        eklenme[o.id] = zaman
        liste.add(o)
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
    // Adet değil BAYT sınırı: 400x400'lük 150 kapak ~96 MB tutardı (bellek baskısı = GC takılması)
    private val onbellek = object : LruCache<Long, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount
    }
    // Başarısız denemeler KALICI değil: 10 dk sonra tekrar denenir (geçici hata yüzünden kapak sonsuza dek kaybolmasın)
    private val yok = HashMap<Long, Long>()
    private val kilit = Any()
    // Aynı kapak için aynı anda tek çözme yapılsın
    private val cozulen = HashSet<Long>()
    // albumId -> o albümden bir şarkının id'si (albumart adresi çalışmazsa şarkının kendi kapağı okunur)
    private val sarkiIdleri = HashMap<Long, Long>()
    private const val YOK_SURESI = 10 * 60_000L // kapaksız şarkılar sık sık yeniden aranmasın

    /** Şarkı listesi değişince (yeni dosya/etiket) kapaksızlar tekrar denenebilsin. */
    fun yokTemizle() { synchronized(kilit) { yok.clear() } }

    fun sarkiKaydet(albumId: Long, sarkiId: Long) {
        synchronized(kilit) { if (albumId >= 0 && !sarkiIdleri.containsKey(albumId)) sarkiIdleri[albumId] = sarkiId }
    }

    /** Önbellekteyse anında döner; diske gitmez, çözme sırasında BEKLEMEZ (kaydırma takılmasını önler). */
    fun hazir(albumId: Long): Bitmap? = synchronized(kilit) { onbellek.get(albumId) }

    fun yokMu(albumId: Long): Boolean = synchronized(kilit) {
        val t = yok[albumId] ?: return false
        if (System.currentTimeMillis() - t > YOK_SURESI) { yok.remove(albumId); false } else true
    }

    private fun boyutla(ham: ByteArray, hedef: Int): Bitmap? {
        val sinir = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(ham, 0, ham.size, sinir)
        var o = 1
        val e = maxOf(sinir.outWidth, sinir.outHeight)
        while (e / (o * 2) >= hedef) o *= 2
        return BitmapFactory.decodeByteArray(ham, 0, ham.size, BitmapFactory.Options().apply { inSampleSize = o })
    }

    /** Eski albumart adresi + yeni yöntemler: Android 10+ küçük resim, olmazsa dosyanın içindeki gömülü kapak. */
    private fun medyadanOku(context: Context, albumId: Long): Bitmap? {
        // 1) Eski albumart adresi
        try {
            val uri = albumUri(albumId)
            val ham = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (ham != null && ham.isNotEmpty()) boyutla(ham, 200)?.let { return it }
        } catch (e: Exception) { }
        val sarkiId = synchronized(kilit) { sarkiIdleri[albumId] } ?: return null
        val sarkiUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, sarkiId)
        // 2) Android 10+: sistemin küçük resmi
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            try {
                return context.contentResolver.loadThumbnail(sarkiUri, android.util.Size(400, 400), null)
            } catch (e: Exception) { }
        }
        // 3) Dosyanın içine gömülü kapak
        val r = android.media.MediaMetadataRetriever()
        try {
            r.setDataSource(context, sarkiUri)
            val ham = r.embeddedPicture
            if (ham != null) return boyutla(ham, 400)
        } catch (e: Exception) {
        } finally {
            try { r.release() } catch (e: Exception) { }
        }
        return null
    }

    // Kalıcı disk önbelleği: uygulama yeniden açılınca kapaklar küçük dosyadan anında okunur
    private const val DISK_OMRU = 30L * 24 * 60 * 60 * 1000

    private fun diskYolu(context: Context, albumId: Long) =
        File(File(context.cacheDir, "kapak"), "$albumId.jpg")

    private fun diskten(context: Context, albumId: Long): Bitmap? {
        val f = diskYolu(context, albumId)
        if (!f.exists() || System.currentTimeMillis() - f.lastModified() > DISK_OMRU) return null
        return try { BitmapFactory.decodeFile(f.path) } catch (e: Exception) { null }
    }

    private fun diskeYaz(context: Context, albumId: Long, b: Bitmap) {
        try {
            val f = diskYolu(context, albumId)
            f.parentFile?.mkdirs()
            FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        } catch (e: Exception) { }
    }

    /** Kilit sadece önbellek erişiminde tutulur; disk okuma/çözme kilidin DIŞINDA yapılır. */
    fun al(context: Context, albumId: Long): Bitmap? {
        synchronized(kilit) {
            onbellek.get(albumId)?.let { return it }
        }
        if (yokMu(albumId)) return null
        synchronized(kilit) {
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
                if (f.exists() && f.length() > 0) {
                    val s1 = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(f.absolutePath, s1)
                    var o = 1
                    val e = maxOf(s1.outWidth, s1.outHeight)
                    while (e / (o * 2) >= 400) o *= 2
                    bitmap = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = o })
                    if (bitmap == null) f.delete() // bozuk dosya: silinsin, tekrar indirilsin
                }
            } else {
                bitmap = diskten(context, albumId)
                if (bitmap == null) {
                    bitmap = medyadanOku(context, albumId)
                    if (bitmap != null) diskeYaz(context, albumId, bitmap)
                }
            }
        } catch (e: Exception) {
            bitmap = null
        }
        synchronized(kilit) {
            cozulen.remove(albumId)
            if (bitmap != null) { onbellek.put(albumId, bitmap); yok.remove(albumId) }
            else yok[albumId] = System.currentTimeMillis()
        }
        return bitmap
    }
}

fun sureYaz(ms: Long): String {
    val sn = ms / 1000
    return "%d:%02d".format(sn / 60, sn % 60)
}
