package com.ganyansosyal.mp3

import androidx.compose.foundation.border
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
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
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
    if (Noel.acik) (if (secili) NoelKartAktif else NoelKart)
    else if (secili) lerp(VurguZemin, ton, 0.65f) else lerp(ton, Color.Black, 0.30f)

/** Çip, arama kutusu, ikincil düğmeler için zemin (kartla aynı renk ailesi). */
fun yuzeyZemin(ton: Color): Color = if (Noel.acik) NoelKart else lerp(ton, Color.Black, 0.30f)

/** Kalınlık şeridinin rengi: zeminin koyusu. */
fun kenarRenk(z: Color): Color = lerp(z, Color.Black, 0.55f)

/**
 * Kalın yüzey (gerçek gölge YOK): önce zeminin koyusu 'kalinlik' kadar aşağı kaydırılmış çizilir,
 * üstüne asıl zemin gelir. Şerit kutunun dışına taştığı için dış tarafta 'kalinlik' kadar boşluk bırakın.
 * zemin lambdası çizim aşamasında çalışır.
 */
fun Modifier.kalinYuzey(
    zemin: () -> Color,
    koseler: Dp = 26.dp,
    kalinlik: Dp = 4.dp,
    // true: kalın kenar kartın İÇİNDE kalır, dışarı taşmaz (şarkı kartları)
    ici: Boolean = false
): Modifier =
    if (ici) {
        this
            .clip(RoundedCornerShape(koseler))
            .drawBehind {
                val z = zemin()
                val govde = androidx.compose.ui.geometry.Size(size.width, size.height - kalinlik.toPx())
                if (Noel.acik) {
                    // Yarı saydam kartın altından kalınlık şeridi sızmasın: şerit yalnızca gövdenin dışına çizilir
                    val yol = Path().apply {
                        addRoundRect(RoundRect(0f, 0f, govde.width, govde.height, CornerRadius(koseler.toPx())))
                    }
                    clipPath(yol, ClipOp.Difference) { drawRect(kenarRenk(z)) }
                    drawPath(yol, z)
                    noelKenar(govde.width, govde.height, koseler.toPx())
                } else {
                    drawRect(kenarRenk(z))
                    drawRoundRect(z, size = govde, cornerRadius = CornerRadius(koseler.toPx()))
                }
            }
    } else {
        this
            .drawBehind {
                if (Noel.acik) {
                    // Şerit, (yarı saydam) gövdenin altına sızmasın: gövde alanı kırpılıp dışarıda kalan kısım çizilir
                    val yol = Path().apply {
                        addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(koseler.toPx())))
                    }
                    clipPath(yol, ClipOp.Difference) {
                        drawRoundRect(
                            kenarRenk(zemin()),
                            topLeft = Offset(0f, kalinlik.toPx()),
                            size = size,
                            cornerRadius = CornerRadius(koseler.toPx())
                        )
                    }
                } else {
                    drawRoundRect(
                        kenarRenk(zemin()),
                        topLeft = Offset(0f, kalinlik.toPx()),
                        size = size,
                        cornerRadius = CornerRadius(koseler.toPx())
                    )
                }
            }
            .clip(RoundedCornerShape(koseler))
            .drawBehind {
                drawRect(zemin())
                if (Noel.acik) noelKenar(size.width, size.height, koseler.toPx())
            }
    }


/**
 * Daire motifi: kartın sağ alt köşesinden taşan büyük daire + üstte küçük daire.
 * Renk kartın zemininden türer (kapak tonu + biraz açık), şarkı değişince zeminle birlikte değişir.
 * Kart şekline kırpıldığı için köşelerde yarım daire gibi görünür.
 */
fun DrawScope.daireMotifi(zemin: Color, secili: Boolean) {
    val renk = lerp(zemin, Color.White, if (secili) 0.16f else 0.10f)
    drawCircle(renk, 36.dp.toPx(), Offset(size.width - 20.dp.toPx(), size.height - 8.dp.toPx()))
    drawCircle(renk.copy(alpha = 0.7f), 17.dp.toPx(), Offset(size.width - 82.dp.toPx(), 4.dp.toPx()))
}

/** Liste/ekran kartı: dış boşluk + kalın yüzey. Dokunma verilirse tüm kart tıklanır. */
@Composable
fun KalinKart(
    modifier: Modifier = Modifier,
    secili: Boolean = false,
    koseler: Dp = 26.dp,
    tikla: (() -> Unit)? = null,
    // true: kartın solunda ince yeşil şerit (çalan şarkı)
    cerceve: Boolean = false,
    icerik: @Composable () -> Unit
) {
    val ton = LocalTon.current
    Box(modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 3.dp, bottom = 3.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ kartZemin(ton(), secili) }, koseler, 4.dp, ici = true)
                .drawBehind {
                    // Daire motifi kalın kenar şeridinin üstüne binmesin
                    clipRect(0f, 0f, size.width, size.height - 4.dp.toPx()) {
                        daireMotifi(kartZemin(ton(), secili), secili)
                        // Noel: çalan/aktif kartın üstünde ince kar şeridi
                        if (secili && Noel.acik) karSeridi()
                    }
                }
                .then(if (tikla != null) Modifier.clickable(onClick = tikla) else Modifier)
                .then(
                    if (cerceve) Modifier.drawBehind {
                        // Sol kenarda ince yeşil şerit; kart şekline kırpıldığı için dışarı taşmaz
                        val pay = 14.dp.toPx()
                        drawRoundRect(
                            Vurgu,
                            topLeft = Offset(-4.dp.toPx(), pay),
                            size = androidx.compose.ui.geometry.Size(8.dp.toPx(), size.height - 2 * pay),
                            cornerRadius = CornerRadius(4.dp.toPx())
                        )
                    } else Modifier
                )
        ) { icerik() }
    }
}
