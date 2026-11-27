package com.ganyansosyal.mp3

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.runtime.Immutable
import kotlin.math.max
import kotlin.math.sin

/**
 * Spektrum katmanının kullanıcı ayarları. Önizleme ve dışa aktarılan video aynı [SpektrumCizici]'yi
 * bu ayarlarla kullanır; ekranda gördüğün birebir videoya işlenir.
 * Tüm konum/boyutlar kare boyutuna oranla (0..1) tutulur, bu yüzden 720p ve 1080p aynı görünür.
 */
@Immutable
data class SpektrumAyar(
    /** Katman eklendi mi (şablon seçildi mi). */
    val acik: Boolean = false,
    /** Tema renk paletindeki sıra (bkz. SpektrumEkrani: primary, secondary, tertiary, onSurface). */
    val renkNo: Int = 0,
    /** Çubukların en fazla yüksekliği (kare yüksekliğine oran). */
    val yukseklik: Float = 0.30f,
    /** Taban çizgisinin dikey konumu (0 üst, 1 alt). */
    val konum: Float = 0.85f,
    val bant: Int = 48,
    /** Çubuk genişliğinin yuvaya oranı. */
    val kalinlik: Float = 0.62f,
    val yansima: Boolean = true
)

/** Önizlemedeki ve videodaki spektrum çizimi. Tek örnek bir iş parçacığında kullanılmalı. */
internal class SpektrumCizici {
    private val boya = Paint(Paint.ANTI_ALIAS_FLAG)
    private val kutu = RectF()
    private val perde = Paint()
    private var perdeUstSon = -1f
    private var perdeBoySon = -1

    /**
     * [sp] null ise (müzik henüz analiz edilmediyse) sabit örnek dalga çizilir.
     * [zamanUs] videonun/şarkının o anki konumudur.
     */
    fun ciz(c: Canvas, en: Int, boy: Int, sp: Spektrum?, zamanUs: Long, a: SpektrumAyar, renk: Int) {
        if (!a.acik || en <= 0 || boy <= 0) return
        val taban = boy * a.konum
        // Okunurluk için taban çevresinde hafif karartma
        val perdeUst = (taban - boy * a.yukseklik - boy * 0.06f).coerceAtLeast(0f)
        if (perdeUst != perdeUstSon || perdeBoySon != boy) {
            perdeUstSon = perdeUst
            perdeBoySon = boy
            perde.shader = LinearGradient(0f, perdeUst, 0f, boy.toFloat(), Color.TRANSPARENT, Color.argb(130, 0, 0, 0), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, perdeUst, en.toFloat(), boy.toFloat(), perde)

        val n = a.bant.coerceAtLeast(4)
        val kenar = en * 0.07f
        val yuva = (en - 2 * kenar) / n
        val cubuk = yuva * a.kalinlik
        val enYuksek = boy * a.yukseklik
        boya.color = renk
        for (i in 0 until n) {
            val v = deger(sp, zamanUs, i, n)
            val yuk = max(cubuk, v * enYuksek)
            val x = kenar + i * yuva + (yuva - cubuk) / 2f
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
