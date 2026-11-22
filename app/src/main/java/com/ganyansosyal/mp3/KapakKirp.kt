package com.ganyansosyal.mp3

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.ImageBitmap

/**
 * Kapak ayarlama: kare çerçevenin içinde resmi sürükleyip yakınlaştırır.
 * Kaydet'e basınca çerçevede görünen kısım kare kapak olur.
 */
@Composable
fun KapakKirpEkrani(resim: Bitmap, kaydet: (Bitmap) -> Unit, iptal: () -> Unit) {
    Dialog(
        onDismissRequest = iptal,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(stringResource(R.string.kapak_ayarla), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.kapak_ipucu), color = Soluk, fontSize = 13.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))

            var zoom by remember { mutableFloatStateOf(1f) }        // 1 = çerçeveyi tam dolduran en küçük boyut
            var ox by remember { mutableFloatStateOf(0f) }          // resim merkezinin çerçeve merkezine göre kayması (px)
            var oy by remember { mutableFloatStateOf(0f) }
            var kenar by remember { mutableFloatStateOf(0f) }       // çerçeve kenarı (px)

            val bw = resim.width.toFloat()
            val bh = resim.height.toFloat()

            fun olcek(): Float = (if (kenar > 0f) maxOf(kenar / bw, kenar / bh) else 1f) * zoom
            fun sinirla() {
                val o = olcek()
                val mx = maxOf(0f, (bw * o - kenar) / 2f)
                val my = maxOf(0f, (bh * o - kenar) / 2f)
                ox = ox.coerceIn(-mx, mx)
                oy = oy.coerceIn(-my, my)
            }

            BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(Color(0xFF111111))) {
                kenar = constraints.maxWidth.toFloat()
                val gorsel = remember(resim) { resim.asImageBitmap() }
                Canvas(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTransformGestures { _, pan, z, _ ->
                            zoom = (zoom * z).coerceIn(1f, 5f)
                            ox += pan.x
                            oy += pan.y
                            sinirla()
                        }
                    }
                ) {
                    val o = olcek()
                    val w = bw * o
                    val h = bh * o
                    drawIntoCanvas { c ->
                        val hedef = Rect(
                            (size.width / 2f + ox - w / 2f).toInt(),
                            (size.height / 2f + oy - h / 2f).toInt(),
                            (size.width / 2f + ox + w / 2f).toInt(),
                            (size.height / 2f + oy + h / 2f).toInt()
                        )
                        c.nativeCanvas.drawBitmap(resim, null, hedef, Paint(Paint.FILTER_BITMAP_FLAG))
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Slider(
                value = zoom,
                onValueChange = { zoom = it; sinirla() },
                valueRange = 1f..5f,
                colors = SliderDefaults.colors(thumbColor = Vurgu, activeTrackColor = Vurgu)
            )
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF2A2A2A)).clickable(onClick = iptal),
                    contentAlignment = Alignment.Center
                ) { Text(stringResource(R.string.iptal), color = Color.White, fontWeight = FontWeight.Bold) }
                Box(
                    Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(Vurgu).clickable {
                        val o = olcek()
                        val sol = bw / 2f + (-kenar / 2f - ox) / o
                        val ust = bh / 2f + (-kenar / 2f - oy) / o
                        val boy = kenar / o
                        val kaynak = Rect(
                            sol.toInt().coerceIn(0, resim.width - 1),
                            ust.toInt().coerceIn(0, resim.height - 1),
                            (sol + boy).toInt().coerceIn(1, resim.width),
                            (ust + boy).toInt().coerceIn(1, resim.height)
                        )
                        val cikis = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888)
                        android.graphics.Canvas(cikis).drawBitmap(resim, kaynak, Rect(0, 0, 900, 900), Paint(Paint.FILTER_BITMAP_FLAG))
                        kaydet(cikis)
                    },
                    contentAlignment = Alignment.Center
                ) { Text(stringResource(R.string.kirp_kaydet), color = Color.Black, fontWeight = FontWeight.Bold) }
            }
        }
    }
}
