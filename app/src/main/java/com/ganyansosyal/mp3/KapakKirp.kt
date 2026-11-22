package com.ganyansosyal.mp3

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Boş kalan yerler için: resmi kareyi dolduracak şekilde küçük çizip büyüterek bulanık arka plan yapar. */
private fun bulanikArka(c: android.graphics.Canvas, kucuk: Bitmap, w: Int, h: Int) {
    c.drawBitmap(kucuk, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
    c.drawColor(android.graphics.Color.argb(110, 0, 0, 0))
}

/**
 * Instagram tarzı kapak ayarlama:
 * - Resim kareyi doldurur; tek parmakla kaydır, iki parmakla yakınlaştır (parmakların olduğu noktadan).
 * - Çift dokunuş ya da sol alttaki düğme: doldur <-> tamamı görünsün.
 * - Dokunurken üçlü ızgara çizgileri görünür.
 */
@Composable
fun KapakKirpEkrani(resim: Bitmap, kaydet: (Bitmap) -> Unit, iptal: () -> Unit) {
    Dialog(
        onDismissRequest = iptal,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val bw = resim.width.toFloat()
        val bh = resim.height.toFloat()
        val minZoom = minOf(bw, bh) / maxOf(bw, bh)          // resmin tamamı görünür
        var zoom by remember { mutableFloatStateOf(1f) }       // 1 = kareyi doldurur
        var ox by remember { mutableFloatStateOf(0f) }         // resim merkezinin çerçeve merkezine göre kayması (px)
        var oy by remember { mutableFloatStateOf(0f) }
        var kenar by remember { mutableFloatStateOf(0f) }      // çerçeve kenarı (px)
        var dokunuyor by remember { mutableStateOf(false) }

        val kucuk = remember(resim) {
            val k = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            val s = maxOf(32f / bw, 32f / bh)
            val w = bw * s
            val h = bh * s
            android.graphics.Canvas(k).drawBitmap(
                resim, null,
                android.graphics.RectF((32f - w) / 2f, (32f - h) / 2f, (32f + w) / 2f, (32f + h) / 2f),
                Paint(Paint.FILTER_BITMAP_FLAG)
            )
            k
        }

        fun olcek(): Float = (if (kenar > 0f) maxOf(kenar / bw, kenar / bh) else 1f) * zoom
        fun sinirla() {
            val o = olcek()
            val mx = maxOf(0f, (bw * o - kenar) / 2f)
            val my = maxOf(0f, (bh * o - kenar) / 2f)
            ox = ox.coerceIn(-mx, mx)
            oy = oy.coerceIn(-my, my)
        }
        fun sigdirDoldur() {
            if (minZoom >= 0.999f) return
            zoom = if (zoom > 0.999f) minZoom else 1f
            ox = 0f; oy = 0f
            sinirla()
        }

        Column(
            Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Üst çubuk
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    stringResource(R.string.iptal), color = Color.White, fontSize = 16.sp,
                    modifier = Modifier.clickable(onClick = iptal).padding(vertical = 8.dp)
                )
                Text(stringResource(R.string.kapak_ayarla), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.kirp_kaydet), color = Vurgu, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable {
                        val o = olcek()
                        val f = 900f / kenar
                        val cikis = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888)
                        val cv = android.graphics.Canvas(cikis)
                        bulanikArka(cv, kucuk, 900, 900)
                        val w = bw * o * f
                        val h = bh * o * f
                        val hedef = Rect(
                            (450f + ox * f - w / 2f).toInt(),
                            (450f + oy * f - h / 2f).toInt(),
                            (450f + ox * f + w / 2f).toInt(),
                            (450f + oy * f + h / 2f).toInt()
                        )
                        cv.drawBitmap(resim, null, hedef, Paint(Paint.FILTER_BITMAP_FLAG))
                        kaydet(cikis)
                    }.padding(vertical = 8.dp)
                )
            }

            // Kare çerçeve (kenardan kenara)
            BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f).background(Color(0xFF111111))) {
                kenar = constraints.maxWidth.toFloat()
                Canvas(
                    Modifier.fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                dokunuyor = true
                                do {
                                    val e = awaitPointerEvent(PointerEventPass.Initial)
                                } while (e.changes.any { it.pressed })
                                dokunuyor = false
                            }
                        }
                        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { sigdirDoldur() }) }
                        .pointerInput(Unit) {
                            detectTransformGestures { merkez, pan, z, _ ->
                                val yeni = (zoom * z).coerceIn(minZoom, 5f)
                                val oran = yeni / zoom
                                val cx = merkez.x - kenar / 2f
                                val cy = merkez.y - kenar / 2f
                                ox = (ox - cx) * oran + cx + pan.x
                                oy = (oy - cy) * oran + cy + pan.y
                                zoom = yeni
                                sinirla()
                            }
                        }
                ) {
                    val o = olcek()
                    val w = bw * o
                    val h = bh * o
                    drawIntoCanvas { c ->
                        bulanikArka(c.nativeCanvas, kucuk, size.width.toInt(), size.height.toInt())
                        val hedef = Rect(
                            (size.width / 2f + ox - w / 2f).toInt(),
                            (size.height / 2f + oy - h / 2f).toInt(),
                            (size.width / 2f + ox + w / 2f).toInt(),
                            (size.height / 2f + oy + h / 2f).toInt()
                        )
                        c.nativeCanvas.drawBitmap(resim, null, hedef, Paint(Paint.FILTER_BITMAP_FLAG))
                    }
                    if (dokunuyor) {
                        val cizgi = Color.White.copy(alpha = 0.45f)
                        for (i in 1..2) {
                            val k = size.width * i / 3f
                            drawLine(cizgi, Offset(k, 0f), Offset(k, size.height), strokeWidth = 1.dp.toPx())
                            drawLine(cizgi, Offset(0f, k), Offset(size.width, k), strokeWidth = 1.dp.toPx())
                        }
                    }
                }

                // Sol alt: doldur / sığdır düğmesi
                if (minZoom < 0.999f) {
                    Box(
                        Modifier.align(Alignment.BottomStart).padding(12.dp).size(36.dp)
                            .clip(CircleShape).background(Color(0xCC000000))
                            .clickable { sigdirDoldur() },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(Modifier.size(18.dp)) {
                            val sw = 2.dp.toPx()
                            val st = Stroke(width = sw, cap = StrokeCap.Round)
                            fun cz(a: Offset, b: Offset) = drawLine(Color.White, a, b, strokeWidth = st.width, cap = StrokeCap.Round)
                            val w = size.width
                            val h = size.height
                            cz(Offset(0.15f * w, 0.85f * h), Offset(0.85f * w, 0.15f * h))
                            cz(Offset(0.85f * w, 0.15f * h), Offset(0.45f * w, 0.15f * h))
                            cz(Offset(0.85f * w, 0.15f * h), Offset(0.85f * w, 0.55f * h))
                            cz(Offset(0.15f * w, 0.85f * h), Offset(0.55f * w, 0.85f * h))
                            cz(Offset(0.15f * w, 0.85f * h), Offset(0.15f * w, 0.45f * h))
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.kapak_ipucu), color = Soluk, fontSize = 13.sp,
                textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp)
            )
        }
    }
}
