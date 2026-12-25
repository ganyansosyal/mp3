package com.ganyansosyal.mp3

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.*

const val FPS = 24
private const val BANT = 64
private const val PENCERE = 1024
/** 45 dB'lik aralık, dB * 1.7 olarak saklanan değerlerde. */
private const val ARALIK = 76.5f

fun sureOku(ctx: Context, uri: Uri): Long {
    val r = MediaMetadataRetriever()
    return try {
        r.setDataSource(ctx, uri)
        r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    } catch (e: Exception) {
        0L
    } finally {
        r.release()
    }
}

/** Sesi parça parça açar (en fazla 2 kanal, 48 kHz). Uzun dosyalar belleğe toptan alınmaz. */
fun sesAkisi(
    ctx: Context, uri: Uri, basUs: Long, bitUs: Long, iptal: () -> Unit,
    parca: (pcm: ShortArray, adet: Int, hiz: Int, kanal: Int, konumUs: Long) -> Unit
) {
    val oku = MediaExtractor()
    var cozucu: MediaCodec? = null
    try {
        oku.setDataSource(ctx, uri, null)
        val iz = (0 until oku.trackCount).firstOrNull {
            oku.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: error("ses izi yok")
        val bicim = oku.getTrackFormat(iz)
        oku.selectTrack(iz)
        oku.seekTo(basUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val c = MediaCodec.createDecoderByType(bicim.getString(MediaFormat.KEY_MIME)!!)
        cozucu = c
        c.configure(bicim, null, null, 0)
        c.start()
        val bilgi = MediaCodec.BufferInfo()
        var cikis = ShortArray(16384)
        var girisBitti = false
        var sayac = 0L
        var bos = 0
        while (true) {
            iptal()
            if (!girisBitti) {
                val i = c.dequeueInputBuffer(5_000)
                if (i >= 0) {
                    val n = oku.readSampleData(c.getInputBuffer(i)!!, 0)
                    if (n < 0) {
                        c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        girisBitti = true
                    } else {
                        c.queueInputBuffer(i, 0, n, oku.sampleTime, 0)
                        oku.advance()
                    }
                }
            }
            val o = c.dequeueOutputBuffer(bilgi, 5_000)
            if (o < 0) {
                check(++bos < 2000) { "ses açılamadı" }
                continue
            }
            bos = 0
            val f = c.outputFormat
            val asilHiz = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val asilKanal = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val ondalik = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
            val atla = (asilHiz + 47999) / 48000
            val kanal = min(asilKanal, 2)
            val veri = c.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
            veri.position(bilgi.offset)
            val kareSayisi = bilgi.size / ((if (ondalik) 4 else 2) * asilKanal)
            if (cikis.size < kareSayisi * kanal) cikis = ShortArray(kareSayisi * kanal)
            var adet = 0
            var ilkUs = -1L
            for (k in 0 until kareSayisi) {
                val t = bilgi.presentationTimeUs + k * 1_000_000L / asilHiz
                val al = t >= basUs && t < bitUs && sayac++ % atla == 0L
                if (al && ilkUs < 0) ilkUs = t
                for (n in 0 until asilKanal) {
                    val v = if (ondalik) (veri.float.coerceIn(-1f, 1f) * 32767).toInt().toShort() else veri.short
                    if (al && n < 2) cikis[adet++] = v
                }
            }
            c.releaseOutputBuffer(o, false)
            if (adet > 0) parca(cikis, adet, asilHiz / atla, kanal, ilkUs)
            if (bilgi.presentationTimeUs >= bitUs || bilgi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
    } finally {
        cozucu?.release()
        oku.release()
    }
}

/** Şarkının her video karesi için bant şiddetleri ve dalga tepesi. */
class Analiz(private val duzey: ByteArray, private val tepe: ByteArray, val kareSayisi: Int, private val enYuksek: Int) {
    fun seviyeler(kare: Int, hedef: FloatArray) {
        for (i in hedef.indices) {
            val ilk = i * BANT / hedef.size
            val son = max(ilk + 1, (i + 1) * BANT / hedef.size)
            var sonuc = 0f
            var sonum = 1f
            for (geri in 0..3) {
                val k = kare - geri
                if (k in 0 until kareSayisi) {
                    var ham = 0
                    for (b in ilk until son) ham = max(ham, duzey[k * BANT + b].toInt() and 255)
                    sonuc = max(sonuc, ((ham - enYuksek + ARALIK) / ARALIK).coerceIn(0f, 1f) * sonum)
                }
                sonum *= 0.82f
            }
            hedef[i] = sonuc
        }
    }

    fun dalga(adet: Int): FloatArray {
        val d = FloatArray(adet) { i ->
            val ilk = (i.toLong() * kareSayisi / adet).toInt()
            val son = max(ilk + 1, ((i + 1L) * kareSayisi / adet).toInt())
            var toplam = 0f
            for (k in ilk until min(son, kareSayisi)) toplam += (tepe[k].toInt() and 255)
            toplam / (son - ilk)
        }
        val en = max(1f, d.maxOrNull() ?: 1f)
        return FloatArray(adet) { d[it] / en }
    }
}

fun analizEt(ctx: Context, uri: Uri, sureMs: Long, iptal: () -> Unit, ilerleme: (Float) -> Unit): Analiz {
    var kapasite = (sureMs * FPS / 1000).toInt() + FPS
    var duzey = ByteArray(kapasite * BANT)
    var tepe = ByteArray(kapasite)
    var kare = 0
    var enYuksek = 1
    val halka = FloatArray(PENCERE)
    val re = FloatArray(PENCERE)
    val im = FloatArray(PENCERE)
    val pencere = FloatArray(PENCERE) { (0.5 - 0.5 * cos(2 * PI * it / (PENCERE - 1))).toFloat() }
    var okunan = 0L
    var hiz = 0
    var sinir = IntArray(0)
    var genlik = 0f

    fun kareHesapla() {
        if (kare >= kapasite) {
            kapasite += kapasite / 4 + FPS
            duzey = duzey.copyOf(kapasite * BANT)
            tepe = tepe.copyOf(kapasite)
        }
        for (i in 0 until PENCERE) {
            re[i] = halka[((okunan + i) % PENCERE).toInt()] * pencere[i]
            im[i] = 0f
        }
        fft(re, im)
        for (b in 0 until BANT) {
            var guc = 0f
            for (i in sinir[b]..max(sinir[b], sinir[b + 1] - 1)) guc = max(guc, re[i] * re[i] + im[i] * im[i])
            val q = (17f * log10(guc + 1f)).toInt().coerceIn(0, 255)
            duzey[kare * BANT + b] = q.toByte()
            enYuksek = max(enYuksek, q)
        }
        tepe[kare] = (genlik / 32768f * 255).toInt().coerceIn(0, 255).toByte()
        genlik = 0f
        kare++
    }

    sesAkisi(ctx, uri, 0L, Long.MAX_VALUE, iptal) { pcm, adet, yeniHiz, kanal, konum ->
        if (hiz != yeniHiz) {
            hiz = yeniHiz
            sinir = IntArray(BANT + 1) {
                (50.0 * (15000.0 / 50.0).pow(it.toDouble() / BANT) * PENCERE / hiz).toInt().coerceIn(1, PENCERE / 2 - 1)
            }
        }
        var i = 0
        while (i < adet) {
            val v = pcm[i].toFloat()
            halka[(okunan % PENCERE).toInt()] = v
            genlik = max(genlik, abs(v))
            okunan++
            if (okunan >= kare.toLong() * hiz / FPS + PENCERE / 2) kareHesapla()
            i += kanal
        }
        if (sureMs > 0) ilerleme((konum / 1000f / sureMs).coerceIn(0f, 1f))
    }
    check(okunan > 0) { "ses boş" }
    while (kare.toLong() * hiz / FPS < okunan) {
        halka[(okunan % PENCERE).toInt()] = 0f
        okunan++
        if (okunan >= kare.toLong() * hiz / FPS + PENCERE / 2) kareHesapla()
    }
    return Analiz(duzey, tepe, kare, enYuksek)
}

private fun fft(re: FloatArray, im: FloatArray) {
    val n = re.size
    var j = 0
    for (i in 1 until n) {
        var bit = n shr 1
        while (j and bit != 0) {
            j = j xor bit
            bit = bit shr 1
        }
        j = j or bit
        if (i < j) {
            re[i] = re[j].also { re[j] = re[i] }
            im[i] = im[j].also { im[j] = im[i] }
        }
    }
    var boy = 2
    while (boy <= n) {
        val aci = -2 * PI / boy
        for (k in 0 until boy / 2) {
            val wr = cos(aci * k).toFloat()
            val wi = sin(aci * k).toFloat()
            var i = k
            while (i < n) {
                val e = i + boy / 2
                val tr = re[e] * wr - im[e] * wi
                val ti = re[e] * wi + im[e] * wr
                re[e] = re[i] - tr
                im[e] = im[i] - ti
                re[i] += tr
                im[i] += ti
                i += boy
            }
        }
        boy = boy shl 1
    }
}
