package com.ganyansosyal.mp3

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

/** İnternette (YouTube) müzik arama sayfası: telefondaki şarkılarla karışmaz. */
@Composable
fun AramaSayfasi(model: Mp3Model) {
    val akis: AkisAramaModel = viewModel()
    val akisKapsam = rememberCoroutineScope()
    var akisSecilen by remember { mutableStateOf<String?>(null) }
    val baglam = LocalContext.current
    val odakYonet = LocalFocusManager.current

    // İnternet araması yalnızca klavyedeki ara tuşuna veya öneriye basınca başlar
    // Aranan metin modelde tutulur: başka sekmeye gidip dönünce sonuçlar kaybolmaz
    val gonderilen = akis.gonderilen
    LaunchedEffect(model.ara) { if (model.ara.isBlank()) akis.gonderilen = "" }
    val internetAra = gonderilen.length >= 2
    LaunchedEffect(gonderilen) { akis.yaz(if (internetAra) gonderilen else "") }
    // Öneriler kullanıcı yazdıkça açılır; arama başlayınca (tuş veya öneri) kapanır
    var yaziliyor by remember { mutableStateOf(false) }
    val oneriAcik = model.ara.trim().length >= 2 && yaziliyor
    LaunchedEffect(model.ara, oneriAcik) { akis.oneriYaz(if (oneriAcik) model.ara else "") }
    val oneriler = if (oneriAcik) akis.oneriler else emptyList()

    val listeDurumu = rememberLazyListState()
    // Klavye yalnızca parmakla kaydırınca kapanır (öneriler için otomatik kaydırma kapatmasın)
    val surukleniyor by listeDurumu.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(surukleniyor) {
        if (surukleniyor) odakYonet.clearFocus()
    }
    // Öneriler listenin en üstüne eklenir; sonuçlar kaydırılmışsa görünmez kalıyordu
    LaunchedEffect(oneriler) {
        if (oneriler.isNotEmpty()) listeDurumu.scrollToItem(0)
    }

    Column(Modifier.fillMaxSize()) {
        AramaKutusu(model.ara, { model.aramaYaz(it); yaziliyor = true }, { yaziliyor = false; akis.gonderilen = model.ara.trim() }, odaklan = akis.gonderilen.isEmpty())

        Box(Modifier.weight(1f)) {
LazyColumn(Modifier.fillMaxSize(), state = listeDurumu, contentPadding = PaddingValues(bottom = 8.dp)) {
            items(oneriler.size, key = { "oneri_" + oneriler[it] }) { i ->
                val o = oneriler[i]
                val sekil = RoundedCornerShape(
                    topStart = if (i == 0) 20.dp else 0.dp, topEnd = if (i == 0) 20.dp else 0.dp,
                    bottomStart = if (i == oneriler.lastIndex) 20.dp else 0.dp, bottomEnd = if (i == oneriler.lastIndex) 20.dp else 0.dp
                )
                Row(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(sekil)
                        .background(Color.Black.copy(alpha = 0.5f))
                        .clickable { yaziliyor = false; model.aramaYaz(o); akis.gonderilen = o; odakYonet.clearFocus() }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Ikon.Ara, null, tint = Soluk, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(o, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (internetAra) {
                if (akis.yukleniyor) {
                    item(key = "internet_yukleniyor") {
                        Text(Sabitler.ARANIYOR, color = Soluk, fontSize = 14.sp, modifier = Modifier.padding(start = 16.dp, top = 4.dp))
                    }
                } else if (akis.sonuclar.isEmpty()) {
                    item(key = "internet_bos") {
                        Text(
                            akis.hata ?: Sabitler.INTERNET_SONUC_YOK,
                            color = Soluk, fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                } else {
                    itemsIndexed(akis.sonuclar, key = { _, p -> "akis_" + p.id }) { _, p ->
                        val buCalan = model.akisMi && model.akisParca?.id == p.id
                        KalinKart(secili = akisSecilen == p.id || buCalan, koseler = 16.dp, cerceve = buCalan, tikla = {
                            if (akisSecilen == null) {
                                akisSecilen = p.id
                                akisKapsam.launch {
                                    val ses = AkisDeposu.sesUrl(p.url)
                                    akisSecilen = null
                                    if (ses != null) {
                                        model.akisCal(listOf(p.copy(url = ses)), 0)
                                        // Arama açık kalsın: kullanıcı sırayla dinleyip karar versin
                                        odakYonet.clearFocus()
                                    } else {
                                        android.widget.Toast.makeText(baglam, Sabitler.CALINAMADI, android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        }) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 84.dp)
                                    .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
                                    .padding(start = 12.dp, end = 14.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Kapak kartın içinde, kenarlardan boşluklu yuvarlak kutuda
                                coil.compose.AsyncImage(
                                    model = p.kapak,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x33FFFFFF))
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                    Text(
                                        p.baslik,
                                        color = if (model.akisMi && model.akisParca?.id == p.id) Vurgu else Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis
                                    )
                                    if (p.sureSn > 0) {
                                        Text(sureYaz(p.sureSn * 1000L), color = Soluk, fontSize = 13.sp, maxLines = 1)
                                    }
                                }
                                IndirDugmesi(p)
                            }
                        }
                    }
                    // Listenin sonuna inilince sıradaki sayfa yüklenir
                    item(key = "internet_devam") {
                        LaunchedEffect(akis.sonuclar.size) { akis.dahaYukle() }
                        if (akis.devamVar || akis.dahaYukleniyor) {
                            Text(Sabitler.ARANIYOR, color = Soluk, fontSize = 14.sp, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp))
                        }
                    }
                }
            }
        }
YukariButonu(listeDurumu)
}
    }
}
