package com.ganyansosyal.mp3

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Zemin = Color(0xFF121212)
val Kart = Color(0xFF1E1E1E)
val BarMavi = Color(0xFF0B4F7F)
val Vurgu = Color(0xFF2196F3)

@Composable
fun Mp3Tema(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Vurgu,
            background = Zemin,
            surface = Zemin,
            surfaceVariant = Kart,
            onBackground = Color.White,
            onSurface = Color.White
        ),
        content = content
    )
}
