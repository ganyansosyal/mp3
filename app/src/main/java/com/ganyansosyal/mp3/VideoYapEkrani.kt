package com.ganyansosyal.mp3

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val Sekmeler = listOf("Süre", "Ekolayzer", "Görsel", "Yazı")

@Composable
fun VideoYapSayfasi(s: Sarki, yenile: () -> Unit, kapat: () -> Unit) {
    val model: VideoStudyoModel = viewModel()
    LaunchedEffect(s.id) { model.ac(s) }
    DisposableEffect(Unit) { onDispose { model.kapandi() } }
    val sarki = model.sarki ?: return
    val ton = LocalTon.current
    val tema = remember { ton() }
    val temaRengi = lerp(tema, Color.Black, 0.2f).toArgb()
    val zemin = lerp(tema, Color.Black, 0.65f)
    val ayar = model.ayar
    val analiz = model.analiz
    val aktarma = model.aktarma
    val oynatici = rememberOnizleyici(sarki.uri)
    var sekme by remember { mutableIntStateOf(0) }
    var yardim by remember { mutableStateOf(false) }

    // Sabit katman yalnızca görünümü değiştiğinde, arka planda yeniden çizilir
    // Yalnızca çubukları ilgilendiren ayarlar arka planı yeniden çizdirmez
    val d = Ayar()
    val zeminAyari = ayar.copy(
        stil = d.stil, genislik = d.genislik, sayi = d.sayi,
        kalinlik = d.kalinlik, palet = d.palet, opaklik = d.opaklik
    )
    val katman by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, zeminAyari, model.foto) {
        delay(200) // sürgü hareket ederken beklenir
        value = withContext(Dispatchers.Default) {
            sabitKatman(zeminAyari, model.foto, temaRengi).asImageBitmap()
        }
    }
    val dalga = remember(analiz) { analiz?.dalga(140) }
    val bit by rememberUpdatedState(model.bitMs)
    LaunchedEffect(oynatici.caliyor, oynatici.tur) { oynatici.izle { bit } }
    LaunchedEffect(model.basMs, model.bitMs) {
        if (oynatici.konumMs < model.basMs || oynatici.konumMs >= model.bitMs) oynatici.git(model.basMs)
    }
    LaunchedEffect(aktarma != null) { if (aktarma != null) oynatici.duraklat() }

    val gorunum = LocalView.current
    DisposableEffect(aktarma != null) {
        gorunum.keepScreenOn = aktarma != null
        onDispose { gorunum.keepScreenOn = false }
    }
    val ilkBitis = remember { model.bitenSayisi }
    LaunchedEffect(model.bitenSayisi) { if (model.bitenSayisi != ilkBitis) yenile() }
    BackHandler(onBack = kapat)

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(
            Modifier.fillMaxSize().background(zemin)
                .pointerInput(Unit) { detectTapGestures { } }
                .systemBarsPadding().imePadding()
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = kapat) { Icon(Ikon.Kapat, "Kapat") }
                Text("Video Yap Studio", fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                TextButton(onClick = { yardim = true }) { Text("?", color = Color.White, fontSize = 18.sp) }
                Button(
                    enabled = analiz != null && aktarma == null,
                    onClick = { oynatici.duraklat(); model.olustur(temaRengi) },
                    colors = ButtonDefaults.buttonColors(containerColor = Vurgu, contentColor = Color.Black)
                ) { Text("Oluştur") }
            }
            // Önizleme orana göre yer kaplar; altında boşluk kalmaz
            val enFazla = (LocalConfiguration.current.screenHeightDp * 0.4f).dp
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                val boy = minOf(enFazla, maxWidth * (ayar.oran.boy.toFloat() / ayar.oran.en))
                Onizleme(ayar, katman, analiz, { oynatici.konumMs }, Modifier.height(boy))
            }
            val hazir = analiz != null && aktarma == null
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(if (hazir) Vurgu else Vurgu.copy(alpha = 0.35f))
                        .clickable(enabled = hazir) {
                            if (oynatici.caliyor) oynatici.duraklat() else oynatici.oynat(model.basMs, model.bitMs)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (oynatici.caliyor) Ikon.Duraklat else Ikon.Oynat, "Önizleme", tint = Color.Black, modifier = Modifier.size(30.dp))
                }
            }
            Column(Modifier.fillMaxWidth().weight(1f)) {
                val hata = model.hata
                when {
                    aktarma != null -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Hazırlanıyor: %${(aktarma * 100).toInt()}  •  ${sarki.baslik}")
                        LinearProgressIndicator(progress = { aktarma }, color = Vurgu, modifier = Modifier.fillMaxWidth())
                        Text("Bitene kadar uygulamayı kapatma.", color = Soluk, fontSize = 13.sp)
                        OutlinedButton(onClick = { model.iptalEt() }) { Text("İptal", color = Color.White) }
                    }
                    hata != null -> Text(hata, Modifier.padding(24.dp))
                    analiz == null || dalga == null -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Şarkı inceleniyor: %${(model.analizYuzde * 100).toInt()}")
                        LinearProgressIndicator(progress = { model.analizYuzde }, color = Vurgu, modifier = Modifier.fillMaxWidth())
                    }
                    else -> {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Sekmeler.forEachIndexed { i, ad ->
                                KucukHap(ad, sekme == i, Modifier.weight(1f)) { sekme = i }
                            }
                        }
                        key(sekme) {
                            Column(
                                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                when (sekme) {
                                    0 -> Kirpici(
                                        dalga, model.sureMs, model.basMs, model.bitMs, { oynatici.konumMs },
                                        degis = { b, e -> model.aralik(b, e) },
                                        birakildi = {
                                            // Yeni başlangıçtan çal
                                            oynatici.git(model.basMs)
                                            oynatici.oynat(model.basMs, model.bitMs)
                                        },
                                        ara = { ms ->
                                            oynatici.git(ms)
                                            oynatici.oynat(model.basMs, model.bitMs)
                                        }
                                    )
                                    1 -> EkolayzerAyarlari(ayar) { model.ayar = it }
                                    2 -> GorselAyarlari(model)
                                    else -> YaziAyarlari(ayar) { model.ayar = it }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (yardim) YardimPenceresi(tema) { yardim = false }
}

/** "Nasıl kullanılır?" penceresi: menü kartlarıyla aynı kalın, yuvarlak tasarım. */
@Composable
private fun YardimPenceresi(tema: Color, kapat: () -> Unit) {
    val adimlar = listOf(
        Triple(Ikon.Zamanlayici, "1. Süreyi seç", "Beyaz tutamaçları sürükle"),
        Triple(Ikon.Ayar, "2. Tasarla", "Ekolayzer, fotoğraf ve yazı"),
        Triple(Ikon.Oynat, "3. Dene", "Yeşil oynat düğmesine bas"),
        Triple(Ikon.Video, "4. Oluştur", "Video “Videolar” sekmesine kaydedilir")
    )
    androidx.compose.ui.window.Dialog(onDismissRequest = kapat) {
        Column(
            Modifier.fillMaxWidth().padding(bottom = 5.dp)
                .kalinYuzey({ kartZemin(tema, false) }, 28.dp, 5.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 16.dp)
        ) {
            Row(
                Modifier.padding(start = 6.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(Yuzey), contentAlignment = Alignment.Center) {
                    Text("?", color = Vurgu, fontSize = 20.sp)
                }
                Spacer(Modifier.width(12.dp))
                Text("Nasıl kullanılır?", color = Color.White, fontSize = 19.sp)
            }
            adimlar.forEach { (simge, baslik, aciklama) ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp)
                        .kalinYuzey({ lerp(tema, Color.Black, 0.5f) }, 24.dp, 4.dp)
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Yuzey), contentAlignment = Alignment.Center) {
                        Icon(simge, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(baslik, color = Color.White, fontSize = 15.sp)
                        Text(aciklama, color = Soluk, fontSize = 12.sp)
                    }
                }
            }
            Box(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp).height(48.dp)
                    .kalinYuzey({ Vurgu }, 24.dp, 4.dp)
                    .clip(CircleShape)
                    .clickable(onClick = kapat),
                contentAlignment = Alignment.Center
            ) {
                Text("Tamam", color = Color.Black, fontSize = 16.sp)
            }
        }
    }
}

/** İnce, küçük seçim düğmesi. */
@Composable
fun KucukHap(ad: String, secili: Boolean = false, modifier: Modifier = Modifier, tikla: () -> Unit) {
    Box(
        modifier.height(32.dp).clip(CircleShape).background(if (secili) Vurgu else Color(0x1FFFFFFF))
            .clickable(onClick = tikla).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(ad, fontSize = 13.sp, maxLines = 1, color = if (secili) Color.Black else Color.White)
    }
}

@Composable
private fun Secim(secenekler: List<String>, secili: Int, sec: (Int) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        secenekler.forEachIndexed { i, ad -> KucukHap(ad, i == secili) { sec(i) } }
    }
}

/** Tek satırlık ince sürgü: ad, çizgi, değer. */
@Composable
private fun Ayarci(ad: String, deger: Float, aralik: ClosedFloatingPointRange<Float>, yazi: String, degis: (Float) -> Unit) {
    val bildir by rememberUpdatedState(degis)
    fun deger(x: Float, en: Int) =
        aralik.start + (x / en).coerceIn(0f, 1f) * (aralik.endInclusive - aralik.start)
    Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(ad, Modifier.width(96.dp), fontSize = 13.sp, maxLines = 1)
        Canvas(
            Modifier.weight(1f).fillMaxHeight().padding(horizontal = 8.dp)
                .pointerInput(aralik) { detectTapGestures { bildir(deger(it.x, size.width)) } }
                .pointerInput(aralik) {
                    detectHorizontalDragGestures { olay, _ ->
                        olay.consume()
                        bildir(deger(olay.position.x, size.width))
                    }
                }
        ) {
            val y = size.height / 2
            val x = ((deger - aralik.start) / (aralik.endInclusive - aralik.start)).coerceIn(0f, 1f) * size.width
            drawLine(Color(0x33FFFFFF), Offset(0f, y), Offset(size.width, y), 3.dp.toPx(), StrokeCap.Round)
            drawLine(Vurgu, Offset(0f, y), Offset(x, y), 3.dp.toPx(), StrokeCap.Round)
            drawCircle(Vurgu, 7.dp.toPx(), Offset(x, y))
        }
        Text(yazi, Modifier.width(40.dp), color = Soluk, fontSize = 12.sp, textAlign = TextAlign.End)
    }
}

private fun yuzde(v: Float) = "%${(v * 100).roundToInt()}"

@Composable
private fun EkolayzerAyarlari(a: Ayar, degis: (Ayar) -> Unit) {
    Secim(Stil.entries.map { it.ad }, a.stil.ordinal) { degis(a.copy(stil = Stil.entries[it])) }
    Text("Dikey konum", fontSize = 14.sp)
    Secim(Konum.entries.map { it.ad }, a.konum.ordinal) { degis(a.copy(konum = Konum.entries[it])) }
    Text("Renk", fontSize = 14.sp)
    Secim(Paletler.map { it.first }, a.palet) { degis(a.copy(palet = it)) }
    Ayarci("Genişlik", a.genislik, 0.4f..1f, yuzde(a.genislik)) { degis(a.copy(genislik = it)) }
    Ayarci("Yükseklik", a.yukseklik, 0.08f..0.38f, yuzde(a.yukseklik)) { degis(a.copy(yukseklik = it)) }
    Ayarci("Çubuk sayısı", a.sayi.toFloat(), 12f..64f, "${a.sayi}") { degis(a.copy(sayi = it.roundToInt())) }
    Ayarci("Kalınlık", a.kalinlik, 0.2f..0.9f, yuzde(a.kalinlik)) { degis(a.copy(kalinlik = it)) }
    Ayarci("Opaklık", a.opaklik, 0.2f..1f, yuzde(a.opaklik)) { degis(a.copy(opaklik = it)) }
}

@Composable
private fun GorselAyarlari(model: VideoStudyoModel) {
    val a = model.ayar
    val secici = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        if (it != null) model.fotoSec(it)
    }
    Secim(Oran.entries.map { it.ad }, a.oran.ordinal) { model.ayar = a.copy(oran = Oran.entries[it]) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        KucukHap(if (model.foto == null) "Fotoğraf seç" else "Fotoğrafı değiştir") {
            secici.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        if (model.foto != null) KucukHap("Kaldır") { model.fotoSec(null) }
    }
    if (model.foto != null) {
        Secim(listOf("Sığdır", "Arka plan yap"), if (a.tamEkran) 1 else 0) { model.ayar = a.copy(tamEkran = it == 1) }
        if (!a.tamEkran) Ayarci("Boyut", a.fotoBoyu, 0.3f..1f, yuzde(a.fotoBoyu)) { model.ayar = a.copy(fotoBoyu = it) }
        Ayarci("Bulanıklık", a.bulaniklik, 0f..1f, yuzde(a.bulaniklik)) { model.ayar = a.copy(bulaniklik = it) }
    }
    Ayarci("Karartma", a.karartma, 0f..0.85f, yuzde(a.karartma)) { model.ayar = a.copy(karartma = it) }
}

@Composable
private fun YaziAyarlari(a: Ayar, degis: (Ayar) -> Unit) {
    OutlinedTextField(
        a.baslik, { degis(a.copy(baslik = it)) }, label = { Text("Şarkı adı") },
        singleLine = true, modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        a.altYazi, { degis(a.copy(altYazi = it)) }, label = { Text("Sanatçı / etiket") },
        singleLine = true, modifier = Modifier.fillMaxWidth()
    )
    Ayarci("Yazı boyutu", a.yaziBoyu, 0.6f..1.6f, yuzde(a.yaziBoyu)) { degis(a.copy(yaziBoyu = it)) }
    Secim(listOf("Sola", "Ortaya", "Sağa"), a.hiza) { degis(a.copy(hiza = it)) }
    Secim(listOf("Fotoğrafın altında", "Fotoğrafın üstünde"), if (a.yaziUstte) 1 else 0) { degis(a.copy(yaziUstte = it == 1)) }
}
