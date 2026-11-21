package com.ganyansosyal.mp3

import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Ortak modern diyalog: son kapak tonuna boyalı yuvarlak kart, üstte simge, altta yuvarlak düğmeler.
 * Hareketsiz; yalnızca açılırken bir kez çizilir.
 */
@Composable
fun ModernDiyalog(
    baslik: String,
    simge: ImageVector,
    kapat: () -> Unit,
    aciklama: String? = null,
    icerik: @Composable ColumnScope.() -> Unit = {},
    dugmeler: @Composable RowScope.() -> Unit
) {
    val ton = SonTon.renk ?: UstRenk
    val sekil = RoundedCornerShape(32.dp)
    Dialog(onDismissRequest = kapat, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .clip(sekil)
                .background(Brush.verticalGradient(listOf(ton, lerp(ton, Color.Black, 0.55f))))
                .border(1.dp, Color.White.copy(alpha = 0.13f), sekil)
                .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 18.dp)
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(simge, null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text(baslik, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            if (aciklama != null) {
                Spacer(Modifier.height(6.dp))
                Text(aciklama, color = Color.White.copy(alpha = 0.73f), fontSize = 14.sp, lineHeight = 21.sp)
            }
            Spacer(Modifier.height(16.dp))
            icerik()
            Spacer(Modifier.height(2.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { dugmeler() }
        }
    }
}

@Composable
fun RowScope.DiyalogDugme(yazi: String, birincil: Boolean = false, tikla: () -> Unit) {
    Box(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(50))
            .background(if (birincil) Vurgu else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = tikla)
            .padding(horizontal = 8.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            yazi,
            color = if (birincil) Color.Black else Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}

@Composable
fun DiyalogSecenek(yazi: String, modifier: Modifier = Modifier, tikla: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.09f))
            .clickable(onClick = tikla)
            .padding(horizontal = 12.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(yazi, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun DiyalogListesi(icerik: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = icerik
    )
}


// ---------- Alttan açılan sayfa (Demo 2) ----------

/** Alttan açılan, kapak tonuna boyalı sayfa: tutamaç, renkli simge kutusu, başlık, içerik. */
@Composable
fun AltSayfa(
    baslik: String,
    simge: ImageVector,
    kapat: () -> Unit,
    icerik: @Composable ColumnScope.() -> Unit
) {
    val ton = SonTon.renk ?: UstRenk
    val zemin = lerp(ton, Color.Black, 0.35f)
    val parlak = lerp(ton, Color.White, 0.25f)
    Dialog(onDismissRequest = kapat, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val pencere = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            pencere?.apply {
                setGravity(Gravity.BOTTOM)
                setDimAmount(0.5f)
                setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(zemin)
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp)
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.3f))
            )
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(parlak),
                    contentAlignment = Alignment.Center
                ) { Icon(simge, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
                Spacer(Modifier.width(10.dp))
                Text(baslik, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(14.dp))
            icerik()
        }
    }
}

@Composable
private fun SayfaIptal(kapat: () -> Unit) {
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

@Composable
fun YeniListeSayfasi(olustur: (String) -> Unit, kapat: () -> Unit) {
    var ad by remember { mutableStateOf("") }
    val odak = remember { FocusRequester() }
    val parlak = lerp(SonTon.renk ?: UstRenk, Color.White, 0.25f)
    AltSayfa(stringResource(R.string.yeni_liste), Ikon.ListeEkle, kapat) {
        OutlinedTextField(
            value = ad,
            onValueChange = { ad = it },
            singleLine = true,
            placeholder = { Text(stringResource(R.string.liste_adi)) },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = parlak,
                unfocusedBorderColor = Color.White.copy(alpha = 0.3f),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                cursorColor = Vurgu,
                focusedContainerColor = Color.Black.copy(alpha = 0.25f),
                unfocusedContainerColor = Color.Black.copy(alpha = 0.25f),
                focusedPlaceholderColor = Color.White.copy(alpha = 0.55f),
                unfocusedPlaceholderColor = Color.White.copy(alpha = 0.55f)
            ),
            modifier = Modifier.fillMaxWidth().focusRequester(odak)
        )
        LaunchedEffect(Unit) { odak.requestFocus() }
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(Vurgu)
                .clickable { olustur(ad) }
                .padding(vertical = 13.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(stringResource(R.string.olustur), color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        SayfaIptal(kapat)
    }
}

@Composable
fun ListeSecSayfasi(model: Mp3Model, s: Sarki, kapat: () -> Unit) {
    AltSayfa(stringResource(R.string.listeye_ekle), Ikon.ListeEkle, kapat) {
        if (model.listeler.isEmpty()) {
            Text(
                stringResource(R.string.once_liste),
                color = Color.White.copy(alpha = 0.73f),
                fontSize = 14.sp,
                lineHeight = 21.sp
            )
        } else {
            DiyalogListesi {
                model.listeler.keys.forEach { ad ->
                    DiyalogSecenek(ad, Modifier.fillMaxWidth()) {
                        model.listeyeEkle(ad, s.id)
                        kapat()
                    }
                }
            }
        }
        SayfaIptal(kapat)
    }
}

@Composable
fun SarkiAdSayfasi(ilk: String, kaydet: (String) -> Unit, kapat: () -> Unit) {
    var ad by remember { mutableStateOf(ilk) }
    val odak = remember { FocusRequester() }
    val parlak = lerp(SonTon.renk ?: UstRenk, Color.White, 0.25f)
    AltSayfa(stringResource(R.string.ad_degistir), Ikon.Kalem, kapat) {
        OutlinedTextField(
            value = ad,
            onValueChange = { ad = it },
            singleLine = true,
            placeholder = { Text(stringResource(R.string.sarki_adi)) },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = parlak,
                unfocusedBorderColor = Color.White.copy(alpha = 0.3f),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                cursorColor = Vurgu,
                focusedContainerColor = Color.Black.copy(alpha = 0.25f),
                unfocusedContainerColor = Color.Black.copy(alpha = 0.25f),
                focusedPlaceholderColor = Color.White.copy(alpha = 0.55f),
                unfocusedPlaceholderColor = Color.White.copy(alpha = 0.55f)
            ),
            modifier = Modifier.fillMaxWidth().focusRequester(odak)
        )
        LaunchedEffect(Unit) { odak.requestFocus() }
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(Vurgu)
                .clickable { if (ad.isNotBlank()) kaydet(ad) }
                .padding(vertical = 13.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(stringResource(R.string.kirp_kaydet), color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        SayfaIptal(kapat)
    }
}
