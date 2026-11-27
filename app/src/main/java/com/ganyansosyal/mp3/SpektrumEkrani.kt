package com.ganyansosyal.mp3

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.lerp
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Müzik en fazla bu kadar işlenir (bellek ve süre güvenliği). */
private const val AZAMI_US = 10 * 60 * 1_000_000L

private const val HAZIR = 0
private const val ISLENIYOR = 1
private const val TAMAM = 2
private const val HATA = 3

private fun adiBul(ctx: Context, uri: Uri): String =
    runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty()

/**
 * "Audio Spectrum Video Oluştur" penceresi: şarkı + arka plan (video/görsel) + kalite seçilir,
 * buton müzikle hareket eden spektrum çubuklarını videoya işleyip galeriye kaydeder.
 * Renkler MaterialTheme / LocalTon'dan gelir. İşlem sürerken pencere kapanmaz, "İptal" ile durdurulur.
 */
@OptIn(UnstableApi::class)
@Composable
fun SpektrumVideoDialogu(sarkilar: List<Sarki>, ilk: Sarki, yenile: () -> Unit, kapat: () -> Unit) {
    val ctx = LocalContext.current
    val kapsam = rememberCoroutineScope()
    val yazi = MaterialTheme.colorScheme.onSurface
    val vurgu = MaterialTheme.colorScheme.primary

    var muzik by remember { mutableStateOf<Uri?>(ilk.uri) }
    var muzikAd by remember { mutableStateOf<String?>(ilk.baslik) }
    var arka by remember { mutableStateOf<Uri?>(null) }
    var arkaAd by remember { mutableStateOf<String?>(null) }
    var arkaVideo by remember { mutableStateOf(false) }
    var kalite by remember { mutableStateOf(SpektrumKalite.HD) }
    var durum by remember { mutableIntStateOf(HAZIR) }
    var ilerleme by remember { mutableFloatStateOf(0f) }
    var asama by remember { mutableIntStateOf(0) } // 0 analiz, 1 videoya işleme
    var sarkiListesi by remember { mutableStateOf(false) }
    var gorev by remember { mutableStateOf<Job?>(null) }

    val muzikSec = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { muzik = u; muzikAd = adiBul(ctx, u); durum = HAZIR }
    }
    val arkaSec = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            arka = u
            arkaAd = adiBul(ctx, u)
            arkaVideo = ctx.contentResolver.getType(u)?.startsWith("video/") == true
            durum = HAZIR
        }
    }

    val calisiyor = durum == ISLENIYOR
    // İşlem sürerken ekran kapanmasın (uzun süren kodlama kesilmesin)
    val gorunum = LocalView.current
    DisposableEffect(calisiyor) {
        gorunum.keepScreenOn = calisiyor
        onDispose { gorunum.keepScreenOn = false }
    }

    val renk = vurgu.toArgb()
    fun baslat() {
        val m = muzik ?: return
        val a = arka ?: return
        durum = ISLENIYOR
        ilerleme = 0f
        asama = 0
        gorev = kapsam.launch {
            val bilgi = arkaBilgisi(ctx, a, arkaVideo)
            if (bilgi == null) { durum = HATA; return@launch }
            val sp = spektrumCikar(ctx, m, AZAMI_US) { ilerleme = it * 0.2f }
            if (sp == null) { durum = HATA; return@launch }
            asama = 1
            val ok = spektrumVideoUret(ctx, m, a, bilgi, kalite, renk, sp) { ilerleme = 0.2f + it * 0.8f }
            durum = if (ok) TAMAM else HATA
            if (ok) {
                yenile()
                Toast.makeText(ctx, ctx.getString(R.string.sv_kaydedildi), Toast.LENGTH_LONG).show()
            }
        }
    }

    if (sarkiListesi) {
        SarkiSecSayfasi(
            sarkilar,
            { x -> muzik = x.uri; muzikAd = x.baslik; durum = HAZIR; sarkiListesi = false },
            { sarkiListesi = false; muzikSec.launch(arrayOf("audio/*")) }
        ) { sarkiListesi = false }
    }
    AltSayfa(stringResource(R.string.sv_baslik), Ikon.Esitleyici, { if (!calisiyor) kapat() }) {
        if (calisiyor) {
            Text(
                stringResource(if (asama == 0) R.string.sv_analiz else R.string.sv_isleniyor),
                color = yazi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold
            )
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
                durum = HAZIR
            }
        } else {
            SecimKarti(
                Ikon.Nota, stringResource(R.string.sv_sarki),
                muzikAd ?: stringResource(R.string.sv_sec)
            ) { sarkiListesi = true }
            Spacer(Modifier.height(8.dp))
            SecimKarti(
                Ikon.ResimEkle, stringResource(R.string.sv_arka),
                arkaAd ?: stringResource(R.string.sv_sec_arka)
            ) { arkaSec.launch(arrayOf("video/*", "image/*")) }
            Spacer(Modifier.height(14.dp))

            Text(stringResource(R.string.sv_kalite), color = yazi.copy(alpha = 0.7f), fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (k in SpektrumKalite.values()) {
                    KaliteSecenegi(k.etiket, kalite == k, Modifier.weight(1f)) { kalite = k }
                }
            }
            Spacer(Modifier.height(14.dp))

            when (durum) {
                HATA -> {
                    Text(
                        stringResource(R.string.sv_hata),
                        color = MaterialTheme.colorScheme.error, fontSize = 14.sp,
                        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                }
                TAMAM -> {
                    Text(
                        stringResource(R.string.sv_kaydedildi),
                        color = vurgu, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
            if (durum == TAMAM) {
                SarkiKirpDugme(stringResource(R.string.tamam), true, Modifier.fillMaxWidth()) { kapat() }
            } else {
                // Seçim eksikse buton soluk ve pasif görünür
                Box(Modifier.fillMaxWidth().then(if (muzik != null && arka != null) Modifier else Modifier.alpha(0.4f))) {
                    SarkiKirpDugme(stringResource(R.string.sv_olustur), true, Modifier.fillMaxWidth()) {
                        if (muzik != null && arka != null) baslat()
                        else Toast.makeText(ctx, ctx.getString(R.string.sv_eksik), Toast.LENGTH_SHORT).show()
                    }
                }
                Spacer(Modifier.height(2.dp))
                SarkiKirpDugme(stringResource(R.string.iptal), false, Modifier.fillMaxWidth()) { kapat() }
            }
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
