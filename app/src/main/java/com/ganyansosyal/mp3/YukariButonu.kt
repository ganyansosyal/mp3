package com.ganyansosyal.mp3

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** Liste aşağı kaydırılınca sağ altta çıkan "Yukarı" butonu; rengi seçili temaya uyar. */
@Composable
fun BoxScope.YukariButonu(durum: LazyListState) {
    val goster by remember(durum) { derivedStateOf { durum.firstVisibleItemIndex >= 5 } }
    val kapsam = rememberCoroutineScope()
    val ton = LocalTon.current()
    AnimatedVisibility(
        visible = goster,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 14.dp)
    ) {
        Row(
            Modifier
                .height(36.dp)
                .clip(CircleShape)
                .background(lerp(ton, Color.White, 0.3f))
                .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                .clickable { kapsam.launch { durum.animateScrollToItem(0) } }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Ikon.Yukari, null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.yukari_cik), color = Color.White, fontSize = 13.sp)
        }
    }
}
