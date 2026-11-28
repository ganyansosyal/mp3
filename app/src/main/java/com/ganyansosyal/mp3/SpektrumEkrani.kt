package com.ganyansosyal.mp3

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.platform.LocalDensity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

/** Müzik en fazla bu kadar işlenir (bellek ve süre güvenliği). */
private const val AZAMI_US = 10 * 60 * 1_000_000L

private fun adiBul(ctx: Context, uri: Uri): String =
    runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty()

/** Önizleme için görseli küçültülmüş yükler (en uzun kenar 1280 pikseli geçmez). */
private fun gorselYukle(ctx: Context, uri: Uri): ImageBitmap? = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
    var k = 1
    while (max(o.outWidth, o.outHeight) / k > 1280) k *= 2
    val g = BitmapFactory.Options().apply { inSampleSize = k }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, g) }?.asImageBitmap()
}.getOrNull()

/**
 * Video Klip Stüdyosu (CapCut / InShot tarzı). Üstte canlı önizleme sahnesi: arka plan videosu/görseli oynar,
 * istenirse üzerine serbestçe taşınıp boyutlandırılan Audio Spectrum katmanı eklenir. Altında zaman çizelgesi ve
 * 4 sekmeli sade dock (Medya, Spektrum, Yerleşim, Format) bulunur. "Dışa Aktar" önizlemedeki görüntüyü seçilen
 * çözünürlükte MP4 olarak galeriye yazar. Tüm renkler MaterialTheme / LocalTon'dan gelir.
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
    val palet = listOf(cs.primary, Color(0xFF00E5FF), Color(0xFFFF2DAA), Color(0xFFFFE600), Color(0xFFFF8A00), Color.White)

    var muzik by remember { mutableStateOf(ilk.uri) }
    var muzikAd by remember { mutableStateOf(ilk.baslik) }
    var arka by remember { mutableStateOf<Uri?>(null) }
    var arkaAd by remember { mutableStateOf<String?>(null) }
    var arkaTur by remember { mutableStateOf(StudyoArka.DUZ) }
    var duzRenkNo by remember { mutableIntStateOf(0) }
    var kalite by remember { mutableStateOf(SpektrumKalite.HD) }
    var bicim by remember { mutableStateOf(SpektrumBicim.DIKEY) }
    var ayar by remember { mutableStateOf(SpektrumAyar()) }
    var sekme by remember { mutableIntStateOf(0) }
    var sarkiListesi by remember { mutableStateOf(false) }
    var disaAktarAcik by remember { mutableStateOf(false) }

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
    val videoSec = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { arka = u; arkaAd = adiBul(ctx, u); arkaTur = StudyoArka.VIDEO }
    }
    val gorselSec = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { arka = u; arkaAd = adiBul(ctx, u); arkaTur = StudyoArka.GORSEL }
    }

    // --- Müzik oynatıcısı (uygulamanın ana çaları duraklatılır) ---
    val oynatici = remember { ExoPlayer.Builder(ctx).build().apply { playWhenReady = false } }
    // --- Arka plan videosu: sessiz, kendi süresinde döner (dışa aktarmadaki döngüyle aynı) ---
    val videoOyn = remember {
        ExoPlayer.Builder(ctx).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = false
        }
    }
    LaunchedEffect(Unit) { model.duraklat() }
    LaunchedEffect(muzik) {
        oynatici.setMediaItem(MediaItem.fromUri(muzik))
        oynatici.prepare()
        konum = 0L
        videoOyn.seekTo(0)
    }
    DisposableEffect(oynatici) {
        val dinleyici = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { oynuyor = isPlaying }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY && oynatici.duration != C.TIME_UNSET) sure = oynatici.duration.coerceAtLeast(1L)
                if (state == Player.STATE_ENDED) { oynatici.seekTo(0); oynatici.pause(); konum = 0L; videoOyn.seekTo(0) }
            }
        }
        oynatici.addListener(dinleyici)
        onDispose { oynatici.removeListener(dinleyici); oynatici.release(); videoOyn.release() }
    }
    // Çalarken her karede konumu oku; durunca kare üretme
    LaunchedEffect(oynatici) {
        while (true) {
            if (oynuyor) { withFrameNanos { }; konum = oynatici.currentPosition } else delay(100)
        }
    }

    /** Arka plan videosunu müzik konumuna eşler (video müzikten kısaysa başa sarmış gibi). */
    fun videoyuEsle(ms: Long) {
        val d = videoOyn.duration
        if (d != C.TIME_UNSET && d > 0) videoOyn.seekTo(ms % d) else videoOyn.seekTo(0)
    }
    fun git(ms: Long) { oynatici.seekTo(ms); konum = ms; if (arkaTur == StudyoArka.VIDEO) videoyuEsle(ms) }

    // Arka plan videosu seçilince / kaldırılınca oynatıcıyı hazırla
    LaunchedEffect(arka, arkaTur) {
        val u = arka
        if (arkaTur == StudyoArka.VIDEO && u != null) {
            videoOyn.setMediaItem(MediaItem.fromUri(u))
            videoOyn.prepare()
            videoyuEsle(konum)
        } else {
            videoOyn.stop()
            videoOyn.clearMediaItems()
        }
    }
    // Müzikle birlikte oynat / duraklat
    LaunchedEffect(oynuyor, arkaTur) {
        if (arkaTur == StudyoArka.VIDEO) {
            if (oynuyor) videoyuEsle(konum)
            videoOyn.playWhenReady = oynuyor
        } else {
            videoOyn.playWhenReady = false
        }
    }

    // --- Müzik analizi: şarkı değişince yeniden ---
    LaunchedEffect(muzik) {
        spektrum = null
        analiz = 0f
        spektrum = spektrumCikar(ctx, muzik, AZAMI_US) { analiz = it }
    }

    val arkaResim by produceState<ImageBitmap?>(null, arka, arkaTur) {
        val u = arka
        value = if (u == null || arkaTur != StudyoArka.GORSEL) null else withContext(Dispatchers.IO) { gorselYukle(ctx, u) }
    }
    val oran = bicim.oran(9f / 16f)
    val renk = palet[ayar.renkNo.coerceIn(0, palet.lastIndex)].toArgb()
    val duzRenk = DuzRenkler.getOrNull(duzRenkNo)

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
        val video = arkaTur == StudyoArka.VIDEO
        val duz = arkaTur == StudyoArka.DUZ || a == null
        val renkSon = renk
        val ayarSon = ayar
        val biciSon = bicim
        val kaliteSon = kalite
        val duzSon = duzRenk
        gorev = kapsam.launch {
            val hazir = withContext(Dispatchers.IO) {
                if (!duz && a != null) arkaBilgisi(ctx, a, video)?.let { a to it }
                else if (duzSon != null) gradyanArka(ctx, duzSon.toArgb(), duzSon.toArgb())
                else gradyanArka(ctx, ton.toArgb(), altTon(ton).toArgb())
            }
            if (hazir == null) {
                kaydediliyor = false
                Toast.makeText(ctx, ctx.getString(R.string.sv_hata), Toast.LENGTH_LONG).show()
                return@launch
            }
            val ok = spektrumVideoUret(ctx, muzik, hazir.first, hazir.second, kaliteSon, biciSon, renkSon, ayarSon, sp) { ilerleme = it }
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
        onDismissRequest = { if (!kaydediliyor && !sarkiListesi && !disaAktarAcik) kapat() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)
    ) {
        // Dialog'da Compose inset'leri bazı cihazlarda (MIUI vb.) eksik gelir; alt boşlukta gerçek pencere değeri de okunur.
        val yogunluk = LocalDensity.current
        val aktivite = remember(ctx) {
            var c: Context? = ctx
            while (c is ContextWrapper && c !is Activity) c = c.baseContext
            c as? Activity
        }
        val kokAlt = aktivite?.window?.decorView?.let { ViewCompat.getRootWindowInsets(it) }
            ?.let { i ->
                maxOf(
                    i.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom,
                    i.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom
                )
            } ?: 0
        val ekAlt = with(yogunluk) {
            (kokAlt - WindowInsets.navigationBars.getBottom(this)).coerceAtLeast(0).toDp()
        }

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(zemin)
                .drawBehind {
                    drawRect(Brush.verticalGradient(listOf(ton, altTon(ton))))
                    yuvarlaklar(ton)
                },
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.statusBars,
            bottomBar = {
                // Sabit 4 sekmeli dock: sistem tuşlarının her zaman üstünde
                StudyoSekmeler(
                    sekme, { sekme = it },
                    Modifier
                        .padding(horizontal = 16.dp)
                        .navigationBarsPadding()
                        .padding(bottom = ekAlt)
                )
            }
        ) { ic ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(ic)
                    .padding(horizontal = 16.dp)
            ) {
                // 1) Üst bar (kompakt, en çok 52dp): geri · başlık · Dışa Aktar
                Row(
                    Modifier.fillMaxWidth().height(52.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SimgeDugme(Ikon.Geri, { if (!kaydediliyor) kapat() }, yazi)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.vk_baslik),
                        color = yazi, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    DisaAktarDugme(stringResource(R.string.vk_disa_aktar)) {
                        if (!kaydediliyor) { oynatici.pause(); disaAktarAcik = true }
                    }
                }

                // 2) Orta önizleme sahnesi: kalan tüm alanı alır, dikey boşluk yok
                StudyoOnizleme(
                    oran = oran,
                    ayar = ayar,
                    degistir = { ayar = it },
                    spektrum = spektrum,
                    analiz = analiz,
                    konumMs = { konum },
                    arkaTur = arkaTur,
                    arkaResim = arkaResim,
                    duzRenk = duzRenk,
                    ton = ton,
                    videoOynatici = videoOyn,
                    renk = renk,
                    modifier = Modifier.weight(1f)
                )

                // 3) Zaman çizelgesi: tek ince satır (40dp), önizlemenin hemen altında
                Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(vurgu).clickable {
                            if (oynuyor) oynatici.pause() else oynatici.play()
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(if (oynuyor) Ikon.Duraklat else Ikon.Oynat, null, tint = cs.onPrimary, modifier = Modifier.size(22.dp))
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

                Spacer(Modifier.height(6.dp))

                // 4) Ayar kartı: ferah, içeriğe göre yükselir (en çok 230dp, sonra kayar)
                StudyoPanel {
                    when (sekme) {
                        0 -> MedyaPaneli(
                            muzikAd = muzikAd,
                            sarkiSec = { sarkiListesi = true },
                            arkaTur = arkaTur,
                            arkaAd = arkaAd,
                            videoSec = { videoSec.launch(arrayOf("video/*")) },
                            gorselSec = { gorselSec.launch(arrayOf("image/*")) },
                            duzSec = { arka = null; arkaAd = null; arkaTur = StudyoArka.DUZ },
                            duzRenkNo = duzRenkNo,
                            duzRenkDegis = { duzRenkNo = it },
                            ton = ton,
                            karartma = ayar.karartmaYon != 0,
                            karartmaDegis = { acik ->
                                ayar = if (acik) ayar.copy(karartmaYon = Karartma.KENAR or Karartma.ALT, karartma = 0.65f, karartmaAlan = 0.55f)
                                else ayar.copy(karartmaYon = 0)
                            },
                            ritim = ayar.ritim > 0f,
                            ritimDegis = { acik -> ayar = ayar.copy(ritim = if (acik) 0.4f else 0f) },
                            uzunMuzik = sure > AZAMI_US / 1000
                        )
                        1 -> SpektrumPaneli(ayar, palet) { ayar = it }
                        2 -> YerlesimPaneli(oran) { s -> ayar = ayar.yerlestir(s, oran) }
                        else -> FormatPaneli(bicim, { bicim = it }, kalite, { kalite = it })
                    }
                }

                // Kart ile dock arasında net 8dp
                Spacer(Modifier.height(8.dp))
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

    // 5) Dışa aktarma penceresi
    if (disaAktarAcik) {
        val ozet = stringResource(
            if (ayar.acik) R.string.vk_ozet_spektrumlu else R.string.vk_ozet_sade, kalite.etiket
        )
        val arkaEtiket = when (arkaTur) {
            StudyoArka.VIDEO -> stringResource(R.string.vk_arka_video) + (arkaAd?.let { " · $it" } ?: "")
            StudyoArka.GORSEL -> stringResource(R.string.vk_arka_gorsel) + (arkaAd?.let { " · $it" } ?: "")
            StudyoArka.DUZ -> stringResource(R.string.vk_arka_duz)
        }
        val stilEtiket = stringResource(
            when (ayar.stil) {
                SpektrumStil.KLASIK -> R.string.vk_stil_klasik
                SpektrumStil.NEON_DALGA -> R.string.vk_stil_neon
                SpektrumStil.HALKA -> R.string.vk_stil_halka
                SpektrumStil.AYNA -> R.string.vk_stil_ayna
            }
        )
        val ayrintilar = buildList {
            add(stringResource(R.string.vk_det_muzik) to muzikAd)
            add(stringResource(R.string.vk_det_arka) to arkaEtiket)
            if (ayar.acik) add(stringResource(R.string.vk_det_stil) to stilEtiket)
            add(
                stringResource(R.string.vk_det_oran) to
                    stringResource(if (bicim == SpektrumBicim.YATAY) R.string.vk_yatay_oran else R.string.vk_dikey)
            )
            add(stringResource(R.string.vk_det_cozunurluk) to kalite.etiket)
        }
        StudyoDisaAktar(
            ozet = ozet,
            ayrintilar = ayrintilar,
            kaydediliyor = kaydediliyor,
            ilerleme = ilerleme,
            basla = { kaydet() },
            iptal = {
                gorev?.cancel()
                gorev = null
                kaydediliyor = false
            },
            kapat = { disaAktarAcik = false }
        )
    }
}

/** Üst çubuktaki parlak yeşil "Dışa Aktar" düğmesi (uygulamanın kalın yüzey stiliyle). */
@Composable
private fun DisaAktarDugme(yazi: String, tikla: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.padding(bottom = 3.dp)) {
        Box(
            Modifier
                .kalinYuzey({ cs.primary }, 50.dp, 3.dp)
                .clickable(onClick = tikla)
                .padding(horizontal = 18.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(yazi, color = cs.onPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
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
