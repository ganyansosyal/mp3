package com.ganyansosyal.mp3

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 5 bantlı yazılım ekolayzeri. Ses verisi (16 bit PCM) üzerinde doğrudan çalışır,
 * bu yüzden telefonun sistem efektlerine (Xiaomi, Dolby vb.) bağlı değildir.
 * İlk bant alçak raf, son bant yüksek raf, aradakiler tepe süzgeçtir.
 */
@UnstableApi
class EkoIslemci : BaseAudioProcessor() {
    private val bant = 5
    private var kanal = 2
    private var ornekHizi = 44100
    private var coef = FloatArray(bant * 5)
    private var durum = FloatArray(0)
    private var aktifBant = BooleanArray(bant)
    private var onKazanc = 1f
    private var gorulenSurum = -1

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            Ekolayzer.formatBilgi = "desteklenmeyen biçim (kodlama ${inputAudioFormat.encoding})"
            return AudioFormat.NOT_SET
        }
        Ekolayzer.formatBilgi = "${inputAudioFormat.sampleRate} Hz, ${inputAudioFormat.channelCount} kanal"
        kanal = inputAudioFormat.channelCount
        ornekHizi = inputAudioFormat.sampleRate
        durum = FloatArray(bant * kanal * 4)
        gorulenSurum = -1
        return inputAudioFormat
    }

    override fun onFlush() {
        durum.fill(0f)
        gorulenSurum = -1
    }

    override fun onReset() {
        durum = FloatArray(0)
    }

    private fun katsayilariHesapla() {
        val db = Ekolayzer.kazancDb
        var enFazla = 0f
        for (i in 0 until bant) {
            val g = db.getOrElse(i) { 0f }
            if (g > enFazla) enFazla = g
            val f = Ekolayzer.frekans[i] / 1000.0
            aktifBant[i] = kotlin.math.abs(g) >= 0.05f && f < ornekHizi / 2.2
            if (!aktifBant[i]) continue
            val a = 10.0.pow(g / 40.0)
            val w = 2 * PI * f / ornekHizi
            val c = cos(w)
            val s = sin(w)
            val b0: Double; val b1: Double; val b2: Double
            val a0: Double; val a1: Double; val a2: Double
            when (i) {
                0 -> { // alçak raf
                    val al = s / 2 * sqrt(2.0)
                    val k = 2 * sqrt(a) * al
                    b0 = a * ((a + 1) - (a - 1) * c + k)
                    b1 = 2 * a * ((a - 1) - (a + 1) * c)
                    b2 = a * ((a + 1) - (a - 1) * c - k)
                    a0 = (a + 1) + (a - 1) * c + k
                    a1 = -2 * ((a - 1) + (a + 1) * c)
                    a2 = (a + 1) + (a - 1) * c - k
                }
                bant - 1 -> { // yüksek raf
                    val al = s / 2 * sqrt(2.0)
                    val k = 2 * sqrt(a) * al
                    b0 = a * ((a + 1) + (a - 1) * c + k)
                    b1 = -2 * a * ((a - 1) + (a + 1) * c)
                    b2 = a * ((a + 1) + (a - 1) * c - k)
                    a0 = (a + 1) - (a - 1) * c + k
                    a1 = 2 * ((a - 1) - (a + 1) * c)
                    a2 = (a + 1) - (a - 1) * c - k
                }
                else -> { // tepe
                    val al = s / (2 * 1.0)
                    b0 = 1 + al * a
                    b1 = -2 * c
                    b2 = 1 - al * a
                    a0 = 1 + al / a
                    a1 = -2 * c
                    a2 = 1 - al / a
                }
            }
            coef[i * 5] = (b0 / a0).toFloat()
            coef[i * 5 + 1] = (b1 / a0).toFloat()
            coef[i * 5 + 2] = (b2 / a0).toFloat()
            coef[i * 5 + 3] = (a1 / a0).toFloat()
            coef[i * 5 + 4] = (a2 / a0).toFloat()
        }
        // Patlamayı önlemek için en yüksek artışın yarısı kadar ön kısma
        onKazanc = 10f.pow(-0.5f * enFazla / 20f)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val n = inputBuffer.remaining()
        if (n == 0) return
        val cikis = replaceOutputBuffer(n)
        Ekolayzer.islenenBlok++
        val s = Ekolayzer.surum
        if (s != gorulenSurum) {
            katsayilariHesapla()
            gorulenSurum = s
        }
        if (!Ekolayzer.etkin || aktifBant.none { it }) {
            cikis.put(inputBuffer)
        } else {
            var ornek = 0
            while (inputBuffer.remaining() >= 2) {
                val k = ornek % kanal
                var x = inputBuffer.short.toFloat() * onKazanc
                for (b in 0 until bant) {
                    if (!aktifBant[b]) continue
                    val c = b * 5
                    val d = (b * kanal + k) * 4 // x1, x2, y1, y2
                    val y = coef[c] * x + coef[c + 1] * durum[d] + coef[c + 2] * durum[d + 1] -
                        coef[c + 3] * durum[d + 2] - coef[c + 4] * durum[d + 3]
                    durum[d + 1] = durum[d]
                    durum[d] = x
                    durum[d + 3] = durum[d + 2]
                    durum[d + 2] = y
                    x = y
                }
                cikis.putShort(x.coerceIn(-32768f, 32767f).toInt().toShort())
                ornek++
            }
        }
        cikis.flip()
    }
}
