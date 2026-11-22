package com.ganyansosyal.mp3

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs

@Composable
fun EkolayzerEkrani(ustRenk: () -> Color, kapat: () -> Unit) {
    var sheet by remember { mutableStateOf(false) }
    val aktif = Ekolayzer.acik

    Column(
        Modifier
            .fillMaxSize()
            .background(Zemin)
            .drawBehind {
                    drawRect(Brush.verticalGradient(listOf(ustRenk(), altTon(ustRenk()))))
                    yuvarlaklar(ustRenk())
                }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SimgeDugme(Ikon.Geri, kapat)
            Text(
                stringResource(R.string.ekolayzer),
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(start = 8.dp)
            )
            Switch(
                checked = aktif,
                onCheckedChange = { Ekolayzer.acikDegistir() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.Black,
                    checkedTrackColor = Vurgu,
                    uncheckedThumbColor = Soluk,
                    uncheckedTrackColor = Yuzey
                )
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.on_ayarlar),
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Text(
                stringResource(R.string.daha_fazla) + "  ›",
                color = Soluk,
                fontSize = 15.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { sheet = true }
                    .padding(8.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            Ekolayzer.hepsi.chunked(2).forEach { cift ->
                Column(Modifier.padding(end = 8.dp)) {
                    cift.forEach { p ->
                        OnAyarHap(
                            stringResource(p.ad),
                            Ekolayzer.secili == p.id,
                            aktif,
                            Modifier.width(110.dp)
                        ) { Ekolayzer.onAyarSec(p.id) }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth()) {
            Ekolayzer.bantlar.forEachIndexed { i, oran ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    val db = Ekolayzer.db(oran)
                    Text(
                        if (db > 0) "+$db" else "$db",
                        color = if (aktif) Color.White else Soluk,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    DikeyCubuk(
                        deger = oran,
                        aktif = aktif,
                        degisti = { Ekolayzer.bantAyarla(i, it) },
                        birak = { Ekolayzer.kaydet() }
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        frekansYaz(Ekolayzer.frekans.getOrElse(i) { 0 }),
                        color = Soluk,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        var teshis by remember { mutableStateOf("") }
        LaunchedEffect(Unit) {
            while (true) {
                val kazanc = Ekolayzer.kazancDb.map { it.toInt() }.joinToString(",")
                teshis = "İşlemci: " + Ekolayzer.formatBilgi + " · blok: " + Ekolayzer.islenenBlok +
                    " · açık: " + Ekolayzer.etkin + " · kazanç: " + kazanc
                kotlinx.coroutines.delay(500)
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(teshis, color = Soluk, fontSize = 11.sp)
    }
    if (sheet) OnAyarSheet(ustRenk()) { sheet = false }
}

@Composable
private fun OnAyarHap(yazi: String, secili: Boolean, aktif: Boolean, modifier: Modifier, tikla: () -> Unit) {
    val ton = LocalTon.current
    Box(
        modifier
            .height(44.dp)
            .kalinYuzey({ if (secili) Vurgu else yuzeyZemin(ton()) }, 50.dp, 3.dp)
            .clickable(enabled = aktif, onClick = tikla),
        contentAlignment = Alignment.Center
    ) {
        Text(
            yazi,
            color = if (secili) Color.Black else if (aktif) Color.White else Soluk,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnAyarSheet(ton: Color, kapat: () -> Unit) {
    val eskiSecili = remember { Ekolayzer.secili }
    val eskiBantlar = remember { Ekolayzer.bantlar }
    var sor by remember { mutableStateOf(false) }
    val degisti = Ekolayzer.secili != eskiSecili
    ModalBottomSheet(
        // Seçim anında uygulanır (dinleyerek denenir). Uygula'ya basmadan kapatılırsa sorulur.
        onDismissRequest = { if (degisti) sor = true else kapat() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = androidx.compose.ui.graphics.lerp(Kart, ton, 0.22f),
        contentColor = Color.White
    ) {
        Column(Modifier.padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.on_ayar_sec),
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    stringResource(R.string.uygula),
                    color = Vurgu,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { kapat() }
                        .padding(8.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            val sonListe = Ekolayzer.son.mapNotNull { id -> Ekolayzer.hepsi.firstOrNull { it.id == id } }
            if (sonListe.isNotEmpty()) OnAyarGrubu(R.string.eko_grup_son, sonListe, Ekolayzer.secili) { Ekolayzer.onAyarSec(it) }
            OnAyarGrubu(R.string.eko_grup_populer, Ekolayzer.populer, Ekolayzer.secili) { Ekolayzer.onAyarSec(it) }
            OnAyarGrubu(R.string.eko_grup_turler, Ekolayzer.turler, Ekolayzer.secili) { Ekolayzer.onAyarSec(it) }
            OnAyarGrubu(R.string.eko_grup_ton, Ekolayzer.ton, Ekolayzer.secili) { Ekolayzer.onAyarSec(it) }
            Spacer(Modifier.height(24.dp).navigationBarsPadding())
        }
    }
    if (sor) {
        val ad = Ekolayzer.hepsi.firstOrNull { it.id == Ekolayzer.secili }?.ad
        AlertDialog(
            onDismissRequest = { sor = false },
            containerColor = Yuzey,
            titleContentColor = Color.White,
            textContentColor = Vurgu,
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.uygula) + "?") },
            text = { if (ad != null) Text(stringResource(ad), fontSize = 18.sp, fontWeight = FontWeight.Bold) },
            confirmButton = {
                TextButton(onClick = { sor = false; kapat() }) {
                    Text(stringResource(R.string.uygula), color = Vurgu, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    Ekolayzer.geriYukle(eskiSecili, eskiBantlar)
                    sor = false
                    kapat()
                }) { Text(stringResource(R.string.iptal), color = Soluk) }
            }
        )
    }
}

@Composable
private fun OnAyarGrubu(
    baslik: Int,
    liste: List<Ekolayzer.OnAyar>,
    secim: String,
    sec: (String) -> Unit
) {
    Text(
        stringResource(baslik),
        color = Color.White,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(vertical = 10.dp)
    )
    liste.chunked(3).forEach { satir ->
        Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            satir.forEach { p ->
                OnAyarHap(stringResource(p.ad), secim == p.id, true, Modifier.weight(1f)) { sec(p.id) }
            }
            repeat(3 - satir.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
fun DikeyCubuk(deger: Float, aktif: Boolean, degisti: (Float) -> Unit, birak: () -> Unit) {
    Canvas(
        Modifier
            .width(40.dp)
            .height(240.dp)
            .pointerInput(aktif) {
                detectTapGestures { o ->
                    if (aktif) {
                        degisti(yDegeri(o.y, size.height.toFloat(), 14.dp.toPx()))
                        birak()
                    }
                }
            }
            .pointerInput(aktif) {
                detectVerticalDragGestures(
                    onDragStart = { o ->
                        if (aktif) degisti(yDegeri(o.y, size.height.toFloat(), 14.dp.toPx()))
                    },
                    onDragEnd = { birak() },
                    onDragCancel = { birak() }
                ) { degisim, _ ->
                    degisim.consume()
                    if (aktif) degisti(yDegeri(degisim.position.y, size.height.toFloat(), 14.dp.toPx()))
                }
            }
    ) {
        val pay = 14.dp.toPx()
        val h = size.height - 2 * pay
        val cx = size.width / 2f
        val cy = size.height / 2f
        val kalin = 8.dp.toPx()
        val ty = pay + (1f - (deger + 1f) / 2f) * h
        val a = if (aktif) 1f else 0.4f
        drawRoundRect(
            Color.White.copy(alpha = 0.12f),
            Offset(cx - kalin / 2f, pay),
            Size(kalin, h),
            CornerRadius(kalin / 2f)
        )
        drawRoundRect(
            Vurgu.copy(alpha = a),
            Offset(cx - kalin / 2f, minOf(ty, cy)),
            Size(kalin, abs(ty - cy)),
            CornerRadius(kalin / 2f)
        )
        val tw = 32.dp.toPx()
        val th = 24.dp.toPx()
        drawRoundRect(
            Color(0xFF3A404C).copy(alpha = a),
            Offset(cx - tw / 2f, ty - th / 2f),
            Size(tw, th),
            CornerRadius(6.dp.toPx())
        )
        drawRoundRect(
            Vurgu.copy(alpha = a),
            Offset(cx - 8.dp.toPx(), ty - 1.dp.toPx()),
            Size(16.dp.toPx(), 2.dp.toPx()),
            CornerRadius(1.dp.toPx())
        )
    }
}

private fun yDegeri(y: Float, boy: Float, pay: Float): Float {
    val f = ((y - pay) / (boy - 2 * pay)).coerceIn(0f, 1f)
    return 1f - 2f * f
}

private fun frekansYaz(miliHz: Int): String {
    val hz = miliHz / 1000f
    if (hz < 1000f) return "${hz.toInt()} Hz"
    val k = hz / 1000f
    return if (k == k.toInt().toFloat()) "${k.toInt()} kHz" else String.format(Locale.US, "%.1f kHz", k)
}
