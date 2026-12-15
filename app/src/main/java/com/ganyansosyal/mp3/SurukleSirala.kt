package com.ganyansosyal.mp3

import android.graphics.Bitmap
import coil.imageLoader
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.zIndex
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.isActive
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Basılı tutup sürükleyerek sıralama: özel listeler ve klasör içi için. */
class Surukle(val gorunen: List<Sarki>, val tutus: Modifier, val satir: @Composable LazyItemScope.(Long) -> Modifier)

@Composable
fun rememberSurukle(listeDurumu: LazyListState, asil: List<Sarki>, kaydet: (List<Long>) -> Unit): Surukle {
    var yerelSira by remember { mutableStateOf<List<Sarki>?>(null) }
    var surukleId by remember { mutableStateOf<Long?>(null) }
    // Sürüklenen satırın liste içindeki hedef üst konumu (parmağa göre); satır ekrandan çıkmaz
    var istenenTop by remember { mutableFloatStateOf(0f) }
    var parmakY by remember { mutableFloatStateOf(0f) }
    var tutmaOfset by remember { mutableFloatStateOf(0f) }
    val titresim = androidx.compose.ui.platform.LocalHapticFeedback.current
    val listeYGuncel = androidx.compose.runtime.rememberUpdatedState(asil)
    val kaydetGuncel = androidx.compose.runtime.rememberUpdatedState(kaydet)
    val surukleKapsam = rememberCoroutineScope()
    val surukleIsi = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    val surukleSayac = remember { intArrayOf(0) }
    // Sürükleme satırda değil listenin kendisinde izlenir: satır kaydırmayla ekran dışına çıksa da jest kopmaz
    val surukleTutus = Modifier.pointerInput(Unit) {
            awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val uzun = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            val bilgi = listeDurumu.layoutInfo.visibleItemsInfo.firstOrNull {
                it.key is Long && uzun.position.y >= it.offset && uzun.position.y < it.offset + it.size
            } ?: return@awaitEachGesture
            val id = bilgi.key as Long
            surukleIsi[0]?.cancel()
            val surum = ++surukleSayac[0]
            surukleId = id
            yerelSira = listeYGuncel.value
            parmakY = uzun.position.y
            tutmaOfset = uzun.position.y - bilgi.offset
            istenenTop = bilgi.offset.toFloat()
            titresim.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
            // Her karede: konumu sınırla, sırayı güncelle, kenarda sürekli kaydır (parmak sabit kalsa da)
            surukleIsi[0] = surukleKapsam.launch {
                var bekle = 0
                var hiz = 0f
                while (isActive) {
                    withFrameNanos { }
                    val l = yerelSira ?: break
                    val vp = listeDurumu.layoutInfo
                    val gor = vp.visibleItemsInfo
                    val b = gor.firstOrNull { it.key == id }
                    if (b == null) {
                        // Satır ekran dışına düştüyse (silindiyse) olduğu yere geri getir
                        val k = gor.firstOrNull { it.key is Long }
                        if (k != null) {
                            val pk = l.indexOfFirst { it.id == k.key }
                            val pi = l.indexOfFirst { it.id == id }
                            if (pk >= 0 && pi >= 0) listeDurumu.scrollToItem((k.index + (pi - pk)).coerceAtLeast(0))
                        }
                        continue
                    }
                    val ilk = gor.firstOrNull { it.key is Long }
                    val son0 = gor.lastOrNull { it.key is Long }
                    var enUst = vp.viewportStartOffset.toFloat()
                    val ilkOnce = if (ilk != null) gor.firstOrNull { it.index == ilk.index - 1 } else null
                    if (ilk != null && ilkOnce != null && ilkOnce.key !is Long) enUst = maxOf(enUst, ilk.offset.toFloat())
                    var enAlt = (vp.viewportEndOffset - vp.afterContentPadding - b.size).toFloat()
                    if (son0 != null && son0.index == vp.totalItemsCount - 1) enAlt = minOf(enAlt, (son0.offset + son0.size - b.size).toFloat())
                    val ust = (parmakY - tutmaOfset).coerceIn(enUst, maxOf(enUst, enAlt))
                    istenenTop = ust
                    if (bekle > 0) {
                        bekle--
                    } else {
                        val merkez = ust + b.size / 2f
                        val hedef = gor.firstOrNull {
                            it.key is Long && it.key != id && merkez >= it.offset && merkez < it.offset + it.size
                        }
                        if (hedef != null) {
                            val a = l.indexOfFirst { it.id == id }
                            val c = l.indexOfFirst { it.id == hedef.key }
                            if (a >= 0 && c >= 0 && a != c) {
                                val m = l.toMutableList()
                                m.add(c, m.removeAt(a))
                                yerelSira = m
                                // Düzen yenilenene kadar tekrar yer değiştirme olmasın
                                bekle = 2
                            }
                        }
                    }
                    val bolge = 72f
                    val ustMesafe = parmakY - vp.viewportStartOffset
                    val altMesafe = vp.viewportEndOffset - parmakY
                    val d = when {
                        altMesafe < bolge -> ((bolge - altMesafe) / bolge).coerceIn(0f, 1f) * 26f
                        ustMesafe < bolge -> -((bolge - ustMesafe) / bolge).coerceIn(0f, 1f) * 26f
                        else -> 0f
                    }
                    // Kayma hızı yumuşakça artar/azalır (ani sıçrama olmasın)
                    hiz += (d - hiz) * 0.2f
                    if (kotlin.math.abs(hiz) > 0.5f) listeDurumu.dispatchRawDelta(hiz)
                }
            }
            try {
                while (true) {
                    val olay = awaitPointerEvent(PointerEventPass.Initial)
                    val dg = olay.changes.firstOrNull { it.id == down.id } ?: break
                    parmakY = dg.position.y
                    val bitti = !dg.pressed
                    olay.changes.forEach { it.consume() }
                    if (bitti) break
                }
            } finally {
                surukleIsi[0]?.cancel()
                val son = yerelSira
                if (son != null) kaydetGuncel.value(son.map { it.id })
                // Bırakınca satır yumuşakça yerine oturur; yarı görünüyorsa liste onu tam gösterir
                surukleIsi[0] = surukleKapsam.launch {
                    try {
                        val vp = listeDurumu.layoutInfo
                        val b = vp.visibleItemsInfo.firstOrNull { it.key == id }
                        if (b != null) {
                            val altSinir = vp.viewportEndOffset - vp.afterContentPadding
                            val delta = when {
                                b.offset < vp.viewportStartOffset -> (b.offset - vp.viewportStartOffset).toFloat()
                                b.offset + b.size > altSinir -> (b.offset + b.size - altSinir).toFloat()
                                else -> 0f
                            }
                            val bas = istenenTop
                            launch {
                                if (delta != 0f) listeDurumu.animateScrollBy(delta, androidx.compose.animation.core.tween(220))
                            }
                            animate(0f, 1f, animationSpec = androidx.compose.animation.core.tween(180)) { pr, _ ->
                                val o = listeDurumu.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }?.offset
                                if (o != null) istenenTop = bas + (o - bas) * pr
                            }
                        }
                    } finally {
                        if (surukleSayac[0] == surum) {
                            surukleId = null
                            yerelSira = null
                        }
                    }
                }
            }
        }
    }
    return Surukle(yerelSira ?: asil, surukleTutus) { id ->
        val suruklenen = surukleId == id
        // Tutulan satır hafifçe (%3) büyür; sadece çizim katmanında, yeniden düzen/hesap yok
        val olcek by androidx.compose.animation.core.animateFloatAsState(
            if (suruklenen) 1.03f else 1f,
            androidx.compose.animation.core.tween(120),
            label = "surukleOlcek"
        )
        val surukleDuzen = Modifier
            .then(
                if (!suruklenen) Modifier.animateItem(
                    fadeInSpec = null,
                    fadeOutSpec = null,
                    placementSpec = androidx.compose.animation.core.spring<androidx.compose.ui.unit.IntOffset>(
                        stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow
                    )
                ) else Modifier
            )
            .zIndex(if (suruklenen) 1f else 0f)
            .graphicsLayer {
                scaleX = olcek
                scaleY = olcek
                // Satırın güncel yerleşimine göre parmağa yapışık kalır (sıra değişse de zıplamaz)
                translationY = if (suruklenen) {
                    val o = listeDurumu.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }?.offset
                    if (o != null) istenenTop - o else 0f
                } else 0f
            }
        surukleDuzen
    }
}
