@file:OptIn(UnstableApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.ganyansosyal.mp3

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.CoroutineContext
import java.nio.ByteBuffer
import android.media.MediaMuxer
import android.media.MediaFormat
import android.media.MediaExtractor
import android.media.MediaCodec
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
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
private val VideoTutamacGenislik = 26.dp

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

    // Çekerken video her pikselde atlamasın (zıplama): en fazla ~8 atlama/sn, bırakınca kesin konuma gider
    var sonAtlama by remember { mutableLongStateOf(0L) }
    fun seyrekGit(ms: Long) {
        val n = System.currentTimeMillis()
        if (n - sonAtlama > 120) {
            sonAtlama = n
            git(ms)
        }
    }

    fun basAyarla(ms: Float, hemen: Boolean = false) {
        bas = ms.coerceIn(0f, bit - VIDEO_EN_AZ_MS)
        if (hemen) git(bas.toLong()) else seyrekGit(bas.toLong())
    }

    fun bitAyarla(ms: Float, hemen: Boolean = false) {
        bit = ms.coerceIn(bas + VIDEO_EN_AZ_MS, toplam)
        val hedef = (bit - 1000f).coerceAtLeast(bas).toLong()
        if (hemen) git(hedef) else seyrekGit(hedef)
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
                onBas = { basAyarla(it) },
                onBit = { bitAyarla(it) },
                onBirak = { t -> if (t == 1) basAyarla(bas, true) else if (t == 2) bitAyarla(bit, true) },
                onTik = { ms -> if (ms in bas..bit) git(ms.toLong()) },
                modifier = Modifier.fillMaxWidth().height(100.dp)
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
                SeffafAyarKarti(
                    stringResource(R.string.kirp_baslangic),
                    videoSure(bas.toLong()),
                    { basAyarla(bas - 1000f, true) },
                    { basAyarla(bas + 1000f, true) },
                    Modifier.weight(1f)
                )
                SeffafAyarKarti(
                    stringResource(R.string.kirp_bitis),
                    videoSure(bit.toLong()),
                    { bitAyarla(bit - 1000f, true) },
                    { bitAyarla(bit + 1000f, true) },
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
                SeffafDugme(stringResource(R.string.iptal), false, Modifier.weight(1f)) { iptalEt() }
                SeffafDugme(stringResource(R.string.kirp_kaydet), true, Modifier.weight(1.6f)) { kaydet() }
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
    onBirak: (Int) -> Unit,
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
    val onBirakG by rememberUpdatedState(onBirak)
    val onTikG by rememberUpdatedState(onTik)
    // Çekilen tutamaç (0 yok, 1 başlangıç, 2 bitiş): çizimde büyür
    var aktifTutamac by remember { mutableIntStateOf(0) }

    Box(modifier) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(toplam) {
                    // Tutamaç parmak değdiği anda yakalanır (kaydırma eşiği beklenmez), parmakla birlikte kaymadan gider
                    awaitEachGesture {
                        val kol = VideoTutamacGenislik.toPx()
                        val yakalama = 52.dp.toPx() // geniş yakalama alanı: kenarı tutmak yeter
                        val asagi = awaitFirstDown(requireUnconsumed = false)
                        val wi = size.width - 2 * kol
                        val xb = kol + basG / toplam * wi
                        val xe = kol + bitG / toplam * wi
                        val cb = xb - kol / 2f // başlangıç tutamacının merkezi
                        val ce = xe + kol / 2f // bitiş tutamacının merkezi
                        val eb = abs(asagi.position.x - cb)
                        val ee = abs(asagi.position.x - ce)
                        val aktif = when {
                            min(eb, ee) > yakalama -> 0
                            eb < ee -> 1
                            eb > ee -> 2
                            asagi.position.x < cb -> 1
                            else -> 2
                        }
                        if (aktif == 0) return@awaitEachGesture // şeride dokunuş: tıklama işlenir
                        asagi.consume()
                        aktifTutamac = aktif
                        haptik.performHapticFeedback(HapticFeedbackType.LongPress)
                        val fark = (if (aktif == 1) cb else ce) - asagi.position.x
                        drag(asagi.id) { degisim ->
                            degisim.consume()
                            val merkez = degisim.position.x + fark
                            val kenar = if (aktif == 1) merkez + kol / 2f else merkez - kol / 2f
                            val ms = (kenar - kol) / wi * toplam
                            if (aktif == 1) onBasG(ms) else onBitG(ms)
                        }
                        onBirakG(aktif)
                        aktifTutamac = 0
                    }
                }
                .pointerInput(toplam) {
                    detectTapGestures { o ->
                        val kol = VideoTutamacGenislik.toPx()
                        onTikG((o.x - kol) / (size.width - 2 * kol) * toplam)
                    }
                }
        ) {
            val w = size.width
            val kol = VideoTutamacGenislik.toPx()
            val wi = w - 2 * kol
            val ust = VideoBalonAlani.toPx()
            val yuk = size.height - ust
            val xb = kol + bas / toplam * wi
            val xe = kol + bit / toplam * wi

            // Kare şeridi (tutamaçların arasında), seçili olmayan kısımlar koyulaştırılmış
            val sekil = Path().apply {
                addRoundRect(RoundRect(kol, ust, kol + wi, size.height, CornerRadius(6.dp.toPx())))
            }
            clipPath(sekil) {
                drawRect(ton, Offset(kol, ust), Size(wi, yuk))
                val hucre = wi / KARE_ADEDI
                val hucreOran = hucre / yuk
                for (i in 0 until KARE_ADEDI) {
                    val x = kol + i * hucre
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
                drawRect(karart, Offset(kol, ust), Size(xb - kol, yuk))
                drawRect(karart, Offset(xe, ust), Size(kol + wi - xe, yuk))
            }

            // Seçili aralığın üst ve alt çerçevesi
            val cerceve = 3.dp.toPx()
            drawRect(vurgu, Offset(xb, ust), Size((xe - xb).coerceAtLeast(0f), cerceve))
            drawRect(vurgu, Offset(xb, size.height - cerceve), Size((xe - xb).coerceAtLeast(0f), cerceve))

            // Tutamaçlar: şeridin DIŞINDA, geniş ve yeşil (içerik kapanmaz). Çekilen biraz büyür.
            val r = 10.dp.toPx()
            for (t in 1..2) {
                val buyuk = 1f
                val en = kol * buyuk
                val x0 = if (t == 1) xb - en else xe
                val y0 = ust - (buyuk - 1f) * yuk / 2f
                val yh = yuk * buyuk
                val sol = if (t == 1) CornerRadius(r) else CornerRadius.Zero
                val sag = if (t == 1) CornerRadius.Zero else CornerRadius(r)
                drawPath(
                    Path().apply { addRoundRect(RoundRect(x0, y0, x0 + en, y0 + yh, sol, sag, sag, sol)) },
                    if (aktifTutamac == t) androidx.compose.ui.graphics.lerp(vurgu, Color.White, 0.3f) else vurgu
                )
                // Ok işareti: başlangıç "‹", bitiş "›"
                val cx = x0 + en / 2f
                val cy = y0 + yh / 2f
                val a = 4.dp.toPx()
                val yon = if (t == 1) -1f else 1f
                val ok = Path().apply {
                    moveTo(cx - yon * a / 2f, cy - a * 1.4f)
                    lineTo(cx + yon * a / 2f, cy)
                    lineTo(cx - yon * a / 2f, cy + a * 1.4f)
                }
                drawPath(ok, vurguYazi, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }

            // Saniye balonları (çakışırsa ayrılır)
            val sol = xb
            val sag = xe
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
                val kol = VideoTutamacGenislik.toPx()
                val x = kol + p / toplam * (size.width - 2 * kol)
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
        // Önce kodlamadan kopyalayarak; olmazsa yeniden kodlayarak
        var tamam = withContext(Dispatchers.IO) { hizliKirp(ctx, video.uri, bas, bit, gecici, ilerleme, coroutineContext) }
        if (!tamam) {
            gecici.delete()
            ilerleme(0f)
            tamam = withContext(Dispatchers.Main) { videoKirp(ctx, video.uri, bas, bit, gecici, ilerleme) }
        }
        if (!tamam) return false
        return withContext(Dispatchers.IO) { galeriyeYaz(ctx, gecici, video) }
    } finally {
        gecici.delete()
    }
}

/** Yeniden kodlamadan kırpar. Başlangıç, [bas]'tan önceki ilk ana kareye kayar. */
private fun hizliKirp(ctx: Context, kaynak: Uri, bas: Long, bit: Long, hedef: File, ilerleme: (Float) -> Unit, is_: CoroutineContext): Boolean {
    val okuyucu = MediaExtractor()
    var yazici: MediaMuxer? = null
    return try {
        okuyucu.setDataSource(ctx, kaynak, null)
        var gi = -1
        var si = -1
        for (i in 0 until okuyucu.trackCount) {
            val tur = okuyucu.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (gi < 0 && tur.startsWith("video/")) gi = i
            if (si < 0 && tur.startsWith("audio/")) si = i
        }
        if (gi < 0) return false
        val donus = runCatching {
            val bilgi = MediaMetadataRetriever()
            bilgi.setDataSource(ctx, kaynak)
            val d = bilgi.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            bilgi.release()
            d
        }.getOrDefault(0)
        val cikis = MediaMuxer(hedef.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        yazici = cikis
        cikis.setOrientationHint(donus)
        val gIz = cikis.addTrack(okuyucu.getTrackFormat(gi))
        val sIz = if (si >= 0) cikis.addTrack(okuyucu.getTrackFormat(si)) else -1
        cikis.start()

        // Başlangıç noktası videonun ana karesine göre bulunur, ses de oradan başlar
        okuyucu.selectTrack(gi)
        okuyucu.seekTo(bas * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val ilk = okuyucu.sampleTime
        if (ilk < 0) return false
        if (si >= 0) {
            okuyucu.selectTrack(si)
            okuyucu.seekTo(ilk, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        }

        val tampon = ByteBuffer.allocate(4 * 1024 * 1024)
        val ornek = MediaCodec.BufferInfo()
        val son = bit * 1000
        var yuzde = 0
        while (true) {
            is_.ensureActive()
            val iz = okuyucu.sampleTrackIndex
            if (iz < 0) break
            val an = okuyucu.sampleTime
            if (an > son) {
                okuyucu.unselectTrack(iz) // bu iz bitti, diğeri sürsün
                continue
            }
            if (an >= ilk) {
                val boy = okuyucu.readSampleData(tampon, 0)
                if (boy < 0) break
                val bayrak = if (okuyucu.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                ornek.set(0, boy, an - ilk, bayrak)
                cikis.writeSampleData(if (iz == gi) gIz else sIz, tampon, ornek)
                val y = ((an - ilk) * 100 / (son - ilk).coerceAtLeast(1L)).toInt().coerceIn(0, 100)
                if (y != yuzde) {
                    yuzde = y
                    ilerleme(y / 100f)
                }
            }
            okuyucu.advance()
        }
        cikis.stop()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    } finally {
        runCatching { yazici?.release() }
        okuyucu.release()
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


/** Şarkı kırpma ekranındaki gibi şeffaf kart: gölge yok, hafif beyaz dolgu. */
@Composable
private fun SeffafAyarKarti(etiket: String, deger: String, eksi: () -> Unit, arti: () -> Unit, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 8.dp)
    ) {
        Text(etiket, color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SeffafAdim(Ikon.Eksi, eksi)
            Text(
                deger,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            SeffafAdim(Ikon.Ekle, arti)
        }
    }
}

@Composable
private fun SeffafAdim(simge: androidx.compose.ui.graphics.vector.ImageVector, tikla: () -> Unit) {
    Box(
        Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).clickable(onClick = tikla),
        contentAlignment = Alignment.Center
    ) { Icon(simge, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
}

@Composable
private fun SeffafDugme(yazi: String, birincil: Boolean, modifier: Modifier, tikla: () -> Unit) {
    Box(
        modifier
            .height(52.dp)
            .clip(RoundedCornerShape(50))
            .background(if (birincil) Vurgu else Color.White.copy(alpha = 0.14f))
            .clickable(onClick = tikla),
        contentAlignment = Alignment.Center
    ) {
        Text(yazi, color = if (birincil) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}
