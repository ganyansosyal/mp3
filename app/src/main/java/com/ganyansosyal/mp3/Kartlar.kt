package com.ganyansosyal.mp3

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Uygulamanın o anki (animasyonlu) kapak tonu. Değer değil LAMBDA taşır: renk yalnızca çizim
 * aşamasında okunur, şarkı değişirken yeniden kompozisyon (recompose) tetiklenmez.
 * Tek yerde (Ana) hesaplanır ve tek animasyonla değişir; arka plan, kartlar, mini oynatıcı,
 * menüler ve diyaloglar hep bunu okur, hepsi aynı anda yumuşakça değişir.
 */
val LocalTon = staticCompositionLocalOf<() -> Color> { { UstRenk } }

/** Kart zemini: gri YOK, doğrudan kapak renginin koyusu. Çalan şarkı: kapak rengi + hafif yeşil. */
fun kartZemin(ton: Color, secili: Boolean): Color =
    if (secili) lerp(VurguZemin, ton, 0.65f) else lerp(ton, Color.Black, 0.30f)

/** Çip, arama kutusu, ikincil düğmeler için zemin (kartla aynı renk ailesi). */
fun yuzeyZemin(ton: Color): Color = lerp(ton, Color.Black, 0.30f)

/** Kalınlık şeridinin rengi: zeminin koyusu. */
fun kenarRenk(z: Color): Color = lerp(z, Color.Black, 0.55f)

/**
 * Kalın yüzey (gerçek gölge YOK): önce zeminin koyusu 'kalinlik' kadar aşağı kaydırılmış çizilir,
 * üstüne asıl zemin gelir. Şerit kutunun dışına taştığı için dış tarafta 'kalinlik' kadar boşluk bırakın.
 * zemin lambdası çizim aşamasında çalışır.
 */
fun Modifier.kalinYuzey(zemin: () -> Color, koseler: Dp = 26.dp, kalinlik: Dp = 4.dp): Modifier =
    this
        .drawBehind {
            drawRoundRect(
                kenarRenk(zemin()),
                topLeft = Offset(0f, kalinlik.toPx()),
                size = size,
                cornerRadius = CornerRadius(koseler.toPx())
            )
        }
        .clip(RoundedCornerShape(koseler))
        .drawBehind { drawRect(zemin()) }

/** Liste/ekran kartı: dış boşluk + kalın yüzey. Dokunma verilirse tüm kart tıklanır. */
@Composable
fun KalinKart(
    modifier: Modifier = Modifier,
    secili: Boolean = false,
    koseler: Dp = 26.dp,
    tikla: (() -> Unit)? = null,
    icerik: @Composable () -> Unit
) {
    val ton = LocalTon.current
    Box(modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 3.dp, bottom = 7.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ kartZemin(ton(), secili) }, koseler)
                .then(if (tikla != null) Modifier.clickable(onClick = tikla) else Modifier)
        ) { icerik() }
    }
}
