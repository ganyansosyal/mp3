package com.ganyansosyal.mp3

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

fun sureYazisi(ms: Long): String {
    val s = (ms + 500) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
    else "%02d:%02d".format(s / 60, s % 60)
}

/** Dalga formu üzerinde çift tutamaçlı kırpıcı. */
@Composable
fun Kirpici(
    dalga: FloatArray, sureMs: Long, basMs: Long, bitMs: Long, konumMs: () -> Long,
    degis: (Long, Long) -> Unit
) {
    val bas by rememberUpdatedState(basMs)
    val bit by rememberUpdatedState(bitMs)
    val bildir by rememberUpdatedState(degis)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(96.dp).padding(horizontal = 14.dp)
                .pointerInput(sureMs) {
                    var basTutamaci = true
                    var x = 0f
                    detectHorizontalDragGestures(onDragStart = { nokta ->
                        x = nokta.x
                        val ms = nokta.x / size.width * sureMs
                        basTutamaci = abs(ms - bas) <= abs(ms - bit)
                    }) { olay, fark ->
                        olay.consume()
                        x += fark
                        val ms = (x / size.width * sureMs).toLong()
                        if (basTutamaci) bildir(ms.coerceAtMost(bit - 1000), bit)
                        else bildir(bas, ms.coerceAtLeast(bas + 1000))
                    }
                }
        ) {
            val sol = basMs.toFloat() / sureMs * size.width
            val sag = bitMs.toFloat() / sureMs * size.width
            val adim = size.width / dalga.size
            for (i in dalga.indices) {
                val h = (dalga[i] * size.height * 0.85f).coerceAtLeast(3f)
                val x = i * adim
                drawRect(
                    if (x + adim / 2 in sol..sag) Vurgu else Color(0x44FFFFFF),
                    Offset(x, (size.height - h) / 2), Size(adim * 0.65f, h)
                )
            }
            for (x in floatArrayOf(sol, sag)) {
                drawRect(Color.White, Offset(x - 1.5.dp.toPx(), 0f), Size(3.dp.toPx(), size.height))
                drawRoundRect(
                    Color.White, Offset(x - 8.dp.toPx(), size.height / 2 - 18.dp.toPx()),
                    Size(16.dp.toPx(), 36.dp.toPx()), CornerRadius(8.dp.toPx())
                )
            }
            val k = konumMs()
            if (k in basMs..bitMs) {
                drawRect(Color(0xFFFF5252), Offset(k.toFloat() / sureMs * size.width, 0f), Size(2.dp.toPx(), size.height))
            }
        }
        @Composable
        fun uc(ad: String, deger: Long, ayarla: (Long) -> Unit) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("$ad  ${sureYazisi(deger)}", color = Color.White, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { ayarla(deger - 1000) }) { Text("-1 sn", color = Color.White) }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { ayarla(deger + 1000) }) { Text("+1 sn", color = Color.White) }
            }
        }
        uc("Başlangıç", basMs) { degis(it.coerceAtMost(bitMs - 1000), bitMs) }
        uc("Bitiş", bitMs) { degis(basMs, it.coerceAtLeast(basMs + 1000)) }
        Text("Seçilen: ${sureYazisi(bitMs - basMs)} / ${sureYazisi(sureMs)}", color = Color.White)
        Text(
            "Video süresi: ${sureYazisi(bitMs - basMs)} • yaklaşık ${(tahminiBoyut(bitMs - basMs) / 1_000_000).coerceAtLeast(1)} MB",
            color = Soluk, fontSize = 13.sp
        )
        TextButton(onClick = { degis(0L, sureMs) }) { Text("Tam Şarkı", color = Vurgu) }
    }
}
