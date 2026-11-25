package com.ganyansosyal.mp3

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/** Kullanıcının şarkı için seçtiği kapak. Uygulamanın kendi klasöründe saklanır, şarkı dosyasına dokunulmaz. */
object OzelKapak {
    /** Kapak eklenince/silinince artar; ekranlar buna bakıp yenilenir. */
    var surum by mutableIntStateOf(0)
        private set

    /** Özel kapağı olan şarkı numaraları (bellekte tutulur, listede dosyaya bakılmaz). */
    private var idler by mutableStateOf<Set<Long>>(emptySet())

    fun varMi(id: Long): Boolean = id in idler

    /** Bildirim / kilit ekranı için kapak adresi. Sonundaki damga, kapak değişince bildirimin yenilenmesini sağlar. */
    fun adres(ctx: Context, id: Long): Uri {
        val damga = File(File(ctx.filesDir, "ozel_kapak"), "$id.jpg").lastModified()
        return Uri.parse("ozelkapak://sarki/$id/$damga")
    }

    /** Açılışta bir kez: klasördeki dosya adlarından kapaklı şarkıları öğrenir. */
    fun yukle(ctx: Context) {
        val k = File(ctx.filesDir, "ozel_kapak")
        idler = k.listFiles()?.mapNotNull { it.nameWithoutExtension.toLongOrNull() }?.toSet() ?: emptySet()
    }

    // Kapak değişince eski ton önbelleği de silinir; yoksa renk eski kapağa göre kalır
    fun ekle(id: Long) { TonOnbellek.silOzel(id); idler = idler + id; surum++ }
    fun kaldir(id: Long) { TonOnbellek.silOzel(id); idler = idler - id; surum++ }

    // Liste için küçük kopya (256 px): onlarca satırda bellek şişmesin
    private val kucukBellek = object : LruCache<Long, Bitmap>((Runtime.getRuntime().maxMemory() / 32).toInt()) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount
    }

    fun kucukHazir(id: Long): Bitmap? = kucukBellek.get(id)

    /** Arka plan iş parçacığında çağırın. */
    fun kucuk(ctx: Context, id: Long): Bitmap? {
        kucukBellek.get(id)?.let { return it }
        val f = dosya(ctx, id)
        if (!f.exists()) return null
        return try {
            val sinir = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, sinir)
            var o = 1
            val en = maxOf(sinir.outWidth, sinir.outHeight)
            while (en / (o * 2) >= 256) o *= 2
            BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = o })
        } catch (e: Exception) { null }?.also { kucukBellek.put(id, it) }
    }

    private val bellek = object : LruCache<Long, Bitmap>((Runtime.getRuntime().maxMemory() / 16).toInt()) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount
    }

    private fun dosya(ctx: Context, id: Long): File {
        val klasor = File(ctx.filesDir, "ozel_kapak")
        if (!klasor.exists()) klasor.mkdirs()
        return File(klasor, "$id.jpg")
    }

    fun hazir(id: Long): Bitmap? = bellek.get(id)

    /** Disk okur: arka plan iş parçacığında çağırın. */
    fun oku(ctx: Context, id: Long): Bitmap? {
        bellek.get(id)?.let { return it }
        val f = dosya(ctx, id)
        if (!f.exists()) return null
        val b = try { BitmapFactory.decodeFile(f.absolutePath) } catch (e: Exception) { null } ?: return null
        bellek.put(id, b)
        return b
    }

    /** Seçilen resmi küçültüp kaydeder (en uzun kenar 1024). Arka plan iş parçacığında çağırın. */
    fun kaydet(ctx: Context, id: Long, uri: Uri): Boolean {
        return try {
            val sinir = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, sinir) }
            var o = 1
            val en = maxOf(sinir.outWidth, sinir.outHeight)
            while (en / (o * 2) >= 1024) o *= 2
            var b = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = o })
            } ?: return false
            val aci = try {
                ctx.contentResolver.openInputStream(uri)?.use {
                    when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            } catch (e: Exception) { 0f }
            if (aci != 0f) {
                b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(aci) }, true)
            }
            dosya(ctx, id).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            bellek.remove(id)
            kucukBellek.remove(id)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun sil(ctx: Context, id: Long) {
        dosya(ctx, id).delete()
        bellek.remove(id)
        kucukBellek.remove(id)
    }

    /** Seçilen resmi (en uzun kenar en çok 2048) döndürmesi düzeltilmiş olarak açar. Arka planda çağırın. */
    fun resimAc(ctx: Context, uri: Uri): Bitmap? {
        return try {
            val sinir = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, sinir) }
            var o = 1
            val en = maxOf(sinir.outWidth, sinir.outHeight)
            while (en / (o * 2) >= 2048) o *= 2
            var b = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = o })
            } ?: return null
            val aci = try {
                ctx.contentResolver.openInputStream(uri)?.use {
                    when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            } catch (e: Exception) { 0f }
            if (aci != 0f) b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(aci) }, true)
            b
        } catch (e: Exception) { null }
    }

    /** Kırpılmış kare kapağı kaydeder. Arka planda çağırın. */
    fun bitmapKaydet(ctx: Context, id: Long, b: Bitmap): Boolean {
        return try {
            dosya(ctx, id).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            bellek.remove(id)
            kucukBellek.remove(id)
            true
        } catch (e: Exception) { false }
    }
}
