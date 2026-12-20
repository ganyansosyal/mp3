@file:OptIn(UnstableApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.ganyansosyal.mp3

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.SurfaceView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.unit.DpSize
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val VIDEO_EN_AZ_MS = 1000f
private const val KARE_ADEDI = 10

// Zaman çizelgesinin üstünde saniye balonlarına ayrılan yükseklik
private val VideoBalonAlani = 30.dp

/**
 * "Videoyu Kırp" tam ekran düzenleyicisi: önizleme, kare şeritli zaman çizelgesi, saniye balonlu tutamaçlar,
 * ± ince ayar ve tek adımlı Kaydet. Renkler sabit değil: [LocalTon] ve [MaterialTheme.colorScheme] kullanılır.
 */
@Composable
fun VideoDuzenleyiciSayfasi(video: Video, yenile: () -> Unit, kapat: () -> Unit) {
    val ctx = LocalContext.current
    val kapsam = rememberCoroutineScope()
    val toplam = video.sure.coerceAtLeast(1000L).toFloat()
    val oran = if (video.yukseklik > 0) video.genislik.toFloat() / video.yukseklik else 16f / 9f

    var bas by remember { mutableFloatStateOf(0f) }
    var bit by remember { mutableFloatStateOf(toplam) }
    var oynuyor by remember { mutableStateOf(false) }
    var konum by remember { mutableLongStateOf(0L) }
    // 0 hazır, 1 kaydediliyor, 2 hata
    var durum by remember { mutableIntStateOf(0) }
    var ilerleme by remember { mutableFloatStateOf(0f) }
    var kayit by remember { mutableStateOf<Job?>(null) }

    val kareler = rememberKareler(ctx, video.uri, toplam.toLong())

    val oynatici = remember {
        ExoPlayer.Builder(ctx).build().apply {
            // Sürüklerken hızlı önizleme: en yakın anahtar kareye atlar
            setSeekParameters(SeekParameters.CLOSEST_SYNC)
            setMediaItem(MediaItem.fromUri(video.uri))
            prepare()
            playWhenReady = false
        }
    }
    DisposableEffect(oynatici) {
        val dinleyici = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                oynuyor = isPlaying
            }
        }
        oynatici.addListener(dinleyici)
        onDispose {
            oynatici.removeListener(dinleyici)
            oynatici.release()
        }
    }

    fun git(ms: Long) {
        oynatici.seekTo(ms)
        konum = ms
    }

    // Canlı playhead: çalarken her karede konumu okur, seçili aralıkta döner; durunca kare üretmez
    LaunchedEffect(oynatici) {
        while (true) {
            if (oynuyor) {
                withFrameNanos { }
                val p = oynatici.currentPosition
                if (p >= bit) git(bas.toLong()) else konum = p
            } else {
                delay(100)
            }
        }
    }

    fun basAyarla(ms: Float) {
        bas = ms.coerceIn(0f, bit - VIDEO_EN_AZ_MS)
        git(bas.toLong())
    }

    fun bitAyarla(ms: Float) {
        bit = ms.coerceIn(bas + VIDEO_EN_AZ_MS, toplam)
        git((bit - 1000f).coerceAtLeast(bas).toLong())
    }

    fun oynatDuraklat() {
        if (oynuyor) {
            oynatici.pause()
        } else {
            if (oynatici.currentPosition < bas || oynatici.currentPosition >= bit) git(bas.toLong())
            oynatici.play()
        }
    }

    fun iptalEt() {
        if (durum == 1) {
            kayit?.cancel()
            kayit = null
            durum = 0
        } else {
            kapat()
        }
    }

    fun kaydet() {
        if (durum == 1) return
        durum = 1
        ilerleme = 0f
        oynatici.pause()
        kayit = kapsam.launch {
            val tamam = videoKirpVeKaydet(ctx, video, bas.toLong(), bit.toLong()) { ilerleme = it }
            if (tamam) {
                Toast.makeText(ctx, ctx.getString(R.string.kirp_tamam), Toast.LENGTH_LONG).show()
                yenile()
                kapat()
            } else {
                durum = 2
            }
        }
    }

    BackHandler { iptalEt() }

    val ton = LocalTon.current()
    val zemin = MaterialTheme.colorScheme.background
    val yazi = MaterialTheme.colorScheme.onSurface
    val vurgu = MaterialTheme.colorScheme.primary

    Box(
        Modifier
            .fillMaxSize()
            .background(zemin)
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(ton, altTon(ton))))
                yuvarlaklar(ton)
            }
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SimgeDugme(Ikon.Geri, { iptalEt() }, yazi)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.kirp_baslik), color = yazi, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(12.dp))
                Text(
                    video.baslik,
                    color = yazi.copy(alpha = 0.65f),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(12.dp))

            VideoOnizleme(
                oynatici = oynatici,
                oran = oran,
                oynuyor = oynuyor,
                konum = { konum },
                bas = bas,
                bit = bit,
                oynat = ::oynatDuraklat,
                modifier = Modifier.fillMaxWidth().height(240.dp)
            )
            Spacer(Modifier.height(16.dp))

            ZamanCizelgesi(
                kareler = kareler,
                toplam = toplam,
                bas = bas,
                bit = bit,
                konum = { konum },
                onBas = ::basAyarla,
                onBit = ::bitAyarla,
                onTik = { ms -> if (ms in bas..bit) git(ms.toLong()) },
                modifier = Modifier.fillMaxWidth().height(100.dp)
            )
            val sliderRenk = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Vurgu,
                inactiveTrackColor = Color.White.copy(alpha = 0.2f)
            )
            val kaynakBas = remember { MutableInteractionSource() }
            val kaynakBit = remember { MutableInteractionSource() }
            RangeSlider(
                value = bas..bit,
                onValueChange = { r ->
                    val en = minOf(VIDEO_EN_AZ_MS, toplam)
                    var b = r.start
                    var e = r.endInclusive
                    if (e - b < en) {
                        if (b != bas) b = e - en else e = b + en
                    }
                    b = b.coerceAtLeast(0f)
                    e = e.coerceAtMost(toplam)
                    val basDegisti = b != bas
                    bas = b
                    bit = e
                    if (basDegisti) git(b.toLong()) else git((e - 1000f).coerceAtLeast(b).toLong())
                },
                valueRange = 0f..toplam,
                colors = sliderRenk,
                startInteractionSource = kaynakBas,
                endInteractionSource = kaynakBit,
                startThumb = { SliderDefaults.Thumb(interactionSource = kaynakBas, colors = sliderRenk, thumbSize = DpSize(30.dp, 30.dp)) },
                endThumb = { SliderDefaults.Thumb(interactionSource = kaynakBit, colors = sliderRenk, thumbSize = DpSize(30.dp, 30.dp)) },
                modifier = Modifier.fillMaxWidth().height(44.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.kirp_sure) + " " + videoSure((bit - bas).toLong()),
                color = vurgu,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))

            // Saniye saniye ince ayar (tutamaç parmakla kaba, bunlar ince ayar)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AyarKarti(
                    stringResource(R.string.kirp_baslangic),
                    videoSure(bas.toLong()),
                    { basAyarla(bas - 1000f) },
                    { basAyarla(bas + 1000f) },
                    Modifier.weight(1f)
                )
                AyarKarti(
                    stringResource(R.string.kirp_bitis),
                    videoSure(bit.toLong()),
                    { bitAyarla(bit - 1000f) },
                    { bitAyarla(bit + 1000f) },
                    Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(16.dp))

            when (durum) {
                1 -> {
                    LinearProgressIndicator(
                        progress = { ilerleme.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = vurgu,
                        trackColor = yazi.copy(alpha = 0.15f)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.kirp_kaydediliyor) + " %" + (ilerleme * 100).toInt(),
                        color = yazi.copy(alpha = 0.7f),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                }
                2 -> {
                    Text(
                        stringResource(R.string.kirp_hata),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }

            // Sadece kırpma: İptal ve Kaydet
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SarkiKirpDugme(stringResource(R.string.iptal), false, Modifier.weight(1f)) { iptalEt() }
                SarkiKirpDugme(stringResource(R.string.kirp_kaydet), true, Modifier.weight(1.6f)) { kaydet() }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Video karelerini arka planda, tek tek çıkarır; her kare hazır oldukça şerit dolar. */
@Composable
private fun rememberKareler(ctx: Context, uri: Uri, sureMs: Long): List<ImageBitmap?> {
    val liste = remember(uri) { mutableStateListOf<ImageBitmap?>().apply { repeat(KARE_ADEDI) { add(null) } } }
    LaunchedEffect(uri) {
        val alici = MediaMetadataRetriever()
        try {
            withContext(Dispatchers.IO) { alici.setDataSource(ctx, uri) }
            for (i in 0 until KARE_ADEDI) {
                if (!isActive) break
                // Her dilimin ortasındaki kare (mikrosaniye)
                val t = (sureMs * (2 * i + 1) / (2 * KARE_ADEDI)) * 1000L
                val kare = withContext(Dispatchers.IO) {
                    alici.getFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { kucult(it, 200) }
                }
                if (kare != null) liste[i] = kare.asImageBitmap()
            }
        } catch (e: Exception) {
            // Kare çıkarılamazsa şerit boş (soluk) kalır, düzenleyici çalışmaya devam eder
        } finally {
            runCatching { alici.release() }
        }
    }
    return liste
}

private fun kucult(b: Bitmap, en: Int): Bitmap {
    val oran = en.toFloat() / max(b.width, b.height)
    if (oran >= 1f) return b
    val k = Bitmap.createScaledBitmap(b, (b.width * oran).toInt().coerceAtLeast(1), (b.height * oran).toInt().coerceAtLeast(1), true)
    if (k !== b) b.recycle()
    return k
}

/** Video önizleme: dokununca oynat/durdur, ortada oynat düğmesi, altta geçen süre. */
@Composable
private fun VideoOnizleme(
    oynatici: ExoPlayer,
    oran: Float,
    oynuyor: Boolean,
    konum: () -> Long,
    bas: Float,
    bit: Float,
    oynat: () -> Unit,
    modifier: Modifier = Modifier
) {
    val vurgu = MaterialTheme.colorScheme.primary
    val vurguYazi = MaterialTheme.colorScheme.onPrimary
    val yazi = MaterialTheme.colorScheme.onSurface
    // Çalarken düğme neredeyse görünmez olur, durunca tam görünür
    val dugmeAlfa by animateFloatAsState(if (oynuyor) 0f else 1f, label = "oynatAlfa")
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.scrim)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = oynat),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
            val kap = maxWidth / maxHeight
            val geniseSigar = oran > kap
            val w = if (geniseSigar) maxWidth else maxHeight * oran
            val h = if (geniseSigar) maxWidth / oran else maxHeight
            AndroidView(
                factory = { c -> SurfaceView(c).also { oynatici.setVideoSurfaceView(it) } },
                modifier = Modifier.requiredSize(w, h)
            )
        }
        Box(
            Modifier
                .size(60.dp)
                .graphicsLayer { alpha = dugmeAlfa }
                .clip(CircleShape)
                .background(vurgu),
            contentAlignment = Alignment.Center
        ) {
            Icon(if (oynuyor) Ikon.Duraklat else Ikon.Oynat, null, tint = vurguYazi, modifier = Modifier.size(32.dp))
        }
        ZamanEtiketi(
            konum, bas, bit,
            Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f))
                .padding(horizontal = 8.dp, vertical = 2.dp),
            yazi
        )
    }
}

/** "0:05 / 0:30": yalnız saniye değişince yeniden çizilir (her karede değil). */
@Composable
private fun ZamanEtiketi(konum: () -> Long, bas: Float, bit: Float, modifier: Modifier, renk: androidx.compose.ui.graphics.Color) {
    val sn by remember(bas) { derivedStateOf { ((konum() - bas.toLong()).coerceAtLeast(0L)) / 1000L } }
    Text(
        videoSure(sn * 1000L) + " / " + videoSure((bit - bas).toLong()),
        color = renk,
        fontSize = 12.sp,
        modifier = modifier
    )
}

/**
 * Kare şeritli zaman çizelgesi + seçili aralık + iki tutamaç + saniye balonları + playhead.
 * İki katman: alttaki (kareler, seçim) yalnız aralık değişince, üstteki (playhead) her karede çizilir.
 */
@Composable
private fun ZamanCizelgesi(
    kareler: List<ImageBitmap?>,
    toplam: Float,
    bas: Float,
    bit: Float,
    konum: () -> Long,
    onBas: (Float) -> Unit,
    onBit: (Float) -> Unit,
    onTik: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val ton = LocalTon.current()
    val vurgu = MaterialTheme.colorScheme.primary
    val vurguYazi = MaterialTheme.colorScheme.onPrimary
    val yazi = MaterialTheme.colorScheme.onSurface
    val zemin = MaterialTheme.colorScheme.background
    val olcer = rememberTextMeasurer()
    val balonStil = TextStyle(color = vurguYazi, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    val haptik = LocalHapticFeedback.current

    // Sürükleme lambdaları bir kez kurulur; güncel değerleri buradan okur
    val basG by rememberUpdatedState(bas)
    val bitG by rememberUpdatedState(bit)
    val onBasG by rememberUpdatedState(onBas)
    val onBitG by rememberUpdatedState(onBit)
    val onTikG by rememberUpdatedState(onTik)

    Box(modifier) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(toplam) {
                    detectTapGestures { o -> onTikG(o.x / size.width * toplam) }
                }
        ) {
            val w = size.width
            val ust = VideoBalonAlani.toPx()
            val yuk = size.height - ust
            val xb = bas / toplam * w
            val xe = bit / toplam * w

            // Kare şeridi (yuvarlatılmış köşeli), seçili olmayan kısımlar koyulaştırılmış
            val sekil = Path().apply {
                addRoundRect(RoundRect(0f, ust, w, size.height, CornerRadius(12.dp.toPx())))
            }
            clipPath(sekil) {
                drawRect(ton, Offset(0f, ust), Size(w, yuk))
                val hucre = w / KARE_ADEDI
                val hucreOran = hucre / yuk
                for (i in 0 until KARE_ADEDI) {
                    val x = i * hucre
                    val img = kareler[i]
                    if (img == null) {
                        drawRect(yazi.copy(alpha = 0.08f), Offset(x, ust), Size(hucre, yuk))
                        continue
                    }
                    // Hücreye ortadan kırparak sığdır (görüntü bozulmaz)
                    val imgOran = img.width.toFloat() / img.height
                    val kw: Int
                    val kh: Int
                    if (imgOran > hucreOran) {
                        kh = img.height
                        kw = (img.height * hucreOran).toInt().coerceAtLeast(1)
                    } else {
                        kw = img.width
                        kh = (img.width / hucreOran).toInt().coerceAtLeast(1)
                    }
                    drawImage(
                        img,
                        IntOffset((img.width - kw) / 2, (img.height - kh) / 2),
                        IntSize(kw, kh),
                        IntOffset(x.roundToInt(), ust.roundToInt()),
                        IntSize(ceil(hucre).toInt(), yuk.roundToInt())
                    )
                }
                val karart = zemin.copy(alpha = 0.6f)
                drawRect(karart, Offset(0f, ust), Size(xb, yuk))
                drawRect(karart, Offset(xe, ust), Size(w - xe, yuk))
            }

            // Seçili aralığın üst ve alt çerçevesi + tutamaç çubukları
            val kol = 14.dp.toPx()
            val cerceve = 3.dp.toPx()
            val sol = xb.coerceIn(kol / 2f, w - kol / 2f)
            val sag = xe.coerceIn(kol / 2f, w - kol / 2f)
            drawRect(vurgu, Offset(sol, ust), Size((sag - sol).coerceAtLeast(0f), cerceve))
            drawRect(vurgu, Offset(sol, size.height - cerceve), Size((sag - sol).coerceAtLeast(0f), cerceve))
            for (x in floatArrayOf(sol, sag)) {
                drawRoundRect(vurgu, Offset(x - kol / 2f, ust), Size(kol, yuk), CornerRadius(5.dp.toPx()))
                drawRoundRect(
                    vurguYazi,
                    Offset(x - 1.5.dp.toPx(), ust + yuk * 0.3f),
                    Size(3.dp.toPx(), yuk * 0.4f),
                    CornerRadius(1.5.dp.toPx())
                )
            }

            // Saniye balonları (çakışırsa ayrılır)
            val yb = olcer.measure(videoSure(bas.toLong()), balonStil)
            val ye = olcer.measure(videoSure(bit.toLong()), balonStil)
            val pad = 8.dp.toPx()
            val bh = ust - 4.dp.toPx()
            val wb = yb.size.width + 2 * pad
            val we = ye.size.width + 2 * pad
            var xl = (sol - wb / 2f).coerceIn(0f, w - wb)
            var xr = (sag - we / 2f).coerceIn(0f, w - we)
            val bosluk = 4.dp.toPx()
            if (xl + wb + bosluk > xr) {
                xl = xr - wb - bosluk
                if (xl < 0f) {
                    xl = 0f
                    xr = wb + bosluk
                }
            }
            val kose = CornerRadius(bh / 2f)
            drawRoundRect(vurgu, Offset(xl, 0f), Size(wb, bh), kose)
            drawText(yb, topLeft = Offset(xl + pad, (bh - yb.size.height) / 2f))
            drawRoundRect(vurgu, Offset(xr, 0f), Size(we, bh), kose)
            drawText(ye, topLeft = Offset(xr + pad, (bh - ye.size.height) / 2f))
        }

        // Playhead: sadece bu katman her karede yeniden çizilir
        Canvas(Modifier.fillMaxSize()) {
            val p = konum().toFloat()
            if (p in bas..bit) {
                val x = p / toplam * size.width
                val ust = VideoBalonAlani.toPx()
                drawLine(yazi, Offset(x, ust), Offset(x, size.height), 2.dp.toPx())
                drawCircle(yazi, 4.dp.toPx(), Offset(x, ust))
            }
        }
    }
}

/** Seçili aralığı kırpıp galeriye (Movies) yazar. İptal edilirse Transformer durur, geçici dosya silinir. */
private suspend fun videoKirpVeKaydet(ctx: Context, video: Video, bas: Long, bit: Long, ilerleme: (Float) -> Unit): Boolean {
    val gecici = File(ctx.cacheDir, "kirp_${System.currentTimeMillis()}.mp4")
    try {
        val tamam = withContext(Dispatchers.Main) { videoKirp(ctx, video.uri, bas, bit, gecici, ilerleme) }
        if (!tamam) return false
        return withContext(Dispatchers.IO) { galeriyeYaz(ctx, gecici, video) }
    } finally {
        gecici.delete()
    }
}

/** Media3 Transformer ile [bas]..[bit] aralığını [hedef] dosyasına yazar. Ana iş parçacığında çağır. */
private suspend fun videoKirp(ctx: Context, kaynak: Uri, bas: Long, bit: Long, hedef: File, ilerleme: (Float) -> Unit): Boolean =
    suspendCancellableCoroutine { devam ->
        val klip = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(bas)
            .setEndPositionMs(bit)
            .build()
        val oge = MediaItem.Builder().setUri(kaynak).setClippingConfiguration(klip).build()
        val duzenlenen = EditedMediaItem.Builder(oge).build()
        val ana = Handler(Looper.getMainLooper())
        val tutucu = ProgressHolder()
        val donusturucu = Transformer.Builder(ctx)
            .experimentalSetTrimOptimizationEnabled(true)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (devam.isActive) devam.resume(true)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    if (devam.isActive) devam.resume(false)
                }
            })
            .build()
        val yoklama = object : Runnable {
            override fun run() {
                if (!devam.isActive) return
                if (donusturucu.getProgress(tutucu) == Transformer.PROGRESS_STATE_AVAILABLE) ilerleme(tutucu.progress / 100f)
                ana.postDelayed(this, 200)
            }
        }
        devam.invokeOnCancellation {
            ana.post {
                ana.removeCallbacks(yoklama)
                runCatching { donusturucu.cancel() }
            }
        }
        donusturucu.start(duzenlenen, hedef.absolutePath)
        ana.post(yoklama)
    }
