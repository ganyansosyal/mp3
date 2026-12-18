package com.ganyansosyal.mp3

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** Büyük kapak için hazır görüntü: resmin içine gömülü siyah bantlar (üst, alt, yan) kesilmiş hali. */
class BulanikKapak(val on: ImageBitmap)

object BulanikOnbellek {
    private val onbellek = android.util.LruCache<Long, BulanikKapak>(6)

    fun al(albumId: Long): BulanikKapak? = onbellek.get(albumId)

    fun hazirla(albumId: Long, b: Bitmap): BulanikKapak {
        onbellek.get(albumId)?.let { return it }
        val on = bantKirp(b) ?: b
        return BulanikKapak(on.asImageBitmap()).also { onbellek.put(albumId, it) }
    }

    fun temizle() { onbellek.evictAll() }
}

/**
 * YouTube kapaklarında resmin içine gömülü siyah bantlar olur (üst/alt, eski videolarda yanlarda da).
 * Dört kenardan, neredeyse tamamen siyah satır ve sütunları keser; kesilecek bir şey yoksa null döner.
 */
fun bantKirp(b: Bitmap): Bitmap? {
    val w = b.width
    val h = b.height
    if (w < 16 || h < 16) return null
    val satir = IntArray(w)
    val sutun = IntArray(h)

    fun parlaklik(c: Int) = ((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF)

    fun satirSiyah(y: Int): Boolean {
        b.getPixels(satir, 0, w, 0, y, w, 1)
        var toplam = 0L
        var n = 0
        var i = 0
        while (i < w) { toplam += parlaklik(satir[i]); n++; i += 4 }
        return toplam / (3L * n) < 18
    }

    fun sutunSiyah(x: Int, y0: Int, y1: Int): Boolean {
        val boy = y1 - y0 + 1
        b.getPixels(sutun, 0, 1, x, y0, 1, boy)
        var toplam = 0L
        var n = 0
        var i = 0
        while (i < boy) { toplam += parlaklik(sutun[i]); n++; i += 4 }
        return toplam / (3L * n) < 18
    }

    var ust = 0
    while (ust < h / 3 && satirSiyah(ust)) ust++
    var alt = h - 1
    while (alt > h * 2 / 3 && satirSiyah(alt)) alt--
    var sol = 0
    while (sol < w / 3 && sutunSiyah(sol, ust, alt)) sol++
    var sag = w - 1
    while (sag > w * 2 / 3 && sutunSiyah(sag, ust, alt)) sag--

    val ustBant = ust
    val altBant = h - 1 - alt
    val solBant = sol
    val sagBant = w - 1 - sag
    // Önemsiz bantlar: kesmeye değmez
    if (ustBant < h / 40 && altBant < h / 40 && solBant < w / 40 && sagBant < w / 40) return null

    // Kenardaki yarı koyu çizgiyi de at
    val u = if (ustBant > 0) ust + 2 else 0
    val a = if (altBant > 0) alt - 2 else h - 1
    val s = if (solBant > 0) sol + 2 else 0
    val g = if (sagBant > 0) sag - 2 else w - 1
    val yeniW = g - s + 1
    val yeniH = a - u + 1
    if (yeniW < w / 2 || yeniH < h / 2) return null
    return Bitmap.createBitmap(b, s, u, yeniW, yeniH)
}
