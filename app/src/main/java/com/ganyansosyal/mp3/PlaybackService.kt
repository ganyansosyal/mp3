package com.ganyansosyal.mp3

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var oturum: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val oynatici = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        oynatici.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                SesGuclendirici.bagla(audioSessionId)
                Ekolayzer.bagla(audioSessionId)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                // Ses hattı artık gerçekten var; efekti yeniden bağla ve ayarları uygula.
                if (isPlaying) Ekolayzer.yenile()
            }
        })
        Ekolayzer.yukle(this)
        SesGuclendirici.bagla(oynatici.audioSessionId)
        Ekolayzer.bagla(oynatici.audioSessionId)
        UykuSayaci.bagla(oynatici)
        Gecis.bagla(oynatici)
        val ac = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            ),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        oturum = MediaSession.Builder(this, oynatici)
            .setSessionActivity(ac)
            .setBitmapLoader(KapakYukleyici(this))
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = oturum

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = oturum?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        oturum?.run {
            player.release()
            release()
        }
        oturum = null
        SesGuclendirici.birak()
        Ekolayzer.birak()
        UykuSayaci.birak()
        Gecis.birak()
        super.onDestroy()
    }
}
