package com.ganyansosyal.mp3

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size

data class Video(
    val id: Long,
    val baslik: String,
    val sure: Long,
    val genislik: Int,
    val yukseklik: Int,
    val boyut: Long,
    val mix: Boolean = false // birleştirilerek "Video Mix" klasörüne kaydedilen
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)

    val cozunurluk: String
        get() {
            val k = minOf(genislik, yukseklik)
            return if (k > 0) "${k}p" else ""
        }

    val boyutYazi: String
        get() {
            val mb = boyut / 1048576
            return if (mb >= 1024) String.format(java.util.Locale.US, "%.1f GB", boyut / 1073741824.0) else "$mb MB"
        }
}

fun videoSure(ms: Long): String {
    val sn = ms / 1000
    val s = sn / 3600
    return if (s > 0) "%d:%02d:%02d".format(s, (sn / 60) % 60, sn % 60) else "%d:%02d".format(sn / 60, sn % 60)
}

fun videolariTara(context: Context): List<Video> {
    val liste = ArrayList<Video>()
    val kolonlar = arrayOf(
        MediaStore.Video.Media._ID,
        MediaStore.Video.Media.TITLE,
        MediaStore.Video.Media.DURATION,
        MediaStore.Video.Media.WIDTH,
        MediaStore.Video.Media.HEIGHT,
        MediaStore.Video.Media.SIZE,
        if (Build.VERSION.SDK_INT >= 29) MediaStore.MediaColumns.RELATIVE_PATH else MediaStore.MediaColumns.DATA
    )
    val adlar = context.getSharedPreferences("adlar", Context.MODE_PRIVATE)
    try {
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            kolonlar,
            null,
            null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val iBaslik = c.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
            val iSure = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val iGen = c.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
            val iYuk = c.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
            val iBoyut = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val iYol = c.getColumnIndexOrThrow(kolonlar.last())
            while (c.moveToNext()) {
                val vid = c.getLong(iId)
                liste.add(
                    Video(
                        id = vid,
                        baslik = adlar.getString("v$vid", null) ?: c.getString(iBaslik) ?: "Video",
                        sure = c.getLong(iSure),
                        genislik = c.getInt(iGen),
                        yukseklik = c.getInt(iYuk),
                        boyut = c.getLong(iBoyut),
                        mix = c.getString(iYol)?.contains("Movies/$VIDEO_MIX_KLASOR/") == true
                    )
                )
            }
        }
    } catch (e: Exception) {
    }
    return liste
}

/** Video adını uygulamada saklar (dosyaya dokunmaz). Boş ad, özel adı kaldırır. */
fun videoAdiKaydet(context: Context, id: Long, ad: String) {
    val e = context.getSharedPreferences("adlar", Context.MODE_PRIVATE).edit()
    if (ad.isBlank()) e.remove("v$id") else e.putString("v$id", ad.trim())
    e.apply()
}

/** Video küçük resimleri; kilit sadece önbellek erişiminde tutulur, çözme kilidin dışında yapılır. */
object VideoKucukOnbellek {
    private val onbellek = LruCache<Long, Bitmap>(80)
    private val yok = HashSet<Long>()
    private val kilit = Any()

    fun hazir(id: Long): Bitmap? = synchronized(kilit) { onbellek.get(id) }

    @Suppress("DEPRECATION")
    fun al(context: Context, id: Long): Bitmap? {
        synchronized(kilit) {
            onbellek.get(id)?.let { return it }
            if (yok.contains(id)) return null
        }
        val bitmap: Bitmap? = try {
            val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
            if (Build.VERSION.SDK_INT >= 29) {
                context.contentResolver.loadThumbnail(uri, Size(320, 180), null)
            } else {
                MediaStore.Video.Thumbnails.getThumbnail(
                    context.contentResolver, id, MediaStore.Video.Thumbnails.MINI_KIND, null
                )
            }
        } catch (e: Exception) {
            null
        }
        synchronized(kilit) {
            if (bitmap != null) onbellek.put(id, bitmap) else yok.add(id)
        }
        return bitmap
    }
}
