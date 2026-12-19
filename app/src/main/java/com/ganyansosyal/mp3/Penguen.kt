package com.ganyansosyal.mp3

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

private val PngTuruncu = Color(0xFFF97316)
private val PngKoyu = Color(0xFF1F2937)
private val PngBeyaz = Color(0xFFFFFFFF)
private val PngSiyah = Color(0xFF111111)
private val PngSari = Color(0xFFFBBF24)
private val PngYesil = Color(0xFF22C55E)
private val PngSapkaKirmizi = Color(0xFFD62F3F)
private val PngSapkaKurk = Color(0xFFF7F9FC)
private val PngSapkaCizgi = Color(0xFFBCC5D2)

/**
 * Uygulama maskotu (vektör çizim, resim dosyası yok).
 * - Göz kırpma ve etrafa bakma: her zaman, müzik durunca da sürer.
 * - dans = true iken: ritimle zıplama (gövde ezilip uzar), kulaklık vuruşu ve uçuşan notalar.
 * - Dokununca takla atar.
 * Beyaz yuvarlak zemin üzerinde olduğu için kapak rengi ne olursa olsun net görünür.
 */
@Composable
fun Penguen(boyut: Dp, dans: Boolean = false, modifier: Modifier = Modifier, zipla: Boolean = true) {
    val vurus = remember { Animatable(0f) }      // 0..1 ritim
    val goz = remember { Animatable(1f) }        // 1 açık, 0.1 kırpık
    val bakis = remember { Animatable(0f) }      // -1 sol, 0 orta, 1 sağ
    val faz = remember { Animatable(0f) }        // nota uçuş fazı 0..1
    val notaGor = remember { Animatable(0f) }    // notaların görünürlüğü
    val takla = remember { Animatable(0f) }      // dokunma animasyonu 0..1
    val kapsam = rememberCoroutineScope()

    // Gözler: müzikten bağımsız, hep çalışır. Animasyon sadece göz kırparken/bakarken kare üretir.
    LaunchedEffect(Unit) {
        launch {
            while (true) {
                delay(2800L + Random.nextLong(1800L))
                goz.animateTo(0.1f, tween(70))
                goz.animateTo(1f, tween(90))
            }
        }
        launch {
            while (true) {
                delay(1500L + Random.nextLong(1800L))
                bakis.animateTo(listOf(-1f, 0f, 1f).random(), tween(200))
            }
        }
    }

    // Ritim: sadece çalarken
    LaunchedEffect(dans) {
        if (dans) {
            while (true) {
                vurus.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
                vurus.animateTo(0f, tween(300, easing = FastOutSlowInEasing))
            }
        } else {
            vurus.animateTo(0f, tween(250))
        }
    }

    // Notalar: sadece çalarken
    LaunchedEffect(dans) {
        if (dans) {
            launch { notaGor.animateTo(1f, tween(300)) }
            while (true) {
                faz.snapTo(0f)
                faz.animateTo(1f, tween(1800, easing = LinearEasing))
            }
        } else {
            notaGor.animateTo(0f, tween(300))
        }
    }

    val tikla = if (zipla) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) {
            kapsam.launch {
                takla.snapTo(0f)
                takla.animateTo(1f, tween(550, easing = FastOutSlowInEasing))
                takla.snapTo(0f)
            }
        }
    } else Modifier

    Canvas(
        modifier = modifier
            .size(boyut)
            .graphicsLayer {
                val t = takla.value
                rotationZ = 360f * t
                translationY = -sin(PI * t).toFloat() * 0.16f * size.height
            }
            .then(tikla)
    ) {
        penguenCiz(vurus.value, goz.value, bakis.value, faz.value, notaGor.value)
    }
}

/**
 * Kapağı olmayan şarkılar için sabit (animasyonsuz) maskot. Listede onlarca kopya olabilir,
 * bu yüzden göz kırpma/dans döngüleri yok; verilen alanı (kare) doldurur.
 */
@Composable
fun PenguenKapak(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) { penguenCiz(0f, 1f, 0f, 0f, 0f, kare = true) }
}

/** 96x96'lık tasarım birimlerinde çizer; boyuta göre ölçeklenir. */
private fun DrawScope.penguenCiz(v: Float, goz: Float, bakis: Float, faz: Float, notaGor: Float, kare: Boolean = false) {
    val s = size.minDimension / 96f

    fun elips(cx: Float, cy: Float, rx: Float, ry: Float, c: Color) {
        drawOval(c, Offset((cx - rx) * s, (cy - ry) * s), Size(2f * rx * s, 2f * ry * s))
    }

    // Beyaz zemin: normalde yuvarlak; kapak olarak kullanılırken tüm alanı (kare) doldurur
    if (kare) drawRect(PngBeyaz) else drawCircle(PngBeyaz)

    // Gövde grubu: ritimle zıplar, ayaklardan ezilip uzar
    withTransform({
        translate(0f, -7f * s * v)
        scale(1.05f - 0.08f * v, 0.93f + 0.12f * v, Offset(48f * s, 82f * s))
    }) {
        // Kulaklık bandı
        drawArc(
            color = PngTuruncu,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(22f * s, 18f * s),
            size = Size(52f * s, 52f * s),
            style = Stroke(width = 5f * s, cap = StrokeCap.Round)
        )
        // Ayaklar
        elips(38f, 82f, 7f, 3f, PngTuruncu)
        elips(58f, 82f, 7f, 3f, PngTuruncu)
        // Gövde ve karın
        elips(48f, 54f, 24f, 28f, PngKoyu)
        elips(48f, 64f, 15f, 16f, PngBeyaz)
        // Kulaklık kulaklıkları: vuruşla büyür
        val kulak = 1f + 0.2f * v
        for (cx in floatArrayOf(21.5f, 74.5f)) {
            withTransform({ scale(kulak, kulak, Offset(cx * s, 48f * s)) }) {
                drawRoundRect(
                    PngTuruncu,
                    Offset((cx - 5.5f) * s, 38f * s),
                    Size(11f * s, 20f * s),
                    CornerRadius(5f * s)
                )
            }
        }
        // Gözler: kırpma ve bakış
        withTransform({ scale(1f, goz, Offset(48f * s, 40f * s)) }) {
            elips(40f, 40f, 5f, 5f, PngBeyaz)
            elips(56f, 40f, 5f, 5f, PngBeyaz)
            elips(41f + bakis * 1.8f, 41f, 2f, 2f, PngSiyah)
            elips(57f + bakis * 1.8f, 41f, 2f, 2f, PngSiyah)
        }
        // Gaga
        val gaga = Path().apply {
            moveTo(42f * s, 47f * s)
            lineTo(54f * s, 47f * s)
            lineTo(48f * s, 55f * s)
            close()
        }
        drawPath(gaga, PngTuruncu)
        // Noel modu: sade vektör Noel şapkası (gövdeyle birlikte zıplar; kapak karesinde çizilmez)
        if (!kare && Noel.acik) noelSapkasi(s)
    }

    // Uçuşan notalar
    if (notaGor > 0.01f) {
        val renkler = arrayOf(PngTuruncu, PngSari, PngYesil)
        val xler = floatArrayOf(88f, 8f, 80f)
        val yler = floatArrayOf(30f, 34f, 14f)
        for (i in 0 until 3) {
            val t = (faz + i / 3f) % 1f
            val a = (if (t < 0.2f) t / 0.2f else 1f - (t - 0.2f) / 0.8f) * notaGor
            val dx = 10f * t * s
            val dy = -34f * t * s
            val c = renkler[i].copy(alpha = a.coerceIn(0f, 1f))
            drawOval(c, Offset((xler[i] - 3.2f) * s + dx, (yler[i] - 2.5f) * s + dy), Size(6.4f * s, 5f * s))
            drawRect(c, Offset((xler[i] + 2.4f) * s + dx, (yler[i] - 12f) * s + dy), Size(1.6f * s, 12f * s))
        }
    }
}

/** Başın üstüne oturan, ucu sağa sarkan Noel şapkası (96x96 tasarım birimi). Yalnızca basit şekiller. */
private fun DrawScope.noelSapkasi(s: Float) {
    val kalem = max(1.2f * s, 1f)
    val govde = Path().apply {
        moveTo(34f * s, 22f * s)
        cubicTo(34f * s, 11f * s, 45f * s, 4f * s, 59f * s, 6f * s)
        quadraticBezierTo(68f * s, 8f * s, 70f * s, 15f * s)
        quadraticBezierTo(68f * s, 19f * s, 64f * s, 22f * s)
        close()
    }
    drawPath(govde, PngSapkaKirmizi)
    // Kürk kenar
    val kenarPos = Offset(31f * s, 19.5f * s)
    val kenarBoy = Size(36f * s, 7f * s)
    val kose = CornerRadius(3.5f * s)
    drawRoundRect(PngSapkaKurk, kenarPos, kenarBoy, kose)
    drawRoundRect(PngSapkaCizgi, kenarPos, kenarBoy, kose, style = Stroke(kalem))
    // Ponpon (beyaz zeminde seçilsin diye ince çizgili)
    drawCircle(PngSapkaKurk, 4.6f * s, Offset(70.5f * s, 15.5f * s))
    drawCircle(PngSapkaCizgi, 4.6f * s, Offset(70.5f * s, 15.5f * s), style = Stroke(kalem))
}
