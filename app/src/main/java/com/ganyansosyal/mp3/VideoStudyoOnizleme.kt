package com.ganyansosyal.mp3

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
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
    @Volatile private var hazir = false
    @Volatile private var araniyor = false
    // Oynatıcıya giden tüm çağrılar bu ayrı iş parçacığında: ekran onu hiç beklemez
    private val isci = HandlerThread("onizleme").apply { start() }
    private val arka = Handler(isci.looper)
    // Çubukların kendi saati
    private var taban = 0L
    private var tabanAni = 0L
    @Volatile private var nesil = 0
    @Volatile private var olculen = -1L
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
        saatKur(konumMs)
        arka.post { runCatching { oynatici.start() } }
        caliyor = true
        tur++
    }

    @Suppress("DEPRECATION")
    fun duraklat() {
        if (!caliyor) return
        arka.post { runCatching { oynatici.pause() } }
        caliyor = false
        ses.abandonAudioFocus(odak)
    }

    private fun saatKur(ms: Long) {
        taban = ms
        tabanAni = 0L
        nesil++
        olculen = -1L
    }

    fun git(ms: Long) {
        saatKur(ms)
        konumMs = ms
        sonaGeldi = false
        if (hazir) {
            araniyor = true
            arka.post { runCatching { oynatici.seekTo(ms.toInt()) } }
        }
    }

    suspend fun izle(bitMs: () -> Long) {
        var sonSorgu = 0L
        while (caliyor) {
            val an = withFrameNanos { it }
            if (!caliyor) break
            if (tabanAni == 0L) {
                tabanAni = an
                sonSorgu = an
            }
            var konum = taban + (an - tabanAni) / 1_000_000
            if (araniyor && an - tabanAni > 3_000_000_000L) araniyor = false
            // Yarım saniyede bir gerçek konum sorulur, fark varsa saat azar azar düzeltilir
            if (!araniyor && an - sonSorgu > 500_000_000L) {
                sonSorgu = an
                val benim = nesil
                arka.post {
                    runCatching {
                        val p = oynatici.currentPosition.toLong()
                        if (benim == nesil) olculen = p
                    }
                }
            }
            val p = olculen
            if (p >= 0) {
                olculen = -1L
                val fark = p - konum
                val duzeltme = when {
                    kotlin.math.abs(fark) > 1500 -> fark
                    kotlin.math.abs(fark) > 80 -> fark.coerceIn(-15L, 15L)
                    else -> 0L
                }
                taban += duzeltme
                konum += duzeltme
            }
            konumMs = konum
            if (konumMs >= bitMs()) duraklat()
        }
    }

    fun birak() {
        duraklat()
        hazir = false
        arka.post { runCatching { oynatici.release() } }
        isci.quitSafely()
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
