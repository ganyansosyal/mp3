package com.ganyansosyal.mp3

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.LoudnessEnhancer
import android.os.Build

/**
 * Sesi %100'ün üstüne çıkarır. Oynatıcı servisinde aynı süreçte çalıştığı için doğrudan paylaşılır.
 *
 * Android 9+: DynamicsProcessing ile ses yükseltilir ve arkasına bir sınırlayıcı konur. Büyük sesler
 * tavana çarpmadan yumuşakça kısılır, bu yüzden +10 dB'ye kadar cızırtı olmadan çıkılabilir.
 * Daha eski sürümlerde (veya efekt kurulamazsa) eski LoudnessEnhancer kullanılır (+5 dB).
 */
object SesGuclendirici {
    private const val ESKI_EN_FAZLA_MB = 500 // +5 dB, sınırlayıcı yokken cızırtıyı önlemek için
    private const val EN_FAZLA_DB = 10f      // sınırlayıcı varken
    private const val KANAL = 2

    private var eski: LoudnessEnhancer? = null
    private var yeni: DynamicsProcessing? = null
    private var yuzde = 0

    @Synchronized
    fun bagla(oturumId: Int) {
        birak()
        if (oturumId <= 0) return
        if (Build.VERSION.SDK_INT >= 28) {
            yeni = try {
                dinamikKur(oturumId).also { dinamikUygula(it) }
            } catch (e: Throwable) {
                null
            }
        }
        if (yeni == null) {
            eski = try {
                LoudnessEnhancer(oturumId).also { eskiUygula(it) }
            } catch (e: Exception) {
                null
            }
        }
    }

    @Synchronized
    fun ayarla(yeniYuzde: Int) {
        yuzde = yeniYuzde.coerceIn(0, 100)
        yeni?.let { dinamikUygula(it) }
        eski?.let { eskiUygula(it) }
    }

    @Synchronized
    fun birak() {
        eski?.release()
        eski = null
        yeni?.release()
        yeni = null
    }

    private fun dinamikKur(oturumId: Int): DynamicsProcessing {
        val ayar = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION,
            KANAL, false, 0, false, 0, false, 0, true
        ).build()
        val dp = DynamicsProcessing(0, oturumId, ayar)
        // Sınırlayıcı: eşik -1 dB, hızlı yakalar, yavaş bırakır
        val sinirlayici = DynamicsProcessing.Limiter(true, true, 0, 1f, 80f, 20f, -1f, 0f)
        dp.setLimiterAllChannelsTo(sinirlayici)
        return dp
    }

    private fun dinamikUygula(dp: DynamicsProcessing) {
        try {
            dp.setInputGainAllChannelsTo(yuzde * EN_FAZLA_DB / 100f)
            dp.enabled = yuzde > 0
        } catch (x: Exception) {
        }
    }

    private fun eskiUygula(e: LoudnessEnhancer) {
        try {
            e.setTargetGain(yuzde * ESKI_EN_FAZLA_MB / 100)
            e.enabled = yuzde > 0
        } catch (x: Exception) {
        }
    }
}
