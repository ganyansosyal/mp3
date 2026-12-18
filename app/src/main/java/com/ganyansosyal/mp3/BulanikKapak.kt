package com.ganyansosyal.mp3

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** Büyük kapak için hazır görüntüler: [on] siyah bantları kesilmiş kapak, [arka] onun çok küçültülmüş (bulanık görünen) hali. */
class BulanikKapak(val on: ImageBitmap, val arka: ImageBitmap)

object BulanikOnbellek {
    private val onbellek = android.util.LruCache<Long, BulanikKapak>(6)

    fun al(albumId: Long): BulanikKapak? = onbellek.get(albumId)

    /** Arka plan tasarımı: GPU bulanıklığı yok, 24x24'e küçültülüp büyütülür (her telefonda aynı, geçiş animasyonunu yavaşlatmaz). */
    fun hazirla(albumId: Long, b: Bitmap): BulanikKapak {
        onbellek.get(albumId)?.let { return it }
        val on = bantKirp(b) ?: b
        val arka = Bitmap.createScaledBitmap(on, 24, 24, true)
        return BulanikKapak(on.asImageBitmap(), arka.asImageBitmap()).also { onbellek.put(albumId, it) }
    }

    fun temizle() { onbellek.evictAll() }
}

/**
 * YouTube kapaklarının üstünde ve altında resmin içine gömülü siyah bantlar olur.
 * Üstten ve alttan, neredeyse tamamen siyah satırları keser; bant yoksa null döner.
 */
fun bantKirp(b: Bitmap): Bitmap? {
    val w = b.width
    val h = b.height
    if (w < 16 || h < 16) return null
    val satir = IntArray(w)
    fun siyahMi(y: Int): Boolean {
        b.getPixels(satir, 0, w, 0, y, w, 1)
        var toplam = 0L
        var n = 0
        var i = 0
        while (i < w) {
            val c = satir[i]
            toplam += ((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF)
            n++
            i += 4
        }
        return toplam / (3L * n) < 18
    }
    var ust = 0
    while (ust < h / 3 && siyahMi(ust)) ust++
    var alt = h - 1
    while (alt > h * 2 / 3 && siyahMi(alt)) alt--
    val ustBant = ust
    val altBant = h - 1 - alt
    // Önemsiz bant: kesmeye değmez
    if (ustBant < h / 40 && altBant < h / 40) return null
    // Kenardaki yarı koyu çizgiyi de at
    val u = if (ustBant > 0) ust + 2 else 0
    val a = if (altBant > 0) alt - 2 else h - 1
    val yeniH = a - u + 1
    if (yeniH < h / 2) return null
    return Bitmap.createBitmap(b, 0, u, w, yeniH)
}
