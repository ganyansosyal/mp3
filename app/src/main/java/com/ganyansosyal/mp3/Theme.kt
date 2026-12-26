package com.ganyansosyal.mp3

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

val Zemin = Color(0xFF121212)
val Kart = Color(0xFF1E1E1E)
val Yuzey = Color(0xFF282828)
val Soluk = Color(0xFFB3B3B3)
val UstRenk = Color(0xFF2D677F) // üst gradyan başlangıcı (varsayılan Petrol teması)
val VarsayilanTon = Color(0xFF2B3A4A) // kapağı olmayan şarkıda mini/tam oynatıcı rengi

// Tek yerden değişir: Spotify yeşili. Mavi isterseniz 0xFF2196F3 yapın.
val Vurgu = Color(0xFF1ED760)

// Kart kenarları (boyut değiştirmez, sadece çizgi ve zemin)
val Cerceve = Color(0x33FFFFFF)
val KartZemin = Color(0x0FFFFFFF)
val VurguZemin = Color(0xFF12402A)

// Gradyanın alt ucu: siyaha değil, aynı rengin çok hafif koyusu (0f = hiç koyulaşma, 1f = siyah)
fun altTon(c: Color): Color = lerp(c, Color.Black, 0.65f)

// Arka plan "Yuvarlaklar" deseni şiddeti (0..1). Demoda seçilen: %30.
const val DesenSiddeti = 0.30f

/** Rengin tonunu (derece), açıklığını kaydırıp verilen şeffaflıkla döndürür (HSL). */
fun hslTon(c: Color, dh: Float, dl: Float, alfa: Float): Color {
    val r = c.red; val g = c.green; val b = c.blue
    val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
    val d = mx - mn
    var l = (mx + mn) / 2f
    val s = if (d == 0f) 0f else d / (1f - abs(2f * l - 1f))
    var h = when {
        d == 0f -> 0f
        mx == r -> ((g - b) / d).mod(6f)
        mx == g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    } * 60f
    h = (h + dh + 360f) % 360f
    l = (l + dl).coerceIn(0f, 0.95f)
    val k = (1f - abs(2f * l - 1f)) * s
    val x = k * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - k / 2f
    val (r1, g1, b1) = when ((h / 60f).toInt()) {
        0 -> Triple(k, x, 0f)
        1 -> Triple(x, k, 0f)
        2 -> Triple(0f, k, x)
        3 -> Triple(0f, x, k)
        4 -> Triple(x, 0f, k)
        else -> Triple(k, 0f, x)
    }
    return Color(r1 + m, g1 + m, b1 + m, alfa)
}

/** Üç yumuşak daire: kapak renginden türeyen, ekrana göre oranlı. */
fun DrawScope.yuvarlaklar(ton: Color, a: Float = DesenSiddeti) {
    yuvarlakCiz(
        hslTon(ton, 55f, 0.22f, 0.26f * a),
        hslTon(ton, -25f, 0.22f, 0.22f * a),
        hslTon(ton, 30f, 0.26f, 0.34f * a)
    )
}

private fun DrawScope.yuvarlakCiz(c1: Color, c2: Color, c3: Color) {
    val w = size.width
    val h = size.height
    // Keskin kenar yok: renk merkezden dışa doğru eriyip kaybolur
    fun leke(c: Color, r: Float, merkez: Offset) =
        drawCircle(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), center = merkez, radius = r), r, merkez)
    leke(c1, w * 0.97f, Offset(w * 0.90f, h * 0.92f))
    leke(c2, w * 0.97f, Offset(0f, h * 0.52f))
    leke(c3, w * 0.86f, Offset(w, h * 0.18f))
}

/**
 * Gradyan + yuvarlak zemin. Fırça ve daire renkleri (HSL hesabı) yalnızca ton değişince yeniden
 * üretilir; ton sabitken her çizimde sadece hazır nesneler çizilir. Tonu çizim aşamasında okur.
 */
fun Modifier.tonZemini(ton: () -> Color): Modifier = this.drawWithCache {
    var son = Color.Unspecified
    var firca: Brush = SolidColor(Color.Transparent)
    var c1 = Color.Transparent
    var c2 = Color.Transparent
    var c3 = Color.Transparent
    onDrawBehind {
        val t = ton()
        if (t != son) {
            son = t
            firca = Brush.verticalGradient(listOf(t, altTon(t)))
            c1 = hslTon(t, 55f, 0.22f, 0.26f * DesenSiddeti)
            c2 = hslTon(t, -25f, 0.22f, 0.22f * DesenSiddeti)
            c3 = hslTon(t, 30f, 0.26f, 0.34f * DesenSiddeti)
        }
        drawRect(firca)
        yuvarlakCiz(c1, c2, c3)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Mp3Tema(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Vurgu,
            onPrimary = Color.Black,
            background = Zemin,
            surface = Zemin,
            surfaceVariant = Kart,
            onBackground = Color.White,
            onSurface = Color.White
        ),
        content = {
            // Liste başında/sonunda yaylanma (esneme) efekti kapalı
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.foundation.LocalOverscrollConfiguration provides null,
                content = content
            )
        }
    )
}
