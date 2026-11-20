package com.ganyansosyal.mp3

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player

/** Uyku zamanlayıcısı: süre dolunca müziği durdurur. Servisle aynı süreçte yaşar, uygulama kapansa da çalışır. */
object UykuSayaci {
    var kalanSn by mutableIntStateOf(0)
        private set

    private val el = Handler(Looper.getMainLooper())
    private var oynatici: Player? = null
    private var bitis = 0L

    private val tik = object : Runnable {
        override fun run() {
            val kalan = ((bitis - SystemClock.elapsedRealtime() + 999) / 1000).toInt()
            if (kalan <= 0) {
                kalanSn = 0
                oynatici?.pause()
            } else {
                kalanSn = kalan
                el.postDelayed(this, 1000)
            }
        }
    }

    fun bagla(p: Player) {
        oynatici = p
    }

    /** dakika = 0 zamanlayıcıyı kapatır. */
    fun kur(dakika: Int) {
        el.removeCallbacks(tik)
        if (dakika <= 0) {
            kalanSn = 0
            return
        }
        bitis = SystemClock.elapsedRealtime() + dakika * 60_000L
        kalanSn = dakika * 60
        el.postDelayed(tik, 1000)
    }

    fun birak() {
        el.removeCallbacks(tik)
        kalanSn = 0
        oynatici = null
    }
}
