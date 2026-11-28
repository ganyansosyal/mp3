package com.ganyansosyal.mp3

import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Arka plan türü: düz renk (gradyan), video veya görsel. */
internal enum class StudyoArka { DUZ, VIDEO, GORSEL }

/** Çerçevenin en küçük boyutu (kare boyutuna oran). */
private const val EN_AZ_GENISLIK = 0.10f
private const val EN_AZ_YUKSEKLIK = 0.04f

/** Çerçeve çevresindeki, tutamaçların taşabileceği boşluk. */
private val CERCEVE_PAYI = 24.dp

/**
 * Orta sahne: arka plan (video / görsel / düz renk) + spektrum + CapCut tarzı seçim çerçevesi.
 * Ekranda gördüğün çizim, dışa aktarılan videodaki ile aynı [SpektrumCizici]'den gelir.
 * [konumMs] bir LAMBDA'dır: oynarken yalnızca çizim aşaması yenilenir, yeniden kompozisyon olmaz.
 */
@Composable
internal fun StudyoOnizleme(
    oran: Float,
    ayar: SpektrumAyar,
    degistir: (SpektrumAyar) -> Unit,
    spektrum: Spektrum?,
    analiz: Float,
    konumMs: () -> Long,
    arkaTur: StudyoArka,
    arkaResim: ImageBitmap?,
    duzRenk: Color?,
    ton: Color,
    videoOynatici: ExoPlayer,
    renk: Int,
    modifier: Modifier = Modifier
) {
    val cizici = remember { SpektrumCizici() }
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val pay = CERCEVE_PAYI
        val kullanW = (maxWidth - pay * 2).coerceAtLeast(40.dp)
        val kullanH = (maxHeight - pay * 2).coerceAtLeast(40.dp)
        val gen = minOf(kullanW, kullanH * oran)
        val yuk = gen / oran

        Box(Modifier.size(gen + pay * 2, yuk + pay * 2), contentAlignment = Alignment.Center) {
            // --- Sahne (yuvarlatılmış, kırpılmış) ---
            Box(
                Modifier.size(gen, yuk).clip(RoundedCornerShape(14.dp)).background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                if (arkaTur == StudyoArka.VIDEO) {
                    VideoZemini(videoOynatici, gen, yuk, ayar, spektrum, konumMs)
                } else {
                    Canvas(Modifier.fillMaxSize()) {
                        val yakin = ayar.arkaYakin * (1f + RITIM_ORANI * ayar.ritim * (spektrum?.bas(konumMs() * 1000L) ?: 0f))
                        withTransform({
                            translate(ayar.arkaX * size.width, ayar.arkaY * size.height)
                            scale(yakin, yakin, center)
                        }) {
                            val r = arkaResim
                            if (arkaTur == StudyoArka.GORSEL && r != null) {
                                // Kareyi dolduracak şekilde ortadan kırp (videodaki "sığdır ve kırp" ile aynı)
                                val hedefOran = size.width / size.height
                                val kaynakOran = r.width.toFloat() / r.height
                                val sw = if (kaynakOran > hedefOran) (r.height * hedefOran).toInt() else r.width
                                val sh = if (kaynakOran > hedefOran) r.height else (r.width / hedefOran).toInt()
                                drawImage(
                                    r,
                                    srcOffset = IntOffset((r.width - sw) / 2, (r.height - sh) / 2),
                                    srcSize = IntSize(sw, sh),
                                    dstSize = IntSize(size.width.toInt(), size.height.toInt())
                                )
                            } else if (duzRenk != null) {
                                drawRect(duzRenk)
                            } else {
                                drawRect(Brush.verticalGradient(listOf(ton, altTon(ton))))
                            }
                        }
                    }
                }

                // Karartma + spektrum (videoya işlenenle aynı çizici)
                Canvas(Modifier.fillMaxSize()) {
                    val t = konumMs() * 1000L
                    drawIntoCanvas {
                        cizici.ciz(it.nativeCanvas, size.width.toInt(), size.height.toInt(), spektrum, t, ayar, renk)
                    }
                }

                // Arka plan jesti (her arka plan türünde): tek parmak = kaydır, iki parmak = yakınlaştır/uzaklaştır,
                // çift dokunuş = sıfırla. Spektrum çerçevesi sahnenin dışında/üstünde olduğundan kendi jestleri öncelikli kalır.
                val guncelAyar by rememberUpdatedState(ayar)
                val guncelDegistir by rememberUpdatedState(degistir)
                val genPx = with(LocalDensity.current) { gen.toPx() }
                val yukPx = with(LocalDensity.current) { yuk.toPx() }
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(genPx, yukPx) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val a = guncelAyar
                                val yakin = (a.arkaYakin * zoom).coerceIn(1f, ARKA_EN_COK_YAKIN)
                                val sinir = (yakin - 1f) / 2f
                                guncelDegistir(
                                    a.copy(
                                        arkaYakin = yakin,
                                        arkaX = (a.arkaX + pan.x / genPx).coerceIn(-sinir, sinir),
                                        arkaY = (a.arkaY + pan.y / yukPx).coerceIn(-sinir, sinir)
                                    )
                                )
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = {
                                guncelDegistir(guncelAyar.copy(arkaYakin = 1f, arkaX = 0f, arkaY = 0f))
                            })
                        }
                )

                if (spektrum == null) {
                    Text(
                        stringResource(R.string.sv_analiz_yuzde, (analiz * 100).toInt()),
                        color = Color.White, fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            // --- Seçim çerçevesi (sahnenin dışına taşabilir) ---
            if (ayar.acik) SecimCercevesi(ayar, degistir, gen, yuk, pay)
        }
    }
}

/**
 * Canlı arka plan videosu. TextureView kareyi dolduracak şekilde büyütülür (taşan kısım sahne tarafından kırpılır).
 * Yakınlaştırma / ritim hareketi yalnızca katman (graphicsLayer) aşamasında uygulanır.
 */
@Composable
private fun VideoZemini(
    oyn: ExoPlayer, gen: Dp, yuk: Dp, ayar: SpektrumAyar, spektrum: Spektrum?, konumMs: () -> Long
) {
    var boyut by remember { mutableStateOf(IntSize.Zero) }
    DisposableEffect(oyn) {
        fun oku(v: VideoSize) {
            boyut = if (v.width > 0 && v.height > 0) {
                if (v.unappliedRotationDegrees % 180 != 0) IntSize(v.height, v.width) else IntSize(v.width, v.height)
            } else IntSize.Zero
        }
        oku(oyn.videoSize)
        val dinleyici = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) { oku(videoSize) }
        }
        oyn.addListener(dinleyici)
        onDispose { oyn.removeListener(dinleyici) }
    }
    val kapla = if (boyut.width > 0 && boyut.height > 0) max(gen.value / boyut.width, yuk.value / boyut.height) else 0f
    val gw = if (kapla > 0f) (boyut.width * kapla).dp else gen
    val gh = if (kapla > 0f) (boyut.height * kapla).dp else yuk
    AndroidView(
        factory = { c -> TextureView(c).also { oyn.setVideoTextureView(it) } },
        onRelease = { oyn.clearVideoTextureView(it) },
        modifier = Modifier
            .requiredSize(gw, gh)
            .graphicsLayer {
                val s = ayar.arkaYakin * (1f + RITIM_ORANI * ayar.ritim * (spektrum?.bas(konumMs() * 1000L) ?: 0f))
                scaleX = s
                scaleY = s
                translationX = ayar.arkaX * gen.toPx()
                translationY = ayar.arkaY * yuk.toPx()
            }
    )
}

// ---------------------------------------------------------------------------------------------
// Seçim çerçevesi: taşı, köşelerden orantılı, kenarlardan bağımsız boyutlandır, X ile kaldır
// ---------------------------------------------------------------------------------------------

private const val ARKA_EN_COK_YAKIN = 4f

private enum class CerceveKenar { SOL, SAG, UST, ALT }

/** Sürükleme başında çerçevenin ilk hâli saklanır; toplam hareket bu ilk hâle uygulanır (ham konum, mıknatıs takılmaz). */
private class SurukleTutucu {
    var a: SpektrumAyar = SpektrumAyar()
}

/** Toplam sürükleme miktarını verir; lambdalar güncel tutulur (boyut değişse bile bayat kalmaz). */
@Composable
private fun Modifier.surukleDinle(basla: () -> Unit, surukle: (Offset) -> Unit, bitir: () -> Unit): Modifier {
    val b by rememberUpdatedState(basla)
    val s by rememberUpdatedState(surukle)
    val e by rememberUpdatedState(bitir)
    return this.pointerInput(Unit) {
        var toplam = Offset.Zero
        detectDragGestures(
            onDragStart = { toplam = Offset.Zero; b() },
            onDragEnd = { e() },
            onDragCancel = { e() },
            onDrag = { degisim, miktar ->
                degisim.consume()
                toplam += miktar
                s(toplam)
            }
        )
    }
}

@Composable
private fun SecimCercevesi(ayar: SpektrumAyar, degistir: (SpektrumAyar) -> Unit, gen: Dp, yuk: Dp, pay: Dp) {
    val d = LocalDensity.current
    val dokunus = LocalHapticFeedback.current
    val vurgu = MaterialTheme.colorScheme.primary
    val gp = with(d) { gen.toPx() }
    val yp = with(d) { yuk.toPx() }
    val pp = with(d) { pay.toPx() }
    val guncel by rememberUpdatedState(ayar)
    val tut = remember { SurukleTutucu() }
    var kilavuzX by remember { mutableStateOf(false) }
    var kilavuzY by remember { mutableStateOf(false) }

    // Merkeze oturunca hafif titreşim
    LaunchedEffect(kilavuzX) { if (kilavuzX) dokunus.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    LaunchedEffect(kilavuzY) { if (kilavuzY) dokunus.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

    val basla: () -> Unit = { tut.a = guncel }
    val bitir: () -> Unit = { kilavuzX = false; kilavuzY = false }

    // Çerçevenin px olarak yeri (padding dahil koordinat)
    val kw = ayar.genislik * gp
    val kh = ayar.yukseklik * yp
    val sol = pp + (ayar.x - ayar.genislik / 2f) * gp
    val ust = pp + (ayar.merkezY - ayar.yukseklik / 2f) * yp
    val sag = sol + kw
    val alt = ust + kh

    // Gövdeyi sürükle: mıknatıslı merkez kılavuzları
    val tasi: (Offset) -> Unit = { t ->
        val a0 = tut.a
        val yw = a0.genislik / 2f
        val yh = a0.yukseklik / 2f
        var cx = (a0.x + t.x / gp).coerceIn(yw, 1f - yw)
        var cy = (a0.merkezY + t.y / yp).coerceIn(yh, 1f - yh)
        val esik = with(d) { 8.dp.toPx() }
        val snapX = abs(cx - 0.5f) * gp < esik
        val snapY = abs(cy - 0.5f) * yp < esik
        if (snapX) cx = 0.5f
        if (snapY) cy = 0.5f
        kilavuzX = snapX
        kilavuzY = snapY
        degistir(a0.copy(x = cx, merkezY = cy))
    }

    // Köşe: karşı köşe sabit, oran korunur
    val kose: (Int, Int, Offset) -> Unit = { sx, sy, t ->
        val a0 = tut.a
        val w0 = a0.genislik
        val h0 = a0.yukseklik
        val l0 = a0.x - w0 / 2f
        val r0 = a0.x + w0 / 2f
        val t0 = a0.merkezY - h0 / 2f
        val b0 = a0.merkezY + h0 / 2f
        val sW = (w0 * gp + sx * t.x) / (w0 * gp)
        val sH = (h0 * yp + sy * t.y) / (h0 * yp)
        var s = (sW + sH) / 2f
        val enW = if (sx > 0) 1f - l0 else r0
        val enH = if (sy > 0) 1f - t0 else b0
        s = min(s, min(enW / w0, enH / h0))
        s = max(s, max(EN_AZ_GENISLIK / w0, EN_AZ_YUKSEKLIK / h0))
        val w = w0 * s
        val h = h0 * s
        val l = if (sx > 0) l0 else r0 - w
        val tt = if (sy > 0) t0 else b0 - h
        degistir(a0.copy(x = l + w / 2f, merkezY = tt + h / 2f, genislik = w, yukseklik = h))
    }

    // Kenar: yalnızca tek boyut, bağımsız
    val kenar: (CerceveKenar, Offset) -> Unit = { k, t ->
        val a0 = tut.a
        val l0 = a0.x - a0.genislik / 2f
        val r0 = a0.x + a0.genislik / 2f
        val t0 = a0.merkezY - a0.yukseklik / 2f
        val b0 = a0.merkezY + a0.yukseklik / 2f
        when (k) {
            CerceveKenar.SOL -> {
                val l = (l0 + t.x / gp).coerceIn(0f, max(0f, r0 - EN_AZ_GENISLIK))
                degistir(a0.copy(x = (l + r0) / 2f, genislik = r0 - l))
            }
            CerceveKenar.SAG -> {
                val r = (r0 + t.x / gp).coerceIn(min(1f, l0 + EN_AZ_GENISLIK), 1f)
                degistir(a0.copy(x = (l0 + r) / 2f, genislik = r - l0))
            }
            CerceveKenar.UST -> {
                val u = (t0 + t.y / yp).coerceIn(0f, max(0f, b0 - EN_AZ_YUKSEKLIK))
                degistir(a0.copy(merkezY = (u + b0) / 2f, yukseklik = b0 - u))
            }
            CerceveKenar.ALT -> {
                val b = (b0 + t.y / yp).coerceIn(min(1f, t0 + EN_AZ_YUKSEKLIK), 1f)
                degistir(a0.copy(merkezY = (t0 + b) / 2f, yukseklik = b - t0))
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        // Merkez kılavuz çizgileri
        Canvas(Modifier.fillMaxSize()) {
            val kalin = 1.dp.toPx()
            if (kilavuzX) drawLine(vurgu, Offset(pp + gp / 2f, pp), Offset(pp + gp / 2f, pp + yp), strokeWidth = kalin)
            if (kilavuzY) drawLine(vurgu, Offset(pp, pp + yp / 2f), Offset(pp + gp, pp + yp / 2f), strokeWidth = kalin)
        }

        // Gövde: ince beyaz çerçeve, sürükleyerek taşı
        Box(
            Modifier
                .offset { IntOffset(sol.roundToInt(), ust.roundToInt()) }
                .size(with(d) { kw.toDp() }, with(d) { kh.toDp() })
                .drawBehind {
                    drawRect(Color.Black.copy(alpha = 0.35f), style = Stroke(width = 3.dp.toPx()))
                    drawRect(Color.White, style = Stroke(width = 1.5.dp.toPx()))
                }
                .surukleDinle(basla, tasi, bitir)
        )

        // Kenar tutamaçları (bağımsız en / boy)
        KenarTutamaci(CerceveKenar.SOL, sol, (ust + alt) / 2f, kw, kh, basla, { kenar(CerceveKenar.SOL, it) }, bitir)
        KenarTutamaci(CerceveKenar.SAG, sag, (ust + alt) / 2f, kw, kh, basla, { kenar(CerceveKenar.SAG, it) }, bitir)
        KenarTutamaci(CerceveKenar.UST, (sol + sag) / 2f, ust, kw, kh, basla, { kenar(CerceveKenar.UST, it) }, bitir)
        KenarTutamaci(CerceveKenar.ALT, (sol + sag) / 2f, alt, kw, kh, basla, { kenar(CerceveKenar.ALT, it) }, bitir)

        // Köşe tutamaçları (orantılı)
        KoseTutamaci(sol, ust, basla, { kose(-1, -1, it) }, bitir)
        KoseTutamaci(sag, ust, basla, { kose(1, -1, it) }, bitir)
        KoseTutamaci(sol, alt, basla, { kose(-1, 1, it) }, bitir)
        KoseTutamaci(sag, alt, basla, { kose(1, 1, it) }, bitir)

        // Sağ üst köşede kapat (X)
        val xYar = with(d) { 13.dp.toPx() }
        val xKay = with(d) { 12.dp.toPx() }
        Box(
            Modifier
                .offset { IntOffset((sag + xKay - xYar).roundToInt(), (ust - xKay - xYar).roundToInt()) }
                .size(26.dp)
                .clip(CircleShape)
                .background(Color.White)
                .clickable { degistir(guncel.copy(acik = false)) },
            contentAlignment = Alignment.Center
        ) {
            Icon(Ikon.Kapat, stringResource(R.string.vk_kapat_cerceve), tint = Color.Black, modifier = Modifier.size(15.dp))
        }
    }
}

/** Köşe noktası: beyaz daire, 30dp dokunma alanı. */
@Composable
private fun KoseTutamaci(
    cx: Float, cy: Float, basla: () -> Unit, surukle: (Offset) -> Unit, bitir: () -> Unit
) {
    val d = LocalDensity.current
    val dokunma = 30.dp
    val yar = with(d) { (dokunma / 2).toPx() }
    Box(
        Modifier
            .offset { IntOffset((cx - yar).roundToInt(), (cy - yar).roundToInt()) }
            .size(dokunma)
            .surukleDinle(basla, surukle, bitir),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(Color.White)
                .border(1.dp, Color.Black.copy(alpha = 0.35f), CircleShape)
        )
    }
}

/**
 * Kenar tutamacı: kenar çizgisinin ortasında beyaz hap. Dokunma alanı dışarı doğru kaydırılmıştır;
 * böylece ince bir şeritte bile iç kısım (taşıma) serbest kalır.
 */
@Composable
private fun KenarTutamaci(
    kenar: CerceveKenar, merkezX: Float, merkezY: Float, genisPx: Float, yuksekPx: Float,
    basla: () -> Unit, surukle: (Offset) -> Unit, bitir: () -> Unit
) {
    val d = LocalDensity.current
    val yatay = kenar == CerceveKenar.UST || kenar == CerceveKenar.ALT
    val kalinlik = with(d) { 26.dp.toPx() }
    val dik = if (yatay) yuksekPx else genisPx
    val par = if (yatay) genisPx else yuksekPx
    val ic = min(with(d) { 8.dp.toPx() }, dik / 3f)
    val uzun = min(with(d) { 44.dp.toPx() }, max(with(d) { 20.dp.toPx() }, par * 0.4f))
    val w = if (yatay) uzun else kalinlik
    val h = if (yatay) kalinlik else uzun
    val x = when (kenar) {
        CerceveKenar.SOL -> merkezX - (kalinlik - ic)
        CerceveKenar.SAG -> merkezX - ic
        else -> merkezX - uzun / 2f
    }
    val y = when (kenar) {
        CerceveKenar.UST -> merkezY - (kalinlik - ic)
        CerceveKenar.ALT -> merkezY - ic
        else -> merkezY - uzun / 2f
    }
    val hapX = when (kenar) {
        CerceveKenar.SOL -> kalinlik - ic
        CerceveKenar.SAG -> ic
        else -> w / 2f
    }
    val hapY = when (kenar) {
        CerceveKenar.UST -> kalinlik - ic
        CerceveKenar.ALT -> ic
        else -> h / 2f
    }
    Box(
        Modifier
            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .size(with(d) { w.toDp() }, with(d) { h.toDp() })
            .drawBehind {
                val pw = if (yatay) 18.dp.toPx() else 5.dp.toPx()
                val ph = if (yatay) 5.dp.toPx() else 18.dp.toPx()
                val yaricap = min(pw, ph) / 2f
                drawRoundRect(
                    Color.Black.copy(alpha = 0.35f),
                    Offset(hapX - pw / 2f - 1f, hapY - ph / 2f - 1f),
                    Size(pw + 2f, ph + 2f),
                    CornerRadius(yaricap + 1f)
                )
                drawRoundRect(Color.White, Offset(hapX - pw / 2f, hapY - ph / 2f), Size(pw, ph), CornerRadius(yaricap))
            }
            .surukleDinle(basla, surukle, bitir)
    )
}
