package com.ganyansosyal.mp3

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/** Seçili aralığı çalan önizleme oynatıcısı. Yalnızca çalarken kare kare güncellenir. */
class Onizleyici(private val ctx: Context, uri: Uri) {
    var caliyor by mutableStateOf(false)
        private set
    var konumMs by mutableLongStateOf(0L)
        private set
    private val ses = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val odak = AudioManager.OnAudioFocusChangeListener { if (it < 0) duraklat() }
    /** Her oynatmada artar; çubuk döngüsü baştan başlar. */
    var tur by mutableIntStateOf(0)
        private set
    private var hazir = false
    private var araniyor = false
    private var hedefMs = 0L
    private var aramaBasi = 0L
    private var sonaGeldi = false
    private val oynatici = MediaPlayer()

    init {
        runCatching {
            oynatici.setDataSource(ctx, uri)
            oynatici.setOnPreparedListener { hazir = true }
            oynatici.setOnCompletionListener {
                duraklat()
                sonaGeldi = true
            }
            oynatici.setOnSeekCompleteListener { araniyor = false }
            oynatici.prepareAsync()
        }
    }

    @Suppress("DEPRECATION")
    fun oynat(basMs: Long, bitMs: Long) {
        if (!hazir) return
        // Uygulamanın ana oynatıcısı ses odağını bırakıp duraklar
        ses.requestAudioFocus(odak, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        if (sonaGeldi || konumMs < basMs || konumMs >= bitMs - 100) git(basMs)
        if (araniyor) {
            hedefMs = konumMs
            aramaBasi = 0L
        }
        oynatici.start()
        caliyor = true
        tur++
    }

    @Suppress("DEPRECATION")
    fun duraklat() {
        if (!caliyor) return
        oynatici.pause()
        caliyor = false
        ses.abandonAudioFocus(odak)
    }

    fun git(ms: Long) {
        konumMs = ms
        sonaGeldi = false
        if (hazir) {
            araniyor = true
            hedefMs = ms
            aramaBasi = 0L
            oynatici.seekTo(ms.toInt())
        }
    }

    suspend fun izle(bitMs: () -> Long) {
        while (caliyor) {
            val an = withFrameNanos { it }
            if (!caliyor) break
            if (araniyor && aramaBasi == 0L) aramaBasi = an
            val gecen = (an - aramaBasi) / 1_000_000
            // Sarma bitene kadar çubuklar beklemez, kendi saatiyle ilerler (en fazla 1 sn)
            if (araniyor && gecen < 1000) {
                konumMs = hedefMs + gecen
            } else {
                araniyor = false
                konumMs = oynatici.currentPosition.toLong()
            }
            if (konumMs >= bitMs()) duraklat()
        }
    }

    fun birak() {
        duraklat()
        hazir = false
        oynatici.release()
    }
}

@Composable
fun rememberOnizleyici(uri: Uri): Onizleyici {
    val ctx = LocalContext.current
    val o = remember(uri) { Onizleyici(ctx, uri) }
    val sahip = LocalLifecycleOwner.current
    DisposableEffect(o, sahip) {
        val izleyici = LifecycleEventObserver { _, olay ->
            if (olay == Lifecycle.Event.ON_STOP) o.duraklat()
        }
        sahip.lifecycle.addObserver(izleyici)
        onDispose {
            sahip.lifecycle.removeObserver(izleyici)
            o.birak()
        }
    }
    return o
}

@Composable
fun Onizleme(
    ayar: Ayar, katman: ImageBitmap?, analiz: Analiz?, konumMs: () -> Long, modifier: Modifier = Modifier
) {
    val duzen = remember(ayar) { duzenle(ayar) }
    val renkler = remember(ayar) { cubukRenkleri(ayar) }
    val seviye = remember(ayar.sayi) { FloatArray(ayar.sayi) }
    Canvas(modifier.aspectRatio(ayar.oran.en.toFloat() / ayar.oran.boy).background(Color.Black)) {
        if (katman != null) drawImage(katman, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
        if (analiz != null) {
            analiz.seviyeler((konumMs() * FPS / 1000).toInt(), seviye)
            val k = size.width / ayar.oran.en
            cubukCiz(ayar, duzen, seviye, renkler) { l, t, r, b, renk ->
                drawRect(Color(renk), Offset(l * k, t * k), Size((r - l) * k, (b - t) * k))
            }
        }
    }
}
