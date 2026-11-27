@file:OptIn(UnstableApi::class)

package com.ganyansosyal.mp3

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.DpSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Kırpılan geçici dosyayı galeriye (Movies klasörü) yazar. */
@Suppress("DEPRECATION")
internal fun galeriyeYaz(ctx: Context, dosya: File, video: Video): Boolean {
    return try {
        val ad = video.baslik.substringBeforeLast('.') + "_kirpildi"
        val deger = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "$ad.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            } else {
                val klasor = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
                klasor.mkdirs()
                put(MediaStore.MediaColumns.DATA, File(klasor, "$ad.mp4").absolutePath)
            }
        }
        val cozucu = ctx.contentResolver
        val uri = cozucu.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, deger) ?: return false
        cozucu.openOutputStream(uri)?.use { cikis -> dosya.inputStream().use { it.copyTo(cikis) } } ?: return false
        if (Build.VERSION.SDK_INT >= 29) {
            val bitti = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            cozucu.update(uri, bitti, null, null)
        }
        true
    } catch (e: Exception) {
        false
    } finally {
        dosya.delete()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KirpEkrani(video: Video, ton: Color, yenile: () -> Unit, kapat: () -> Unit) {
    val ctx = LocalContext.current
    val kapsam = rememberCoroutineScope()
    val toplam = video.sure.coerceAtLeast(1000L).toFloat()
    var bas by remember { mutableFloatStateOf(0f) }
    var bit by remember { mutableFloatStateOf(toplam) }
    var oynuyor by remember { mutableStateOf(false) }
    var onizKonum by remember { mutableLongStateOf(0L) }
    // 0 hazır, 1 kaydediliyor, 2 tamam, 3 hata
    var durum by remember { mutableIntStateOf(0) }
    var ilerleme by remember { mutableFloatStateOf(0f) }
    var donusturucu by remember { mutableStateOf<Transformer?>(null) }
    val oran = if (video.yukseklik > 0) video.genislik.toFloat() / video.yukseklik else 16f / 9f

    val oynatici = remember {
        ExoPlayer.Builder(ctx).build().apply {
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
            donusturucu?.cancel()
        }
    }
    // Önizleme seçilen aralıkta döner: bitişe gelince durur, başa sarar
    LaunchedEffect(oynatici) {
        while (true) {
            onizKonum = oynatici.currentPosition
            if (oynatici.isPlaying && onizKonum >= bit) {
                oynatici.pause()
                oynatici.seekTo(bas.toLong())
            }
            delay(100)
        }
    }
    LaunchedEffect(durum) {
        if (durum == 1) {
            val tutucu = ProgressHolder()
            while (durum == 1) {
                val s = donusturucu?.getProgress(tutucu)
                if (s == Transformer.PROGRESS_STATE_AVAILABLE) ilerleme = tutucu.progress / 100f
                delay(200)
            }
        }
    }
    BackHandler { if (durum != 1) kapat() }

    fun kaydet() {
        if (durum == 1) return
        durum = 1
        ilerleme = 0f
        oynatici.pause()
        val gecici = File(ctx.cacheDir, "kirp_${System.currentTimeMillis()}.mp4")
        val klip = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(bas.toLong())
            .setEndPositionMs(bit.toLong())
            .build()
        val oge = MediaItem.Builder().setUri(video.uri).setClippingConfiguration(klip).build()
        val duzenlenen = EditedMediaItem.Builder(oge).build()
        val t = Transformer.Builder(ctx)
            .experimentalSetTrimOptimizationEnabled(true)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    kapsam.launch {
                        val ok = withContext(Dispatchers.IO) { galeriyeYaz(ctx, gecici, video) }
                        durum = if (ok) 2 else 3
                        if (ok) yenile()
                    }
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    gecici.delete()
                    durum = 3
                }
            })
            .build()
        donusturucu = t
        t.start(duzenlenen, gecici.absolutePath)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Zemin)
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
            // Üst çubuk
            Row(verticalAlignment = Alignment.CenterVertically) {
                SimgeDugme(Ikon.Geri, { if (durum != 1) kapat() })
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.kirp_baslik), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(12.dp))
                Text(
                    video.baslik,
                    color = Soluk,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(12.dp))

            // Önizleme
            Box(
                Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black),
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
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable {
                            if (oynuyor) {
                                oynatici.pause()
                            } else {
                                if (oynatici.currentPosition < bas || oynatici.currentPosition >= bit) oynatici.seekTo(bas.toLong())
                                oynatici.play()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (oynuyor) Ikon.Duraklat else Ikon.Oynat, null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Text(
                    videoSure(onizKonum),
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.7f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            Spacer(Modifier.height(18.dp))

            // Başlangıç / Bitiş: ± ile saniye saniye ayar (şarkı kırpma ile aynı)
            fun bitisDinle() { oynatici.seekTo((bit - 2000f).coerceAtLeast(bas).toLong()) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AyarKarti(
                    stringResource(R.string.kirp_baslangic),
                    videoSure(bas.toLong()),
                    { bas = (bas - 1000f).coerceAtLeast(0f); oynatici.seekTo(bas.toLong()) },
                    { bas = (bas + 1000f).coerceAtMost(bit - 1000f).coerceAtLeast(0f); oynatici.seekTo(bas.toLong()) },
                    Modifier.weight(1f)
                )
                AyarKarti(
                    stringResource(R.string.kirp_bitis),
                    videoSure(bit.toLong()),
                    { bit = (bit - 1000f).coerceAtLeast(bas + 1000f); bitisDinle() },
                    { bit = (bit + 1000f).coerceAtMost(toplam); bitisDinle() },
                    Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))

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
                    val en = minOf(1000f, toplam)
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
                    oynatici.seekTo(if (basDegisti) b.toLong() else (e - 2000f).coerceAtLeast(b).toLong())
                },
                valueRange = 0f..toplam,
                colors = sliderRenk,
                startInteractionSource = kaynakBas,
                endInteractionSource = kaynakBit,
                startThumb = { SliderDefaults.Thumb(interactionSource = kaynakBas, colors = sliderRenk, thumbSize = DpSize(30.dp, 30.dp)) },
                endThumb = { SliderDefaults.Thumb(interactionSource = kaynakBit, colors = sliderRenk, thumbSize = DpSize(30.dp, 30.dp)) },
                modifier = Modifier.fillMaxWidth().height(44.dp)
            )
            Text(
                stringResource(R.string.kirp_sure) + " " + videoSure((bit - bas).toLong()),
                color = Vurgu,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))

            // Durum alanı
            when (durum) {
                1 -> {
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(ilerleme.coerceIn(0f, 1f)).background(Vurgu))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.kirp_kaydediliyor) + " %" + (ilerleme * 100).toInt(),
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                2 -> Text(
                    stringResource(R.string.kirp_tamam),
                    color = Vurgu,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                3 -> Text(
                    stringResource(R.string.kirp_hata),
                    color = Color(0xFFFF6B6B),
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (durum != 0) Spacer(Modifier.height(12.dp))

            // Düğmeler: oynat, İptal, Kaydet
            if (durum == 2) {
                SarkiKirpDugme(stringResource(R.string.tamam), true, Modifier.fillMaxWidth()) { kapat() }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable {
                                if (oynuyor) {
                                    oynatici.pause()
                                } else {
                                    if (oynatici.currentPosition < bas || oynatici.currentPosition >= bit) oynatici.seekTo(bas.toLong())
                                    oynatici.play()
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(if (oynuyor) Ikon.Duraklat else Ikon.Oynat, null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    SarkiKirpDugme(stringResource(R.string.iptal), false, Modifier.weight(1f)) { if (durum != 1) kapat() }
                    SarkiKirpDugme(stringResource(R.string.kirp_kaydet), true, Modifier.weight(1.6f)) { kaydet() }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
