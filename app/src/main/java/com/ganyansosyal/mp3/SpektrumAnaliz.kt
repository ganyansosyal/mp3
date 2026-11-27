package com.ganyansosyal.mp3

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Şarkının kare kare frekans bantları. [deger] içinde her kare için [bant] adet 0..1 değeri art arda durur.
 * Video işlenirken her çıkış karesi için bu tablodan okunur; böylece efekt müzikle birebir eşleşir.
 */
class Spektrum(val bant: Int, val fps: Int, val kareSayisi: Int, val sureUs: Long, private val deger: FloatArray) {
    /** [zamanUs] anındaki bant [b] değeri (0..1). */
    fun oku(zamanUs: Long, b: Int): Float {
        val kare = ((zamanUs * fps) / 1_000_000L).toInt().coerceIn(0, kareSayisi - 1)
        return deger[kare * bant + b]
    }
}

private const val PENCERE = 2048

/**
 * Ses dosyasını çözüp [fps] hızında [bant] bantlı spektrum üretir. PCM bellekte tutulmaz (akış halinde işlenir).
 * [azamiSureUs] kadarından fazlası okunmaz. [ilerleme] 0..1 arası çağrılır. Çözülemezse null döner.
 */
suspend fun spektrumCikar(
    ctx: Context,
    uri: Uri,
    azamiSureUs: Long,
    bant: Int = 48,
    fps: Int = 30,
    ilerleme: (Float) -> Unit = {}
): Spektrum? = withContext(Dispatchers.Default) {
    val ayirici = MediaExtractor()
    var kodek: MediaCodec? = null
    try {
        ayirici.setDataSource(ctx, uri, null)
        var iz = -1
        var bicim: MediaFormat? = null
        for (i in 0 until ayirici.trackCount) {
            val f = ayirici.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { iz = i; bicim = f; break }
        }
        if (iz < 0 || bicim == null) return@withContext null
        val mime = bicim.getString(MediaFormat.KEY_MIME) ?: return@withContext null
        val dosyaSureUs = if (bicim.containsKey(MediaFormat.KEY_DURATION)) bicim.getLong(MediaFormat.KEY_DURATION) else 0L
        val sureUs = if (dosyaSureUs > 0) minOf(dosyaSureUs, azamiSureUs) else azamiSureUs
        ayirici.selectTrack(iz)

        val c = MediaCodec.createDecoderByType(mime)
        kodek = c
        c.configure(bicim, null, null, 0)
        c.start()

        val toplamKare = ((sureUs * fps) / 1_000_000L).toInt().coerceAtLeast(1)
        val tablo = FloatArray(toplamKare * bant)
        val pencere = FloatArray(PENCERE) { (0.5 - 0.5 * cos(2 * PI * it / (PENCERE - 1))).toFloat() }
        val halka = FloatArray(PENCERE)
        val re = FloatArray(PENCERE)
        val im = FloatArray(PENCERE)
        var yazma = 0
        var toplamOrnek = 0L
        var sonrakiOrnek = 0.0
        var kare = 0

        var kanal = if (bicim.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) bicim.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
        var hiz = if (bicim.containsKey(MediaFormat.KEY_SAMPLE_RATE)) bicim.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
        var adim = hiz.toDouble() / fps
        var bantSiniri = bantSinirlari(bant, hiz)

        val bilgi = MediaCodec.BufferInfo()
        var girisBitti = false
        var cikisBitti = false
        while (!cikisBitti && isActive && kare < toplamKare) {
            if (!girisBitti) {
                val gi = c.dequeueInputBuffer(5000)
                if (gi >= 0) {
                    val tampon = c.getInputBuffer(gi) ?: return@withContext null
                    val n = ayirici.readSampleData(tampon, 0)
                    if (n < 0 || ayirici.sampleTime > sureUs) {
                        c.queueInputBuffer(gi, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        girisBitti = true
                    } else {
                        c.queueInputBuffer(gi, 0, n, ayirici.sampleTime, 0)
                        ayirici.advance()
                    }
                }
            }
            val ci = c.dequeueOutputBuffer(bilgi, 5000)
            if (ci == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val f = c.outputFormat
                if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) kanal = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    hiz = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    adim = hiz.toDouble() / fps
                    bantSiniri = bantSinirlari(bant, hiz)
                }
            } else if (ci >= 0) {
                if (bilgi.size > 0) {
                    val tampon = c.getOutputBuffer(ci)
                    if (tampon != null) {
                        tampon.position(bilgi.offset)
                        tampon.limit(bilgi.offset + bilgi.size)
                        val o = tampon.order(ByteOrder.nativeOrder()).asShortBuffer()
                        val k = kanal.coerceAtLeast(1)
                        var i = 0
                        while (i + k <= o.limit() && kare < toplamKare) {
                            var t = 0f
                            for (j in 0 until k) t += o.get(i + j)
                            halka[yazma] = t / k / 32768f
                            yazma = (yazma + 1) % PENCERE
                            toplamOrnek++
                            if (toplamOrnek >= sonrakiOrnek && toplamOrnek >= PENCERE) {
                                for (n in 0 until PENCERE) re[n] = halka[(yazma + n) % PENCERE] * pencere[n]
                                im.fill(0f)
                                fft(re, im)
                                bantlaraYaz(re, im, bantSiniri, tablo, kare * bant)
                                kare++
                                sonrakiOrnek += adim
                                if (kare % 60 == 0) ilerleme(kare.toFloat() / toplamKare)
                            } else if (toplamOrnek < PENCERE) {
                                sonrakiOrnek = PENCERE.toDouble()
                            }
                            i += k
                        }
                    }
                }
                c.releaseOutputBuffer(ci, false)
                if (bilgi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) cikisBitti = true
            }
        }
        if (!isActive) return@withContext null
        if (kare == 0) return@withContext null
        // Dosya erken bittiyse kalan kareler sessizlik (0) olarak kalır
        normalle(tablo, bant)
        ilerleme(1f)
        Spektrum(bant, fps, toplamKare, sureUs, tablo)
    } catch (e: Exception) {
        null
    } finally {
        runCatching { kodek?.stop() }
        runCatching { kodek?.release() }
        runCatching { ayirici.release() }
    }
}

/** Bantları logaritmik dağıtır (40 Hz..14 kHz): bas ve tiz eşit genişlikte görünür. */
private fun bantSinirlari(bant: Int, hiz: Int): IntArray {
    val alt = 40.0
    val ust = minOf(14000.0, hiz / 2.0 - 100)
    val oran = ust / alt
    val bin = hiz.toDouble() / PENCERE
    val s = IntArray(bant + 1)
    for (i in 0..bant) {
        val f = alt * Math.pow(oran, i.toDouble() / bant)
        s[i] = (f / bin).toInt().coerceIn(1, PENCERE / 2 - 1)
    }
    // Her bant en az 1 bin geniş olsun
    for (i in 1..bant) if (s[i] <= s[i - 1]) s[i] = minOf(s[i - 1] + 1, PENCERE / 2 - 1)
    return s
}

private fun bantlaraYaz(re: FloatArray, im: FloatArray, sinir: IntArray, hedef: FloatArray, konum: Int) {
    val bant = sinir.size - 1
    for (b in 0 until bant) {
        var en = 0f
        for (n in sinir[b]..max(sinir[b], sinir[b + 1] - 1)) {
            val m = sqrt(re[n] * re[n] + im[n] * im[n])
            if (m > en) en = m
        }
        // Hann penceresi ve N/4 ile genlik ~ gerçek genlik; dB: -75..-15 arası 0..1
        val db = 20f * log10(en / (PENCERE / 4f) + 1e-7f)
        hedef[konum + b] = ((db + 75f) / 60f).coerceIn(0f, 1f)
    }
}

/** Tüm şarkıya göre ölçekler (en yüksek %2'yi atar) ve zamanda yumuşatır: hızlı yükselir, yavaş düşer. */
private fun normalle(t: FloatArray, bant: Int) {
    val ornek = t.filter { it > 0f }.sorted()
    val ust = if (ornek.isEmpty()) 1f else ornek[(ornek.size * 0.98f).toInt().coerceAtMost(ornek.size - 1)].coerceAtLeast(0.2f)
    val olcek = 0.95f / ust
    for (i in t.indices) t[i] = (t[i] * olcek).coerceIn(0f, 1f)
    val kare = t.size / bant
    for (k in 1 until kare) for (b in 0 until bant) {
        val onceki = t[(k - 1) * bant + b] * 0.86f
        if (onceki > t[k * bant + b]) t[k * bant + b] = onceki
    }
}

/** Yerinde radix-2 FFT (uzunluk 2'nin kuvveti). */
private fun fft(re: FloatArray, im: FloatArray) {
    val n = re.size
    var j = 0
    for (i in 1 until n) {
        var bit = n shr 1
        while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
        j = j xor bit
        if (i < j) {
            val tr = re[i]; re[i] = re[j]; re[j] = tr
            val ti = im[i]; im[i] = im[j]; im[j] = ti
        }
    }
    var uzun = 2
    while (uzun <= n) {
        val aci = -2.0 * PI / uzun
        val wr = cos(aci).toFloat()
        val wi = sin(aci).toFloat()
        var i = 0
        while (i < n) {
            var cr = 1f
            var ci = 0f
            for (k in 0 until uzun / 2) {
                val a = i + k
                val b = a + uzun / 2
                val tr = re[b] * cr - im[b] * ci
                val ti = re[b] * ci + im[b] * cr
                re[b] = re[a] - tr; im[b] = im[a] - ti
                re[a] += tr; im[a] += ti
                val nr = cr * wr - ci * wi
                ci = cr * wi + ci * wr
                cr = nr
            }
            i += uzun
        }
        uzun = uzun shl 1
    }
}
