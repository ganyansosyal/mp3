package com.ganyansosyal.mp3

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.runtime.Immutable
import kotlin.math.hypot
import kotlin.math.max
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

/**
 * Spektrum katmanının ve arka planın kullanıcı ayarları. Önizleme ve dışa aktarılan video aynı [SpektrumCizici]'yi
 * bu ayarlarla kullanır; ekranda gördüğün birebir videoya işlenir.
 * Tüm konum/boyutlar kare boyutuna oranla (0..1) tutulur, bu yüzden 720p ve 1080p aynı görünür.
 */
@Immutable
data class SpektrumAyar(
    /** Spektrum katmanı eklendi mi (şablon seçildi mi). */
    val acik: Boolean = false,
    /** Tema renk paletindeki sıra (bkz. SpektrumEkrani: primary, secondary, tertiary, onSurface). */
    val renkNo: Int = 0,
    /** Çubukların en fazla yüksekliği (kare yüksekliğine oran). */
    val yukseklik: Float = 0.30f,
    /** Taban çizgisinin dikey konumu (0 üst, 1 alt). */
    val konum: Float = 0.85f,
    /** Spektrumun yatay merkezi (0 sol, 1 sağ). */
    val x: Float = 0.5f,
    /** Spektrum genişliği (kare genişliğine oran). */
    val genislik: Float = 0.86f,
    val bant: Int = 48,
    /** Çubuk genişliğinin yuvaya oranı. */
    val kalinlik: Float = 0.62f,
    val yansima: Boolean = true,
    /** Arka planın bas vuruşlarıyla yakınlaşıp açılma şiddeti (0 kapalı). */
    val ritim: Float = 0.4f,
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

/** Önizlemedeki ve videodaki karartma + spektrum çizimi. Tek örnek bir iş parçacığında kullanılmalı. */
internal class SpektrumCizici {
    private val boya = Paint(Paint.ANTI_ALIAS_FLAG)
    private val kutu = RectF()
    private val perde = Paint()
    private var perdeAnahtar = ""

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

        val taban = boy * a.konum
        // Okunurluk için spektrumun çevresinde hafif karartma (yukarıdan ve aşağıdan sönümlenir)
        val perdeUst = (taban - boy * a.yukseklik - boy * 0.06f).coerceAtLeast(0f)
        val perdeAlt = (taban + boy * 0.12f).coerceAtMost(boy.toFloat())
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
        c.drawRect(0f, perdeUst, en.toFloat(), perdeAlt, perde)

        val n = a.bant.coerceAtLeast(4)
        val toplamEn = en * a.genislik
        val sol = en * a.x - toplamEn / 2f
        val yuva = toplamEn / n
        val cubuk = yuva * a.kalinlik
        val enYuksek = boy * a.yukseklik
        boya.color = renk
        for (i in 0 until n) {
            val v = deger(sp, zamanUs, i, n)
            val yuk = max(cubuk, v * enYuksek)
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
