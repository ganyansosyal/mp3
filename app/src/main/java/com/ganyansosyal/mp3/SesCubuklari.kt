package com.ganyansosyal.mp3

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color

/**
 * Ana ekran arka planında müziğe göre oynayan ekolayzer çubukları.
 * Yalnızca çizim aşamasını yeniler (liste yeniden kurulmaz), ~30 kare/sn,
 * müzik durup çubuklar oturunca kare isteği tamamen durur.
 */
@Composable
fun SesCubuklari(caliyor: Boolean, modifier: Modifier = Modifier) {
    val gorunen = remember { FloatArray(SesDalgasi.CUBUK) }
    var kare by remember { mutableLongStateOf(0L) }

    LaunchedEffect(caliyor) {
        var son = 0L
        while (true) {
            val t = withFrameNanos { it }
            if (t - son < 30_000_000L) continue
            son = t
            var hareket = false
            for (i in gorunen.indices) {
                val hedef = if (caliyor) SesDalgasi.seviye[i] else 0f
                // hızlı yüksel, yavaş düş
                val yeni = if (hedef > gorunen[i]) hedef else maxOf(hedef, gorunen[i] - 0.05f)
                if (yeni != gorunen[i]) { gorunen[i] = yeni; hareket = true }
            }
            if (hareket) kare = t else if (!caliyor) break
        }
    }

    Canvas(modifier) {
        if (kare < 0L) return@Canvas // yalnızca çizimi tetiklemek için okunur
        val n = gorunen.size
        val dilim = size.width / n
        val kalin = dilim * 0.64f
        val renk = Color.White.copy(alpha = 0.10f)
        for (i in 0 until n) {
            val h = size.height * (0.04f + 0.46f * gorunen[i])
            drawRoundRect(
                color = renk,
                topLeft = Offset(i * dilim + (dilim - kalin) / 2f, size.height - h),
                size = Size(kalin, h),
                cornerRadius = CornerRadius(kalin / 2f)
            )
        }
    }
}
