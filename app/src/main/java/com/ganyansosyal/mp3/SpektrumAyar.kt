package com.ganyansosyal.mp3

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.runtime.Immutable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Karartma yönleri; [SpektrumAyar.karartmaYon] içinde bit maskesi olarak birleştirilir. */
object Karartma {
    const val TUMU = 1
    const val UST = 2
    const val ALT = 4
    const val SOL = 8
    const val SAG = 16
    const val ORTA = 32
    const val KENAR = 64
}

/** Spektrum görünüm stilleri. */
enum class SpektrumStil { KLASIK, NEON_DALGA, HALKA, AYNA }

/**
 * Spektrum katmanının ve arka planın kullanıcı ayarları. Önizleme ve dışa aktarılan video aynı [SpektrumCizici]'yi
 * bu ayarlarla kullanır; ekranda gördüğün birebir videoya işlenir.
 *
 * Spektrum, bir ÇERÇEVE (kutu) içine çizilir: [x]/[merkezY] kutunun merkezi, [genislik]/[yukseklik] boyutudur.
 * En ve boy birbirinden bağımsızdır (ince şerit, küçük blok, kare halka... hepsi mümkün).
 * Tüm konum/boyutlar kare boyutuna oranla (0..1) tutulur, bu yüzden 720p ve 1080p aynı görünür.
 */
@Immutable
data class SpektrumAyar(
    /** Spektrum katmanı sahnede mi. Kapalıysa yalnızca arka plan + ses işlenir. */
    val acik: Boolean = false,
    val stil: SpektrumStil = SpektrumStil.KLASIK,
    /** Renk paletindeki sıra (bkz. SpektrumEkrani). */
    val renkNo: Int = 0,
    /** Çerçevenin yatay merkezi (0 sol, 1 sağ). */
    val x: Float = 0.5f,
    /** Çerçevenin dikey merkezi (0 üst, 1 alt). */
    val merkezY: Float = 0.88f,
    /** Çerçeve genişliği (kare genişliğine oran). */
    val genislik: Float = 0.94f,
    /** Çerçeve yüksekliği (kare yüksekliğine oran). */
    val yukseklik: Float = 0.18f,
    val bant: Int = 48,
    /** Çubuk genişliğinin yuvaya oranı. */
    val kalinlik: Float = 0.62f,
    /** Klasik barlarda alt yansıma. */
    val yansima: Boolean = true,
    /** Arka planın bas vuruşlarıyla yakınlaşıp açılma şiddeti (0 kapalı). */
    val ritim: Float = 0f,
    /** Arka plan büyütme (1 = kareyi tam doldurur). */
    val arkaYakin: Float = 1f,
    /** Arka plan kaydırma, kare genişliği/yüksekliğine oran; sınır: ±(arkaYakin-1)/2. */
    val arkaX: Float = 0f,
    val arkaY: Float = 0f,
    /** [Karartma] bit maskesi; 0 = karartma yok. */
    val karartmaYon: Int = 0,
    /** Karartmanın en koyu noktadaki şiddeti (0..1). */
    val karartma: Float = 0.6f,
    /** Karartmanın kareye yayılma oranı (0..1). */
    val karartmaAlan: Float = 0.5f
) {
    /** Üstüne bir şey çizilecek mi (spektrum veya karartma). */
    val katmanVar: Boolean get() = acik || (karartmaYon != 0 && karartma > 0f)
}

/** Çıkış videosunun en-boy oranı. [en]/[boy] 0 ise arka planın kendi oranı kullanılır. */
enum class SpektrumBicim(val en: Int, val boy: Int) {
    ORIJINAL(0, 0),
    DIKEY(9, 16),
    KARE(1, 1),
    PORTRE(4, 5),
    YATAY(16, 9);

    fun oran(kaynak: Float): Float = if (en == 0) kaynak else en.toFloat() / boy
}

/** [kisa] kısa kenar piksel sayısına göre çift sayılı çıkış boyutu (en, boy). */
internal fun cikisBoyutu(kisa: Int, oran: Float): Pair<Int, Int> {
    fun cift(x: Float) = (x / 2f).toInt() * 2
    return if (oran >= 1f) cift(kisa * oran) to kisa else kisa to cift(kisa / oran)
}

/** Anın bas şiddeti (0..1): en alçak frekans bantlarının ortalaması, vuruşu belirginleştirmek için karesi alınır. */
internal fun Spektrum.bas(zamanUs: Long): Float {
    val n = minOf(12, bant)
    var t = 0f
    for (i in 0 until n) t += oku(zamanUs, i)
    val v = t / n
    return v * v
}

/** Neon dalga ışıma katmanları: (çizgi kalınlığı çarpanı, saydamlık). */
private val ISIMA = arrayOf(4.5f to 38, 2.4f to 90, 1f to 255)

/** Önizlemedeki ve videodaki karartma + spektrum çizimi. Tek örnek bir iş parçacığında kullanılmalı. */
internal class SpektrumCizici {
    private val boya = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cizgi = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val kutu = RectF()
    private val yol = Path()
    private val perde = Paint()
    private var perdeAnahtar = ""
    private var degerler = FloatArray(0)

    // Karartma boyaları: ayar/boyut değişmedikçe yeniden üretilmez
    private val karartmaBoyalari = ArrayList<Pair<Paint, RectF>>()
    private var karartmaAnahtar = ""

    /**
     * [sp] null ise (müzik henüz analiz edilmediyse) sabit örnek dalga çizilir.
     * [zamanUs] videonun/şarkının o anki konumudur.
     */
    fun ciz(c: Canvas, en: Int, boy: Int, sp: Spektrum?, zamanUs: Long, a: SpektrumAyar, renk: Int) {
        if (en <= 0 || boy <= 0) return
        karart(c, en, boy, a)
        if (!a.acik) return

        val w = en.toFloat()
        val h = boy.toFloat()
        val kw = max(2f, w * a.genislik)
        val kh = max(2f, h * a.yukseklik)
        val sol = w * a.x - kw / 2f
        val ust = h * a.merkezY - kh / 2f

        val n = a.bant.coerceAtLeast(4)
        if (degerler.size != n) degerler = FloatArray(n)
        for (i in 0 until n) degerler[i] = deger(sp, zamanUs, i, n)

        when (a.stil) {
            SpektrumStil.KLASIK -> klasik(c, w, h, sol, ust, kw, kh, n, a, renk)
            SpektrumStil.NEON_DALGA -> neonDalga(c, w, sol, ust, kw, kh, n, renk)
            SpektrumStil.HALKA -> halka(c, sol, ust, kw, kh, n, renk)
            SpektrumStil.AYNA -> ayna(c, sol, ust, kw, kh, n, a, renk)
        }
    }

    /** Klasik barlar: çerçevenin altından yukarı doğru; yansıma açıksa alttaki %28 yansımaya ayrılır. */
    private fun klasik(c: Canvas, w: Float, h: Float, sol: Float, ust: Float, kw: Float, kh: Float, n: Int, a: SpektrumAyar, renk: Int) {
        val yansimaPay = if (a.yansima) 0.28f else 0f
        val enYuksek = kh * (1f - yansimaPay)
        val taban = ust + enYuksek

        // Okunurluk için geniş şeritlerde spektrumun çevresinde hafif karartma (yukarıdan ve aşağıdan sönümlenir)
        if (kw > w * 0.6f) {
            val perdeUst = (ust - h * 0.06f).coerceAtLeast(0f)
            val perdeAlt = (ust + kh + h * 0.04f).coerceAtMost(h)
            val anahtar = "$perdeUst/$perdeAlt/$taban"
            if (anahtar != perdeAnahtar) {
                perdeAnahtar = anahtar
                val orta = ((taban - perdeUst) / max(1f, perdeAlt - perdeUst)).coerceIn(0.01f, 0.99f)
                perde.shader = LinearGradient(
                    0f, perdeUst, 0f, perdeAlt,
                    intArrayOf(Color.TRANSPARENT, Color.argb(130, 0, 0, 0), Color.TRANSPARENT),
                    floatArrayOf(0f, orta, 1f), Shader.TileMode.CLAMP
                )
            }
            c.drawRect(0f, perdeUst, w, perdeAlt, perde)
        }

        val yuva = kw / n
        val cubuk = max(1.5f, yuva * a.kalinlik)
        boya.color = renk
        for (i in 0 until n) {
            val yuk = max(cubuk, degerler[i] * enYuksek)
            val x = sol + i * yuva + (yuva - cubuk) / 2f
            boya.alpha = 240
            kutu.set(x, taban - yuk, x + cubuk, taban)
            c.drawRoundRect(kutu, cubuk / 2f, cubuk / 2f, boya)
            if (a.yansima) {
                boya.alpha = 70
                val y0 = taban + cubuk * 0.6f
                kutu.set(x, y0, x + cubuk, y0 + yuk * 0.3f)
                c.drawRoundRect(kutu, cubuk / 2f, cubuk / 2f, boya)
            }
        }
    }

    /** Neon dalga: orta çizgiye göre yukarı ve aşağı simetrik iki yumuşak eğri, ışımalı çizgi. */
    private fun neonDalga(c: Canvas, en: Float, sol: Float, ust: Float, kw: Float, kh: Float, n: Int, renk: Int) {
        val cy = ust + kh / 2f
        val genlik = kh / 2f * 0.92f
        val temel = max(kh * 0.035f, en * 0.004f)
        val adim = kw / (n - 1)
        for (yon in intArrayOf(-1, 1)) {
            yol.reset()
            for (i in 0 until n) {
                val x = sol + adim * i
                val y = cy + yon * max(0.03f, degerler[i]) * genlik
                if (i == 0) {
                    yol.moveTo(x, y)
                } else {
                    val px = sol + adim * (i - 1)
                    val py = cy + yon * max(0.03f, degerler[i - 1]) * genlik
                    yol.quadTo(px, py, (px + x) / 2f, (py + y) / 2f)
                }
            }
            yol.lineTo(sol + kw, cy + yon * max(0.03f, degerler[n - 1]) * genlik)
            for ((katsayi, alfa) in ISIMA) {
                cizgi.color = renk
                cizgi.alpha = alfa
                cizgi.strokeWidth = temel * katsayi
                c.drawPath(yol, cizgi)
            }
        }
    }

    /** Dairesel halka: çerçevenin kısa kenarına sığan, merkezden dışa ışınlanan simetrik çubuklar. */
    private fun halka(c: Canvas, sol: Float, ust: Float, kw: Float, kh: Float, n: Int, renk: Int) {
        val cx = sol + kw / 2f
        val cy = ust + kh / 2f
        val r = min(kw, kh) / 2f
        val ic = r * 0.52f
        val enUzun = r - ic
        val kal = max(1.5f, (2f * PI.toFloat() * ic / n) * 0.55f)
        cizgi.color = renk
        cizgi.strokeWidth = kal
        for (i in 0 until n) {
            // Sol ve sağ yarı aynalanır; bas tepede buluşur
            val b = min(i, n - 1 - i)
            val v = degerler[min(n - 1, b * 2)]
            val aci = (-PI / 2.0 + 2.0 * PI * i / n).toFloat()
            val uz = max(kal, v * enUzun)
            val ca = cos(aci)
            val sa = sin(aci)
            cizgi.alpha = 240
            c.drawLine(cx + ca * ic, cy + sa * ic, cx + ca * (ic + uz), cy + sa * (ic + uz), cizgi)
        }
        cizgi.strokeWidth = max(1.5f, kal * 0.5f)
        cizgi.alpha = 120
        c.drawCircle(cx, cy, ic * 0.9f, cizgi)
    }

    /** Çift ayna: orta çizgiden hem yukarı hem aşağı büyüyen, bas ortada olacak şekilde yatayda da simetrik çubuklar. */
    private fun ayna(c: Canvas, sol: Float, ust: Float, kw: Float, kh: Float, n: Int, a: SpektrumAyar, renk: Int) {
        val cy = ust + kh / 2f
        val yuva = kw / n
        val cubuk = max(1.5f, yuva * a.kalinlik)
        val orta = (n - 1) / 2f
        boya.color = renk
        for (j in 0 until n) {
            val uzak = abs(j - orta) / max(orta, 0.5f)
            val b = (uzak * (n - 1)).roundToInt().coerceIn(0, n - 1)
            val yar = max(cubuk / 2f, degerler[b] * kh / 2f)
            val x = sol + j * yuva + (yuva - cubuk) / 2f
            boya.alpha = 240
            kutu.set(x, cy - yar, x + cubuk, cy + yar)
            c.drawRoundRect(kutu, cubuk / 2f, cubuk / 2f, boya)
        }
    }

    /** Seçili yönlerin hepsini sırayla üst üste çizer (arka planın üstüne, spektrumun altına). */
    private fun karart(c: Canvas, en: Int, boy: Int, a: SpektrumAyar) {
        if (a.karartmaYon == 0 || a.karartma <= 0f) return
        val anahtar = "${a.karartmaYon}/${a.karartma}/${a.karartmaAlan}/$en/$boy"
        if (anahtar != karartmaAnahtar) {
            karartmaAnahtar = anahtar
            karartmaBoyalari.clear()
            val w = en.toFloat()
            val h = boy.toFloat()
            val koyu = Color.argb((a.karartma.coerceIn(0f, 1f) * 235).toInt(), 0, 0, 0)
            val yok = Color.TRANSPARENT
            val alan = a.karartmaAlan.coerceIn(0.05f, 1f)
            fun ekle(bit: Int, olustur: () -> Pair<Shader, RectF>) {
                if (a.karartmaYon and bit == 0) return
                val (s, r) = olustur()
                karartmaBoyalari += Paint().apply { shader = s } to r
            }
            val tam = RectF(0f, 0f, w, h)
            ekle(Karartma.TUMU) { LinearGradient(0f, 0f, 0f, 1f, koyu, koyu, Shader.TileMode.CLAMP) to tam }
            ekle(Karartma.UST) { LinearGradient(0f, 0f, 0f, h * alan, koyu, yok, Shader.TileMode.CLAMP) to RectF(0f, 0f, w, h * alan) }
            ekle(Karartma.ALT) { LinearGradient(0f, h, 0f, h * (1 - alan), koyu, yok, Shader.TileMode.CLAMP) to RectF(0f, h * (1 - alan), w, h) }
            ekle(Karartma.SOL) { LinearGradient(0f, 0f, w * alan, 0f, koyu, yok, Shader.TileMode.CLAMP) to RectF(0f, 0f, w * alan, h) }
            ekle(Karartma.SAG) { LinearGradient(w, 0f, w * (1 - alan), 0f, koyu, yok, Shader.TileMode.CLAMP) to RectF(w * (1 - alan), 0f, w, h) }
            // Orta: merkez koyu, dışa doğru açılır
            ekle(Karartma.ORTA) {
                RadialGradient(w / 2f, h / 2f, hypot(w, h) / 2f * alan, koyu, yok, Shader.TileMode.CLAMP) to tam
            }
            // Kenarlar: merkez açık, kenarlar koyu (vinyet); alan büyüdükçe koyu bölge içeri doğru genişler
            ekle(Karartma.KENAR) {
                RadialGradient(
                    w / 2f, h / 2f, hypot(w, h) / 2f,
                    intArrayOf(yok, yok, koyu), floatArrayOf(0f, (1f - alan).coerceIn(0f, 0.95f), 1f), Shader.TileMode.CLAMP
                ) to tam
            }
        }
        for ((p, r) in karartmaBoyalari) c.drawRect(r, p)
    }

    /** [n] çubuktan [i]. için değer; analizdeki bant sayısından örneklenir (aralıkta en büyük alınır). */
    private fun deger(sp: Spektrum?, zamanUs: Long, i: Int, n: Int): Float {
        if (sp == null) return 0.25f + 0.2f * (sin(i * 0.45f) + 1f) / 2f
        val b = sp.bant
        val bas = (i * b) / n
        val son = max(bas + 1, ((i + 1) * b) / n).coerceAtMost(b)
        var en = 0f
        for (k in bas until son) en = max(en, sp.oku(zamanUs, k))
        return en
    }
}
