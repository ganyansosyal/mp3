package com.ganyansosyal.mp3

import android.graphics.Bitmap
import coil.imageLoader
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.zIndex
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.isActive
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------- Ana iskelet ----------

@Composable
fun Ana(model: Mp3Model, izinIste: () -> Unit) {
    var sekme by remember { mutableIntStateOf(0) }
    var acikListe by remember { mutableStateOf<String?>(null) }
    var acikKlasor by remember { mutableStateOf<String?>(null) }
    var tamEkran by remember { mutableStateOf(false) }
    // Müziklerim ve Favoriler kaydırma yerleri sekme değişince korunur
    val muzikListeDurumu = androidx.compose.foundation.lazy.rememberLazyListState()
    val favoriListeDurumu = androidx.compose.foundation.lazy.rememberLazyListState()
    // İlk kapaklar uygulama açılırken hazırlanır: sekmeye girince boş kutu yerine hazır görünür
    val onYukleBaglam = LocalContext.current
    LaunchedEffect(model.sarkilar) {
        withContext(Dispatchers.IO) {
            model.sarkilar.take(20).forEach { s ->
                if (OzelKapak.varMi(s.id)) OzelKapak.kucuk(onYukleBaglam, s.id) else KapakOnbellek.al(onYukleBaglam, s.albumId)
            }
        }
    }
    // Isınma: player görünmezken (neredeyse sıfır alfa) bir kez çizilir; ilk çizim maliyeti açılış anına binmez.
    var oynaticiIsin by remember { mutableStateOf(true) }
    val calanIdIsin = model.calanId
    LaunchedEffect(calanIdIsin) {
        oynaticiIsin = true
        delay(250)
        oynaticiIsin = false
    }
    // Mini kapak ile büyük kapağın ekrandaki konumları (ortak geçiş için)
    // 0 = mini oynatıcı, 1 = tam oynatıcı. Süre/eğri oynatıcı geçişiyle aynı.
    val kapakGecis = animateFloatAsState(
        if (tamEkran) 1f else 0f,
        // Açılış: 240 ms alttan kayma. Kapanış: 200 ms yerinde buzlu solma.
        if (tamEkran) tween(240, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f))
        else tween(200, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "kapakGecis"
    )
    var oynatilanVideo by remember { mutableStateOf<Int?>(null) }
    var kirpilanVideo by remember { mutableStateOf<Video?>(null) }
    var kirpilanSarki by remember { mutableStateOf<Sarki?>(null) }
    var eklenecek by remember { mutableStateOf<Sarki?>(null) }
    var menuUyku by remember { mutableStateOf(false) }
    var menuWifi by remember { mutableStateOf(false) }
    var menuGuc by remember { mutableStateOf(false) }
    var ekoAcik by remember { mutableStateOf(false) }
    val favSayi = remember(model.sarkilar, model.favoriler) { model.sarkilar.count { it.id in model.favoriler } }
    val cekmece = rememberDrawerState(DrawerValue.Closed)
    val baglam = LocalContext.current
    // TEK renk kaynağı: seçili sabit tema. LocalTon ile tüm ekranlara (arka plan, kartlar,
    // mini/tam oynatıcı, menü, diyalog) dağıtılır. Renk yalnızca kullanıcı tema seçince değişir.
    remember { SabitTema.yukle(baglam) }
    val hedefTon = SabitTema.ton
    val tonDurum = animateColorAsState(hedefTon, tween(250, easing = FastOutSlowInEasing), label = "ustRenk")
    val ustRenk by tonDurum
    val tonGetir: () -> Color = remember(tonDurum) { { tonDurum.value } }
    val kapsam = rememberCoroutineScope()

    LaunchedEffect(model.caliyor, tamEkran) {
        // Açılış animasyonu bitene kadar bekle: ağır iş animasyon karesine binmesin
        if (tamEkran) delay(500)
        model.konumuYenile()
        while (model.caliyor) {
            delay(if (tamEkran) 500 else 1000)
            model.konumuYenile()
        }
    }
    BackHandler(enabled = tamEkran) { tamEkran = false }
    BackHandler(enabled = !tamEkran && cekmece.isOpen) { kapsam.launch { cekmece.close() } }
    BackHandler(enabled = !tamEkran && !ekoAcik && sekme == 6) { sekme = 0 }
    BackHandler(enabled = !tamEkran && !ekoAcik && sekme == 8) { sekme = 2 }
    BackHandler(enabled = !tamEkran && sekme == 2 && acikListe != null) { acikListe = null }
    BackHandler(enabled = !tamEkran && sekme == 5 && acikKlasor != null) { acikKlasor = null }
    // Mix ve Klasörler Listelerim'in içinde: geri tuşu oraya döner
    BackHandler(enabled = !tamEkran && !ekoAcik && (sekme == 4 || sekme == 7 || (sekme == 5 && acikKlasor == null))) { sekme = 2 }
    BackHandler(enabled = !tamEkran && !ekoAcik && sekme == 9) { sekme = 2 }
    BackHandler(enabled = ekoAcik) { ekoAcik = false }
    // Birleştirme bitince "Video Mix" açılır; video izlenirken ya da kırpılırken beklenir
    LaunchedEffect(VideoBirlestirDurum.yeniMix, oynatilanVideo, kirpilanVideo) {
        if (VideoBirlestirDurum.yeniMix && oynatilanVideo == null && kirpilanVideo == null) {
            VideoBirlestirDurum.yeniMix = false
            model.videoTara()
            acikListe = null
            acikKlasor = null
            sekme = 9
        }
    }

    DisposableEffect(model) {
        WifiAktarim.listeyiYenile = { model.tara() }
        onDispose { WifiAktarim.listeyiYenile = null }
    }
    CompositionLocalProvider(LocalTon provides tonGetir) {
    ModalNavigationDrawer(
        drawerState = cekmece,
        // Menü sadece hamburgere dokununca açılır; açıkken kaydırıp kapatılabilir
        gesturesEnabled = cekmece.isOpen && !tamEkran && !ekoAcik,
        drawerContent = {
            MenuPaneli(
                ustRenk = { ustRenk },
                // Menü kayarken penguen dansı durur: açılış/kapanış kare atlamasın
                dans = model.caliyor && !cekmece.isAnimationRunning,
                gucYuzde = model.guclendirme,
                eko = { kapsam.launch { cekmece.close() }; ekoAcik = true },
                guc = { kapsam.launch { cekmece.close() }; menuGuc = true },
                uyku = { kapsam.launch { cekmece.close() }; menuUyku = true },
                wifi = { kapsam.launch { cekmece.close() }; menuWifi = true }
            )
        }
    ) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Zemin)
            .tonZemini { ustRenk }
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                UstBar(sekme, favSayi, model.caliyor, { kapsam.launch { cekmece.open() } }, { sekme = 6 }) {
                    sekme = it
                    acikListe = null
                    acikKlasor = null
                }
            },
            bottomBar = {
                if (model.calan != null) {
                    // Mini oynatıcı sabit kalır; tam oynatıcı üstüne kayar (tek animasyon, parça parça değil)
                    Box {
                        MiniOynatici(model) { tamEkran = true }
                    }
                }
            }
        ) { bosluk ->
            Box(
                Modifier
                    .padding(bosluk)
                    .then(if (model.calan == null) Modifier.navigationBarsPadding() else Modifier)
                    .fillMaxSize()
                    .graphicsLayer() // liste kendi çizim katmanında önbelleklenir
            ) {
                // Sekme değişimi animasyonsuz: anında geçer
                when (sekme) {
                    0 -> MuzikEkrani(model, false, izinIste, { eklenecek = it }, { kirpilanSarki = it }, mixHazir = { sekme = 4 }, listeDurumu = muzikListeDurumu)
                    1 -> MuzikEkrani(model, true, izinIste, { eklenecek = it }, { kirpilanSarki = it }, mixHazir = { sekme = 4 }, listeDurumu = favoriListeDurumu)
                    4 -> Column {
                        GeriBaslik(stringResource(R.string.sekme_mix)) { sekme = 2 }
                        Box(Modifier.weight(1f)) {
                            MuzikEkrani(model, false, izinIste, { eklenecek = it }, { kirpilanSarki = it }, mix = true)
                        }
                    }
                    7 -> Column {
                        GeriBaslik(stringResource(R.string.sekme_kesme)) { sekme = 2 }
                        Box(Modifier.weight(1f)) {
                            MuzikEkrani(model, false, izinIste, { eklenecek = it }, { kirpilanSarki = it }, kesme = true)
                        }
                    }
                    5 -> Column {
                        if (acikKlasor == null) GeriBaslik(stringResource(R.string.sekme_klasor)) { sekme = 2 }
                        Box(Modifier.weight(1f)) { KlasorEkrani(model, acikKlasor) { acikKlasor = it } }
                    }
                    2 -> ListeEkrani(model, acikListe, mixAc = { sekme = 4 }, klasorAc = { sekme = 5 }, kesmeAc = { sekme = 7 }, gizliAc = { sekme = 8 }, videoMixAc = { sekme = 9 }) { acikListe = it }
                    8 -> GizliEkrani(model) { sekme = 2 }
                    6 -> AramaSayfasi(model)
                    9 -> Column {
                        GeriBaslik(VIDEO_MIX_KLASOR) { sekme = 2 }
                        Box(Modifier.weight(1f)) {
                            VideoEkrani(model, izinIste, { i -> kirpilanVideo = model.videolar.filter { it.mix }.getOrNull(i) }, mix = true) { i ->
                                model.duraklat()
                                oynatilanVideo = i
                            }
                        }
                    }
                    else -> VideoEkrani(model, izinIste, { i -> kirpilanVideo = model.videolar.filter { !it.mix }.getOrNull(i) }) { i ->
                        model.duraklat()
                        oynatilanVideo = i
                    }
                }
            }
        }
        // Layered Dim: önce alttaki ekran hafifçe kararır (scrim player'dan önce tamamlanır), sonra player kayar
        // Kendi katmanında (graphicsLayer): animasyon sırasında yalnızca katman alfası değişir, arkadaki liste yeniden kaydedilmez
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = kapakGecis.value * 0.30f }
                .background(Color.Black)
        )
        // Açılış: alttan yukarı kayar. Kapanış: aynı yoldan aşağı iner.
        // Oynatıcı şarkı varken hep hazır durur (açılırken sıfırdan kurulmaz); kapalıyken ekran dışında ve görünmez
        if (model.calan != null) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val g = kapakGecis.value
                    val ters = 1f - g
                    if (g <= 0f) {
                        renderEffect = null
                        if (oynaticiIsin) {
                            // Isınma karesi: ekranda ama göz görmez (%1); GPU kapak, gradyan ve yazıları hazırlar
                            translationY = 0f
                            alpha = 0.01f
                        } else {
                            translationY = size.height
                            alpha = 0f
                        }
                    } else if (tamEkran) {
                        // Açılış: sadece alttan kayma, opak, blur yok
                        translationY = size.height * ters
                        alpha = 1f
                        renderEffect = null
                    } else {
                        // Kapanış: yerinde kalır, hafif bulanıklaşıp solar (kayma yok).
                        // Android 12 altında blur yok, sade solma.
                        translationY = 0f
                        alpha = g
                        if (android.os.Build.VERSION.SDK_INT >= 31 && ters > 0.01f) {
                            val r = 12f * ters
                            renderEffect = androidx.compose.ui.graphics.BlurEffect(r, r)
                        } else renderEffect = null
                    }
                }
            ) {
                TamOynatici(model, { ekoAcik = true }) { tamEkran = false }
            }
        }
        FavoriBildirim(
            model.favoriMesaj, model.favoriMesajSayac,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp)
        )
        oynatilanVideo?.let { i ->
            val izlenen = model.videolar.filter { it.mix == (sekme == 9) }
            VideoOynatici(izlenen, i, { s ->
                kirpilanVideo = izlenen.getOrNull(s)
                oynatilanVideo = null
            }) { oynatilanVideo = null }
        }
        kirpilanVideo?.let { v -> VideoDuzenleyiciSayfasi(v, { model.videoTara() }) { kirpilanVideo = null } }
        kirpilanSarki?.let { s -> SesDuzenleyiciSayfasi(model, s, kesmeAc = { sekme = 7 }) { kirpilanSarki = null } }
        VideoYapDurum.acik?.let { s -> VideoYapSayfasi(s, { model.videoTara() }) { VideoYapDurum.acik = null } }
        if (ekoAcik) EkolayzerEkrani({ ustRenk }) { ekoAcik = false }
        eklenecek?.let { s -> ListeSecDialog(model, s) { eklenecek = null } }
        if (menuUyku) UykuDialog { menuUyku = false }
        if (menuWifi) WifiAktarimDialogu { menuWifi = false }
        if (menuGuc) GuclendirDialog(model) { menuGuc = false }
    }
    }
    }
}

@Composable
fun UstBar(secili: Int, favSayi: Int, dans: Boolean, menuAc: () -> Unit, aramaAc: () -> Unit, sec: (Int) -> Unit) {
    val ton = LocalTon.current
    Column(Modifier.statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SimgeDugme(Ikon.Menu, menuAc, kutu = 40.dp, boyut = 24.dp)
            Spacer(Modifier.width(4.dp))
            Penguen(36.dp, dans)
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.app_name),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.weight(1f)
            )
            // Büyüteç internette arar; Müziklerim ve Mix kendi arama kutusunu kullanır
            if (secili == 0) {
                Box(Modifier.size(36.dp).kalinYuzey({ yuzeyZemin(ton()) }, 18.dp, 3.dp)) {
                    SimgeDugme(Ikon.Ara, aramaAc, Color.White, kutu = 36.dp, boyut = 20.dp)
                }
            }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Hap(stringResource(R.string.sekme_kesfet), secili == 6) { sec(6) }
            Hap(stringResource(R.string.sekme_muzik), secili == 0) { sec(0) }
            Hap(
                stringResource(R.string.sekme_favori) + if (favSayi > 0) " $favSayi" else "",
                secili == 1
            ) { sec(1) }
            Hap(stringResource(R.string.sekme_liste), secili == 2 || secili == 4 || secili == 5 || secili == 7 || secili == 8 || secili == 9) { sec(2) }
            Hap(stringResource(R.string.sekme_video), secili == 3) { sec(3) }
        }
    }
}

@Composable
fun Hap(yazi: String, secili: Boolean, tikla: () -> Unit) {
    val ton = LocalTon.current
    Box(
        Modifier
            .kalinYuzey({ if (secili) Vurgu else yuzeyZemin(ton()) }, 50.dp, 3.dp)
            .clickable(onClick = tikla)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            yazi,
            color = if (secili) Color.Black else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

// ---------- Ortak parçalar ----------

/** Çalan şarkının albüm kapağı; internetten çalan parçada YouTube kapağı. */
@Composable
fun CalanKapak(model: Mp3Model, s: Sarki, modifier: Modifier, koseler: Dp = 6.dp, buyuk: Boolean = false) {
    val akisUrl = if (s.id == -2L) model.akisParca?.kapak else null
    if (akisUrl != null) {
        coil.compose.AsyncImage(
            model = akisUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(RoundedCornerShape(koseler)).background(Yuzey)
        )
        return
    }
    if (!buyuk) {
        Kapak(s.albumId, modifier, koseler, s.id)
        return
    }
    val context = LocalContext.current
    val surum = OzelKapak.surum
    val ozelMi = OzelKapak.varMi(s.id)
    val ozel by produceState<Bitmap?>(if (ozelMi) OzelKapak.hazir(s.id) else null, s.id, surum, ozelMi) {
        value = if (ozelMi) withContext(Dispatchers.IO) { OzelKapak.oku(context, s.id) } else null
    }
    val gorsel = remember(ozel) { ozel?.asImageBitmap() }
    if (ozelMi && gorsel != null) {
        Box(modifier.clip(RoundedCornerShape(koseler))) {
            Image(
                bitmap = gorsel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    } else {
        Kapak(s.albumId, modifier, koseler, bulanik = true)
    }
}

/** Listelerde kullanıcının seçtiği kapağın küçük kopyası. */
@Composable
private fun OzelKucuk(sarkiId: Long, modifier: Modifier, koseler: Dp) {
    val context = LocalContext.current
    val surum = OzelKapak.surum
    val bitmap by produceState<Bitmap?>(OzelKapak.kucukHazir(sarkiId), sarkiId, surum) {
        value = withContext(Dispatchers.IO) { OzelKapak.kucuk(context, sarkiId) }
    }
    val gorsel = remember(bitmap) { bitmap?.asImageBitmap() }
    Box(modifier.clip(RoundedCornerShape(koseler)).background(Yuzey)) {
        if (gorsel != null) {
            Image(
                bitmap = gorsel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun KapakDugmesi(simge: ImageVector, tikla: () -> Unit) {
    Box(
        Modifier.size(32.dp).clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.38f))
            .border(1.dp, Color.White.copy(alpha = 0.75f), CircleShape)
            .clickable(onClick = tikla),
        contentAlignment = Alignment.Center
    ) {
        Icon(simge, null, tint = Color.White, modifier = Modifier.size(16.dp))
    }
}

@Composable
fun Kapak(albumId: Long, modifier: Modifier, koseler: Dp = 6.dp, sarkiId: Long = -1L, bulanik: Boolean = false) {
    if (sarkiId >= 0 && OzelKapak.varMi(sarkiId)) {
        OzelKucuk(sarkiId, modifier, koseler)
        return
    }
    val context = LocalContext.current
    val ilk = remember(albumId) { KapakOnbellek.hazir(albumId) }
    // Arama bitmeden maskot gösterilmesin (yüklenirken kapak yerine maskot yanıp sönmesin)
    // Kapağın olmadığı daha önce anlaşıldıysa maskot ilk karede hazır çizilir (oynatıcı açılıp kapanırken boş kare/zıplama olmasın)
    var arandi by remember(albumId) { mutableStateOf(ilk != null || KapakOnbellek.yokMu(albumId)) }
    val bitmap by produceState<Bitmap?>(initialValue = ilk, albumId) {
        var b = KapakOnbellek.hazir(albumId)
        var deneme = 0
        // Başka iş parçacığı aynı kapağı çözerken al() null dönebilir: yok işaretlenene kadar (en fazla ~6 sn) tekrar dene
        while (b == null && deneme < 240) {
            b = withContext(Dispatchers.IO) { KapakOnbellek.al(context, albumId) }
            if (b != null || KapakOnbellek.yokMu(albumId)) break
            delay(25); deneme++ // başka parça çözüyorsa kısa aralıkla tekrar bak: kapak 100 ms geç gelmesin
        }
        value = b
        arandi = true
    }
    val gorsel = remember(bitmap) { bitmap?.asImageBitmap() }
    // Büyük kapak: resmin içindeki siyah bantlar kesilir, sonra kare kutuya ortadan sığdırılır
    val bulanikGorsel by produceState<BulanikKapak?>(if (bulanik) BulanikOnbellek.al(albumId) else null, bitmap, bulanik) {
        val b = bitmap
        value = if (bulanik && b != null) withContext(Dispatchers.Default) { BulanikOnbellek.hazirla(albumId, b) } else null
    }
    Box(
        modifier.clip(RoundedCornerShape(koseler)).background(Yuzey),
        contentAlignment = Alignment.Center
    ) {
        if (gorsel != null && bulanik) {
            // Siyah bantları kesilmiş kapak, kareyi tamamen doldurur (ortadan kırpılır)
            val bk = bulanikGorsel
            if (bk != null) {
                Image(
                    bitmap = bk.on,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else if (gorsel != null) {
            Image(
                bitmap = gorsel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (arandi) {
            // Kapak yok: müzik işareti (kullanıcı istediği zaman özel kapak ekleyip değiştirebilir)
            Icon(Ikon.Nota, null, tint = Soluk.copy(alpha = 0.7f), modifier = Modifier.fillMaxSize(0.5f))
        }
    }
}

@Composable
fun SimgeDugme(
    simge: ImageVector,
    tikla: () -> Unit,
    renk: Color = Color.White,
    kutu: Dp = 44.dp,
    boyut: Dp = 24.dp
) {
    Box(
        Modifier.size(kutu).clip(CircleShape).clickable(onClick = tikla),
        contentAlignment = Alignment.Center
    ) {
        Icon(simge, null, tint = renk, modifier = Modifier.size(boyut))
    }
}

/** Yazının sağ ucunu yumuşakça siler (uzun başlık "..." yerine solar). */
fun Modifier.sagaSol(): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.horizontalGradient(0.85f to Color.Black, 1f to Color.Transparent),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
        )
    }

/** Kapağın altına oturan süre rozeti (kart yüksekliğini büyütmez). */
@Composable
fun SureRozeti(ms: Long, modifier: Modifier = Modifier) {
    if (ms <= 0) return
    // Yazı boyutu telefonun yazı ölçeğinden etkilenmesin (büyük yazı ayarında rozet şişmesin)
    val yogunluk = androidx.compose.ui.platform.LocalDensity.current
    val yaziBoyu = with(yogunluk) { 11.dp.toSp() }
    val satirBoyu = with(yogunluk) { 12.dp.toSp() }
    // Kapağın alt kenarına oturan sekme: sadece üst köşeler yuvarlak, rakam tam dipte
    Box(
        modifier
            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp))
            .padding(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 0.dp)
    ) {
        Text(
            sureYaz(ms),
            color = Color.White,
            fontSize = yaziBoyu,
            lineHeight = satirBoyu,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.offset(y = 1.dp)
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SarkiSatiri(
    s: Sarki,
    calan: Boolean,
    caliyor: Boolean,
    ayirac: Boolean,
    tikla: () -> Unit,
    // -1: seçim modu kapalı, 0: modda ama seçili değil, 1..: seçili (birleştirme sırası)
    secimSirasi: Int = -1,
    modifier: Modifier = Modifier,
    ek: @Composable () -> Unit
) {
    // Kalın kart: dolu yuvarlak zemin + altında koyu kalınlık şeridi (gerçek gölge yok, yük yok).
    // Zemin kapak tonuna boyalı; şarkı değişince tüm kartlar birlikte yumuşakça renk değiştirir.
    // Kapak kartın içinde, kenarlardan boşluklu yuvarlak kutuda; çalan şarkıda kartın solunda yeşil şerit.
    // Sanatçı bilgisi yoksa "Sanatçı - Şarkı" biçimindeki addan ayrılır
    val bilinmiyor = s.sanatci.isBlank() || s.sanatci == "<unknown>"
    val ayrik = bilinmiyor && s.baslik.contains(" - ")
    val ad = if (ayrik) s.baslik.substringAfter(" - ") else s.baslik
    val sanatci = if (ayrik) s.baslik.substringBefore(" - ") else if (bilinmiyor) "" else s.sanatci
    val altYazi = if (sanatci.isEmpty()) sureYaz(s.sure) else "$sanatci · ${sureYaz(s.sure)}"
    // Kartsız satır: kapak, ad ve bilgi; şarkılar arasında yazıdan başlayan ince çizgi.
    // Çalan şarkıda ad yeşil olur, bilgi satırının başında küçük ekolayzer görünür.
    Row(
        modifier
            .fillMaxWidth()
            .background(if (secimSirasi > 0) Color.White.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = tikla)
            .height(86.dp)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (secimSirasi >= 0) {
            SecimRozeti(secimSirasi)
            Spacer(Modifier.width(10.dp))
        }
        Kapak(s.albumId, Modifier.size(72.dp), 24.dp, s.id)
        Spacer(Modifier.width(14.dp))
        Row(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .drawBehind {
                    if (ayirac) drawLine(
                        Color.White.copy(alpha = 0.10f),
                        androidx.compose.ui.geometry.Offset(0f, 0f),
                        androidx.compose.ui.geometry.Offset(size.width, 0f),
                        1.dp.toPx()
                    )
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                // Tek satır: çalan şarkının adı kayar, diğerlerinin sonu solar
                Text(
                    ad,
                    color = if (calan) Vurgu else Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = if (calan) Modifier.fillMaxWidth().sagaSol().basicMarquee(iterations = Int.MAX_VALUE) else Modifier.fillMaxWidth().sagaSol()
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (calan) {
                        MiniEkolayzer(caliyor)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(altYazi, color = Soluk, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            ek()
        }
    }
}

/** Üç çubuk: çalarken hareket eder, duraklatınca sabit durur. */
@Composable
private fun MiniEkolayzer(oynuyor: Boolean) {
    val faz = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(oynuyor) {
        while (oynuyor) {
            faz.snapTo(0f)
            faz.animateTo(1f, androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.LinearEasing))
        }
    }
    androidx.compose.foundation.Canvas(Modifier.size(13.dp)) {
        val en = 3.dp.toPx()
        for (i in 0..2) {
            val dalga = kotlin.math.sin((faz.value + i / 3f) * 2f * Math.PI.toFloat())
            val boy = size.height * (0.65f + 0.35f * dalga)
            drawRect(
                Vurgu,
                androidx.compose.ui.geometry.Offset(i * (en + 2.dp.toPx()), size.height - boy),
                androidx.compose.ui.geometry.Size(en, boy)
            )
        }
    }
}

/** "N şarkı" + karıştır + büyük yeşil oynat düğmesi (Spotify çalma listesi başlığı gibi). */
@Composable
fun OynatSatiri(
    model: Mp3Model,
    liste: List<Sarki>,
    // Verilirse "N şarkı" yerine telefondaki şarkılar içinde arama kutusu gösterilir
    yerelAra: String? = null,
    yerelDegis: ((String) -> Unit)? = null,
    toplam: Int = liste.size
) {
    val buListedeCaliyor by remember(liste) { derivedStateOf { liste.any { it.id == model.calanId } } }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (yerelAra != null && yerelDegis != null) {
            val ton = LocalTon.current
            Row(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .kalinYuzey({ yuzeyZemin(ton()) }, 20.dp, 3.dp)
                    .padding(start = 12.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Ikon.Ara, null, tint = Soluk, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (yerelAra.isEmpty()) {
                        Text(stringResource(R.string.yerel_ara, toplam), color = Soluk, fontSize = 14.sp, maxLines = 1)
                    }
                    BasicTextField(
                        value = yerelAra,
                        onValueChange = yerelDegis,
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                        cursorBrush = SolidColor(Vurgu),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (yerelAra.isNotEmpty()) {
                    SimgeDugme(Ikon.Kapat, { yerelDegis("") }, Soluk, kutu = 32.dp, boyut = 16.dp)
                }
            }
            Spacer(Modifier.width(8.dp))
        } else {
            Text(
                stringResource(R.string.sarki_sayisi, liste.size),
                color = Soluk,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f)
            )
        }
        SimgeDugme(
            Ikon.Karistir,
            { model.karistirDegistir() },
            if (model.karistir) Vurgu else Soluk,
            kutu = 40.dp,
            boyut = 22.dp
        )
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .size(44.dp)
                .kalinYuzey({ Vurgu }, 22.dp, 3.dp)
                .clickable {
                    if (liste.isEmpty()) return@clickable
                    if (buListedeCaliyor) model.oynatDuraklat()
                    else model.cal(liste, if (model.karistir) liste.indices.random() else 0)
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (buListedeCaliyor && model.caliyor) Ikon.Duraklat else Ikon.Oynat,
                null,
                tint = Color.Black,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
fun Bos(yazi: String) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Penguen(96.dp)
        Spacer(Modifier.height(12.dp))
        Text(
            yazi,
            color = Soluk,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 40.dp)
        )
    }
}

// ---------- Müziklerim ----------

/** Şarkı satırındaki üç nokta menüsü: Kırp, Listeye ekle, Paylaş, Adı değiştir, Sil. */
@Composable
private fun SarkiMenusu(s: Sarki, ekle: () -> Unit, kirp: () -> Unit, birlestir: () -> Unit, adDegistir: () -> Unit, gizle: () -> Unit, sil: () -> Unit) {
    val ctx = LocalContext.current
    var acik by remember { mutableStateOf(false) }
    val zemin = lerp(LocalTon.current(), Color.Black, 0.6f)
    fun paylas() {
        runCatching {
            val paylasUri = if (s.dosya != null)
                androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", java.io.File(s.dosya))
            else s.uri
            val i = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "audio/*"
                putExtra(android.content.Intent.EXTRA_STREAM, paylasUri)
                clipData = android.content.ClipData.newRawUri("", paylasUri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(
                android.content.Intent.createChooser(i, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
    Box {
        SimgeDugme(Ikon.Nokta3, { acik = true }, Soluk, kutu = 40.dp)
        androidx.compose.material3.DropdownMenu(
            expanded = acik,
            onDismissRequest = { acik = false },
            shape = RoundedCornerShape(22.dp),
            containerColor = zemin,
            tonalElevation = 0.dp,
            shadowElevation = 6.dp
        ) {
            Column(Modifier.width(280.dp).padding(horizontal = 10.dp, vertical = 6.dp)) {
                // En sık kullanılanlar tek dokunuşluk ikon sırası
                Row(Modifier.fillMaxWidth()) {
                    MenuHizli(Ikon.Makas, stringResource(R.string.video_kirp), Vurgu, Modifier.weight(1f)) { acik = false; kirp() }
                    MenuHizli(Ikon.ListeEkle, stringResource(R.string.menu_listeye), Color.White, Modifier.weight(1f)) { acik = false; ekle() }
                    MenuHizli(Ikon.Paylas, stringResource(R.string.video_paylas), Color.White, Modifier.weight(1f)) { acik = false; paylas() }
                    MenuHizli(Ikon.Kilit, stringResource(R.string.gizle), Color.White, Modifier.weight(1f)) { acik = false; gizle() }
                }
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    MenuSatir(Ikon.Nota, "Video yap", Color.White) { acik = false; VideoYapDurum.acik = s }
                }
                MenuSatir(Ikon.Karistir, stringResource(R.string.birlestir_menu), Color.White) { acik = false; birlestir() }
                MenuSatir(Ikon.Kalem, stringResource(R.string.menu_ad_degistir), Color.White) { acik = false; adDegistir() }
                MenuSatir(Ikon.Cop, stringResource(R.string.video_sil), Color(0xFFFF8A80)) { acik = false; sil() }
            }
        }
    }
}

@Composable
private fun MenuHizli(simge: androidx.compose.ui.graphics.vector.ImageVector, yazi: String, renk: Color, modifier: Modifier, tikla: () -> Unit) {
    val ton = LocalTon.current
    // Eski menüdeki gibi kalın (3D) yüzey: kapak renginde zemin + altında koyu şerit
    Box(modifier.padding(start = 3.dp, end = 3.dp, top = 2.dp, bottom = 6.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ kartZemin(ton(), false) }, 16.dp, 3.dp)
                .clickable(onClick = tikla)
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(simge, null, tint = renk, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(5.dp))
            Text(yazi, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MenuSatir(simge: androidx.compose.ui.graphics.vector.ImageVector, yazi: String, renk: Color, tikla: () -> Unit) {
    val ton = LocalTon.current
    Box(Modifier.padding(start = 3.dp, end = 3.dp, top = 2.dp, bottom = 6.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ kartZemin(ton(), false) }, 16.dp, 3.dp)
                .clickable(onClick = tikla)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(simge, null, tint = renk, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(yazi, color = renk, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun MenuOgesi(simge: androidx.compose.ui.graphics.vector.ImageVector, yazi: String, renk: Color, tikla: () -> Unit) {
    val ton = LocalTon.current
    // Menü öğesi de kalın kart: kapak renginde zemin + altında koyu şerit
    Box(Modifier.padding(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 7.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ kartZemin(ton(), false) }, 22.dp, 3.dp)
                .clickable(onClick = tikla)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(simge, null, tint = renk, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(yazi, color = renk, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun MuzikEkrani(
    model: Mp3Model, favori: Boolean, izinIste: () -> Unit, ekle: (Sarki) -> Unit, kirp: (Sarki) -> Unit,
    mix: Boolean = false, mixHazir: () -> Unit = {}, kesme: Boolean = false,
    // Sekme değişince kaydırma yeri kaybolmasın: durum üst ekranda tutulur
    listeDurumu: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState()
) {
    val odakYonet0 = LocalFocusManager.current
    val klavye = LocalSoftwareKeyboardController.current
    // Klavyeyi gerçekten kapatır (sadece odağı bırakmak bazı telefonlarda yetmiyor)
    val odakYonet = remember(odakYonet0, klavye) {
        object { fun clearFocus() { klavye?.hide(); odakYonet0.clearFocus(true) } }
    }
    val ctxS = LocalContext.current
    var silinecekSarki by remember { mutableStateOf<Sarki?>(null) }
    var bekleyenSarki by remember { mutableStateOf<Sarki?>(null) }
    var adDegisecek by remember { mutableStateOf<Sarki?>(null) }
    var gizlenecek by remember { mutableStateOf<Sarki?>(null) }
    val birlestirme = rememberBirlestirme(model)
    BackHandler(enabled = birlestirme.aktif && !birlestirme.calisiyor) { birlestirme.kapat() }
    val silSonucS = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    ) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) {
            if (android.os.Build.VERSION.SDK_INT < 30) {
                bekleyenSarki?.let { runCatching { ctxS.contentResolver.delete(it.uri, null, null) } }
            }
            model.tara()
        }
        bekleyenSarki = null
    }
    fun sarkiSil(x: Sarki) {
        if (x.dosya != null) { // özel klasördeki şarkı: sistem onayı gerekmez
            if (x.id == model.calanId) model.duraklat()
            CevrimdisiIndir.ozelSarkiSil(ctxS, x.dosya)
            model.tara()
            return
        }
        if (x.id == model.calanId) model.duraklat()
        bekleyenSarki = x
        try {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val ps = android.provider.MediaStore.createDeleteRequest(ctxS.contentResolver, listOf(x.uri))
                silSonucS.launch(androidx.activity.result.IntentSenderRequest.Builder(ps.intentSender).build())
            } else {
                ctxS.contentResolver.delete(x.uri, null, null)
                bekleyenSarki = null
                model.tara()
            }
        } catch (e: SecurityException) {
            if (android.os.Build.VERSION.SDK_INT >= 29 && e is android.app.RecoverableSecurityException) {
                silSonucS.launch(androidx.activity.result.IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
            }
        } catch (e: Exception) {
            bekleyenSarki = null
        }
    }
    // Mix'ler yalnızca Mix sekmesinde (ve favoriye eklenirse Favoriler'de) görünür
    // Kırpılanlar (Şarkı Kesme) yalnızca kendi sekmesinde görünür
    val temel = remember(model.sarkilar, model.favoriler, model.kesmeIdler, favori, mix, kesme) {
        if (favori) model.sarkilar.filter { it.id in model.favoriler }
        else model.sarkilar.filter {
            it.mixMi == mix && (it.id in model.kesmeIdler) == kesme &&
                // Müziklerim: favoriye alınan şarkı Favoriler'e taşınır, favoriden çıkınca geri gelir
                (mix || kesme || it.id !in model.favoriler)
        }
    }
    if (!model.izinVar) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Penguen(96.dp)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.izin_metin), color = Soluk)
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = izinIste,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Vurgu, contentColor = Color.Black)
            ) { Text(stringResource(R.string.izin_ver), fontWeight = FontWeight.Bold) }
        }
    } else if (model.sarkilar.isEmpty()) {
        if (!model.yukleniyor) Bos(stringResource(R.string.bos_muzik))
    } else if (favori && temel.isEmpty()) {
        Bos(stringResource(R.string.bos_favori))
    } else if (!favori && !mix && !kesme && temel.isEmpty()) {
        Bos(stringResource(R.string.bos_muzik_hepsi_fav))
    } else if (mix && temel.isEmpty()) {
        Bos(stringResource(R.string.bos_mix))
    } else if (kesme && temel.isEmpty()) {
        Bos(stringResource(R.string.bos_kesme))
    } else {
        // Müziklerim/Favoriler içinde arama (sadece telefondaki şarkılar); sekme değişince sıfırlanır
        var yerelAra by remember { mutableStateOf("") }
        val yq = duzle(yerelAra.trim())
        val listeY = remember(temel, yq) {
            if (yq.isEmpty()) temel else temel.filter { duzle(it.baslik).contains(yq) || duzle(it.sanatci).contains(yq) }
        }
        val baglam = LocalContext.current
        LaunchedEffect(temel) {
            withContext(Dispatchers.IO) { temel.take(60).forEach { KapakOnbellek.al(baglam, it.albumId) } }
        }
        Column(Modifier.fillMaxSize()) {
            if (birlestirme.aktif) BirlestirUstUyari({ birlestirme.kapat() })
            if (temel.isEmpty()) {
                Box(Modifier.weight(1f)) { Bos(stringResource(R.string.bos_muzik)) }
            } else {
                // Sonuçlar kaydırılmaya başlanınca klavye kapansın
                LaunchedEffect(listeDurumu.isScrollInProgress) {
                    if (listeDurumu.isScrollInProgress) odakYonet.clearFocus()
                }
                // Sürükleyerek sıralama: arama/birleştirme/internet sonuçlarında kapalı
                val suruklenebilir = yq.isEmpty() && !birlestirme.aktif
                var yerelSira by remember { mutableStateOf<List<Sarki>?>(null) }
                var surukleId by remember { mutableStateOf<Long?>(null) }
                // Satır animasyonları yalnızca sürükleme sırasında (ve bırakınca 250 ms oturma süresince) açık
                var surukleEtkin by remember { mutableStateOf(false) }
                val surukleVar = surukleId != null
                LaunchedEffect(surukleVar) {
                    if (surukleVar) surukleEtkin = true else { delay(250); surukleEtkin = false }
                }
                // Sürüklenen satırın liste içindeki hedef üst konumu (parmağa göre); satır ekrandan çıkmaz
                var istenenTop by remember { mutableFloatStateOf(0f) }
                var parmakY by remember { mutableFloatStateOf(0f) }
                var tutmaOfset by remember { mutableFloatStateOf(0f) }
                val titresim = androidx.compose.ui.platform.LocalHapticFeedback.current
                val listeYGuncel = androidx.compose.runtime.rememberUpdatedState(listeY)
                val surukleKapsam = rememberCoroutineScope()
                val surukleIsi = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
                val surukleSayac = remember { intArrayOf(0) }
                // Sürükleme satırda değil listenin kendisinde izlenir: satır kaydırmayla ekran dışına çıksa da jest kopmaz
                val surukleTutus = Modifier.pointerInput(suruklenebilir) {
                    if (!suruklenebilir) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val uzun = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                        val bilgi = listeDurumu.layoutInfo.visibleItemsInfo.firstOrNull {
                            it.key is Long && uzun.position.y >= it.offset && uzun.position.y < it.offset + it.size
                        } ?: return@awaitEachGesture
                        val id = bilgi.key as Long
                        surukleIsi[0]?.cancel()
                        val surum = ++surukleSayac[0]
                        surukleId = id
                        yerelSira = listeYGuncel.value
                        parmakY = uzun.position.y
                        tutmaOfset = uzun.position.y - bilgi.offset
                        istenenTop = bilgi.offset.toFloat()
                        titresim.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        // Her karede: konumu sınırla, sırayı güncelle, kenarda sürekli kaydır (parmak sabit kalsa da)
                        surukleIsi[0] = surukleKapsam.launch {
                            var bekle = 0
                            var hiz = 0f
                            while (isActive) {
                                withFrameNanos { }
                                val l = yerelSira ?: break
                                val vp = listeDurumu.layoutInfo
                                val gor = vp.visibleItemsInfo
                                val b = gor.firstOrNull { it.key == id }
                                if (b == null) {
                                    // Satır ekran dışına düştüyse (silindiyse) olduğu yere geri getir
                                    val k = gor.firstOrNull { it.key is Long }
                                    if (k != null) {
                                        val pk = l.indexOfFirst { it.id == k.key }
                                        val pi = l.indexOfFirst { it.id == id }
                                        if (pk >= 0 && pi >= 0) listeDurumu.scrollToItem((k.index + (pi - pk)).coerceAtLeast(0))
                                    }
                                    continue
                                }
                                val ilk = gor.firstOrNull { it.key is Long }
                                val son0 = gor.lastOrNull { it.key is Long }
                                var enUst = vp.viewportStartOffset.toFloat()
                                val ilkOnce = if (ilk != null) gor.firstOrNull { it.index == ilk.index - 1 } else null
                                if (ilk != null && ilkOnce != null && ilkOnce.key !is Long) enUst = maxOf(enUst, ilk.offset.toFloat())
                                var enAlt = (vp.viewportEndOffset - vp.afterContentPadding - b.size).toFloat()
                                if (son0 != null && son0.index == vp.totalItemsCount - 1) enAlt = minOf(enAlt, (son0.offset + son0.size - b.size).toFloat())
                                val ust = (parmakY - tutmaOfset).coerceIn(enUst, maxOf(enUst, enAlt))
                                istenenTop = ust
                                if (bekle > 0) {
                                    bekle--
                                } else {
                                    val merkez = ust + b.size / 2f
                                    val hedef = gor.firstOrNull {
                                        it.key is Long && it.key != id && merkez >= it.offset && merkez < it.offset + it.size
                                    }
                                    if (hedef != null) {
                                        val a = l.indexOfFirst { it.id == id }
                                        val c = l.indexOfFirst { it.id == hedef.key }
                                        if (a >= 0 && c >= 0 && a != c) {
                                            val m = l.toMutableList()
                                            m.add(c, m.removeAt(a))
                                            yerelSira = m
                                            // Düzen yenilenene kadar tekrar yer değiştirme olmasın
                                            bekle = 2
                                        }
                                    }
                                }
                                val bolge = 72f
                                val ustMesafe = parmakY - vp.viewportStartOffset
                                val altMesafe = vp.viewportEndOffset - parmakY
                                val d = when {
                                    altMesafe < bolge -> ((bolge - altMesafe) / bolge).coerceIn(0f, 1f) * 26f
                                    ustMesafe < bolge -> -((bolge - ustMesafe) / bolge).coerceIn(0f, 1f) * 26f
                                    else -> 0f
                                }
                                // Kayma hızı yumuşakça artar/azalır (ani sıçrama olmasın)
                                hiz += (d - hiz) * 0.2f
                                if (kotlin.math.abs(hiz) > 0.5f) listeDurumu.dispatchRawDelta(hiz)
                            }
                        }
                        try {
                            while (true) {
                                val olay = awaitPointerEvent(PointerEventPass.Initial)
                                val dg = olay.changes.firstOrNull { it.id == down.id } ?: break
                                parmakY = dg.position.y
                                val bitti = !dg.pressed
                                olay.changes.forEach { it.consume() }
                                if (bitti) break
                            }
                        } finally {
                            surukleIsi[0]?.cancel()
                            val son = yerelSira
                            if (son != null) model.siraKaydet(son.map { it.id })
                            // Bırakınca satır yumuşakça yerine oturur; yarı görünüyorsa liste onu tam gösterir
                            surukleIsi[0] = surukleKapsam.launch {
                                try {
                                    val vp = listeDurumu.layoutInfo
                                    val b = vp.visibleItemsInfo.firstOrNull { it.key == id }
                                    if (b != null) {
                                        val altSinir = vp.viewportEndOffset - vp.afterContentPadding
                                        val delta = when {
                                            b.offset < vp.viewportStartOffset -> (b.offset - vp.viewportStartOffset).toFloat()
                                            b.offset + b.size > altSinir -> (b.offset + b.size - altSinir).toFloat()
                                            else -> 0f
                                        }
                                        val bas = istenenTop
                                        launch {
                                            if (delta != 0f) listeDurumu.animateScrollBy(delta, androidx.compose.animation.core.tween(220))
                                        }
                                        animate(0f, 1f, animationSpec = androidx.compose.animation.core.tween(180)) { pr, _ ->
                                            val o = listeDurumu.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }?.offset
                                            if (o != null) istenenTop = bas + (o - bas) * pr
                                        }
                                    }
                                } finally {
                                    if (surukleSayac[0] == surum) {
                                        surukleId = null
                                        yerelSira = null
                                    }
                                }
                            }
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
val panelTon = LocalTon.current
// Listenin arkasındaki tek yarı saydam düz katman (blur/gölge/animasyon yok)
val listePaneli = Modifier.drawBehind {
    val ust = listeDurumu.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "oynat_satiri" }
    val y = if (ust != null) (ust.offset + ust.size).toFloat().coerceAtLeast(0f) else 0f
    val pay = 8.dp.toPx()
    val kose = 20.dp.toPx()
    drawRoundRect(
        androidx.compose.ui.graphics.lerp(panelTon(), Color.Black, 0.45f).copy(alpha = 0.72f),
        topLeft = androidx.compose.ui.geometry.Offset(pay, y),
        size = androidx.compose.ui.geometry.Size(size.width - 2 * pay, size.height - y + kose),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(kose)
    )
}
LazyColumn(Modifier.fillMaxSize().clipToBounds().then(listePaneli).then(surukleTutus), state = listeDurumu, contentPadding = PaddingValues(bottom = 8.dp)) {
                    val altListe = yerelSira ?: listeY
                    item(key = "oynat_satiri") {
                        OynatSatiri(
                            model, listeY,
                            yerelAra = yerelAra,
                            yerelDegis = { v -> yerelAra = v },
                            toplam = temel.size
                        )
                    }
                    if (listeY.isEmpty()) item(key = "yerel_bos") {
                        Text(
                            stringResource(R.string.sonuc_yok), color = Soluk, fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                    itemsIndexed(altListe, key = { _, s -> s.id }, contentType = { _, _ -> "sarki" }) { i, s ->
                        val suruklenen = surukleId == s.id
                        // Sürükleme yokken satır düz karttır: satır başına ekstra animasyon/katman yok (player açılış takılması)
                        val surukleDuzen: Modifier = if (!surukleEtkin) Modifier else {
                            // Tutulan satır hafifçe (%3) büyür; sadece çizim katmanında, yeniden düzen/hesap yok
                            val olcek by androidx.compose.animation.core.animateFloatAsState(
                                if (suruklenen) 1.03f else 1f,
                                androidx.compose.animation.core.tween(120),
                                label = "surukleOlcek"
                            )
                            Modifier
                                .then(
                                    if (!suruklenen) Modifier.animateItem(
                                        fadeInSpec = null,
                                        fadeOutSpec = null,
                                        placementSpec = androidx.compose.animation.core.spring<androidx.compose.ui.unit.IntOffset>(
                                            stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow
                                        )
                                    ) else Modifier
                                )
                                .zIndex(if (suruklenen) 1f else 0f)
                                .graphicsLayer {
                                    scaleX = olcek
                                    scaleY = olcek
                                    // Satırın güncel yerleşimine göre parmağa yapışık kalır (sıra değişse de zıplamaz)
                                    translationY = if (suruklenen) {
                                        val o = listeDurumu.layoutInfo.visibleItemsInfo.firstOrNull { it.key == s.id }?.offset
                                        if (o != null) istenenTop - o else 0f
                                    } else 0f
                                }
                        }

                        SarkiSatiri(s, s.id == model.calanId, s.id == model.calanId && model.caliyor, i > 0, {
                            if (birlestirme.aktif) {
                                // Birleştirme seçim modu: dokunmak şarkıyı seçer/bırakır, çalmaz
                                birlestirme.degistir(s)
                            } else {
                                // Kuyruk sekmedeki tüm şarkılar olsun, arama sadece bulmak için
                                model.cal(temel, temel.indexOfFirst { it.id == s.id }.coerceAtLeast(0))
                                // Arama açık kalsın; sadece klavye kapanır
                                odakYonet.clearFocus()
                            }
                        }, if (birlestirme.aktif) birlestirme.sira(s.id) else -1, surukleDuzen) {
                            // Seçim modunda yanlışlıkla favori/menü açılmasın
                            if (!birlestirme.aktif) {
                                val fav = s.id in model.favoriler
                                SimgeDugme(
                                    if (fav) Ikon.KalpDolu else Ikon.Kalp,
                                    { model.favoriDegistir(s.id) },
                                    if (fav) Vurgu else Soluk,
                                    kutu = 40.dp,
                                    boyut = 22.dp
                                )
                                SarkiMenusu(s, { ekle(s) }, { kirp(s) }, { birlestirme.baslat(s) }, { adDegisecek = s }, {
                                    if (GizliPin.varMi(ctxS)) {
                                        model.gizle(s.id)
                                        android.widget.Toast.makeText(ctxS, R.string.gizlendi, android.widget.Toast.LENGTH_SHORT).show()
                                    } else gizlenecek = s
                                }, { silinecekSarki = s })
                            }
                        }
                    }
                }
YukariButonu(listeDurumu)
}
            }
            if (birlestirme.aktif) {
                // Seçim sırası = birleştirme sırası; arama süzgeci seçimi bozmaz
                val harita = remember(model.sarkilar) { model.sarkilar.associateBy { it.id } }
                val secilenler = birlestirme.idler.mapNotNull { harita[it] }
                BirlestirAltCubugu(secilenler.size, secilenler.sumOf { it.sure }, { birlestirme.birlestir(secilenler, mixHazir) })
            }
        }
    }

    if (birlestirme.calisiyor) {
        BirlestirIlerlemeSayfasi(birlestirme.idler.size, { birlestirme.ilerleme }) { birlestirme.iptalEt() }
    }

    silinecekSarki?.let { x ->
        ModernDiyalog(
            baslik = stringResource(R.string.sarki_sil_baslik),
            simge = Ikon.Cop,
            kapat = { silinecekSarki = null },
            aciklama = x.baslik + "\n" + stringResource(R.string.sarki_sil_aciklama)
        ) {
            DiyalogDugme(stringResource(R.string.iptal)) { silinecekSarki = null }
            DiyalogDugme(stringResource(R.string.video_sil), birincil = true) {
                silinecekSarki = null
                sarkiSil(x)
            }
        }
    }
    // İlk gizlemede önce PIN oluşturulur
    gizlenecek?.let { x ->
        PinDiyalog(kapat = { gizlenecek = null }) { model.gizle(x.id); gizlenecek = null }
    }
    adDegisecek?.let { x ->
        SarkiAdSayfasi(x.baslik, { yeni -> model.adDegistir(x.id, yeni); adDegisecek = null }) { adDegisecek = null }
    }
}

/** Türkçe karakterleri sadeleştirir: "Şarkılar" aramada "sarkilar" ile de bulunur. */
private fun duzle(s: String): String =
    s.map {
        when (it) {
            'İ', 'I', 'ı' -> 'i'
            'ş', 'Ş' -> 's'
            'ğ', 'Ğ' -> 'g'
            'ü', 'Ü' -> 'u'
            'ö', 'Ö' -> 'o'
            'ç', 'Ç' -> 'c'
            else -> it.lowercaseChar()
        }
    }.joinToString("")

@Composable
fun AramaKutusu(deger: String, degisti: (String) -> Unit, ara: () -> Unit = {}, odaklan: Boolean = true) {
    val odak = remember { FocusRequester() }
    val ton = LocalTon.current
    val klavye = LocalSoftwareKeyboardController.current
    val odakYonet = LocalFocusManager.current
    LaunchedEffect(Unit) { if (odaklan) odak.requestFocus() }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
            .height(44.dp)
            .kalinYuzey({ yuzeyZemin(ton()) }, 22.dp, 3.dp)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Ikon.Ara, null, tint = Soluk, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (deger.isEmpty()) {
                Text(stringResource(R.string.ara), color = Soluk, fontSize = 15.sp, maxLines = 1)
            }
            BasicTextField(
                value = deger,
                onValueChange = degisti,
                singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                // Ara tuşuna basınca klavye kapansın, sonuçlar tam ekranda görünsün
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                    klavye?.hide()
                    odakYonet.clearFocus(true)
                    ara()
                }),
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(Vurgu),
                modifier = Modifier.fillMaxWidth().focusRequester(odak)
            )
        }
        if (deger.isNotEmpty()) {
            SimgeDugme(Ikon.Kapat, { degisti("") }, Soluk, kutu = 36.dp, boyut = 18.dp)
        }
    }
}

// ---------- Listelerim ----------

private val ListeRenkleri = listOf(
    Color(0xFF1E3264), Color(0xFF8D2B3C), Color(0xFF1E6B52),
    Color(0xFF7A4B1E), Color(0xFF5A2D82), Color(0xFF2D5A6B)
)

/** Liste görseli: şarkı kapakları 2x2 dizilir. Tek kapak varsa büyük, şarkı yoksa renkli simge. */
@Composable
private fun ListeKapaklari(model: Mp3Model, ad: String) {
    val kapaklar = (model.listeler[ad] ?: emptyList())
        .mapNotNull { model.harita[it] }.filter { it.id !in model.gizliIdler }
        .distinctBy { if (OzelKapak.varMi(it.id)) -it.id - 1 else it.albumId }
        .take(4)
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp))) {
        when (kapaklar.size) {
            0 -> Box(
                Modifier.fillMaxSize().background(ListeRenkleri[(ad.hashCode() and 0x7fffffff) % ListeRenkleri.size]),
                contentAlignment = Alignment.Center
            ) {
                Icon(Ikon.Kutuphane, null, tint = Color.White, modifier = Modifier.size(28.dp))
            }
            1 -> Kapak(kapaklar[0].albumId, Modifier.fillMaxSize(), 0.dp, kapaklar[0].id)
            else -> Column(Modifier.fillMaxSize()) {
                for (satir in 0..1) {
                    Row(Modifier.weight(1f)) {
                        for (sutun in 0..1) {
                            // 2-3 kapak varsa boş köşeler baştan tekrar edilir (çapraz görünsün)
                            val sira = satir * 2 + sutun
                            val k = kapaklar.getOrNull(sira) ?: kapaklar[(sira + 1) % kapaklar.size]
                            Box(Modifier.weight(1f).fillMaxHeight()) { Kapak(k.albumId, Modifier.fillMaxSize(), 0.dp, k.id) }
                        }
                    }
                }
            }
        }
    }
}

/** Üst üste binen en çok 3 kapak (Yığın). Kapak yoksa renkli simge. */
@Composable
private fun ListeYigini(model: Mp3Model, ad: String) {
    val kapaklar = (model.listeler[ad] ?: emptyList())
        .mapNotNull { model.harita[it] }.filter { it.id !in model.gizliIdler }
        .distinctBy { if (OzelKapak.varMi(it.id)) -it.id - 1 else it.albumId }
        .take(3)
    val ton = LocalTon.current
    Box(Modifier.width(86.dp).height(70.dp)) {
        if (kapaklar.isEmpty()) {
            Box(
                Modifier.size(62.dp).clip(RoundedCornerShape(14.dp))
                    .background(ListeRenkleri[(ad.hashCode() and 0x7fffffff) % ListeRenkleri.size]),
                contentAlignment = Alignment.Center
            ) { Icon(Ikon.Kutuphane, null, tint = Color.White, modifier = Modifier.size(28.dp)) }
        } else {
            // En arkadaki önce çizilir; öndeki tam boy ve tam opak
            val sirali = kapaklar.reversed()
            sirali.forEachIndexed { i, k ->
                val derinlik = sirali.size - 1 - i // 0 = en önde
                Box(
                    Modifier
                        .offset(x = (12 * (sirali.size - 1 - derinlik)).dp)
                        .size(62.dp)
                        .graphicsLayer {
                            val o = if (derinlik == 0) 1f else 1f - 0.07f * derinlik
                            scaleX = o; scaleY = o
                            alpha = if (derinlik == 0) 1f else if (derinlik == 1) 0.75f else 0.45f
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .drawBehind { drawRect(lerp(ton(), Color.Black, 0.55f)) } // ince koyu kenar
                        .padding(2.dp)
                        .clip(RoundedCornerShape(12.dp))
                ) { Kapak(k.albumId, Modifier.fillMaxSize(), 0.dp, k.id) }
            }
        }
    }
}

/** Listelerim'deki tek satır: kapak yığını, ad, şarkı sayısı, oynat ve sil. */
@Composable
private fun ListeSatiri(model: Mp3Model, ad: String, ac: () -> Unit, sil: () -> Unit) {
    val sarkilar = (model.listeler[ad] ?: emptyList()).mapNotNull { model.harita[it] }.filter { it.id !in model.gizliIdler }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = ac)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ListeYigini(model, ad)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(ad, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.sarki_sayisi, sarkilar.size), color = Soluk, fontSize = 13.sp, maxLines = 1)
        }
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(Vurgu)
                .clickable { if (sarkilar.isNotEmpty()) model.cal(sarkilar, 0) },
            contentAlignment = Alignment.Center
        ) {
            Icon(Ikon.Oynat, null, tint = Color.Black, modifier = Modifier.size(24.dp))
        }
        SimgeDugme(Ikon.Kapat, sil, Soluk, kutu = 40.dp, boyut = 18.dp)
    }
}

/** Listelerim'de sütun sayısı: 2 = büyük kartlar, 3 = küçük kartlar, 4 = çok küçük. */
private const val LISTE_SUTUN = 3

/** Kapak kartı: ad ve şarkı sayısı altta, oynat kapağın sağ altında, sil sağ üstte. */
@Composable
private fun ListeKarti(model: Mp3Model, ad: String, ac: () -> Unit, sil: () -> Unit) {
    val sarkilar = (model.listeler[ad] ?: emptyList()).mapNotNull { model.harita[it] }.filter { it.id !in model.gizliIdler }
    Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = ac)) {
        Box {
            ListeKapaklari(model, ad)
            Box(
                Modifier.align(Alignment.BottomEnd).padding(6.dp).size(32.dp).clip(CircleShape).background(Vurgu)
                    .clickable { if (sarkilar.isNotEmpty()) model.cal(sarkilar, 0) },
                contentAlignment = Alignment.Center
            ) { Icon(Ikon.Oynat, null, tint = Color.Black, modifier = Modifier.size(20.dp)) }
            Box(
                Modifier.align(Alignment.TopEnd).padding(4.dp).size(26.dp).clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)).clickable(onClick = sil),
                contentAlignment = Alignment.Center
            ) { Icon(Ikon.Kapat, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
        }
        Text(
            ad, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)
        )
        Text(stringResource(R.string.sarki_sayisi, sarkilar.size), color = Soluk, fontSize = 11.sp, maxLines = 1)
    }
}

/** Mix ve Klasörler başlığı: geri oku Listelerim'e döner. */
@Composable
internal fun GeriBaslik(baslik: String, geri: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SimgeDugme(Ikon.Geri, geri, kutu = 48.dp)
        Text(baslik, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

/** Listelerim'in üstündeki sabit kartlar (Mix, Klasörler). */
@Composable
private fun BolumKarti(simge: androidx.compose.ui.graphics.vector.ImageVector, ad: String, alt: String, renk: Color, modifier: Modifier, ac: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(renk).clickable(onClick = ac).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(simge, null, tint = Color.White, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(ad, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(alt, color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp, maxLines = 1)
        }
    }
}

/** Listelerim'deki küçük kare kart: üstte simge, altında ad. */
@Composable
private fun KareKart(simge: androidx.compose.ui.graphics.vector.ImageVector, ad: String, zemin: androidx.compose.ui.graphics.Brush, modifier: Modifier, ac: () -> Unit) {
    Column(
        modifier.height(76.dp).clip(RoundedCornerShape(16.dp)).background(zemin).clickable(onClick = ac),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(simge, null, tint = Color.White, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(6.dp))
        Text(ad, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Listelerim'deki "Yeni liste" kartı: diğer kartlarla aynı boyda, mavi-mor gradyanlı. */
@Composable
private fun YeniListeKarti(modifier: Modifier, ac: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF2563EB), Color(0xFF7C3AED))))
            .clickable(onClick = ac).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(32.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.White.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) { Icon(Ikon.Ekle, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(stringResource(R.string.yeni_liste), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(stringResource(R.string.yeni_liste_alt), color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp, maxLines = 1)
        }
    }
}

/** Favori değişince altta kısa süre görünen bildirim: yeşil kalp + yazı. */
@Composable
private fun FavoriBildirim(mesaj: Int, sayac: Int, modifier: Modifier) {
    var gorunur by remember { mutableStateOf(false) }
    LaunchedEffect(sayac) {
        if (sayac > 0) {
            gorunur = true
            delay(1600)
            gorunur = false
        }
    }
    androidx.compose.animation.AnimatedVisibility(
        visible = gorunur,
        modifier = modifier,
        enter = androidx.compose.animation.fadeIn(tween(150)) + androidx.compose.animation.slideInVertically(tween(200)) { it / 2 },
        exit = androidx.compose.animation.fadeOut(tween(200))
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Color(0xEB16262E)).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (mesaj == 2 || mesaj == 4) Ikon.Kalp else Ikon.KalpDolu, null,
                tint = if (mesaj == 2 || mesaj == 4) Soluk else Vurgu, modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(
                    when (mesaj) {
                        1 -> R.string.fav_tasindi
                        2 -> R.string.fav_geri
                        3 -> R.string.fav_eklendi
                        else -> R.string.fav_cikarildi
                    }
                ),
                color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun ListeEkrani(model: Mp3Model, acik: String?, mixAc: () -> Unit, klasorAc: () -> Unit, kesmeAc: () -> Unit, gizliAc: () -> Unit, videoMixAc: () -> Unit, ac: (String?) -> Unit) {
    var yeniDialog by remember { mutableStateOf(false) }

    var silinecek by remember { mutableStateOf<String?>(null) }

    if (acik == null) {
        // Küçük kapak kartları (oynat kapağın köşesinde); en sonda "Yeni liste" kartı
        LazyVerticalGrid(
            columns = GridCells.Fixed(LISTE_SUTUN),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Üçlü kare kartlar: Mix, Klasörler, Şarkı Kesme / Gizli, Yeni liste
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KareKart(Ikon.Karistir, stringResource(R.string.sekme_mix), SolidColor(Color(0xFF5A2D82)), Modifier.weight(1f), mixAc)
                    KareKart(Ikon.Klasor, stringResource(R.string.sekme_klasor), SolidColor(Color(0xFF1E6B52)), Modifier.weight(1f), klasorAc)
                    KareKart(Ikon.Makas, stringResource(R.string.sekme_kesme), SolidColor(Color(0xFFB45309)), Modifier.weight(1f), kesmeAc)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KareKart(Ikon.Kilit, stringResource(R.string.gizli), SolidColor(Color(0xFF374151)), Modifier.weight(1f), gizliAc)
                    KareKart(Ikon.Karistir, VIDEO_MIX_KLASOR, SolidColor(Color(0xFF9D174D)), Modifier.weight(1f), videoMixAc)
                    KareKart(
                        Ikon.Ekle, stringResource(R.string.yeni_liste),
                        androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF2563EB), Color(0xFF7C3AED))),
                        Modifier.weight(1f)
                    ) { yeniDialog = true }
                }
            }
            gridItems(model.listeler.keys.toList(), key = { it }) { ad ->
                ListeKarti(model, ad, { ac(ad) }, { silinecek = ad })
            }
        }
        silinecek?.let { ad ->
            ModernDiyalog(
                baslik = ad,
                simge = Ikon.Cop,
                kapat = { silinecek = null }
            ) {
                DiyalogDugme(stringResource(R.string.iptal)) { silinecek = null }
                DiyalogDugme(stringResource(R.string.video_sil), birincil = true) {
                    model.listeSil(ad)
                    silinecek = null
                }
            }
        }
    } else {
        val sarkilar = (model.listeler[acik] ?: emptyList()).mapNotNull { model.harita[it] }.filter { it.id !in model.gizliIdler }
        val listeDurumu = androidx.compose.foundation.lazy.rememberLazyListState()
        var icAra by remember(acik) { mutableStateOf("") }
        val sorgu = duzle(icAra.trim())
        val bulunan = if (sorgu.isEmpty()) sarkilar
            else sarkilar.filter { duzle(it.baslik).contains(sorgu) || duzle(it.sanatci).contains(sorgu) }
        val surukle = rememberSurukle(listeDurumu, bulunan) { model.listeSirala(acik, it) }
        // Arama yazılıyken sıralama kapalı
        Box(Modifier.fillMaxSize()) {
LazyColumn(if (sorgu.isEmpty()) surukle.tutus else Modifier, state = listeDurumu, contentPadding = PaddingValues(bottom = 8.dp)) {
            item {
                Column {
                    SimgeDugme(Ikon.Geri, { ac(null) }, kutu = 48.dp)
                    Text(
                        acik,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 28.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }
            if (sarkilar.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.liste_bos),
                        color = Soluk,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                item { OynatSatiri(model, sarkilar, yerelAra = icAra, yerelDegis = { icAra = it }) }
                itemsIndexed(surukle.gorunen, key = { _, s -> s.id }, contentType = { _, _ -> "sarki" }) { i, s ->
                    val duzen = surukle.satir(this, s.id)
                    SarkiSatiri(s, s.id == model.calanId, s.id == model.calanId && model.caliyor, i > 0, { model.cal(sarkilar, sarkilar.indexOf(s).coerceAtLeast(0)) }, -1, duzen) {
                        SimgeDugme(Ikon.Kapat, { model.listedenCikar(acik, s.id) }, Soluk, boyut = 20.dp)
                    }
                }
            }
        }
YukariButonu(listeDurumu)
}
    }

    if (yeniDialog) {
        YeniListeSayfasi({ ad ->
            model.listeOlustur(ad)
            yeniDialog = false
        }) { yeniDialog = false }
    }
}

@Composable
fun ListeSecDialog(model: Mp3Model, s: Sarki, kapat: () -> Unit) {
    ListeSecSayfasi(model, s, kapat)
}

// ---------- Mini oynatıcı ----------

/** Çalan şarkının kapağı: yeşil halkalı, sabit (dönmez). */
@Composable
fun PlakKapak(albumId: Long, caliyor: Boolean, sarkiId: Long = -1L) {
    Box(
        Modifier.size(56.dp).border(2.dp, Vurgu, RoundedCornerShape(14.dp)).padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        Kapak(albumId, Modifier.fillMaxSize(), 10.dp, sarkiId)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MiniOynatici(
    model: Mp3Model,
    kapakKonum: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    kapakAlfa: () -> Float = { 1f },
    ac: () -> Unit
) {
    val s = model.calan ?: return
    val ton = LocalTon.current

    Box(Modifier.navigationBarsPadding().padding(start = 8.dp, end = 8.dp, bottom = 12.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                // Alt satır (sanatçı) olmasa da oynatıcı eski boyunda kalsın
                .heightIn(min = 62.dp)
                // Kalınlık şeridi: zeminin koyusu, 3dp aşağıda (gölge yok)
                .drawBehind {
                    drawRoundRect(
                        kenarRenk(ton()),
                        topLeft = Offset(0f, 4.dp.toPx()),
                        size = size,
                        cornerRadius = CornerRadius(size.height / 2f)
                    )
                }
                .clip(RoundedCornerShape(50))
                .drawBehind {
                    val t = ton()
                    drawRect(Brush.horizontalGradient(listOf(t, lerp(t, Color.Black, 0.45f))))
                }
                .border(1.5.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                .clickable(onClick = ac)
                .padding(start = 5.dp, top = 5.dp, end = 10.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(50.dp)
                    .onGloballyPositioned { kapakKonum(it.boundsInRoot()) }
                    .graphicsLayer { alpha = kapakAlfa() },
                contentAlignment = Alignment.Center
            ) {
                CalanKapak(model, s, Modifier.size(42.dp), 50.dp)
                // Kendi katmanı: saniyede bir yenilenen halka tüm ekranı değil yalnızca kendini çizer
                Canvas(Modifier.fillMaxSize().graphicsLayer()) {
                    val oran = if (model.sure > 0) (model.konum.toFloat() / model.sure).coerceIn(0f, 1f) else 0f
                    val kalin = 2.dp.toPx()
                    val yer = androidx.compose.ui.geometry.Offset(kalin / 2f, kalin / 2f)
                    val boy = androidx.compose.ui.geometry.Size(size.width - kalin, size.height - kalin)
                    drawArc(Color.White.copy(alpha = 0.25f), -90f, 360f, false, yer, boy, style = Stroke(kalin))
                    drawArc(Color.White, -90f, 360f * oran, false, yer, boy, style = Stroke(kalin, cap = StrokeCap.Round))
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    s.baslik,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.fillMaxWidth().sagaSol().basicMarquee(iterations = Int.MAX_VALUE)
                )
                if (s.sanatci.isNotBlank()) Text(
                    s.sanatci,
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            SimgeDugme(Ikon.Onceki, { model.onceki() }, kutu = 40.dp, boyut = 22.dp)
            SimgeDugme(
                if (model.caliyor) Ikon.Duraklat else Ikon.Oynat,
                { model.oynatDuraklat() },
                kutu = 44.dp,
                boyut = 26.dp
            )
            SimgeDugme(Ikon.Sonraki, { model.sonraki() }, kutu = 40.dp, boyut = 22.dp)
        }
    }
}

// ---------- Tam ekran oynatıcı ----------

@Composable
fun Cubuk(
    deger: Float,
    enFazla: Float,
    surukleniyor: (Float) -> Unit,
    birak: (Float) -> Unit
) {
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(enFazla) {
                detectTapGestures { o ->
                    birak((o.x / size.width).coerceIn(0f, 1f) * enFazla)
                }
            }
            .pointerInput(enFazla) {
                var son = 0f
                detectHorizontalDragGestures(
                    onDragStart = { o ->
                        son = (o.x / size.width).coerceIn(0f, 1f) * enFazla
                        surukleniyor(son)
                    },
                    onDragEnd = { birak(son) },
                    onDragCancel = { birak(son) }
                ) { degisim, _ ->
                    degisim.consume()
                    son = (degisim.position.x / size.width).coerceIn(0f, 1f) * enFazla
                    surukleniyor(son)
                }
            }
    ) {
        val kalin = 4.dp.toPx()
        val cy = size.height / 2f
        val oran = (deger / enFazla).coerceIn(0f, 1f)
        val x = oran * size.width
        val kose = CornerRadius(kalin / 2f, kalin / 2f)
        drawRoundRect(
            Color.White.copy(alpha = 0.3f),
            topLeft = Offset(0f, cy - kalin / 2f),
            size = Size(size.width, kalin),
            cornerRadius = kose
        )
        drawRoundRect(
            Color.White,
            topLeft = Offset(0f, cy - kalin / 2f),
            size = Size(x, kalin),
            cornerRadius = kose
        )
        drawCircle(Color.White, radius = 6.dp.toPx(), center = Offset(x, cy))
    }
}

/**
 * Büyük yuvarlak dönen kapak + çevresinde şarkı ilerleme halkası (tam ekran oynatıcı).
 * Performans: dönüş değeri yalnızca graphicsLayer içinde okunur; kompozisyon yeniden üretilmez.
 * Duraklayınca animasyon tamamen durur, açı korunur. Halka konumu yalnızca çizim aşamasında okur.
 */
/** Tam ekran oynatıcıdaki halka kapağın boyutu (200–316 arası denenebilir). */
private val HALKA_BOYUT = 264.dp

/**
 * Mini oynatıcıdaki kapağın büyük kapağın yerine uçması. Yerleşim sabit (büyük kapak boyutu),
 * hareket yalnızca çizim aşamasında (graphicsLayer) hesaplanır: her karede yeniden oluşturma yok.
 */
@Composable
private fun KapakGecisi(
    model: Mp3Model,
    s: Sarki,
    mini: androidx.compose.ui.geometry.Rect,
    buyuk: androidx.compose.ui.geometry.Rect,
    g: () -> Float
) {
    // Mini kapak daire, büyük kapak yumuşak kare; uçarken boy ve köşe yarıçapı birlikte değişir
    val bw = buyuk.width
    // Mini kapak halka içinde 42/50 boyunda DAİRE
    val miniCap = mini.width * (42f / 50f)
    val dp = with(androidx.compose.ui.platform.LocalDensity.current) { bw.toDp() }
    // Dış kutu konum ve ölçeği taşır (kırpma yok); kapak içeride köşeden kırpılır, düğme kapağa yapışık uçar
    Box(
        Modifier
            .size(dp)
            .graphicsLayer {
                val t = g()
                val cap = miniCap + (bw - miniCap) * t
                val cx = mini.center.x + (buyuk.center.x - mini.center.x) * t
                val cy = mini.center.y + (buyuk.center.y - mini.center.y) * t
                val olcek = cap / bw
                scaleX = olcek
                scaleY = olcek
                translationX = cx - bw / 2f
                translationY = cy - bw / 2f
            }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = g()
                    val cap = miniCap + (bw - miniCap) * t
                    val olcek = cap / bw
                    // Ekranda görünen köşe: mini daire (yarıçap = boyun yarısı) -> büyük 28dp (ölçek kadar bölünür)
                    val kose = (miniCap / 2f + (BUYUK_KOSE.toPx() - miniCap / 2f) * t) / olcek
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(
                        androidx.compose.foundation.shape.CornerSize(kose)
                    )
                    clip = true
                }
        ) {
            CalanKapak(model, s, Modifier.fillMaxSize(), 0.dp, buyuk = true)
        }
        // Kapak değiştirme düğmesi: kapakla birlikte büyür, yerinden oynamaz
        Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
            KapakDugmesi(Ikon.ResimEkle) { }
        }
    }
}

private val BUYUK_KOSE = 28.dp

@Composable
private fun BuyukKapak(model: Mp3Model, s: Sarki, modifier: Modifier = Modifier) {
    // Sabit, yumuşak köşeli kare kapak (dönmez)
    CalanKapak(model, s, modifier, BUYUK_KOSE, buyuk = true)
}

@Composable
fun TamOynatici(
    model: Mp3Model,
    ekoAc: () -> Unit,
    kapakKonum: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    kapakAlfa: () -> Float = { 1f },
    kapat: () -> Unit
) {
    val s = model.calan
    val ton = LocalTon.current
    var uykuDialog by remember { mutableStateOf(false) }
    var gucDialog by remember { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds() // Büyütülmüş bulanık kapak ekran dışına taşmasın (kapanırken yeşil blok çıkıyordu)
            .drawBehind {
                val t = ton()
                drawRect(Brush.verticalGradient(listOf(t, altTon(t))))
            }
    ) {
    // Arka plan: kapaktan alınan renkle düz geçiş (yukarıdaki drawBehind). Bulanık kapak arka planı kaldırıldı.
    Column(
        Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SimgeDugme(Ikon.Asagi, kapat, boyut = 32.dp)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    stringResource(R.string.su_an_caliyor),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                if (UykuSayaci.kalanSn > 0) {
                    Text(
                        sureYaz(UykuSayaci.kalanSn * 1000L),
                        color = Vurgu,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            SimgeDugme(
                Ikon.Zamanlayici,
                { uykuDialog = true },
                if (UykuSayaci.kalanSn > 0) Vurgu else Color.White,
                boyut = 26.dp
            )
        }
        if (uykuDialog) UykuDialog { uykuDialog = false }
        Spacer(Modifier.weight(1f))
        if (s != null) {
            val kapakBaglam = LocalContext.current
            val kapakKapsam = rememberCoroutineScope()
            var kirpResim by remember { mutableStateOf<Bitmap?>(null) }
            val kapakSec = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.GetContent()
            ) { uri ->
                if (uri != null) kapakKapsam.launch {
                    kirpResim = withContext(Dispatchers.IO) { OzelKapak.resimAc(kapakBaglam, uri) }
                }
            }
            kirpResim?.let { r ->
                KapakKirpEkrani(
                    resim = r,
                    iptal = { kirpResim = null },
                    kaydet = { kare ->
                        kirpResim = null
                        kapakKapsam.launch {
                            val tamam = withContext(Dispatchers.IO) { OzelKapak.bitmapKaydet(kapakBaglam, s.id, kare) }
                            if (tamam) { OzelKapak.ekle(s.id); model.kapakGuncelle(s.id) }
                        }
                    }
                )
            }
            // Geniş kare: kapak, kenar boşlukları dışında ekranın tüm genişliğini kullanır (en çok 420dp)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val kapakBoyu = if (maxWidth < 420.dp) maxWidth else 420.dp
                Box(Modifier.fillMaxWidth().height(kapakBoyu)) {
                    BuyukKapak(
                        model, s,
                        Modifier.size(kapakBoyu).align(Alignment.Center)
                            .onGloballyPositioned { kapakKonum(it.boundsInRoot()) }
                            .graphicsLayer { alpha = kapakAlfa() }
                    )
                    // Kapak değiştirme düğmesi kapağın İÇİNDE, sağ alt köşede durur
                    // Kapak uçarken düğme gizli kalır; uçuş bitince kapakla aynı anda belirir
                    Box(Modifier.size(kapakBoyu).align(Alignment.Center).graphicsLayer { alpha = kapakAlfa() }) {
                        Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
                            KapakDugmesi(Ikon.ResimEkle) { kapakSec.launch("image/*") }
                        }
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        s.baslik,
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (s.sanatci.isNotBlank()) Text(
                        s.sanatci,
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val fav = s.id in model.favoriler
                SimgeDugme(
                    if (fav) Ikon.KalpDolu else Ikon.Kalp,
                    { model.favoriDegistir(s.id) },
                    if (fav) Vurgu else Color.White,
                    kutu = 48.dp,
                    boyut = 28.dp
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        OynatmaCubugu(model)
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SimgeDugme(
                Ikon.Karistir,
                { model.karistirDegistir() },
                if (model.karistir) Vurgu else Color.White,
                kutu = 48.dp
            )
            SimgeDugme(Ikon.Onceki, { model.onceki() }, kutu = 56.dp, boyut = 38.dp)
            Box(
                Modifier.size(72.dp).kalinYuzey({ Color.White }, 36.dp, 4.dp)
                    .clickable { model.oynatDuraklat() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (model.caliyor) Ikon.Duraklat else Ikon.Oynat,
                    null,
                    tint = Color.Black,
                    modifier = Modifier.size(40.dp)
                )
            }
            SimgeDugme(Ikon.Sonraki, { model.sonraki() }, kutu = 56.dp, boyut = 38.dp)
            SimgeDugme(
                if (model.tekrar == Player.REPEAT_MODE_ONE) Ikon.TekrarBir else Ikon.Tekrar,
                { model.tekrarDegistir() },
                if (model.tekrar == Player.REPEAT_MODE_OFF) Color.White else Vurgu,
                kutu = 48.dp
            )
        }
        Spacer(Modifier.height(24.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, bottom = 4.dp)
                .kalinYuzey({ lerp(ton(), Color.Black, 0.25f) }, 50.dp, 4.dp), // kapak tonuna göre değişir
            verticalAlignment = Alignment.CenterVertically
        ) {
            SeritParca(
                Ikon.Hiz, "${model.hiz}x", model.hiz != 1f,
                stringResource(R.string.hiz), Modifier.weight(1f)
            ) { model.hizDegistir() }
            SeritAyirac()
            SeritParca(
                Ikon.Ayar, if (Ekolayzer.acik) "ON" else "OFF", Ekolayzer.acik,
                stringResource(R.string.ekolayzer), Modifier.weight(1f), ekoAc
            )
            SeritAyirac()
            SeritParca(
                Ikon.Ses, "%${model.guclendirme}", model.guclendirme > 0,
                stringResource(R.string.ses_guclendir), Modifier.weight(1f)
            ) { gucDialog = true }
        }
        if (gucDialog) GuclendirDialog(model) { gucDialog = false }
        Spacer(Modifier.weight(1f))
    }
    }
}

/** Büyük oynatıcının bulanık kapak arka planı (küçültüp germe yöntemi, GPU efekti yok). */
@Composable
private fun BulanikArka(model: Mp3Model, s: Sarki) {
    val context = LocalContext.current
    val akisUrl = if (s.id == -2L) model.akisParca?.kapak else null
    // Önbellekte hazır kapak varsa bulanık arka plan ilk karede hazır olsun (açılışta sonradan belirmesin)
    val ilk = remember(s.id, s.albumId, akisUrl) {
        if (akisUrl != null || OzelKapak.varMi(s.id)) null
        else try {
            KapakOnbellek.hazir(s.albumId)?.let {
                val sw = if (it.config == Bitmap.Config.HARDWARE && android.os.Build.VERSION.SDK_INT >= 26)
                    it.copy(Bitmap.Config.ARGB_8888, false) else it
                Bitmap.createScaledBitmap(sw, 12, 12, true).asImageBitmap()
            }
        } catch (e: Throwable) { null }
    }
    val minik by produceState<ImageBitmap?>(ilk, s.id, s.albumId, akisUrl) {
        value = withContext(Dispatchers.IO) {
            val kaynak: Bitmap? = try {
                when {
                    akisUrl != null -> {
                        val istek = coil.request.ImageRequest.Builder(context)
                            .data(akisUrl).size(48).allowHardware(false).build()
                        (coil.Coil.imageLoader(context).execute(istek).drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                    }
                    OzelKapak.varMi(s.id) -> OzelKapak.hazir(s.id) ?: OzelKapak.oku(context, s.id)
                    else -> KapakOnbellek.hazir(s.albumId) ?: KapakOnbellek.al(context, s.albumId)
                }
            } catch (e: Throwable) { null }
            kaynak?.let {
                val sw = if (it.config == Bitmap.Config.HARDWARE && android.os.Build.VERSION.SDK_INT >= 26)
                    it.copy(Bitmap.Config.ARGB_8888, false) else it
                Bitmap.createScaledBitmap(sw, 12, 12, true).asImageBitmap()
            }
        }
    }
    minik?.let {
        Image(
            bitmap = it,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            filterQuality = androidx.compose.ui.graphics.FilterQuality.Low, // yumuşak geçiş = bulanık görünüm
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** Çubuk ve süre yazıları: konum her güncellendiğinde yalnızca bu parça yeniden çizilir, tüm oynatıcı değil. */
@Composable
private fun OynatmaCubugu(model: Mp3Model) {
    var surukle by remember { mutableStateOf<Float?>(null) }
    val enFazla = if (model.sure > 0) model.sure.toFloat() else 1f
    val simdi = (surukle ?: model.konum.toFloat()).coerceIn(0f, enFazla)
    Cubuk(
        deger = simdi,
        enFazla = enFazla,
        surukleniyor = { surukle = it },
        birak = {
            model.git(it.toLong())
            surukle = null
        }
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(sureYaz(simdi.toLong()), color = Soluk, fontSize = 12.sp)
        Text(sureYaz(model.sure), color = Soluk, fontSize = 12.sp)
    }
}

/** Tekerlek: 0 until adet arası sayıları kaydırarak seçtirir (ortadaki seçili). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun UykuTekerlek(deger: Int, adet: Int, komut: Int, degisti: (Int) -> Unit) {
    val durum = androidx.compose.foundation.lazy.rememberLazyListState(deger)
    val esik = with(androidx.compose.ui.platform.LocalDensity.current) { 20.dp.toPx() }
    var secili by remember { mutableIntStateOf(deger) }
    LaunchedEffect(komut) { if (komut > 0) durum.animateScrollToItem(deger) }
    LaunchedEffect(durum) {
        androidx.compose.runtime.snapshotFlow {
            durum.firstVisibleItemIndex + if (durum.firstVisibleItemScrollOffset > esik) 1 else 0
        }.collect {
            secili = it.coerceIn(0, adet - 1)
            degisti(secili)
        }
    }
    Box(Modifier.width(72.dp).height(150.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.10f)))
        LazyColumn(
            state = durum,
            contentPadding = PaddingValues(vertical = 55.dp),
            flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(durum),
            modifier = Modifier.fillMaxSize()
        ) {
            items(adet) { i ->
                Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
                    Text(
                        i.toString(),
                        color = if (i == secili) Color.White else Color.White.copy(alpha = 0.4f),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
fun UykuDialog(kapat: () -> Unit) {
    var saat by remember { mutableIntStateOf(0) }
    var dakika by remember { mutableIntStateOf(25) }
    var komut by remember { mutableIntStateOf(0) }
    val toplam = (saat * 60 + dakika).coerceAtLeast(1)
    val kapanis = remember(toplam) {
        java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
            .format(java.util.Date(System.currentTimeMillis() + toplam * 60_000L))
    }
    val sureYazi = (if (saat > 0) "$saat ${stringResource(R.string.uyku_sa)} " else "") +
        (if (dakika > 0 || saat == 0) "$dakika ${stringResource(R.string.uyku_dk_kisa)}" else "")
    AltSayfa(stringResource(R.string.uyku_zamanlayici), Ikon.Zamanlayici, kapat) {
        listOf(listOf(15, 30), listOf(45, 60)).forEach { satir ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                satir.forEach { dk ->
                    DiyalogSecenek(stringResource(R.string.uyku_dk, dk), Modifier.weight(1f)) {
                        UykuSayaci.kur(dk)
                        kapat()
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        Text(
            stringResource(R.string.uyku_ozel),
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            UykuTekerlek(saat, 9, komut) { saat = it }
            Text(stringResource(R.string.uyku_sa), color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, modifier = Modifier.padding(horizontal = 10.dp))
            UykuTekerlek(dakika, 60, komut) { dakika = it }
            Text(stringResource(R.string.uyku_dk_kisa), color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, modifier = Modifier.padding(horizontal = 10.dp))
        }
        Text(
            stringResource(R.string.uyku_kapanir, kapanis),
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
        )
        SarkiKirpDugme(stringResource(R.string.uyku_baslat, sureYazi), true, Modifier.fillMaxWidth()) {
            UykuSayaci.kur(toplam)
            kapat()
        }
        Spacer(Modifier.height(10.dp))
        if (UykuSayaci.kalanSn > 0) {
            SarkiKirpDugme(stringResource(R.string.uyku_kapat), false, Modifier.fillMaxWidth()) {
                UykuSayaci.kur(0)
                kapat()
            }
        }
        Text(
            stringResource(R.string.iptal),
            color = Color.White.copy(alpha = 0.65f),
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .clickable(onClick = kapat)
                .padding(top = 12.dp, bottom = 4.dp)
        )
    }
}

@Composable
fun GuclendirDialog(model: Mp3Model, kapat: () -> Unit) {
    AltSayfa(stringResource(R.string.ses_guclendir), Ikon.Ses, kapat) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text("%${model.guclendirme}", color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(
                "Max +" + String.format(java.util.Locale.US, "%.1f", model.guclendirme * 5 / 100f).removeSuffix(".0") + " dB",
                color = Color.White.copy(alpha = 0.73f),
                fontSize = 14.sp,
                modifier = Modifier.padding(bottom = 10.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Cubuk(
            deger = model.guclendirme.toFloat(),
            enFazla = 100f,
            surukleniyor = { model.guclendirmeAyarla(it.toInt()) },
            birak = { model.guclendirmeAyarla(it.toInt()) }
        )
        Spacer(Modifier.height(18.dp))
        SarkiKirpDugme(stringResource(R.string.tamam), true, Modifier.fillMaxWidth()) { kapat() }
    }
}

// ---------- Yan menü ----------

@Composable
fun MenuPaneli(ustRenk: () -> Color, dans: Boolean, gucYuzde: Int, eko: () -> Unit, guc: () -> Unit, uyku: () -> Unit, wifi: () -> Unit) {
    val onAyar = Ekolayzer.hepsi.firstOrNull { it.id == Ekolayzer.secili }
    val ekoYazi = if (Ekolayzer.acik) {
        if (onAyar != null) "ON · " + stringResource(onAyar.ad) else "ON"
    } else "OFF"
    ModalDrawerSheet(
        modifier = Modifier.width(240.dp),
        windowInsets = WindowInsets(0, 0, 0, 0), // gradyan durum ve gezinme çubuğunun arkasına da uzansın
        drawerContainerColor = Kart,
        drawerContentColor = Color.White
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .tonZemini(ustRenk)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                Modifier.statusBarsPadding().padding(start = 16.dp, top = 20.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Penguen(36.dp, dans)
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.app_name),
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            MenuSatiri(Ikon.Ayar, stringResource(R.string.ekolayzer), ekoYazi, Ekolayzer.acik, eko)
            MenuSatiri(Ikon.Ses, stringResource(R.string.ses_guclendir), "%$gucYuzde", gucYuzde > 0, guc)
            MenuSatiri(
                Ikon.Zamanlayici,
                stringResource(R.string.uyku_zamanlayici),
                if (UykuSayaci.kalanSn > 0) sureYaz(UykuSayaci.kalanSn * 1000L) else null,
                UykuSayaci.kalanSn > 0,
                uyku
            )
            SabitTemaKarti()
            WifiMenuKarti(wifi)
            val ctx = androidx.compose.ui.platform.LocalContext.current
            MenuSatiri(Ikon.Yildiz, stringResource(R.string.bizi_puanla), stringResource(R.string.bizi_puanla_alt), false) {
                bizimPuanla(ctx)
            }
            MenuSatiri(Ikon.Telegram, stringResource(R.string.telegram_katil), stringResource(R.string.telegram_katil_alt), false) {
                // Telegram yüklüyse uygulamada, değilse tarayıcıda açılır
                runCatching {
                    ctx.startActivity(
                        android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me/mp3indirme"))
                    )
                }
            }
        }
    }
}

@Composable
fun MenuSatiri(simge: ImageVector, yazi: String, alt: String?, aktif: Boolean, tikla: () -> Unit) {
    val ton = LocalTon.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)
            .kalinYuzey({ kartZemin(ton(), aktif) }, 24.dp, 4.dp)
            .clickable(onClick = tikla)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (aktif) Color(0xFF1B5A38) else Yuzey),
            contentAlignment = Alignment.Center
        ) {
            Icon(simge, null, tint = if (aktif) Vurgu else Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(yazi, color = Color.White, fontSize = 15.sp)
            if (alt != null) Text(alt, color = if (aktif) Vurgu else Soluk, fontSize = 12.sp)
        }
    }
}

@Composable
fun SeritParca(
    simge: ImageVector, etiket: String, aktif: Boolean, aciklama: String,
    modifier: Modifier = Modifier, tikla: () -> Unit
) {
    val renk = if (aktif) Vurgu else Color.White
    Row(
        modifier.clickable(onClick = tikla).padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(simge, aciklama, tint = renk, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(etiket, color = renk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun SeritAyirac() {
    Box(Modifier.width(1.dp).height(20.dp).background(Color.White.copy(alpha = 0.14f)))
}


/** Klasörler sekmesi: şarkılar bulundukları klasöre göre gruplanır; klasöre dokununca içindekiler açılır. */
@Composable
fun KlasorEkrani(model: Mp3Model, acik: String?, ac: (String?) -> Unit) {
    val klasorler = remember(model.sarkilar, model.kesmeIdler) {
        model.sarkilar.filter { !it.mixMi && it.id !in model.kesmeIdler && it.klasor.isNotEmpty() }
            .groupBy { it.klasor }
            .toList()
            .sortedBy { it.first.substringAfterLast('/').lowercase() }
    }
    if (acik == null) {
        LazyColumn(contentPadding = PaddingValues(bottom = 8.dp)) {
            if (klasorler.isEmpty() && !model.yukleniyor) item { Text(stringResource(R.string.bos_muzik), color = Soluk, modifier = Modifier.padding(16.dp)) }
            items(klasorler, key = { it.first }) { (yol, sarkilar) ->
                Row(
                    Modifier.fillMaxWidth().clickable { ac(yol) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Ikon.Klasor, null, tint = Vurgu, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(yol.substringAfterLast('/'), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.sarki_sayisi, sarkilar.size), color = Soluk, fontSize = 13.sp, maxLines = 1)
                    }
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(Vurgu).clickable { model.cal(sarkilar, 0) },
                        contentAlignment = Alignment.Center
                    ) { Icon(Ikon.Oynat, null, tint = Color.Black, modifier = Modifier.size(24.dp)) }
                }
            }
        }
    } else {
        val sarkilar = klasorler.firstOrNull { it.first == acik }?.second.orEmpty()
        val listeDurumu = androidx.compose.foundation.lazy.rememberLazyListState()
        var icAra by remember(acik) { mutableStateOf("") }
        val sorgu = duzle(icAra.trim())
        val bulunan = if (sorgu.isEmpty()) sarkilar
            else sarkilar.filter { duzle(it.baslik).contains(sorgu) || duzle(it.sanatci).contains(sorgu) }
        val surukle = rememberSurukle(listeDurumu, bulunan) { model.siraKaydet(it) }
        // Arama yazılıyken sıralama kapalı
        Box(Modifier.fillMaxSize()) {
LazyColumn(if (sorgu.isEmpty()) surukle.tutus else Modifier, state = listeDurumu, contentPadding = PaddingValues(bottom = 8.dp)) {
            item {
                Column {
                    SimgeDugme(Ikon.Geri, { ac(null) }, kutu = 48.dp)
                    Text(
                        acik.substringAfterLast('/'),
                        color = Color.White, fontWeight = FontWeight.Bold, fontSize = 28.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }
            if (sarkilar.isNotEmpty()) item { OynatSatiri(model, sarkilar, yerelAra = icAra, yerelDegis = { icAra = it }) }
            itemsIndexed(surukle.gorunen, key = { _, s -> s.id }, contentType = { _, _ -> "sarki" }) { i, s ->
                    val duzen = surukle.satir(this, s.id)
                SarkiSatiri(s, s.id == model.calanId, s.id == model.calanId && model.caliyor, i > 0, { model.cal(sarkilar, sarkilar.indexOf(s).coerceAtLeast(0)) }, -1, duzen) {
                    val fav = s.id in model.favoriler
                    SimgeDugme(if (fav) Ikon.KalpDolu else Ikon.Kalp, { model.favoriDegistir(s.id) }, if (fav) Vurgu else Soluk, kutu = 40.dp, boyut = 22.dp)
                }
            }
        }
YukariButonu(listeDurumu)
}
    }
}
