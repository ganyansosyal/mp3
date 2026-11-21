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
    val sutunlar = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.ALBUM_ID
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
        while (c.moveToNext()) {
            val sanatci = c.getString(iSanatci) ?: ""
            liste.add(
                Sarki(
                    id = c.getLong(iId),
                    baslik = c.getString(iBaslik) ?: "",
                    sanatci = if (sanatci == "<unknown>") "" else sanatci,
                    sure = c.getLong(iSure),
                    albumId = c.getLong(iAlbum)
                )
            )
        }
    }
    return liste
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
