package com.ganyansosyal.mp3

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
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
    degis: (Long, Long) -> Unit,
    /** Aralık değiştirilip bırakıldı. */
    birakildi: () -> Unit,
    /** Kırmızı çubuk bırakıldı: buradan dinle. */
    ara: (Long) -> Unit
) {
    val bitti by rememberUpdatedState(birakildi)
    val atla by rememberUpdatedState(ara)
    var suruklenen by remember { mutableStateOf<Long?>(null) }
    val bas by rememberUpdatedState(basMs)
    val bit by rememberUpdatedState(bitMs)
    val bildir by rememberUpdatedState(degis)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            // Dokunma alanı kenar boşluğunu da kapsar; uçtaki tutamaç rahatça tutulur
            Modifier.fillMaxWidth().height(68.dp)
                .pointerInput(sureMs) {
                    val kenar = 20.dp.toPx()
                    awaitEachGesture {
                        val ilk = awaitFirstDown(requireUnconsumed = false)
                        ilk.consume()
                        val en = size.width - 2 * kenar
                        fun yeri(ms: Long) = kenar + ms.toFloat() / sureMs * en
                        val x = ilk.position.x
                        val basUzak = abs(x - yeri(bas))
                        val bitUzak = abs(x - yeri(bit))
                        // Tutamaçlardan uzakta, seçili bölgenin içi: kırmızı çubuk taşınır
                        if (minOf(basUzak, bitUzak) > 22.dp.toPx() && x > yeri(bas) && x < yeri(bit)) {
                            fun konum(px: Float) = ((px - kenar) / en * sureMs).toLong().coerceIn(bas, bit)
                            suruklenen = konum(x)
                            val tamam = drag(ilk.id) { olay ->
                                olay.consume()
                                suruklenen = konum(olay.position.x)
                            }
                            if (tamam) suruklenen?.let { atla(it) }
                            suruklenen = null
                        } else {
                            val basTutamaci = basUzak <= bitUzak
                            // Parmağın tutamaca göre kayması korunur, tutamaç dokununca sıçramaz
                            val kayma = yeri(if (basTutamaci) bas else bit) - x
                            var degisti = false
                            drag(ilk.id) { olay ->
                                olay.consume()
                                degisti = true
                                val ms = ((olay.position.x + kayma - kenar) / en * sureMs).toLong()
                                if (basTutamaci) bildir(ms.coerceAtMost(bit - 1000), bit)
                                else bildir(bas, ms.coerceAtLeast(bas + 1000))
                            }
                            if (degisti) bitti()
                        }
                    }
                }
                .padding(horizontal = 20.dp)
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
                    Color.White, Offset(x - 8.dp.toPx(), size.height / 2 - 14.dp.toPx()),
                    Size(16.dp.toPx(), 28.dp.toPx()), CornerRadius(8.dp.toPx())
                )
            }
            val k = suruklenen ?: konumMs()
            if (k in basMs..bitMs) {
                val x = k.toFloat() / sureMs * size.width
                drawRect(Color(0xFFFF5252), Offset(x - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
                drawCircle(Color(0xFFFF5252), 6.dp.toPx(), Offset(x, 6.dp.toPx()))
            }
        }
        @Composable
        fun uc(ad: String, deger: Long, ayarla: (Long) -> Unit) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("$ad  ${sureYazisi(deger)}", color = Color.White, modifier = Modifier.weight(1f))
                KucukHap("-1 sn") { ayarla(deger - 1000) }
                Spacer(Modifier.width(8.dp))
                KucukHap("+1 sn") { ayarla(deger + 1000) }
            }
        }
        uc("Başlangıç", basMs) { degis(it.coerceAtMost(bitMs - 1000), bitMs); birakildi() }
        uc("Bitiş", bitMs) { degis(basMs, it.coerceAtLeast(basMs + 1000)); birakildi() }
        Text("Seçilen: ${sureYazisi(bitMs - basMs)} / ${sureYazisi(sureMs)}", color = Color.White)
        Text(
            "Video süresi: ${sureYazisi(bitMs - basMs)} • yaklaşık ${(tahminiBoyut(bitMs - basMs) / 1_000_000).coerceAtLeast(1)} MB",
            color = Soluk, fontSize = 13.sp
        )
        KucukHap("Tam Şarkı") { degis(0L, sureMs); birakildi() }
    }
}
