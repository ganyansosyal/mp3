package com.ganyansosyal.mp3

import android.media.audiofx.LoudnessEnhancer

/** Sesi %100'ün üstüne çıkarır. Oynatıcı servisinde aynı süreçte çalıştığı için doğrudan paylaşılır. */
object SesGuclendirici {
    private const val EN_FAZLA_MB = 1000 // +10 dB, bozulmayı sınırlamak için

    private var efekt: LoudnessEnhancer? = null
    private var yuzde = 0

    @Synchronized
    fun bagla(oturumId: Int) {
        efekt?.release()
        efekt = null
        if (oturumId <= 0) return
        efekt = try {
            LoudnessEnhancer(oturumId).also { uygula(it) }
        } catch (e: Exception) {
            null
        }
    }

    @Synchronized
    fun ayarla(yeniYuzde: Int) {
        yuzde = yeniYuzde.coerceIn(0, 100)
        efekt?.let { uygula(it) }
    }

    @Synchronized
    fun birak() {
        efekt?.release()
        efekt = null
    }

    private fun uygula(e: LoudnessEnhancer) {
        try {
            e.setTargetGain(yuzde * EN_FAZLA_MB / 100)
            e.enabled = yuzde > 0
        } catch (x: Exception) {
        }
    }
}
