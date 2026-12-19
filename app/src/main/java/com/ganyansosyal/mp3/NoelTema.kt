package com.ganyansosyal.mp3

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateValue
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

// ---------- "Modern Kadife Noel" (2027) renk paleti ----------

val NoelZemin = Color(0xFF210B10)       // kadife bordo ana zemin
val NoelKart = Color(0xCC321219)        // yarı saydam kart / yüzey (gerçek blur YOK)
val NoelKartAktif = Color(0xDD4A1B25)   // çalan / aktif kart: biraz daha sıcak bordo
val NoelYuzey = Color(0xFF3A1720)       // küçük daireler, ikon zeminleri
val NoelAktifIkon = Color(0xFF5A2631)   // aktif menü ikonunun zemini
val NoelKenar = Color(0x38E6EBF2)       // 1.dp yarı saydam gümüş kenarlık
val NoelKar = Color(0xFFF4F7FB)         // kar beyazı
val NoelGumus = Color(0xFFC9D0DB)       // ikincil metin: gümüş
val NoelVurgu = Color(0xFFF4C56A)       // sıcak altın: aktif sekme, oynatma, anahtarlar

/**
 * Noel / 2027 modunun tek durum kaynağı. İki ayrı ayar, ikisi de kalıcı:
 *  - [acik]: tüm tema (renkler, şapka, rozet, ışıklar, kar şeridi)
 *  - [kar]: ekran üstü kar yağışı animasyonu (tema açıkken ayrıca kapatılabilir)
 * Değerler Compose state'idir; çizim aşamasında okunduğunda yalnızca yeniden çizim tetikler.
 */
object Noel {
    /** Kullanıcının anahtar tercihi (kalıcı). */
    private var tercih by mutableStateOf(true)
    var kar by mutableStateOf(true)
        private set
    private var yuklendi = false

    /** Noel dönemi: 1 Aralık 2026 – 31 Ocak 2027. Dönem dışında tema, kart ve animasyonlar kendiliğinden kapanır. */
    var donemde = false
        private set

    /** Tema gerçekten açık mı: dönemdeyiz VE kullanıcı kapatmamış. Tüm çağıran yerler bunu okur. */
    val acik: Boolean get() = donemde && tercih

    /** MainActivity.onCreate içinde, setContent'ten ÖNCE çağrılır: ilk karede doğru tema gelsin. */
    fun yukle(c: Context) {
        if (yuklendi) return
        yuklendi = true
        val t = java.util.Calendar.getInstance()
        val yil = t.get(java.util.Calendar.YEAR)
        val ay = t.get(java.util.Calendar.MONTH)
        donemde = (yil == 2026 && ay == java.util.Calendar.DECEMBER) ||
            (yil == 2027 && ay == java.util.Calendar.JANUARY)
        val p = c.getSharedPreferences("noel_tema", Context.MODE_PRIVATE)
        tercih = p.getBoolean("acik", true)
        kar = p.getBoolean("kar", true)
    }

    fun acikAyarla(c: Context, deger: Boolean) {
        if (tercih == deger) return
        tercih = deger
        c.getSharedPreferences("noel_tema", Context.MODE_PRIVATE).edit().putBoolean("acik", deger).apply()
    }

    fun karAyarla(c: Context, deger: Boolean) {
        if (kar == deger) return
        kar = deger
        c.getSharedPreferences("noel_tema", Context.MODE_PRIVATE).edit().putBoolean("kar", deger).apply()
    }
}

/** Sistem "animasyonları kaldır" dediyse (veya animatörler kapalıysa) sürekli hareketler çalışmaz. */
private fun hareketIzinli(): Boolean = Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled()

// ---------- Kart yardımcıları (Kartlar.kt'den çağrılır) ----------

/** Kart/yüzey çevresine 1.dp ince, yarı saydam gümüş çizgi (içeri doğru çizilir, boyut değişmez). */
fun DrawScope.noelKenar(genislik: Float, yukseklik: Float, kose: Float) {
    val kalem = 1.dp.toPx()
    val ic = kalem / 2f
    val r = max(0f, kose - ic)
    drawRoundRect(
        NoelKenar,
        topLeft = Offset(ic, ic),
        size = Size(genislik - kalem, yukseklik - kalem),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
        style = Stroke(kalem)
    )
}

/**
 * Aktif kartın üst kenarına ince kar şeridi: düz bir bant + altında küçük kar öbekleri.
 * Yalnızca çizim komutlarıdır (Path/bitmap yok); kartın şekline kırpıldığı için köşeleri izler.
 */
fun DrawScope.karSeridi() {
    val w = size.width
    val bant = 2.5.dp.toPx()
    val renk = NoelKar.copy(alpha = 0.92f)
    drawRect(renk, Offset.Zero, Size(w, bant))
    var x = 4.dp.toPx()
    var i = 0
    while (x < w) {
        val r = (1.6f + (i * 7 % 4) * 0.7f).dp.toPx()
        drawCircle(renk, r, Offset(x, bant))
        x += (8 + (i * 5 % 4) * 3).dp.toPx()
        i++
    }
}

// ---------- 2027 rozeti ----------

/** Logonun yanındaki sade "2027" rozeti. Noel kapalıyken hiçbir şey çizmez. */
@Composable
fun Noel2027Rozet(modifier: Modifier = Modifier) {
    if (!Noel.acik) return
    val sekil = RoundedCornerShape(50)
    Box(
        modifier
            .clip(sekil)
            .background(NoelVurgu.copy(alpha = 0.14f))
            .border(1.dp, NoelVurgu.copy(alpha = 0.65f), sekil)
            .padding(horizontal = 7.dp, vertical = 1.dp)
    ) {
        Text(
            "2027",
            color = NoelKar,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp,
            maxLines = 1
        )
    }
}

// ---------- Peri ışıkları (akan LED sarkıtlar) ----------

private const val ISIK_ADIM = 100      // 10 sn'lik döngü, 10 adım/sn: saniyede 10 kez çizim
private const val ISIK_SURE = 10000
private const val ISIK_HIZ = 11        // döngüde 11 tur: akış kusursuz birleşir
// Sarkıt boyları, üst bar yüksekliğinin oranı olarak (en uzunlar sekmelere kadar iner)
private val SarkitOran = floatArrayOf(0.40f, 0.80f, 0.28f, 0.95f, 0.55f, 0.75f, 0.33f, 0.88f, 0.48f, 0.66f, 0.26f, 0.92f, 0.58f, 0.78f)
private val LedSicak = Color(0xFFF4C56A)
private val LedSoguk = Color(0xFFE6F0FF)

/**
 * Üst barın ÜSTÜNE biner (yer kaplamaz, dokunmayı yutmaz): tepede sarkık tel, telden sekmelere kadar inen
 * ince iplerde alt alta LED'ler; ışık yukarıdan aşağı akar. Konumlar boyut değişince bir kez hesaplanır.
 * Tek sonsuz geçiş, saniyede 10 adım: yalnızca bu ince katman yeniden çizilir.
 */
@Composable
fun PeriIsiklari(modifier: Modifier = Modifier) {
    val adim: State<Int> = if (hareketIzinli()) {
        rememberInfiniteTransition(label = "peri").animateValue(
            0, ISIK_ADIM, Int.VectorConverter,
            infiniteRepeatable(tween(ISIK_SURE, easing = LinearEasing)),
            label = "periAdim"
        )
    } else remember { mutableStateOf(0) }

    Box(
        modifier
            .graphicsLayer() // yalnızca bu katman yeniden kaydedilir; üst bar ve ekran etkilenmez
            .drawWithCache {
                val w = size.width
                val h = size.height
                val dp = density
                val bolum = 5
                val kol = w / bolum
                val y0 = 4f * dp
                val sark = 7f * dp
                fun telY(px: Float): Float {
                    val i = min(bolum - 1, (px / kol).toInt())
                    val t = (px - i * kol) / kol
                    return y0 + 2f * sark * t * (1f - t)
                }
                val tel = Path().apply {
                    moveTo(0f, y0)
                    for (i in 0 until bolum) quadraticBezierTo(i * kol + kol / 2f, y0 + 2f * sark, (i + 1) * kol, y0)
                }
                val ip = Path()
                val adet = max(8, (w / (26f * dp)).toInt())
                val ledX = FloatArray(adet * 10)
                val ledY = FloatArray(adet * 10)
                val ledR = FloatArray(adet * 10)
                val ledSira = IntArray(adet * 10)
                val ledIp = IntArray(adet * 10)
                var say = 0
                for (i in 0 until adet) {
                    val px = 13f * dp + i * (w - 26f * dp) / (adet - 1)
                    val ty = telY(px)
                    val boy = min(SarkitOran[i % SarkitOran.size] * h, h - ty - 4f * dp).coerceAtLeast(16f * dp)
                    ip.moveTo(px, ty)
                    ip.lineTo(px, ty + boy)
                    val m = max(1, (boy / (12f * dp)).toInt())
                    for (j in 1..m) {
                        if (say >= ledX.size) break
                        ledX[say] = px
                        ledY[say] = ty + j * boy / m
                        ledR[say] = (if (j == m) 2.8f else 1.7f) * dp
                        ledSira[say] = j
                        ledIp[say] = i
                        say++
                    }
                }
                val telRenk = Color(0x80E6EBF2)
                val ipRenk = Color(0x4DE6EBF2)
                onDrawBehind {
                    drawPath(tel, telRenk, style = Stroke(1.2f * dp))
                    drawPath(ip, ipRenk, style = Stroke(0.9f * dp))
                    val f = adim.value / ISIK_ADIM.toFloat()
                    for (k in 0 until say) {
                        var ph = f * ISIK_HIZ - ledSira[k] * 0.12f - ledIp[k] * 0.37f
                        ph -= floor(ph)
                        val renk = if (ledIp[k] % 2 == 0) LedSicak else LedSoguk
                        val c = Offset(ledX[k], ledY[k])
                        if (ph < 0.28f) {
                            drawCircle(renk.copy(alpha = 0.28f), ledR[k] * 2.6f, c)
                            drawCircle(renk, ledR[k], c)
                        } else {
                            drawCircle(renk.copy(alpha = 0.4f), ledR[k], c)
                        }
                    }
                }
            }
    )
}

// ---------- Kar yağışı ----------

private const val KAR_TANE = 30
private const val KAR_FPS = 20
private const val KAR_SURE_SN = 36
private const val KAR_ADIM = KAR_SURE_SN * KAR_FPS

/** Parçacıklar bir kez üretilir (sabit tohum): her karede yalnızca konum hesaplanır, tahsis yapılmaz. */
private class KarTaneleri {
    val x0 = FloatArray(KAR_TANE)
    val y0 = FloatArray(KAR_TANE)
    val dongu = FloatArray(KAR_TANE)    // döngü başına düşüş sayısı (tam sayı: döngü sonunda kusursuz birleşir)
    val salinim = FloatArray(KAR_TANE)  // döngü başına yan sallanma sayısı (tam sayı)
    val genlik = FloatArray(KAR_TANE)
    val faz = FloatArray(KAR_TANE)
    val yaricap = FloatArray(KAR_TANE)  // dp
    val renk = Array(KAR_TANE) { Color.Transparent }

    init {
        val rnd = Random(2027)
        for (i in 0 until KAR_TANE) {
            val buyuk = rnd.nextFloat()
            x0[i] = rnd.nextFloat()
            y0[i] = rnd.nextFloat()
            yaricap[i] = 1.2f + buyuk * 2.0f
            // Büyük taneler daha hızlı düşer (derinlik hissi)
            dongu[i] = if (buyuk > 0.66f) 4f else if (buyuk > 0.33f) 3f else 2f
            salinim[i] = (2 + rnd.nextInt(3)).toFloat()
            genlik[i] = 0.01f + rnd.nextFloat() * 0.025f
            faz[i] = rnd.nextFloat()
            renk[i] = NoelKar.copy(alpha = 0.35f + buyuk * 0.5f)
        }
    }
}

/**
 * Ekran üstü kar yağışı: TEK Canvas, 30 parçacık, TEK rememberInfiniteTransition. Saniyede 20 adım,
 * kendi çizim katmanında: liste yeniden çizilmez.
 *  - Liste/öğeler yeniden kompoze edilmez ve yeniden çizilmez: Canvas kendi çizim katmanındadır.
 *  - Dokunmaları yutmaz (pointerInput yok), erişilebilirlik ağacında görünmez.
 *  - Animasyon değeri yalnızca çizim aşamasında okunur; 20 kare/sn Int adımıyla ilerler.
 */
@Composable
fun KarYagisi(modifier: Modifier = Modifier) {
    if (!hareketIzinli()) return
    val adim = rememberInfiniteTransition(label = "kar").animateValue(
        0, KAR_ADIM, Int.VectorConverter,
        infiniteRepeatable(tween(KAR_SURE_SN * 1000, easing = LinearEasing)),
        label = "karAdim"
    )
    val tane = remember { KarTaneleri() }
    Canvas(modifier.fillMaxSize().graphicsLayer()) {
        val p = adim.value / KAR_ADIM.toFloat()
        val w = size.width
        val h = size.height
        val yogunluk = density
        for (i in 0 until KAR_TANE) {
            val r = tane.yaricap[i] * yogunluk
            val y = (tane.y0[i] + p * tane.dongu[i]) % 1f
            val sal = sin(2.0 * PI * (p * tane.salinim[i] + tane.faz[i])).toFloat()
            val x = (tane.x0[i] + sal * tane.genlik[i]) * w
            drawCircle(tane.renk[i], r, Offset(x, y * (h + 2f * r) - r))
        }
    }
}

// ---------- Yan menü kartı ----------

/** Menüde "Tema rengi" kartının altında: Noel 2027 aç/kapa + kar yağışı aç/kapa. */
@Composable
fun NoelKarti() {
    if (!Noel.donemde) return // Noel dönemi bitince menüde kart da görünmez
    val c = LocalContext.current
    val ton = LocalTon.current
    val turkce = c.resources.configuration.locales[0].language == "tr"
    val acik = Noel.acik
    val renkler = SwitchDefaults.colors(
        checkedThumbColor = Color.Black,
        checkedTrackColor = Vurgu,
        uncheckedThumbColor = Soluk,
        uncheckedTrackColor = Yuzey
    )

    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)
            .kalinYuzey({ kartZemin(ton(), acik) }, 24.dp, 4.dp)
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(if (acik) AktifIkonZemin else Yuzey),
                contentAlignment = Alignment.Center
            ) {
                Icon(Ikon.Yildiz, null, tint = if (acik) Vurgu else Color.White, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (turkce) "Noel 2027" else "Christmas 2027", color = Color.White, fontSize = 15.sp)
                Text(
                    if (turkce) "Kadife tema" else "Velvet theme",
                    color = if (acik) Vurgu else Soluk, fontSize = 12.sp
                )
            }
            Switch(checked = acik, onCheckedChange = { Noel.acikAyarla(c, it) }, colors = renkler)
        }
        AnimatedVisibility(acik) {
            Row(
                Modifier.fillMaxWidth().padding(start = 52.dp, top = 6.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (turkce) "Kar yağışı" else "Snowfall",
                    color = if (Noel.kar) Color.White else Soluk,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = Noel.kar, onCheckedChange = { Noel.karAyarla(c, it) }, colors = renkler)
            }
        }
    }
}
