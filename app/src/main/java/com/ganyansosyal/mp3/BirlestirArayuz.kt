package com.ganyansosyal.mp3

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Üstte görünen yönlendirme: "Birleştirmek istediğiniz diğer şarkılara dokunun" + çıkış (X). */
@Composable
fun BirlestirUstUyari(kapat: () -> Unit, modifier: Modifier = Modifier) {
    val vurgu = MaterialTheme.colorScheme.primary
    val yazi = MaterialTheme.colorScheme.onSurface
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(vurgu.copy(alpha = 0.16f))
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Ikon.Karistir, null, tint = vurgu, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(R.string.birlestir_uyari),
            color = yazi,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f).padding(vertical = 12.dp)
        )
        SimgeDugme(Ikon.Kapat, kapat, yazi.copy(alpha = 0.7f), kutu = 40.dp, boyut = 20.dp)
    }
}

/**
 * Altta görünen işlem çubuğu: "3/10 şarkı", toplam süre ve vurgulu "Tek MP3 Yap" düğmesi.
 * En az 2 şarkı seçilene kadar düğme soluk görünür (dokununca açıklama çıkar).
 */
@Composable
fun BirlestirAltCubugu(sayi: Int, toplamMs: Long, tikla: () -> Unit, modifier: Modifier = Modifier) {
    val ton = LocalTon.current
    val yazi = MaterialTheme.colorScheme.onSurface
    val vurgu = MaterialTheme.colorScheme.primary
    Row(
        modifier
            .fillMaxWidth()
            // kalinYuzey şeridi kutunun dışına taşar: altta boşluk bırak
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)
            .kalinYuzey({ yuzeyZemin(ton()) }, 24.dp, 3.dp)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.birlestir_sayac, sayi, BIRLESTIR_MAKS),
                color = if (sayi >= BIRLESTIR_MAKS) vurgu else yazi,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                stringResource(R.string.birlestir_toplam, videoSure(toplamMs)),
                color = yazi.copy(alpha = 0.65f),
                fontSize = 13.sp,
                maxLines = 1
            )
        }
        SarkiKirpDugme(
            stringResource(R.string.birlestir_buton),
            true,
            Modifier.width(150.dp).graphicsLayer { alpha = if (sayi >= 2) 1f else 0.45f },
            tikla
        )
    }
}

/** Seçim modunda satırın başındaki rozet: seçiliyse sıra numarası, değilse boş halka. */
@Composable
fun SecimRozeti(sira: Int) {
    val vurgu = MaterialTheme.colorScheme.primary
    val yazi = MaterialTheme.colorScheme.onSurface
    Box(
        Modifier
            .size(28.dp)
            .clip(CircleShape)
            .then(
                if (sira > 0) Modifier.background(vurgu)
                else Modifier.border(2.dp, yazi.copy(alpha = 0.5f), CircleShape)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (sira > 0) {
            Text(
                sira.toString(),
                color = MaterialTheme.colorScheme.onPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/** Birleştirme sürerken açılan ilerleme sayfası. Dışarı dokunmayla kapanmaz; yalnızca İptal ile durur. */
@Composable
fun BirlestirIlerlemeSayfasi(adet: Int, ilerleme: () -> Float, iptal: () -> Unit) {
    val yazi = MaterialTheme.colorScheme.onSurface
    AltSayfa(stringResource(R.string.birlestir_baslik), Ikon.Karistir, {}) {
        Text(
            stringResource(R.string.sarki_sayisi, adet),
            color = yazi.copy(alpha = 0.65f),
            fontSize = 13.sp
        )
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { ilerleme().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = yazi.copy(alpha = 0.15f)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "%" + (ilerleme() * 100).toInt(),
            color = yazi.copy(alpha = 0.7f),
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        SarkiKirpDugme(stringResource(R.string.iptal), false, Modifier.fillMaxWidth()) { iptal() }
    }
}
