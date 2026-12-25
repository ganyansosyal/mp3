package com.ganyansosyal.mp3

import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class Oran(val en: Int, val boy: Int, val ad: String) { DIKEY(720, 1280, "9:16"), KARE(1080, 1080, "1:1"), YATAY(1280, 720, "16:9") }
enum class Stil(val ad: String) { CUBUK("Çubuk"), AYNA("Ayna"), BLOK("Blok") }
enum class Konum(val ad: String) { UST("Üst"), ORTA("Orta"), ALT("Alt") }

val Paletler: List<Pair<String, IntArray>> = listOf(
    "Yeşil" to intArrayOf(0xFF1ED760.toInt(), 0xFF1ED760.toInt()),
    "Okyanus" to intArrayOf(0xFF00E5FF.toInt(), 0xFF2979FF.toInt()),
    "Günbatımı" to intArrayOf(0xFFFFD54F.toInt(), 0xFFFF3D71.toInt()),
    "Neon" to intArrayOf(0xFF00F5D4.toInt(), 0xFFF15BB5.toInt()),
    "Beyaz" to intArrayOf(-1, -1)
)

data class Ayar(
    val oran: Oran = Oran.DIKEY,
    val stil: Stil = Stil.CUBUK,
    val genislik: Float = 0.9f,
    val yukseklik: Float = 0.2f,
    val sayi: Int = 32,
    val kalinlik: Float = 0.65f,
    val konum: Konum = Konum.ALT,
    val palet: Int = 0,
    val opaklik: Float = 1f,
    val bulaniklik: Float = 0.3f,
    val karartma: Float = 0.35f,
    /** true: fotoğraf arka planı doldurur; false: tamamı görünecek şekilde boş alana sığdırılır. */
    val tamEkran: Boolean = false,
    val fotoBoyu: Float = 1f,
    /** Seçilen fotoğrafın en/boy oranı; fotoğraf yoksa 0. */
    val fotoOrani: Float = 0f,
    val baslik: String = "",
    val altYazi: String = "",
    val yaziBoyu: Float = 1f,
    val hiza: Int = 1,
    val yaziUstte: Boolean = false
)

/** Ekolayzer, görsel ve yazı alanları. Alanlar üst üste binmeyecek şekilde paylaştırılır. */
class Duzen(val eq: RectF, val gorsel: RectF?, val yaziUst: Float, val baslikPx: Float, val altPx: Float, val pay: Float)

fun duzenle(a: Ayar): Duzen {
    val en = a.oran.en.toFloat()
    val boy = a.oran.boy.toFloat()
    val kisa = min(en, boy)
    val pay = kisa * 0.06f
    val bosluk = pay * 0.6f
    val eqBoy = boy * a.yukseklik
    val eqEn = (en - 2 * pay) * a.genislik
    val baslikPx = kisa * 0.055f * a.yaziBoyu
    val altPx = baslikPx * 0.65f
    val yaziBoy = (if (a.baslik.isBlank()) 0f else baslikPx * 1.3f) + (if (a.altYazi.isBlank()) 0f else altPx * 1.4f)
    val eqUst = when (a.konum) {
        Konum.UST -> pay
        Konum.ORTA -> (boy - eqBoy) / 2
        Konum.ALT -> boy - pay - eqBoy
    }
    val eq = RectF((en - eqEn) / 2, eqUst, (en + eqEn) / 2, eqUst + eqBoy)

    val varMi = !a.tamEkran && a.fotoOrani > 0f
    val enFazlaEn = en - 2 * pay

    /** Verilen yükseklikteki alana sığan fotoğrafın boyu. */
    fun sigan(alan: Float): Float =
        if (!varMi) 0f else max(0f, min(alan, enFazlaEn / a.fotoOrani)) * a.fotoBoyu

    fun kutu(ust: Float, h: Float) = if (!varMi || h < kisa * 0.1f) null
    else RectF((en - h * a.fotoOrani) / 2, ust, (en + h * a.fotoOrani) / 2, ust + h)

    val gorsel: RectF?
    val yaziUst: Float
    if (a.konum == Konum.ORTA) {
        val bolge = eq.top - bosluk - pay
        val k = sigan(bolge)
        val altBas = eq.bottom + bosluk
        if (a.yaziUstte) {
            yaziUst = pay + (bolge - yaziBoy) / 2
            gorsel = kutu(altBas + (bolge - k) / 2, k)
        } else {
            gorsel = kutu(pay + (bolge - k) / 2, k)
            yaziUst = altBas + (bolge - yaziBoy) / 2
        }
    } else {
        val z0 = if (a.konum == Konum.UST) eq.bottom + bosluk else pay
        val z1 = if (a.konum == Konum.UST) boy - pay else eq.top - bosluk
        val ara = if (yaziBoy > 0f) bosluk else 0f
        var k = sigan(z1 - z0 - yaziBoy - ara)
        if (k < kisa * 0.1f) k = 0f
        val toplam = k + yaziBoy + if (k > 0f) ara else 0f
        val bas = z0 + max(0f, (z1 - z0 - toplam) / 2)
        if (a.yaziUstte) {
            yaziUst = bas
            gorsel = kutu(bas + yaziBoy + ara, k)
        } else {
            gorsel = kutu(bas, k)
            yaziUst = bas + if (k > 0f) k + ara else 0f
        }
    }
    return Duzen(eq, gorsel, yaziUst, baslikPx, altPx, pay)
}

private fun karistir(renkler: IntArray, t: Float, opaklik: Float): Int {
    fun k(kaydir: Int): Int {
        val a = renkler.first() shr kaydir and 255
        val b = renkler.last() shr kaydir and 255
        return (a + (b - a) * t).roundToInt()
    }
    return Color.argb((opaklik * 255).roundToInt(), k(16), k(8), k(0))
}

/** Önizleme ve dışa aktarma aynı geometriyi kullanır. */
inline fun cubukCiz(a: Ayar, d: Duzen, seviye: FloatArray, renkler: IntArray, ciz: (Float, Float, Float, Float, Int) -> Unit) {
    val adim = d.eq.width() / seviye.size
    val en = max(2f, adim * a.kalinlik)
    val boy = d.eq.height()
    for (i in seviye.indices) {
        val sol = d.eq.left + i * adim + (adim - en) / 2
        val h = max(4f, seviye[i] * boy)
        val renk = renkler[i]
        when (a.stil) {
            Stil.CUBUK -> ciz(sol, d.eq.bottom - h, sol + en, d.eq.bottom, renk)
            Stil.AYNA -> ciz(sol, d.eq.centerY() - h / 2, sol + en, d.eq.centerY() + h / 2, renk)
            Stil.BLOK -> {
                val dilim = boy / 14
                val adet = max(1, (h / dilim).roundToInt())
                for (k in 0 until adet) {
                    val alt = d.eq.bottom - k * dilim
                    ciz(sol, alt - dilim * 0.72f, sol + en, alt, renk)
                }
            }
        }
    }
}

fun cubukRenkleri(a: Ayar): IntArray = IntArray(a.sayi) {
    karistir(Paletler[a.palet].second, it / (a.sayi - 1f), a.opaklik)
}

private fun bulaniklastir(b: Bitmap, r: Int) {
    val en = b.width
    val boy = b.height
    var kaynak = IntArray(en * boy)
    var hedef = IntArray(en * boy)
    b.getPixels(kaynak, 0, en, 0, 0, en, boy)
    repeat(4) { gecis ->
        val yatay = gecis % 2 == 0
        for (y in 0 until boy) for (x in 0 until en) {
            var kr = 0
            var ye = 0
            var ma = 0
            for (i in -r..r) {
                val p = if (yatay) kaynak[y * en + (x + i).coerceIn(0, en - 1)]
                else kaynak[(y + i).coerceIn(0, boy - 1) * en + x]
                kr += p shr 16 and 255
                ye += p shr 8 and 255
                ma += p and 255
            }
            val n = 2 * r + 1
            hedef[y * en + x] = Color.rgb(kr / n, ye / n, ma / n)
        }
        kaynak = hedef.also { hedef = kaynak }
    }
    b.setPixels(kaynak, 0, en, 0, 0, en, boy)
}

private fun ortadanKirp(b: Bitmap, hedefEn: Float, hedefBoy: Float): Rect {
    val oran = hedefEn / hedefBoy
    val en = min(b.width, (b.height * oran).toInt()).coerceAtLeast(1)
    val boy = min(b.height, (b.width / oran).toInt()).coerceAtLeast(1)
    return Rect((b.width - en) / 2, (b.height - boy) / 2, (b.width + en) / 2, (b.height + boy) / 2)
}

/** Sabit katman: arka plan, görsel ve yazılar. Yalnızca ayar değişince çizilir. */
fun sabitKatman(a: Ayar, foto: Bitmap?, tema: Int): Bitmap {
    val en = a.oran.en
    val boy = a.oran.boy
    val sonuc = Bitmap.createBitmap(en, boy, Bitmap.Config.ARGB_8888)
    val c = Canvas(sonuc)
    val boya = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    if (foto != null) {
        val bolen = 1 + a.bulaniklik * 7
        val kucuk = Bitmap.createBitmap((en / bolen).toInt(), (boy / bolen).toInt(), Bitmap.Config.ARGB_8888)
        Canvas(kucuk).drawBitmap(foto, ortadanKirp(foto, en.toFloat(), boy.toFloat()), Rect(0, 0, kucuk.width, kucuk.height), boya)
        if (a.bulaniklik > 0.02f) bulaniklastir(kucuk, 1 + (a.bulaniklik * 4).toInt())
        c.drawBitmap(kucuk, null, Rect(0, 0, en, boy), boya)
        kucuk.recycle()
    } else {
        boya.shader = LinearGradient(0f, 0f, 0f, boy.toFloat(), tema, Color.BLACK, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, en.toFloat(), boy.toFloat(), boya)
        boya.shader = null
    }
    c.drawColor(Color.argb((a.karartma * 255).toInt(), 0, 0, 0))

    val d = duzenle(a)
    val alan = d.gorsel
    if (alan != null && foto != null) {
        val kose = min(alan.width(), alan.height()) * 0.06f
        boya.color = Color.BLACK
        boya.setShadowLayer(d.pay * 0.5f, 0f, d.pay * 0.2f, 0x99000000.toInt())
        c.drawRoundRect(alan, kose, kose, boya)
        boya.clearShadowLayer()
        c.save()
        c.clipPath(Path().apply { addRoundRect(alan, kose, kose, Path.Direction.CW) })
        c.drawBitmap(foto, null, alan, boya)
        c.restore()
    }

    val yazi = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = arrayOf(Paint.Align.LEFT, Paint.Align.CENTER, Paint.Align.RIGHT)[a.hiza]
        setShadowLayer(8f, 0f, 2f, Color.BLACK)
    }
    val x = arrayOf(d.pay, en / 2f, en - d.pay)[a.hiza]
    var y = d.yaziUst
    fun satir(metin: String, px: Float, renk: Int, kalin: Boolean) {
        if (metin.isBlank()) return
        yazi.textSize = px
        yazi.color = renk
        yazi.typeface = if (kalin) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val sigan = TextUtils.ellipsize(metin, yazi, en - 2 * d.pay, TextUtils.TruncateAt.END).toString()
        c.drawText(sigan, x, y + px, yazi)
        y += px * 1.3f
    }
    satir(a.baslik, d.baslikPx, Color.WHITE, true)
    satir(a.altYazi, d.altPx, 0xFFDDDDDD.toInt(), false)
    return sonuc
}
