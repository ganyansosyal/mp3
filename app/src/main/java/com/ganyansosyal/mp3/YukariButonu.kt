package com.ganyansosyal.mp3

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Liste aşağı kaydırılınca sağ altta çıkan "Yukarı" butonu; rengi seçili temaya uyar. */
@Composable
fun BoxScope.YukariButonu(durum: LazyListState, esik: Int = 5) {
    val goster by remember(durum) { derivedStateOf { durum.firstVisibleItemIndex >= esik } }
    val kapsam = rememberCoroutineScope()
    val ton = LocalTon.current()
    AnimatedVisibility(
        visible = goster,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 14.dp)
    ) {
        Box(
            Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.18f))
                // İlerleme halkası: listede ne kadar aşağıda olunduğunu gösterir
                .drawBehind {
                    val bilgi = durum.layoutInfo
                    val ilk = bilgi.visibleItemsInfo.firstOrNull()
                    val kalan = bilgi.totalItemsCount - bilgi.visibleItemsInfo.size
                    val oran = if (ilk == null || kalan <= 0) 1f else
                        ((durum.firstVisibleItemIndex + durum.firstVisibleItemScrollOffset.toFloat() / ilk.size.coerceAtLeast(1)) / kalan)
                            .coerceIn(0f, 1f)
                    drawArc(Color.White, startAngle = -90f, sweepAngle = 360f * oran, useCenter = true)
                }
                .padding(3.dp)
                .clip(CircleShape)
                .background(lerp(ton, Color.Black, 0.45f))
                .clickable { kapsam.launch { durum.animateScrollToItem(0) } },
            contentAlignment = Alignment.Center
        ) {
            Icon(Ikon.Yukari, stringResource(R.string.yukari_cik), tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}
