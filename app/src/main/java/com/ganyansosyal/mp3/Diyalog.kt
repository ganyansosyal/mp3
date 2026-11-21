package com.ganyansosyal.mp3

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
