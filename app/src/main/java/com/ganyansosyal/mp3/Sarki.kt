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
    private val onbellek = LruCache<Long, Bitmap>(120)
    private val yok = HashSet<Long>()

    /** Önbellekteyse anında döner, diske gitmez (ilk karede titremeyi önler). */
    @Synchronized
    fun hazir(albumId: Long): Bitmap? = onbellek.get(albumId)

    @Synchronized
    fun al(context: Context, albumId: Long): Bitmap? {
        onbellek.get(albumId)?.let { return it }
        if (yok.contains(albumId)) return null
        return try {
            val bitmap = context.contentResolver.openInputStream(albumUri(albumId))?.use { girdi ->
                val secenek = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeStream(girdi, null, secenek)
            }
            if (bitmap != null) onbellek.put(albumId, bitmap) else yok.add(albumId)
            bitmap
        } catch (e: Exception) {
            yok.add(albumId)
            null
        }
    }
}

fun sureYaz(ms: Long): String {
    val sn = ms / 1000
    return "%d:%02d".format(sn / 60, sn % 60)
}
