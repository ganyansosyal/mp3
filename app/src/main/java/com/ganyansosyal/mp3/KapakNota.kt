package com.ganyansosyal.mp3

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter

/** Kapağı olmayan şarkı: 3D nota. Renk şarkının kimliğinden gelir, hep aynı kalır; animasyon yok. */
@Composable
fun NotaKapak(kimlik: Long, modifier: Modifier) {
    val nota = rememberVectorPainter(Ikon.Nota)
    Spacer(
        modifier.drawWithCache {
            // Altın açı: art arda gelen kimlikler birbirinden uzak renkler alır
            val ton = (kimlik * 137.508).mod(360.0).toFloat()
            val koyu = Color.hsv((ton + 40f) % 360f, 0.80f, 0.55f)
            val zemin = Brush.linearGradient(
                listOf(Color.hsv(ton, 0.65f, 1f), koyu),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
            val boy = size.minDimension * 0.60f
            val kutu = Size(boy, boy)
            val x = (size.width - boy) / 2f - boy * 0.04f
            val y = (size.height - boy) / 2f - size.height * 0.08f
            val adim = boy * 0.02f
            val golge = ColorFilter.tint(koyu)
            val yuz = ColorFilter.tint(Color.White)
            onDrawBehind {
                drawRect(zemin)
                for (d in 6 downTo 0) {
                    translate(x + d * adim, y + d * adim) {
                        with(nota) { draw(kutu, colorFilter = if (d == 0) yuz else golge) }
                    }
                }
            }
        }
    )
}
