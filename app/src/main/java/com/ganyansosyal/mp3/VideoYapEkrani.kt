package com.ganyansosyal.mp3

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
    val katman by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, ayar, model.foto, model.kapak) {
        delay(80)
        value = withContext(Dispatchers.Default) {
            sabitKatman(ayar, model.foto, model.kapak, model.maskot, temaRengi).asImageBitmap()
        }
    }
    val dalga = remember(analiz) { analiz?.dalga(140) }
    val bit by rememberUpdatedState(model.bitMs)
    LaunchedEffect(oynatici.caliyor) { oynatici.izle { bit } }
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
                IconButton(
                    enabled = analiz != null && aktarma == null,
                    onClick = { if (oynatici.caliyor) oynatici.duraklat() else oynatici.oynat(model.basMs, model.bitMs) }
                ) { Icon(if (oynatici.caliyor) Ikon.Duraklat else Ikon.Oynat, "Önizleme") }
                Button(
                    enabled = analiz != null && aktarma == null,
                    onClick = { oynatici.duraklat(); model.olustur(temaRengi) },
                    colors = ButtonDefaults.buttonColors(containerColor = Vurgu, contentColor = Color.Black)
                ) { Text("Oluştur") }
            }
            Box(Modifier.fillMaxWidth().weight(0.46f).padding(8.dp), contentAlignment = Alignment.Center) {
                Onizleme(ayar, katman, analiz, { oynatici.konumMs })
            }
            Column(Modifier.fillMaxWidth().weight(0.54f)) {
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
                        TabRow(selectedTabIndex = sekme, containerColor = Color.Transparent, contentColor = Color.White) {
                            Sekmeler.forEachIndexed { i, ad ->
                                Tab(sekme == i, { sekme = i }, text = { Text(ad, maxLines = 1, fontSize = 13.sp) })
                            }
                        }
                        key(sekme) {
                            Column(
                                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                when (sekme) {
                                    0 -> Kirpici(dalga, model.sureMs, model.basMs, model.bitMs, { oynatici.konumMs }) { b, e ->
                                        model.aralik(b, e)
                                    }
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
    if (yardim) {
        AlertDialog(
            onDismissRequest = { yardim = false },
            confirmButton = { TextButton(onClick = { yardim = false }) { Text("Tamam") } },
            title = { Text("Nasıl kullanılır?") },
            text = { Text("Süre sekmesinde beyaz tutamaçları sürükleyerek aralığı seç. Ekolayzer, görsel ve yazıyı ayarla, oynat düğmesiyle dene, sonra Oluştur’a bas. Video Videolar sekmesine kaydedilir.") }
        )
    }
}

@Composable
private fun Secim(secenekler: List<String>, secili: Int, sec: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        secenekler.forEachIndexed { i, ad ->
            val renk = if (i == secili) Color.Black else Color.White
            Button(
                onClick = { sec(i) },
                colors = ButtonDefaults.buttonColors(containerColor = if (i == secili) Vurgu else Color(0x22FFFFFF), contentColor = renk)
            ) { Text(ad) }
        }
    }
}

@Composable
private fun Ayarci(ad: String, deger: Float, aralik: ClosedFloatingPointRange<Float>, yazi: String, degis: (Float) -> Unit) {
    Column {
        Row {
            Text(ad, Modifier.weight(1f), fontSize = 14.sp)
            Text(yazi, color = Soluk, fontSize = 13.sp)
        }
        Slider(deger, degis, valueRange = aralik, colors = SliderDefaults.colors(thumbColor = Vurgu, activeTrackColor = Vurgu))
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
    Ayarci("Ölçek (genişlik)", a.genislik, 0.4f..1f, yuzde(a.genislik)) { degis(a.copy(genislik = it)) }
    Ayarci("Yükseklik", a.yukseklik, 0.08f..0.38f, yuzde(a.yukseklik)) { degis(a.copy(yukseklik = it)) }
    Ayarci("Çubuk sayısı", a.sayi.toFloat(), 12f..64f, "${a.sayi}") { degis(a.copy(sayi = it.roundToInt())) }
    Ayarci("Çubuk kalınlığı", a.kalinlik, 0.2f..0.9f, yuzde(a.kalinlik)) { degis(a.copy(kalinlik = it)) }
    Ayarci("Opaklık", a.opaklik, 0.2f..1f, yuzde(a.opaklik)) { degis(a.copy(opaklik = it)) }
}

@Composable
private fun GorselAyarlari(model: VideoStudyoModel) {
    val a = model.ayar
    val secici = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        if (it != null) model.fotoSec(it)
    }
    Text("En-boy oranı", fontSize = 14.sp)
    Secim(Oran.entries.map { it.ad }, a.oran.ordinal) { model.ayar = a.copy(oran = Oran.entries[it]) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { secici.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
            Text("Galeriden fotoğraf", color = Color.White)
        }
        if (model.foto != null) TextButton(onClick = { model.fotoSec(null) }) { Text("Kaldır", color = Vurgu) }
    }
    Ayarci("Bulanıklık", a.bulaniklik, 0f..1f, yuzde(a.bulaniklik)) { model.ayar = a.copy(bulaniklik = it) }
    Ayarci("Karartma", a.karartma, 0f..0.85f, yuzde(a.karartma)) { model.ayar = a.copy(karartma = it) }
    Text("Ortadaki görsel", fontSize = 14.sp)
    Secim(Gorsel.entries.map { it.ad }, a.gorsel.ordinal) { model.ayar = a.copy(gorsel = Gorsel.entries[it]) }
    if (a.gorsel != Gorsel.YOK) {
        Ayarci("Görsel boyutu", a.gorselBoyu, 0.25f..0.8f, yuzde(a.gorselBoyu)) { model.ayar = a.copy(gorselBoyu = it) }
    }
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
    Secim(listOf("Görselin altında", "Görselin üstünde"), if (a.yaziUstte) 1 else 0) { degis(a.copy(yaziUstte = it == 1)) }
}
