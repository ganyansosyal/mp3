package com.ganyansosyal.mp3

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.app.RecoverableSecurityException
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.graphics.lerp
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.AudioManager
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// ---------- Video listesi ----------

@Composable
fun VideoEkrani(model: Mp3Model, izinIste: () -> Unit, kirp: (Int) -> Unit, mix: Boolean = false, ac: (Int) -> Unit) {
    val ctx = LocalContext.current
    val hedef = SabitTema.ton
    val vurguRenk by animateColorAsState(hslTon(hedef, 0f, 0.38f, 1f), tween(250), label = "videoVurgu")

    var silinecek by remember { mutableStateOf<Video?>(null) }
    var bekleyen by remember { mutableStateOf<Video?>(null) }
    var adDegisecek by remember { mutableStateOf<Video?>(null) }
    val birlestirme = rememberVideoBirlestirme(model)
    // Birleştirme seçerken hepsi görünür: eski birleştirmeye yeni video eklenebilsin
    val liste = if (birlestirme.aktif) model.videolar else model.videolar.filter { it.mix == mix }
    BackHandler(enabled = birlestirme.aktif && !birlestirme.calisiyor) { birlestirme.kapat() }
    // Arka planda biten birleştirme listeye yeni video olarak düşsün
    LaunchedEffect(VideoBirlestirDurum.bitti) { model.videoTara() }
    val silSonuc = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            if (Build.VERSION.SDK_INT < 30) {
                bekleyen?.let { runCatching { ctx.contentResolver.delete(it.uri, null, null) } }
            }
            model.videoTara()
        }
        bekleyen = null
    }

    fun paylas(v: Video) {
        runCatching {
            val i = Intent(Intent.ACTION_SEND).apply {
                type = "video/*"
                putExtra(Intent.EXTRA_STREAM, v.uri)
                clipData = ClipData.newRawUri("", v.uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun sil(v: Video) {
        bekleyen = v
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                val ps = MediaStore.createDeleteRequest(ctx.contentResolver, listOf(v.uri))
                silSonuc.launch(IntentSenderRequest.Builder(ps.intentSender).build())
            } else {
                ctx.contentResolver.delete(v.uri, null, null)
                bekleyen = null
                model.videoTara()
            }
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= 29 && e is RecoverableSecurityException) {
                silSonuc.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
            }
        } catch (e: Exception) {
            bekleyen = null
        }
    }

    if (!model.videoIzin) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(stringResource(R.string.izin_video), color = Soluk)
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = izinIste,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Vurgu, contentColor = Color.Black)
            ) { Text(stringResource(R.string.izin_ver), fontWeight = FontWeight.Bold) }
        }
    } else if (liste.isEmpty()) {
        if (!model.videoYukleniyor) Bos(stringResource(R.string.bos_video))
    } else {
        Column(Modifier.fillMaxSize()) {
            val listeDurumu = rememberLazyListState()
            Box(Modifier.weight(1f)) {
                LazyColumn(state = listeDurumu, contentPadding = PaddingValues(bottom = 8.dp)) {
                    itemsIndexed(liste, key = { _, v -> v.id }, contentType = { _, _ -> "video" }) { i, v ->
                        VideoSatiri(
                            v = v,
                            vurgu = vurguRenk,
                            oynat = { if (birlestirme.aktif) birlestirme.degistir(v) else ac(i) },
                            kirp = { kirp(i) },
                            paylas = { paylas(v) },
                            sil = { silinecek = v },
                            adDegistir = { adDegisecek = v },
                            birlestir = { birlestirme.baslat(v) },
                            secimModu = birlestirme.aktif,
                            secimSira = birlestirme.sira(v.id)
                        )
                    }
                }
                YukariButonu(listeDurumu, esik = 2)
            }
            if (birlestirme.calisiyor) {
                VideoBirlestirSerit(VideoBirlestirDurum.adet, { VideoBirlestirDurum.ilerleme }) { birlestirme.iptalEt() }
            }
            if (birlestirme.aktif && !birlestirme.calisiyor) {
                val secilenler = birlestirme.idler.mapNotNull { id -> model.videolar.firstOrNull { it.id == id } }
                VideoBirlestirAltCubugu(secilenler.size, secilenler.sumOf { it.sure }, { birlestirme.birlestir(secilenler) })
            }
        }
    }

    adDegisecek?.let { v ->
        SarkiAdSayfasi(v.baslik, { yeni -> videoAdiKaydet(ctx, v.id, yeni); model.videoTara(); adDegisecek = null }) { adDegisecek = null }
    }

    silinecek?.let { v ->
        ModernDiyalog(
            baslik = stringResource(R.string.video_sil_baslik),
            simge = Ikon.Cop,
            kapat = { silinecek = null },
            aciklama = v.baslik + "\n" + stringResource(R.string.video_sil_aciklama)
        ) {
            DiyalogDugme(stringResource(R.string.iptal)) { silinecek = null }
            DiyalogDugme(stringResource(R.string.video_sil), birincil = true) {
                silinecek = null
                sil(v)
            }
        }
    }
}

/** Kart: üstte video (dokununca oynar), altta her zaman görünen etiketli Kırp / Paylaş / Sil şeridi. Renkler çalan şarkıdan gelir. */
@Composable
fun VideoSatiri(
    v: Video,
    vurgu: Color,
    oynat: () -> Unit,
    kirp: () -> Unit,
    paylas: () -> Unit,
    sil: () -> Unit,
    adDegistir: () -> Unit,
    birlestir: () -> Unit = {},
    secimModu: Boolean = false,
    secimSira: Int = 0
) {
    val cizgi = Color.White.copy(alpha = 0.10f)
    val ton = LocalTon.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 3.dp, bottom = 7.dp)
            .kalinYuzey({ kartZemin(ton(), false) }, 26.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(70.dp)
                .clickable(onClick = oynat)
                .padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (secimModu) {
                SecimRozeti(secimSira)
                Spacer(Modifier.width(10.dp))
            }
            VideoKucuk(v, Modifier.width(96.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(v.baslik, color = Color.White, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(
                    listOf(v.cozunurluk, v.boyutYazi).filter { it.isNotEmpty() }.joinToString(" · "),
                    color = Soluk,
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
            if (!secimModu) SimgeDugme(Ikon.Kalem, adDegistir, Soluk, kutu = 36.dp, boyut = 18.dp)
        }
        if (!secimModu) Box(Modifier.fillMaxWidth().height(1.dp).background(cizgi))
        if (!secimModu) Row(Modifier.fillMaxWidth().height(40.dp)) {
            SeritDugme(stringResource(R.string.video_kirp), Ikon.Makas, vurgu, Modifier.weight(1f), kirp)
            Box(Modifier.width(1.dp).fillMaxHeight().background(cizgi))
            SeritDugme(stringResource(R.string.vb_menu), Ikon.Karistir, Color.White.copy(alpha = 0.8f), Modifier.weight(1f), birlestir)
            Box(Modifier.width(1.dp).fillMaxHeight().background(cizgi))
            SeritDugme(stringResource(R.string.video_paylas), Ikon.Paylas, Color.White.copy(alpha = 0.8f), Modifier.weight(1f), paylas)
            Box(Modifier.width(1.dp).fillMaxHeight().background(cizgi))
            SeritDugme(stringResource(R.string.video_sil), Ikon.Cop, Color(0xFFFF8A80), Modifier.weight(1f), sil)
        }
    }
}

@Composable
private fun SeritDugme(yazi: String, simge: androidx.compose.ui.graphics.vector.ImageVector, renk: Color, modifier: Modifier, tikla: () -> Unit) {
    Row(
        modifier.fillMaxHeight().clickable(onClick = tikla),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(simge, null, tint = renk, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(yazi, color = renk, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun VideoKucuk(v: Video, modifier: Modifier) {
    val ctx = LocalContext.current
    val ilk = remember(v.id) { VideoKucukOnbellek.hazir(v.id) }
    val bitmap by produceState<Bitmap?>(initialValue = ilk, v.id) {
        value = VideoKucukOnbellek.hazir(v.id) ?: withContext(Dispatchers.IO) { VideoKucukOnbellek.al(ctx, v.id) }
    }
    val gorsel = remember(bitmap) { bitmap?.asImageBitmap() }
    Box(
        modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(Yuzey),
        contentAlignment = Alignment.Center
    ) {
        if (gorsel != null) {
            Image(gorsel, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(Ikon.Oynat, null, tint = Soluk, modifier = Modifier.size(24.dp))
        }
        Text(
            videoSure(v.sure),
            color = Color.White,
            fontSize = 11.sp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(5.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.Black.copy(alpha = 0.75f))
                .padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}

// ---------- Video oynatıcı ----------

private tailrec fun Context.etkinlik(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.etkinlik()
    else -> null
}

@Composable
private fun Cip(yazi: String, tikla: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(50))
            .clickable(onClick = tikla)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) { Text(yazi, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
}

@Composable
private fun AtlaDugme(yazi: String, tikla: () -> Unit) {
    Box(
        Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .clickable(onClick = tikla),
        contentAlignment = Alignment.Center
    ) { Text(yazi, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
}

@Composable
fun VideoOynatici(liste: List<Video>, baslangic: Int, kirp: (Int) -> Unit, kapat: () -> Unit) {
    val ctx = LocalContext.current
    val etkinlik = remember { ctx.etkinlik() }
    val view = LocalView.current
    val yatayMi = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val ses = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val hizlar = remember { floatArrayOf(0.5f, 1f, 1.5f, 2f) }

    val oynatici = remember {
        ExoPlayer.Builder(ctx)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true
            )
            .build()
            .apply {
                setMediaItems(
                    liste.map {
                        MediaItem.Builder()
                            .setMediaId(it.id.toString())
                            .setUri(it.uri)
                            .setMediaMetadata(MediaMetadata.Builder().setTitle(it.baslik).build())
                            .build()
                    },
                    baslangic,
                    0L
                )
                prepare()
                playWhenReady = true
            }
    }

    val ilkVideo = liste.getOrNull(baslangic)
    var oynuyor by remember { mutableStateOf(true) }
    var konum by remember { mutableLongStateOf(0L) }
    var sure by remember { mutableLongStateOf(ilkVideo?.sure ?: 0L) }
    var baslik by remember { mutableStateOf(ilkVideo?.baslik ?: "") }
    var oran by remember {
        mutableFloatStateOf(
            if (ilkVideo != null && ilkVideo.yukseklik > 0) ilkVideo.genislik.toFloat() / ilkVideo.yukseklik else 16f / 9f
        )
    }
    var doldur by remember { mutableStateOf(false) }
    var gorunur by remember { mutableStateOf(true) }
    var kilitli by remember { mutableStateOf(false) }
    var hizSira by remember { mutableIntStateOf(1) }
    var surukle by remember { mutableStateOf<Float?>(null) }
    var gosterge by remember { mutableStateOf<String?>(null) }
    var gostergeYon by remember { mutableIntStateOf(1) }
    var dokunma by remember { mutableIntStateOf(0) }
    var sesBirikim by remember { mutableFloatStateOf(0f) }

    DisposableEffect(oynatici) {
        val dinleyici = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                oynuyor = playWhenReady
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    oynuyor = false
                    gorunur = true
                }
                if (state == Player.STATE_READY && oynatici.duration > 0) sure = oynatici.duration
            }

            override fun onVideoSizeChanged(v: VideoSize) {
                if (v.width > 0 && v.height > 0) oran = v.width * v.pixelWidthHeightRatio / v.height
            }

            override fun onMediaItemTransition(m: MediaItem?, reason: Int) {
                baslik = m?.mediaMetadata?.title?.toString() ?: ""
                konum = 0L
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                Ekolayzer.baglaVideo(audioSessionId)
            }
        }
        oynatici.addListener(dinleyici)
        Ekolayzer.yukle(ctx)
        Ekolayzer.baglaVideo(oynatici.audioSessionId)
        onDispose {
            oynatici.removeListener(dinleyici)
            Ekolayzer.birakVideo()
            oynatici.release()
        }
    }

    // Tam ekran, ekran açık kalsın, yatay video yatay açılsın; çıkınca her şey eski haline döner
    DisposableEffect(Unit) {
        val pencere = etkinlik?.window
        val kontrolcu = pencere?.let { WindowCompat.getInsetsController(it, view) }
        kontrolcu?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        kontrolcu?.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true
        if (ilkVideo != null && ilkVideo.genislik > ilkVideo.yukseklik) {
            etkinlik?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        onDispose {
            kontrolcu?.show(WindowInsetsCompat.Type.systemBars())
            view.keepScreenOn = false
            etkinlik?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            pencere?.let {
                val a = it.attributes
                a.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                it.attributes = a
            }
        }
    }

    LaunchedEffect(oynatici) {
        while (true) {
            if (gorunur) {
                konum = oynatici.currentPosition
                if (oynatici.duration > 0) sure = oynatici.duration
            }
            delay(250)
        }
    }
    // Kontroller 3 sn sonra kendiliğinden gizlenir
    LaunchedEffect(gorunur, oynuyor, dokunma, surukle != null) {
        if (gorunur && oynuyor && surukle == null) {
            delay(3000)
            gorunur = false
        }
    }
    LaunchedEffect(gosterge) {
        if (gosterge != null) {
            delay(700)
            gosterge = null
        }
    }
    BackHandler { kapat() }

    fun atla(ms: Long) {
        val hedef = (oynatici.currentPosition + ms).coerceIn(0L, if (oynatici.duration > 0) oynatici.duration else Long.MAX_VALUE)
        oynatici.seekTo(hedef)
        konum = hedef
    }

    fun oynatDuraklat() {
        if (oynatici.playbackState == Player.STATE_ENDED) oynatici.seekTo(0L)
        if (oynuyor) oynatici.pause() else oynatici.play()
        oynuyor = !oynuyor
        dokunma++
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // Görüntü: sığdır ya da doldur (iki parmakla yakınlaştır/uzaklaştır)
        BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
            val kw = maxWidth
            val kh = maxHeight
            val kap = kw / kh
            val genisSigar = (oran > kap) != doldur
            val w = if (genisSigar) kw else kh * oran
            val h = if (genisSigar) kw / oran else kh
            AndroidView(
                factory = { c -> SurfaceView(c).also { oynatici.setVideoSurfaceView(it) } },
                modifier = Modifier.requiredSize(w, h)
            )
        }

        // Jest katmanı: dokun, çift dokun, kaydır, yakınlaştır
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(kilitli) {
                    detectTapGestures(
                        onTap = {
                            gorunur = !gorunur
                            dokunma++
                        },
                        onDoubleTap = { o ->
                            if (!kilitli) {
                                val sol = o.x < size.width / 2f
                                atla(if (sol) -10_000L else 10_000L)
                                gosterge = if (sol) "−10 sn" else "+10 sn"
                                gostergeYon = if (sol) 0 else 2
                            }
                        }
                    )
                }
                .pointerInput(kilitli) {
                    if (!kilitli) {
                        var sol = true
                        detectVerticalDragGestures(
                            onDragStart = { o ->
                                sol = o.x < size.width / 2f
                                if (!sol) sesBirikim = ses.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
                            },
                            onVerticalDrag = { degisim, dy ->
                                degisim.consume()
                                val oranDeg = -dy / size.height
                                if (sol) {
                                    val p = etkinlik?.window
                                    if (p != null) {
                                        val a = p.attributes
                                        val simdi = if (a.screenBrightness < 0f) 0.5f else a.screenBrightness
                                        a.screenBrightness = (simdi + oranDeg).coerceIn(0.02f, 1f)
                                        p.attributes = a
                                        gosterge = "Parlaklık %" + (a.screenBrightness * 100).roundToInt()
                                        gostergeYon = 0
                                    }
                                } else {
                                    val en = ses.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat()
                                    sesBirikim = (sesBirikim + oranDeg * en).coerceIn(0f, en)
                                    ses.setStreamVolume(AudioManager.STREAM_MUSIC, sesBirikim.roundToInt(), 0)
                                    gosterge = "Ses %" + (sesBirikim / en * 100).roundToInt()
                                    gostergeYon = 2
                                }
                            }
                        )
                    }
                }
                .pointerInput(kilitli) {
                    if (!kilitli) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var birikim = 1f
                            do {
                                val olay = awaitPointerEvent()
                                if (olay.changes.size >= 2) {
                                    birikim *= olay.calculateZoom()
                                    if (birikim > 1.15f) doldur = true
                                    if (birikim < 0.87f) doldur = false
                                }
                            } while (olay.changes.any { it.pressed })
                        }
                    }
                }
        )

        // Kontroller
        AnimatedVisibility(
            visible = gorunur && !kilitli,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f))) {
                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SimgeDugme(Ikon.Geri, kapat)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            baslik,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                            SimgeDugme(Ikon.Onceki, { oynatici.seekToPrevious(); dokunma++ }, boyut = 26.dp)
                            AtlaDugme("−10") { atla(-10_000L); dokunma++ }
                            Box(
                                Modifier.size(62.dp).clip(CircleShape).background(Vurgu).clickable { oynatDuraklat() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(if (oynuyor) Ikon.Duraklat else Ikon.Oynat, null, tint = Color.Black, modifier = Modifier.size(32.dp))
                            }
                            AtlaDugme("+10") { atla(10_000L); dokunma++ }
                            SimgeDugme(Ikon.Sonraki, { oynatici.seekToNext(); dokunma++ }, boyut = 26.dp)
                        }
                    }
                    val enFazla = if (sure > 0) sure.toFloat() else 1f
                    val simdi = (surukle ?: konum.toFloat()).coerceIn(0f, enFazla)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(videoSure(simdi.toLong()), color = Color.White, fontSize = 12.sp)
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.weight(1f)) {
                            Cubuk(
                                deger = simdi,
                                enFazla = enFazla,
                                surukleniyor = { surukle = it },
                                birak = {
                                    oynatici.seekTo(it.toLong())
                                    konum = it.toLong()
                                    surukle = null
                                }
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(videoSure(sure), color = Color.White, fontSize = 12.sp)
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Cip(stringResource(R.string.video_kilit)) { kilitli = true }
                        Cip(hizlar[hizSira].toString().removeSuffix(".0") + "x") {
                            hizSira = (hizSira + 1) % hizlar.size
                            oynatici.setPlaybackSpeed(hizlar[hizSira])
                            dokunma++
                        }
                        Cip(stringResource(if (doldur) R.string.video_sigdir else R.string.video_doldur)) {
                            doldur = !doldur
                            dokunma++
                        }
                        Cip(stringResource(R.string.video_kirp)) {
                            oynatici.pause()
                            kirp(oynatici.currentMediaItemIndex)
                        }
                        Cip(stringResource(R.string.video_dondur)) {
                            etkinlik?.requestedOrientation = if (yatayMi) {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            }
                            dokunma++
                        }
                    }
                }
            }
        }

        // Kilitliyken sadece kilit açma düğmesi
        AnimatedVisibility(
            visible = gorunur && kilitli,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.CenterStart).safeDrawingPadding().padding(start = 16.dp)
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .clickable {
                        kilitli = false
                        dokunma++
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) { Text(stringResource(R.string.video_kilit_ac), color = Color.White, fontSize = 14.sp) }
        }

        // Parlaklık / ses / sarma göstergesi
        gosterge?.let { yazi ->
            Text(
                yazi,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .align(
                        when (gostergeYon) {
                            0 -> Alignment.CenterStart
                            2 -> Alignment.CenterEnd
                            else -> Alignment.Center
                        }
                    )
                    .padding(horizontal = 48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}
