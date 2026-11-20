package com.ganyansosyal.mp3

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun Ana(model: Mp3Model, izinIste: () -> Unit) {
    var sekme by remember { mutableIntStateOf(0) }
    var acikListe by remember { mutableStateOf<String?>(null) }
    var tamEkran by remember { mutableStateOf(false) }
    var eklenecek by remember { mutableStateOf<Sarki?>(null) }

    LaunchedEffect(model.caliyor, tamEkran) {
        model.konumuYenile()
        while (tamEkran && model.caliyor) {
            delay(500)
            model.konumuYenile()
        }
    }
    BackHandler(enabled = tamEkran) { tamEkran = false }
    BackHandler(enabled = !tamEkran && sekme == 1 && acikListe != null) { acikListe = null }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = { UstBar(sekme) { sekme = it } },
            bottomBar = { if (model.calan != null) MiniOynatici(model) { tamEkran = true } }
        ) { bosluk ->
            Box(
                Modifier
                    .padding(bosluk)
                    .then(if (model.calan == null) Modifier.navigationBarsPadding() else Modifier)
                    .fillMaxSize()
            ) {
                Crossfade(targetState = sekme, label = "sekme") { s ->
                    if (s == 0) {
                        MuzikEkrani(model, izinIste) { eklenecek = it }
                    } else {
                        ListeEkrani(model, acikListe) { acikListe = it }
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = tamEkran,
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            TamOynatici(model) { tamEkran = false }
        }
        eklenecek?.let { s -> ListeSecDialog(model, s) { eklenecek = null } }
    }
}

@Composable
fun UstBar(secili: Int, sec: (Int) -> Unit) {
    Column(Modifier.background(BarMavi).statusBarsPadding()) {
        Text(
            text = stringResource(R.string.app_name),
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        )
        TabRow(
            selectedTabIndex = secili,
            containerColor = BarMavi,
            contentColor = Color.White
        ) {
            Tab(
                selected = secili == 0,
                onClick = { sec(0) },
                text = { Text(stringResource(R.string.sekme_muzik)) }
            )
            Tab(
                selected = secili == 1,
                onClick = { sec(1) },
                text = { Text(stringResource(R.string.sekme_liste)) }
            )
        }
    }
}

@Composable
fun Kapak(albumId: Long, modifier: Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, albumId) {
        value = withContext(Dispatchers.IO) { KapakOnbellek.al(context, albumId) }
    }
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).background(Kart),
        contentAlignment = Alignment.Center
    ) {
        val b = bitmap
        if (b != null) {
            Image(
                bitmap = b.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text("♪", color = Color.Gray, fontSize = 24.sp)
        }
    }
}

@Composable
fun Dugme(simge: String, boyut: TextUnit, renk: Color = Color.White, tikla: () -> Unit) {
    Box(
        Modifier.size(52.dp).clip(CircleShape).clickable(onClick = tikla),
        contentAlignment = Alignment.Center
    ) {
        Text(simge, color = renk, fontSize = boyut)
    }
}

@Composable
fun SarkiKarti(s: Sarki, calan: Boolean, tikla: () -> Unit, ek: @Composable () -> Unit) {
    val bilinmeyen = stringResource(R.string.bilinmeyen)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Kart)
            .clickable(onClick = tikla)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Kapak(s.albumId, Modifier.size(56.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                s.baslik,
                color = if (calan) Vurgu else Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${s.sanatci.ifBlank { bilinmeyen }} • ${sureYaz(s.sure)}",
                color = Color.Gray,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        ek()
    }
}

@Composable
fun MuzikEkrani(model: Mp3Model, izinIste: () -> Unit, ekle: (Sarki) -> Unit) {
    if (!model.izinVar) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(stringResource(R.string.izin_metin), color = Color.Gray, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Button(onClick = izinIste) { Text(stringResource(R.string.izin_ver)) }
        }
    } else if (model.sarkilar.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.bos_muzik), color = Color.Gray)
        }
    } else {
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
            itemsIndexed(model.sarkilar, key = { _, s -> s.id }) { i, s ->
                SarkiKarti(s, s.id == model.calanId, { model.cal(model.sarkilar, i) }) {
                    Dugme("+", 24.sp) { ekle(s) }
                }
            }
        }
    }
}

@Composable
fun ListeEkrani(model: Mp3Model, acik: String?, ac: (String?) -> Unit) {
    var yeniDialog by remember { mutableStateOf(false) }

    if (acik == null) {
        Column(Modifier.fillMaxSize()) {
            Button(
                onClick = { yeniDialog = true },
                modifier = Modifier.padding(12.dp)
            ) { Text(stringResource(R.string.yeni_liste)) }
            if (model.listeler.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.bos_liste), color = Color.Gray)
                }
            } else {
                LazyColumn {
                    items(model.listeler.keys.toList(), key = { it }) { ad ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Kart)
                                .clickable { ac(ad) }
                                .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(ad, color = Color.White, fontWeight = FontWeight.Bold)
                                Text(
                                    stringResource(R.string.sarki_sayisi, model.listeler[ad]?.size ?: 0),
                                    color = Color.Gray,
                                    fontSize = 13.sp
                                )
                            }
                            Dugme("✕", 18.sp, Color.Gray) { model.listeSil(ad) }
                        }
                    }
                }
            }
        }
    } else {
        val sarkilar = (model.listeler[acik] ?: emptyList()).mapNotNull { model.harita[it] }
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dugme("←", 22.sp) { ac(null) }
                Text(
                    acik,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            if (sarkilar.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.liste_bos), color = Color.Gray)
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 8.dp)) {
                    itemsIndexed(sarkilar, key = { _, s -> s.id }) { i, s ->
                        SarkiKarti(s, s.id == model.calanId, { model.cal(sarkilar, i) }) {
                            Dugme("−", 24.sp) { model.listedenCikar(acik, s.id) }
                        }
                    }
                }
            }
        }
    }

    if (yeniDialog) {
        var ad by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { yeniDialog = false },
            title = { Text(stringResource(R.string.yeni_liste)) },
            text = {
                OutlinedTextField(
                    value = ad,
                    onValueChange = { ad = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.liste_adi)) }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    model.listeOlustur(ad)
                    yeniDialog = false
                }) { Text(stringResource(R.string.olustur)) }
            },
            dismissButton = {
                TextButton(onClick = { yeniDialog = false }) { Text(stringResource(R.string.iptal)) }
            }
        )
    }
}

@Composable
fun ListeSecDialog(model: Mp3Model, s: Sarki, kapat: () -> Unit) {
    AlertDialog(
        onDismissRequest = kapat,
        title = { Text(stringResource(R.string.listeye_ekle)) },
        text = {
            if (model.listeler.isEmpty()) {
                Text(stringResource(R.string.once_liste))
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    model.listeler.keys.forEach { ad ->
                        TextButton(onClick = {
                            model.listeyeEkle(ad, s.id)
                            kapat()
                        }) { Text(ad) }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = kapat) { Text(stringResource(R.string.iptal)) }
        }
    )
}

@Composable
fun MiniOynatici(model: Mp3Model, ac: () -> Unit) {
    val s = model.calan ?: return
    val bilinmeyen = stringResource(R.string.bilinmeyen)
    Surface(color = BarMavi, modifier = Modifier.fillMaxWidth().clickable(onClick = ac)) {
        Row(
            modifier = Modifier.navigationBarsPadding().padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Kapak(s.albumId, Modifier.size(48.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    s.baslik,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    s.sanatci.ifBlank { bilinmeyen },
                    color = Color.LightGray,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Dugme("⏮", 20.sp) { model.onceki() }
            Dugme(if (model.caliyor) "⏸" else "▶", 24.sp) { model.oynatDuraklat() }
            Dugme("⏭", 20.sp) { model.sonraki() }
        }
    }
}

@Composable
fun TamOynatici(model: Mp3Model, kapat: () -> Unit) {
    val s = model.calan
    val bilinmeyen = stringResource(R.string.bilinmeyen)
    var surukle by remember { mutableStateOf<Float?>(null) }
    val enFazla = if (model.sure > 0) model.sure.toFloat() else 1f

    Column(
        Modifier
            .fillMaxSize()
            .background(Zemin)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
            Dugme("⌄", 28.sp) { kapat() }
        }
        Spacer(Modifier.weight(1f))
        if (s != null) {
            Kapak(s.albumId, Modifier.fillMaxWidth().aspectRatio(1f))
            Spacer(Modifier.height(24.dp))
            Text(
                s.baslik,
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                s.sanatci.ifBlank { bilinmeyen },
                color = Color.Gray,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(16.dp))
        Slider(
            value = (surukle ?: model.konum.toFloat()).coerceIn(0f, enFazla),
            onValueChange = { surukle = it },
            onValueChangeFinished = {
                surukle?.let { model.git(it.toLong()) }
                surukle = null
            },
            valueRange = 0f..enFazla,
            colors = SliderDefaults.colors(thumbColor = Vurgu, activeTrackColor = Vurgu)
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(sureYaz((surukle ?: model.konum.toFloat()).toLong()), color = Color.Gray, fontSize = 13.sp)
            Text(sureYaz(model.sure), color = Color.Gray, fontSize = 13.sp)
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Dugme("⇄", 22.sp, if (model.karistir) Vurgu else Color.Gray) { model.karistirDegistir() }
            Dugme("⏮", 26.sp) { model.onceki() }
            Box(
                Modifier.size(72.dp).clip(CircleShape).background(Vurgu).clickable { model.oynatDuraklat() },
                contentAlignment = Alignment.Center
            ) {
                Text(if (model.caliyor) "⏸" else "▶", color = Color.White, fontSize = 30.sp)
            }
            Dugme("⏭", 26.sp) { model.sonraki() }
            Dugme(
                if (model.tekrar == Player.REPEAT_MODE_ONE) "↻¹" else "↻",
                22.sp,
                if (model.tekrar == Player.REPEAT_MODE_OFF) Color.Gray else Vurgu
            ) { model.tekrarDegistir() }
        }
        Spacer(Modifier.weight(1f))
    }
}
