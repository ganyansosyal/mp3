@file:OptIn(UnstableApi::class)

package com.ganyansosyal.mp3

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Çalan sesin 16 bantlık anlık seviyesi (0..1). İzin istemez: sesi ExoPlayer'ın ses hattında
 * olduğu gibi geçirir, yalnızca saniyede ~30 kez küçük bir analiz yapar.
 */
object SesDalgasi {
    const val CUBUK = 16

    /** Çalma sorunu olursa false yapıp APK'yı yeniden derle: ses hattı eski haline döner. */
    const val ACIK = true

    @JvmField val seviye = FloatArray(CUBUK)
    private val islemci = Analiz()

    fun fabrika(context: Context): DefaultRenderersFactory =
        if (!ACIK) DefaultRenderersFactory(context) else object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean
        ): AudioSink =
            DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setAudioProcessors(arrayOf<AudioProcessor>(islemci))
                .build()
    }

    private class Analiz : BaseAudioProcessor() {
        private val n = 512
        private val halka = FloatArray(n)
        private val ham = FloatArray(n)
        private val pencere = FloatArray(n) { (0.5 - 0.5 * cos(2 * PI * it / (n - 1))).toFloat() }
        private val katsayi = FloatArray(CUBUK)
        private var yaz = 0
        private var yeni = 0
        private var adim = 1470

        override fun onConfigure(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
            if (f.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
            adim = max(1, f.sampleRate / 30)
            val ust = min(14000.0, f.sampleRate * 0.45)
            for (i in 0 until CUBUK) {
                val hz = 50.0 * (ust / 50.0).pow(i / (CUBUK - 1.0)) // 50 Hz .. 14 kHz, logaritmik
                katsayi[i] = (2 * cos(2 * PI * hz / f.sampleRate)).toFloat()
            }
            return f
        }

        override fun queueInput(girdi: ByteBuffer) {
            val kopya = girdi.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            val kanal = max(1, inputAudioFormat.channelCount)
            try { // analiz ne olursa olsun ses akışını bozmasın
                while (kopya.remaining() >= 2 * kanal) {
                    var t = 0
                    for (c in 0 until kanal) t += kopya.getShort().toInt()
                    halka[yaz] = t / (kanal * 32768f)
                    yaz = (yaz + 1) % n
                    if (++yeni >= adim) { yeni = 0; hesapla() }
                }
            } catch (_: Exception) {
            }
            val cikis = replaceOutputBuffer(girdi.remaining())
            cikis.put(girdi)
            cikis.flip()
        }

        override fun onReset() {
            seviye.fill(0f)
        }

        // Goertzel: 16 frekans için tek tek güç hesabı (tam FFT'den hafif).
        private fun hesapla() {
            for (i in 0 until n) ham[i] = halka[(yaz + i) % n] * pencere[i]
            for (b in 0 until CUBUK) {
                val k = katsayi[b]
                var s1 = 0f
                var s2 = 0f
                for (i in 0 until n) {
                    val s = ham[i] + k * s1 - s2
                    s2 = s1
                    s1 = s
                }
                val g = s1 * s1 + s2 * s2 - k * s1 * s2
                val genlik = 4f * sqrt(max(g, 0f)) / n
                val db = 20f * log10(genlik + 1e-6f) + b * 0.8f // tizler doğal olarak zayıf: hafif destek
                seviye[b] = ((db + 70f) / 55f).coerceIn(0f, 1f)
            }
        }
    }
}
