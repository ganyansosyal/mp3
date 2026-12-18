package com.ganyansosyal.mp3

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import android.os.Bundle
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import androidx.media3.session.MediaSessionService

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var oturum: MediaSession? = null

    // Bildirimdeki X düğmesi: çalmayı durdurur ve bildirimi kapatır
    private val kapatKomutu = SessionCommand("mp3_kapat", Bundle.EMPTY)

    private fun kapatDugmesi(): CommandButton {
        val turkce = resources.configuration.locales[0].language == "tr"
        return CommandButton.Builder()
            .setDisplayName(if (turkce) "Kapat" else "Close")
            .setIconResId(R.drawable.ic_kapat)
            .setSessionCommand(kapatKomutu)
            .build()
    }

    private val kapatGeriCagrisi = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val komutlar = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(kapatKomutu).build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(komutlar)
                .setCustomLayout(ImmutableList.of(kapatDugmesi()))
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == kapatKomutu.customAction) {
                val p = session.player
                p.pause()
                sonSiraKaydet(p)
                p.stop() // oynatıcı boşta kalınca bildirim kalkar, sıra korunur
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val calici = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(false)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf(EkoIslemci()))
                .build()
        }
        val oynatici = ExoPlayer.Builder(this, calici)
            .setMediaSourceFactory(AkisOnbellek.kaynakFabrikasi(this))
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        oynatici.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                SesGuclendirici.bagla(audioSessionId)
            }
            // Uygulama kapalıyken şarkı bitip sıradakine geçerse, uygulama açılınca doğru şarkı hemen görünsün
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { sonSiraKaydet(oynatici) }
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (!isPlaying) sonSiraKaydet(oynatici) }
        })
        Ekolayzer.yukle(this)
        SesGuclendirici.bagla(oynatici.audioSessionId)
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
            .setCallback(kapatGeriCagrisi)
            .setSessionActivity(ac)
            .setBitmapLoader(KapakYukleyici(this))
            .build()
    }

    private fun sonSiraKaydet(p: Player) {
        val m = p.currentMediaItem ?: return
        if (m.mediaId.startsWith("akis_")) return // internetten çalanlar kaydedilmez
        getSharedPreferences("durum", MODE_PRIVATE).edit()
            .putInt("son_sira", p.currentMediaItemIndex)
            .putLong("son_konum", p.currentPosition)
            .apply()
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
