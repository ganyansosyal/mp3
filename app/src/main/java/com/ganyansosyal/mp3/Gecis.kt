package com.ganyansosyal.mp3

import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player

/**
 * Şarkılar arası yumuşak geçiş (sabit 5 sn, her zaman açık).
 * Şarkı kendi bitince: son 2,5 sn ses kısılır, yeni şarkı ilk 2,5 sn'de açılır.
 * İleri/geri düğmesi ve dokunarak şarkı seçme anında geçer.
 * Yalnızca çalarken 100 ms'de bir çalışır; duraklayınca durur (pil dostu).
 */
object Gecis {
    private const val YARIM = 2500L
    private const val EN_KISA_SARKI = 12_000L

    private val el = Handler(Looper.getMainLooper())
    private var oynatici: Player? = null
    private var girisAktif = false
    private var sonSes = -1f

    private val dinleyici = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            el.removeCallbacks(tik)
            if (isPlaying) el.post(tik)
        }

        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                girisAktif = true
            } else {
                girisAktif = false
                oynatici?.volume = 1f
                sonSes = 1f
            }
        }
    }

    private val tik = object : Runnable {
        override fun run() {
            val p = oynatici ?: return
            if (!p.isPlaying) return
            var ses = 1f
            val sure = p.duration
            val konum = p.currentPosition
            if (sure > EN_KISA_SARKI) {
                val kalan = sure - konum
                val sonrakiVar = p.hasNextMediaItem() && p.repeatMode != Player.REPEAT_MODE_ONE
                if (sonrakiVar && kalan in 0..YARIM) {
                    ses = kalan.toFloat() / YARIM
                } else if (girisAktif) {
                    if (konum < YARIM) ses = konum.toFloat() / YARIM else girisAktif = false
                }
            } else {
                girisAktif = false
            }
            val egri = ses.coerceIn(0f, 1f)
            val hedef = egri * egri
            // Ses değişmediyse oynatıcıya dokunma (her 100 ms'de gereksiz çağrı yapmasın)
            if (hedef != sonSes) {
                p.volume = hedef
                sonSes = hedef
            }
            // Şarkının ortasında geçiş yok: seyrek kontrol; baş/son 4 sn'de sık kontrol
            val kenarda = sure <= EN_KISA_SARKI || konum < YARIM + 1500 || sure - konum < YARIM + 1500 || girisAktif
            el.postDelayed(this, if (kenarda) 100 else 500)
        }
    }

    fun bagla(p: Player) {
        birak()
        oynatici = p
        p.addListener(dinleyici)
        if (p.isPlaying) el.post(tik)
    }

    fun birak() {
        el.removeCallbacks(tik)
        oynatici?.let {
            it.removeListener(dinleyici)
            it.volume = 1f
        }
        oynatici = null
        girisAktif = false
        sonSes = -1f
    }
}
