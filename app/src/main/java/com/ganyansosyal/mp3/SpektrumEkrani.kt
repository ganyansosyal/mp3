package com.ganyansosyal.mp3

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.sin

/** Müzik en fazla bu kadar işlenir (bellek ve süre güvenliği). */
private const val AZAMI_US = 10 * 60 * 1_000_000L

private fun adiBul(ctx: Context, uri: Uri): String =
    runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty()

/** Önizleme için arka planı küçültülmüş yükler (görselse kendisi, videoysa ilk karesi). */
private fun arkaYukle(ctx: Context, uri: Uri, video: Boolean): ImageBitmap? = runCatching {
    if (video) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.asImageBitmap()
        } finally {
            r.release()
        }
    } else {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        var k = 1
        while (max(o.outWidth, o.outHeight) / k > 1280) k *= 2
        val g = BitmapFactory.Options().apply { inSampleSize = k }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, g) }?.asImageBitmap()
    }
}.getOrNull()

/**
 * Spektrum stüdyosu: üstte canlı önizleme (arka plan + müzikle oynayan spektrum), altında şarkı, arka plan,
 * spektrum ve kalite sekmeleri. Kullanıcı önce şarkıyı koyar, sonra "Audio Spectrum" şablonunu ekleyip
 * renk, boyut, konum gibi ayarları kendisi yapar. Kaydet, önizlemedeki görüntüyü videoya işleyip galeriye yazar.
 * Tüm renkler MaterialTheme / LocalTon'dan gelir.
 */
@OptIn(UnstableApi::class)
@Composable
fun SpektrumStudyosu(model: Mp3Model, ilk: Sarki, yenile: () -> Unit, kapat: () -> Unit) {
    val ctx = LocalContext.current
    val kapsam = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val yazi = cs.onSurface
    val vurgu = cs.primary
    val ton = LocalTon.current()
    val zemin = cs.background
    val palet = listOf(cs.primary, cs.secondary, cs.tertiary, cs.onSurface)

    var muzik by remember { mutableStateOf(ilk.uri) }
    var muzikAd by remember { mutableStateOf(ilk.baslik) }
    var arka by remember { mutableStateOf<Uri?>(null) }
    var arkaAd by remember { mutableStateOf<String?>(null) }
    var arkaVideo by remember { mutableStateOf(false) }
    var kalite by remember { mutableStateOf(SpektrumKalite.HD) }
    var bicim by remember { mutableStateOf(SpektrumBicim.ORIJINAL) }
    var ayar by remember { mutableStateOf(SpektrumAyar()) }
    var sekme by remember { mutableIntStateOf(0) }
    var sarkiListesi by remember { mutableStateOf(false) }

    var spektrum by remember { mutableStateOf<Spektrum?>(null) }
    var analiz by remember { mutableFloatStateOf(0f) }
    var oynuyor by remember { mutableStateOf(false) }
    var konum by remember { mutableLongStateOf(0L) }
    var sure by remember { mutableLongStateOf(ilk.sure.coerceAtLeast(1000L)) }

    var kaydediliyor by remember { mutableStateOf(false) }
    var ilerleme by remember { mutableFloatStateOf(0f) }
    var gorev by remember { mutableStateOf<Job?>(null) }

    val muzikSec = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { muzik = u; muzikAd = adiBul(ctx, u) }
    }
    val arkaSec = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            arka = u
            arkaAd = adiBul(ctx, u)
            arkaVideo = ctx.contentResolver.getType(u)?.startsWith("video/") == true
        }
    }

    // --- Önizleme oynatıcısı (uygulamanın ana çaları duraklatılır) ---
    val oynatici = remember { ExoPlayer.Builder(ctx).build().apply { playWhenReady = false } }
    LaunchedEffect(Unit) { model.duraklat() }
    LaunchedEffect(muzik) {
        oynatici.setMediaItem(MediaItem.fromUri(muzik))
        oynatici.prepare()
        konum = 0L
    }
    DisposableEffect(oynatici) {
        val dinleyici = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { oynuyor = isPlaying }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY && oynatici.duration != C.TIME_UNSET) sure = oynatici.duration.coerceAtLeast(1L)
                if (state == Player.STATE_ENDED) { oynatici.seekTo(0); oynatici.pause(); konum = 0L }
            }
        }
        oynatici.addListener(dinleyici)
        onDispose { oynatici.removeListener(dinleyici); oynatici.release() }
    }
    // Çalarken her karede konumu oku; durunca kare üretme
    LaunchedEffect(oynatici) {
        while (true) {
            if (oynuyor) { withFrameNanos { }; konum = oynatici.currentPosition } else delay(100)
        }
    }
    fun git(ms: Long) { oynatici.seekTo(ms); konum = ms }

    // --- Müzik analizi: şarkı değişince yeniden ---
    LaunchedEffect(muzik) {
        spektrum = null
        analiz = 0f
        spektrum = spektrumCikar(ctx, muzik, AZAMI_US) { analiz = it }
    }

    val arkaResim by produceState<ImageBitmap?>(null, arka, arkaVideo) {
        val u = arka
        value = if (u == null) null else withContext(Dispatchers.IO) { arkaYukle(ctx, u, arkaVideo) }
    }
    val oran = bicim.oran(arkaResim?.let { it.width.toFloat() / it.height } ?: (16f / 9f))
    val cizici = remember { SpektrumCizici() }

    // Kaydederken ekran kapanmasın
    val gorunum = LocalView.current
    DisposableEffect(kaydediliyor) {
        gorunum.keepScreenOn = kaydediliyor
        onDispose { gorunum.keepScreenOn = false }
    }

    fun kaydet() {
        val sp = spektrum
        if (sp == null) {
            Toast.makeText(ctx, ctx.getString(R.string.sv_analiz_suruyor), Toast.LENGTH_SHORT).show()
            return
        }
        oynatici.pause()
        kaydediliyor = true
        ilerleme = 0f
        val a = arka
        val video = arkaVideo
        val renk = palet[ayar.renkNo.coerceIn(0, palet.lastIndex)].toArgb()
        val ayarSon = ayar
        gorev = kapsam.launch {
            val hazir = withContext(Dispatchers.IO) {
                if (a != null) arkaBilgisi(ctx, a, video)?.let { a to it }
                else gradyanArka(ctx, ton.toArgb(), altTon(ton).toArgb())
            }
            if (hazir == null) {
                kaydediliyor = false
                Toast.makeText(ctx, ctx.getString(R.string.sv_hata), Toast.LENGTH_LONG).show()
                return@launch
            }
            val ok = spektrumVideoUret(ctx, muzik, hazir.first, hazir.second, kalite, bicim, renk, ayarSon, sp) { ilerleme = it }
            kaydediliyor = false
            if (ok) {
                yenile()
                Toast.makeText(ctx, ctx.getString(R.string.sv_kaydedildi), Toast.LENGTH_LONG).show()
                kapat()
            } else {
                Toast.makeText(ctx, ctx.getString(R.string.sv_hata), Toast.LENGTH_LONG).show()
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!kaydediliyor && !sarkiListesi) kapat() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(zemin)
                .drawBehind {
                    drawRect(Brush.verticalGradient(listOf(ton, altTon(ton))))
                    yuvarlaklar(ton)
                }
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                // Üst çubuk
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SimgeDugme(Ikon.Geri, { if (!kaydediliyor) kapat() }, yazi)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.sv_baslik),
                        color = yazi, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    SarkiKirpDugme(stringResource(R.string.sv_kaydet), true, Modifier.width(110.dp)) { kaydet() }
                }
                Spacer(Modifier.height(8.dp))

                // Canlı önizleme: kayıtta kullanılan çizimin aynısı
                BoxWithConstraints(Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.Center) {
                    val gen = minOf(maxWidth, 190.dp * oran)
                    Canvas(
                        Modifier
                            .size(gen, gen / oran)
                            .clip(RoundedCornerShape(14.dp))
                            // Parmakla sürükle: spektrumu taşı; iki parmakla: büyüt / küçült
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val a = ayar
                                    if (sekme == 1) {
                                        // Arka plan sekmesinde: sürükle = resmi kaydır, iki parmak = büyüt/küçült
                                        val y = (a.arkaYakin * zoom).coerceIn(1f, 4f)
                                        val sinir = (y - 1f) / 2f
                                        ayar = a.copy(
                                            arkaYakin = y,
                                            arkaX = (a.arkaX + pan.x / size.width).coerceIn(-sinir, sinir),
                                            arkaY = (a.arkaY + pan.y / size.height).coerceIn(-sinir, sinir)
                                        )
                                    } else if (a.acik) {
                                        ayar = a.copy(
                                            x = (a.x + pan.x / size.width).coerceIn(0f, 1f),
                                            konum = (a.konum + pan.y / size.height).coerceIn(0.1f, 1f),
                                            genislik = (a.genislik * zoom).coerceIn(0.2f, 1.2f),
                                            yukseklik = (a.yukseklik * zoom).coerceIn(0.05f, 0.8f)
                                        )
                                    }
                                }
                            }
                    ) {
                        val r = arkaResim
                        // Arka plan ritimle (bas vuruşunda) hafifçe yakınlaşır; videodaki efektle aynı formül
                        val yakin = ayar.arkaYakin * (1f + RITIM_ORANI * ayar.ritim * (spektrum?.bas(konum * 1000L) ?: 0f))
                        withTransform({
                            translate(ayar.arkaX * size.width, ayar.arkaY * size.height)
                            scale(yakin, yakin, center)
                        }) {
                            if (r != null) {
                                // Kareyi dolduracak şekilde ortadan kırp (videodaki "sığdır ve kırp" ile aynı)
                                val hedefOran = size.width / size.height
                                val kaynakOran = r.width.toFloat() / r.height
                                val sw = if (kaynakOran > hedefOran) (r.height * hedefOran).toInt() else r.width
                                val sh = if (kaynakOran > hedefOran) r.height else (r.width / hedefOran).toInt()
                                drawImage(
                                    r,
                                    srcOffset = IntOffset((r.width - sw) / 2, (r.height - sh) / 2),
                                    srcSize = IntSize(sw, sh),
                                    dstSize = IntSize(size.width.toInt(), size.height.toInt())
                                )
                            } else {
                                drawRect(Brush.verticalGradient(listOf(ton, altTon(ton))))
                            }
                        }
                        val renk = palet[ayar.renkNo.coerceIn(0, palet.lastIndex)].toArgb()
                        drawIntoCanvas {
                            cizici.ciz(it.nativeCanvas, size.width.toInt(), size.height.toInt(), spektrum, konum * 1000L, ayar, renk)
                        }
                    }
                    if (spektrum == null) {
                        Text(
                            stringResource(R.string.sv_analiz_yuzde, (analiz * 100).toInt()),
                            color = Color.White, fontSize = 13.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                // Oynat/duraklat + süre + arama çubuğu
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(vurgu).clickable {
                            if (oynuyor) oynatici.pause() else oynatici.play()
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(if (oynuyor) Ikon.Duraklat else Ikon.Oynat, null, tint = cs.onPrimary, modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(videoSure(konum) + " / " + videoSure(sure), color = yazi.copy(alpha = 0.8f), fontSize = 12.sp)
                    Slider(
                        value = konum.toFloat().coerceIn(0f, sure.toFloat()),
                        onValueChange = { git(it.toLong()) },
                        valueRange = 0f..sure.toFloat(),
                        modifier = Modifier.weight(1f).padding(start = 6.dp)
                    )
                }

                // Sekmeler
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val adlar = listOf(R.string.sv_tab_sarki, R.string.sv_tab_arka, R.string.sv_tab_spektrum, R.string.sv_tab_kalite)
                    adlar.forEachIndexed { i, ad -> SekmeHap(stringResource(ad), sekme == i, Modifier.weight(1f)) { sekme = i } }
                }

                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 96.dp)) {
                    when (sekme) {
                        0 -> {
                            SecimKarti(Ikon.Nota, stringResource(R.string.sv_sarki), muzikAd) { sarkiListesi = true }
                            if (sure > AZAMI_US / 1000) {
                                Spacer(Modifier.height(6.dp))
                                Text(stringResource(R.string.sv_uzun), color = yazi.copy(alpha = 0.65f), fontSize = 12.sp)
                            }
                        }
                        1 -> {
                            SecimKarti(
                                Ikon.ResimEkle, stringResource(R.string.sv_arka),
                                arkaAd ?: stringResource(R.string.sv_arka_yok)
                            ) { arkaSec.launch(arrayOf("video/*", "image/*")) }
                            if (arka != null) {
                                Spacer(Modifier.height(6.dp))
                                SarkiKirpDugme(stringResource(R.string.sv_arka_kaldir), false, Modifier.width(180.dp)) {
                                    arka = null; arkaAd = null; arkaVideo = false
                                }
                            }
                            if (arkaVideo) {
                                Spacer(Modifier.height(6.dp))
                                Text(stringResource(R.string.sv_onizleme_not), color = yazi.copy(alpha = 0.65f), fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(stringResource(R.string.sv_resim_ayar), color = yazi, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(stringResource(R.string.sv_resim_jest), color = yazi.copy(alpha = 0.6f), fontSize = 12.sp)
                            AyarSlider(stringResource(R.string.sv_boyut), ayar.arkaYakin, 1f..4f) { y ->
                                val sinir = (y - 1f) / 2f
                                ayar = ayar.copy(
                                    arkaYakin = y,
                                    arkaX = ayar.arkaX.coerceIn(-sinir, sinir),
                                    arkaY = ayar.arkaY.coerceIn(-sinir, sinir)
                                )
                            }
                            if (ayar.arkaYakin > 1.02f) {
                                val sinir = (ayar.arkaYakin - 1f) / 2f
                                AyarSlider(stringResource(R.string.sv_yatay), ayar.arkaX, -sinir..sinir) { ayar = ayar.copy(arkaX = it) }
                                AyarSlider(stringResource(R.string.sv_konum), ayar.arkaY, -sinir..sinir) { ayar = ayar.copy(arkaY = it) }
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                    SarkiKirpDugme(stringResource(R.string.sv_sifirla), false, Modifier.width(150.dp)) {
                                        ayar = ayar.copy(arkaYakin = 1f, arkaX = 0f, arkaY = 0f)
                                    }
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(stringResource(R.string.sv_karartma), color = yazi, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(8.dp))
                            // Tek seçim: seçilen yön ötekinin yerini alır. Hepsi ekranda, kaydırma yok.
                            val yonler = listOf(
                                0 to R.string.sv_k_yok, Karartma.TUMU to R.string.sv_k_tumu,
                                Karartma.UST to R.string.sv_k_ust, Karartma.ALT to R.string.sv_k_alt,
                                Karartma.SOL to R.string.sv_k_sol, Karartma.SAG to R.string.sv_k_sag,
                                Karartma.ORTA to R.string.sv_k_orta, Karartma.KENAR to R.string.sv_k_kenar
                            )
                            for (satir in yonler.chunked(4)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for ((bit, ad) in satir) {
                                        SekmeHap(stringResource(ad), ayar.karartmaYon == bit, Modifier.weight(1f)) {
                                            ayar = ayar.copy(karartmaYon = bit)
                                        }
                                    }
                                }
                            }
                            if (ayar.karartmaYon != 0) {
                                AyarSlider(stringResource(R.string.sv_yogunluk), ayar.karartma, 0f..1f) { ayar = ayar.copy(karartma = it) }
                                if (ayar.karartmaYon != Karartma.TUMU) {
                                    AyarSlider(stringResource(R.string.sv_alan), ayar.karartmaAlan, 0.1f..1f) { ayar = ayar.copy(karartmaAlan = it) }
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(stringResource(R.string.sv_ritim), color = yazi, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(2.dp))
                            Text(stringResource(R.string.sv_ritim_not), color = yazi.copy(alpha = 0.6f), fontSize = 12.sp)
                            Slider(value = ayar.ritim, onValueChange = { ayar = ayar.copy(ritim = it) }, valueRange = 0f..1f)
                        }
                        2 -> SpektrumSekmesi(ayar, palet) { ayar = it }
                        else -> {
                            Text(stringResource(R.string.sv_bicim), color = yazi.copy(alpha = 0.7f), fontSize = 13.sp)
                            Spacer(Modifier.height(6.dp))
                            val bicimAdlari = listOf(
                                R.string.sv_bicim_orijinal, R.string.sv_bicim_dikey, R.string.sv_bicim_kare,
                                R.string.sv_bicim_portre, R.string.sv_bicim_yatay
                            )
                            SpektrumBicim.values().forEachIndexed { i, b ->
                                KaliteSecenegi(stringResource(bicimAdlari[i]), bicim == b, Modifier.fillMaxWidth()) { bicim = b }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(stringResource(R.string.sv_kalite), color = yazi.copy(alpha = 0.7f), fontSize = 13.sp)
                            Spacer(Modifier.height(6.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (k in SpektrumKalite.values()) {
                                    KaliteSecenegi(k.etiket, kalite == k, Modifier.weight(1f)) { kalite = k }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (sarkiListesi) {
        SarkiSecSayfasi(
            model.sarkilar,
            { x -> muzik = x.uri; muzikAd = x.baslik; sarkiListesi = false },
            { sarkiListesi = false; muzikSec.launch(arrayOf("audio/*")) }
        ) { sarkiListesi = false }
    }

    if (kaydediliyor) {
        AltSayfa(stringResource(R.string.sv_baslik), Ikon.Esitleyici, {}) {
            Text(stringResource(R.string.sv_isleniyor), color = yazi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { ilerleme.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = vurgu,
                trackColor = yazi.copy(alpha = 0.15f)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "%" + (ilerleme * 100).toInt(),
                color = yazi.copy(alpha = 0.7f), fontSize = 13.sp,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.sv_bekle), color = yazi.copy(alpha = 0.6f), fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            SarkiKirpDugme(stringResource(R.string.iptal), false, Modifier.fillMaxWidth()) {
                gorev?.cancel()
                gorev = null
                kaydediliyor = false
            }
        }
    }
}

/** Spektrum sekmesi: katman yoksa şablon listesi, varsa renk/boyut/konum/çubuk ayarları. */
@Composable
private fun SpektrumSekmesi(ayar: SpektrumAyar, palet: List<Color>, degis: (SpektrumAyar) -> Unit) {
    val yazi = MaterialTheme.colorScheme.onSurface
    if (!ayar.acik) {
        Text(stringResource(R.string.sv_sablon), color = yazi.copy(alpha = 0.7f), fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        SablonKarti(stringResource(R.string.sv_sablon_klasik), false) { degis(ayar.copy(acik = true)) }
        return
    }
    Text(stringResource(R.string.sv_renk), color = yazi.copy(alpha = 0.7f), fontSize = 13.sp)
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        palet.forEachIndexed { i, c ->
            val secili = ayar.renkNo == i
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(c)
                    .then(if (secili) Modifier.border(3.dp, yazi, CircleShape) else Modifier)
                    .clickable { degis(ayar.copy(renkNo = i)) }
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    Text(stringResource(R.string.sv_jest), color = yazi.copy(alpha = 0.6f), fontSize = 12.sp)
    Spacer(Modifier.height(4.dp))
    AyarSlider(stringResource(R.string.sv_boyut), ayar.yukseklik, 0.05f..0.8f) { degis(ayar.copy(yukseklik = it)) }
    AyarSlider(stringResource(R.string.sv_genislik), ayar.genislik, 0.2f..1.2f) { degis(ayar.copy(genislik = it)) }
    AyarSlider(stringResource(R.string.sv_yatay), ayar.x, 0f..1f) { degis(ayar.copy(x = it)) }
    AyarSlider(stringResource(R.string.sv_konum), ayar.konum, 0.1f..1f) { degis(ayar.copy(konum = it)) }
    AyarSlider(stringResource(R.string.sv_cubuk), ayar.bant.toFloat(), 16f..64f) { degis(ayar.copy(bant = it.toInt())) }
    AyarSlider(stringResource(R.string.sv_kalinlik), ayar.kalinlik, 0.3f..0.9f) { degis(ayar.copy(kalinlik = it)) }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.sv_yansima), color = yazi, fontSize = 14.sp)
        Spacer(Modifier.width(10.dp))
        Switch(checked = ayar.yansima, onCheckedChange = { degis(ayar.copy(yansima = it)) })
        Spacer(Modifier.weight(1f))
        SarkiKirpDugme(stringResource(R.string.sv_kaldir), false, Modifier.width(170.dp)) { degis(ayar.copy(acik = false)) }
    }
}

@Composable
private fun AyarSlider(etiket: String, deger: Float, aralik: ClosedFloatingPointRange<Float>, degis: (Float) -> Unit) {
    val yazi = MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(etiket, color = yazi.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.width(104.dp))
        Slider(value = deger.coerceIn(aralik), onValueChange = degis, valueRange = aralik, modifier = Modifier.weight(1f))
    }
}

/** Şablon kartı: küçük çubuk resmi ve ad. Dokununca katman eklenir. */
@Composable
private fun SablonKarti(ad: String, eklendi: Boolean, tikla: () -> Unit) {
    val ton = LocalTon.current
    val cs = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().padding(bottom = 3.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ lerp(ton(), Color.White, 0.08f) }, 20.dp, 3.dp)
                .clickable(onClick = tikla)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val cubuk = cs.primary
            Canvas(Modifier.size(88.dp, 52.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.35f))) {
                val n = 12
                val yuva = size.width / (n + 1)
                for (i in 0 until n) {
                    val h = size.height * (0.2f + 0.55f * (sin(i * 0.7f) + 1f) / 2f)
                    drawRoundRect(
                        cubuk,
                        Offset(yuva * (i + 0.6f), size.height * 0.85f - h),
                        Size(yuva * 0.6f, h),
                        CornerRadius(yuva * 0.3f)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(ad, color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(stringResource(R.string.sv_sablon_alt), color = cs.onSurface.copy(alpha = 0.6f), fontSize = 12.sp)
            }
            Text(
                stringResource(if (eklendi) R.string.sv_eklendi else R.string.sv_ekle),
                color = cs.primary, fontSize = 14.sp, fontWeight = FontWeight.Bold
            )
        }
    }
}

/** Alt sekme düğmesi; seçili olan tema vurgu rengini alır. */
@Composable
private fun SekmeHap(yazi: String, secili: Boolean, modifier: Modifier, tikla: () -> Unit) {
    val ton = LocalTon.current
    val cs = MaterialTheme.colorScheme
    Box(modifier.padding(bottom = 3.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ if (secili) cs.primary else yuzeyZemin(ton()) }, 50.dp, 3.dp)
                .clickable(onClick = tikla)
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                yazi,
                color = if (secili) cs.onPrimary else cs.onSurface,
                fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Dosya seçme satırı: solda simge, başlık ve seçilen dosyanın adı. AyarKarti ile aynı yüzey. */
@Composable
private fun SecimKarti(simge: ImageVector, baslik: String, deger: String, tikla: () -> Unit) {
    val ton = LocalTon.current
    val yazi = MaterialTheme.colorScheme.onSurface
    Box(Modifier.fillMaxWidth().padding(bottom = 3.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ lerp(ton(), Color.White, 0.08f) }, 20.dp, 3.dp)
                .clickable(onClick = tikla)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(simge, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(baslik, color = yazi.copy(alpha = 0.65f), fontSize = 12.sp)
                Text(
                    deger, color = yazi, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** 720p / 1080p seçeneği (segmentli düğme). Seçili olan tema vurgu rengini alır. */
@Composable
private fun KaliteSecenegi(yazi: String, secili: Boolean, modifier: Modifier, tikla: () -> Unit) {
    val ton = LocalTon.current
    val vurgu = MaterialTheme.colorScheme.primary
    Box(modifier.padding(bottom = 3.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ if (secili) vurgu else lerp(ton(), Color.White, 0.14f) }, 50.dp, 3.dp)
                .clickable(onClick = tikla)
                .padding(vertical = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                yazi,
                color = if (secili) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** Uygulamadaki şarkılardan seçim; en altta "Dosyalardan seç" ile cihazdaki başka bir ses dosyası da alınabilir. */
@Composable
private fun SarkiSecSayfasi(sarkilar: List<Sarki>, sec: (Sarki) -> Unit, dosyadan: () -> Unit, kapat: () -> Unit) {
    val yazi = MaterialTheme.colorScheme.onSurface
    AltSayfa(stringResource(R.string.sv_sarki_sec), Ikon.Nota, kapat) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
            items(sarkilar, key = { it.id }) { x ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { sec(x) }
                        .padding(horizontal = 6.dp, vertical = 10.dp)
                ) {
                    Text(x.baslik, color = yazi, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(x.sanatci, color = yazi.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        SarkiKirpDugme(stringResource(R.string.sv_dosyadan), false, Modifier.fillMaxWidth()) { dosyadan() }
    }
}
