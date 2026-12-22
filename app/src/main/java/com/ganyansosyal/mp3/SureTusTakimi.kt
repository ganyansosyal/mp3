package com.ganyansosyal.mp3

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Süre için rakam tuş takımı: değişecek rakama dokunulur, yazınca sıradakine geçilir. */
@Composable
fun SureTusTakimi(baslik: String, saniye: Long, kapat: () -> Unit, uygula: (Long) -> Unit) {
    val rakamlar = remember {
        mutableStateListOf<Int>().apply {
            listOf(saniye / 3600, saniye / 60 % 60, saniye % 60).forEach {
                add((it / 10 % 10).toInt())
                add((it % 10).toInt())
            }
        }
    }
    // Bir saatten kısa sürede imleç dakikadan başlar
    var yer by remember { mutableIntStateOf(if (saniye >= 3600) 0 else 2) }
    var degisti by remember { mutableStateOf(false) }

    fun bas(tus: String) {
        when (tus) {
            "⌫" -> {
                yer = (yer - 1).coerceAtLeast(0)
                rakamlar[yer] = 0
                degisti = true
            }
            "✓" -> {
                // Hiç yazılmadıysa süre olduğu gibi kalır
                if (degisti) {
                    fun ikili(i: Int) = rakamlar[i] * 10L + rakamlar[i + 1]
                    uygula(ikili(0) * 3600 + ikili(2) * 60 + ikili(4))
                }
                kapat()
            }
            else -> {
                rakamlar[yer] = tus.toInt()
                yer = (yer + 1).coerceAtMost(5)
                degisti = true
            }
        }
    }

    val zemin = lerp(LocalTon.current(), Color.Black, 0.35f)
    Dialog(onDismissRequest = kapat, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .clickable(remember { MutableInteractionSource() }, null, onClick = kapat),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(zemin)
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(baslik, color = Color.White.copy(alpha = 0.65f), fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    for (i in 0..5) {
                        if (i == 2 || i == 4) Text(":", color = Color.White, fontSize = 36.sp, modifier = Modifier.padding(horizontal = 4.dp))
                        Box(
                            Modifier
                                .padding(horizontal = 1.dp)
                                .size(width = 32.dp, height = 52.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (i == yer) Vurgu else Color.White.copy(alpha = 0.08f))
                                .clickable { yer = i },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${rakamlar[i]}", color = if (i == yer) Color.Black else Color.White, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "✓")).forEach { sira ->
                    Row(Modifier.widthIn(max = 340.dp).padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        sira.forEach { tus ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(58.dp)
                                    .clip(CircleShape)
                                    .background(if (tus == "✓") Vurgu else Color.White.copy(alpha = 0.12f))
                                    .clickable { bas(tus) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(tus, color = if (tus == "✓") Color.Black else Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}
