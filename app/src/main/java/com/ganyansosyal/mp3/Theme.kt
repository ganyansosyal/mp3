package com.ganyansosyal.mp3

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

val Zemin = Color(0xFF121212)
val Kart = Color(0xFF1E1E1E)
val Yuzey = Color(0xFF282828)
val Soluk = Color(0xFFB3B3B3)
val UstRenk = Color(0xFF16405E) // üst gradyan başlangıcı
val VarsayilanTon = Color(0xFF2B3A4A) // kapağı olmayan şarkıda mini/tam oynatıcı rengi

// Tek yerden değişir: Spotify yeşili. Mavi isterseniz 0xFF2196F3 yapın.
val Vurgu = Color(0xFF1ED760)

// Kart kenarları (boyut değiştirmez, sadece çizgi ve zemin)
val Cerceve = Color(0x33FFFFFF)
val KartZemin = Color(0x0FFFFFFF)
val VurguZemin = Color(0xFF12402A)

// Gradyanın alt ucu: siyaha değil, aynı rengin çok hafif koyusu (0f = hiç koyulaşma, 1f = siyah)
fun altTon(c: Color): Color = lerp(c, Color.Black, 0.10f)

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
        content = content
    )
}
