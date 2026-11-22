package com.ganyansosyal.mp3

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Uygulama maskotu. Beyaz yuvarlak içinde olduğu için kapak rengi ne olursa olsun net görünür.
 * dans = true iken müzikle sallanır; dokununca zıplar.
 */
@Composable
fun Penguen(boyut: Dp, dans: Boolean = false, modifier: Modifier = Modifier, zipla: Boolean = true) {
    val salla = remember { Animatable(0f) }
    val ziplama = remember { Animatable(0f) }
    val kapsam = rememberCoroutineScope()

    LaunchedEffect(dans) {
        if (dans) {
            salla.animateTo(-4f, tween(275))
            while (true) {
                salla.animateTo(4f, tween(550))
                salla.animateTo(-4f, tween(550))
            }
        } else {
            salla.animateTo(0f, tween(300))
        }
    }

    val tikla = if (zipla) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) {
            kapsam.launch {
                ziplama.animateTo(1f, tween(180))
                ziplama.animateTo(0f, tween(260))
            }
        }
    } else Modifier

    Image(
        painter = painterResource(R.drawable.ic_launcher),
        contentDescription = null,
        modifier = modifier
            .size(boyut)
            .graphicsLayer {
                val s = salla.value
                val z = ziplama.value
                rotationZ = s
                translationY = -(abs(s) * 0.6f + z * 10f) * density
                val olcek = 1f + 0.1f * z
                scaleX = olcek
                scaleY = olcek
            }
            .then(tikla)
    )
}
