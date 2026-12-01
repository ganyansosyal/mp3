package com.ganyansosyal.mp3

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Ses dosyasını çözüp ses dalgası için [kova] adet genlik değeri (0..1) üretir.
 * Tüm şarkı tek geçişte, PCM'i bellekte tutmadan taranır; arka plan iş parçacığında çalışır,
 * coroutine iptal edilince durur. Çözülemezse null döner (ekran düz çizgiyle devam eder).
 */
private fun dalgaDosyasi(ctx: Context, uri: Uri, kova: Int) =
    File(File(ctx.cacheDir, "dalga"), "${uri.toString().hashCode()}_$kova.bin")

private fun dalgaOku(f: File, kova: Int): FloatArray? = try {
    if (f.length() != kova * 4L) null
    else {
        val b = ByteBuffer.wrap(f.readBytes()).asFloatBuffer()
        FloatArray(kova) { b.get(it) }
    }
} catch (e: Exception) { null }

private fun dalgaYaz(f: File, d: FloatArray) {
    try {
        f.parentFile?.mkdirs()
        val b = ByteBuffer.allocate(d.size * 4)
        d.forEach { b.putFloat(it) }
        f.writeBytes(b.array())
    } catch (e: Exception) { }
}

/** Dalga diskte önbelleklenir: aynı şarkı ikinci açılışta anında gelir. */
suspend fun dalgaCikar(ctx: Context, uri: Uri, kova: Int = 200): FloatArray? = withContext(Dispatchers.IO) {
    val dosya = dalgaDosyasi(ctx, uri, kova)
    dalgaOku(dosya, kova)?.let { return@withContext it }
    val sonuc = dalgaHesapla(ctx, uri, kova)
    if (sonuc != null) dalgaYaz(dosya, sonuc)
    sonuc
}

private suspend fun dalgaHesapla(ctx: Context, uri: Uri, kova: Int): FloatArray? = withContext(Dispatchers.Default) {
    val ayirici = MediaExtractor()
    var kodek: MediaCodec? = null
    try {
        ayirici.setDataSource(ctx, uri, null)
        var iz = -1
        var bicim: MediaFormat? = null
        for (i in 0 until ayirici.trackCount) {
            val f = ayirici.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                iz = i
                bicim = f
                break
            }
        }
        if (iz < 0 || bicim == null) return@withContext null
        val sureUs = if (bicim.containsKey(MediaFormat.KEY_DURATION)) bicim.getLong(MediaFormat.KEY_DURATION) else 0L
        if (sureUs <= 0L) return@withContext null
        val mime = bicim.getString(MediaFormat.KEY_MIME) ?: return@withContext null
        ayirici.selectTrack(iz)

        val c = MediaCodec.createDecoderByType(mime)
        kodek = c
        c.configure(bicim, null, null, 0)
        c.start()

        val tepe = FloatArray(kova)
        val bilgi = MediaCodec.BufferInfo()
        var girisBitti = false
        var cikisBitti = false
        while (!cikisBitti && isActive) {
            if (!girisBitti) {
                val gi = c.dequeueInputBuffer(5000)
                if (gi >= 0) {
                    val tampon = c.getInputBuffer(gi) ?: return@withContext null
                    val n = ayirici.readSampleData(tampon, 0)
                    if (n < 0) {
                        c.queueInputBuffer(gi, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        girisBitti = true
                    } else {
                        c.queueInputBuffer(gi, 0, n, ayirici.sampleTime, 0)
                        ayirici.advance()
                    }
                }
            }
            val ci = c.dequeueOutputBuffer(bilgi, 5000)
            if (ci >= 0) {
                if (bilgi.size > 0) {
                    val tampon = c.getOutputBuffer(ci)
                    if (tampon != null) {
                        tampon.position(bilgi.offset)
                        tampon.limit(bilgi.offset + bilgi.size)
                        val ornekler = tampon.order(ByteOrder.nativeOrder()).asShortBuffer()
                        var en = 0
                        var k = 0
                        // Her 4. örnek yeterli: görsel doğruluk için hızlı
                        while (k < ornekler.limit()) {
                            val v = abs(ornekler.get(k).toInt())
                            if (v > en) en = v
                            k += 4
                        }
                        val sira = ((bilgi.presentationTimeUs * kova) / sureUs).toInt().coerceIn(0, kova - 1)
                        tepe[sira] = max(tepe[sira], en / 32768f)
                    }
                }
                c.releaseOutputBuffer(ci, false)
                if (bilgi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) cikisBitti = true
            }
        }
        if (!isActive) return@withContext null

        val enBuyuk = tepe.maxOrNull() ?: 0f
        if (enBuyuk <= 0f) return@withContext null
        // Büyük çıkış tamponlarında boş kalan kovaları komşudan doldur
        for (i in 1 until kova) if (tepe[i] == 0f) tepe[i] = tepe[i - 1] * 0.9f
        // sqrt: sessiz bölümler de görünür kalsın
        FloatArray(kova) { sqrt(tepe[it] / enBuyuk) }
    } catch (e: Exception) {
        null
    } finally {
        runCatching { kodek?.stop() }
        runCatching { kodek?.release() }
        runCatching { ayirici.release() }
    }
}
