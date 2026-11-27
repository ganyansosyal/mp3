package com.ganyansosyal.mp3

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.MediaStore
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.min

/**
 * Dış kütüphanesiz, küçük bir yerel HTTP sunucusu (yalnızca bu iş için):
 *  GET  /          yükleme sayfası
 *  GET  /dogrula   erişim kodunu denetler (204 / 403 / 429), kod "X-Kod" başlığında
 *  POST /yukle     ham dosya gövdesi; "X-Kod" ve "X-Ad" (URL kodlu dosya adı) başlıkları
 *
 * Güvenlik: erişim kodu olmadan yükleme yapılamaz, yanlış kod denemeleri kilitlenir, yalnızca ses uzantıları
 * kabul edilir, dosya adındaki yol parçaları atılır ve dosyalar MediaStore üzerinden yazılır (rastgele yola
 * yazılamaz). Dosya yalnızca cihazın Müzik klasörüne gider.
 */
class WifiAktarimSunucusu(
    private val ctx: Context,
    private val kod: String,
    private val sayfa: ByteArray,
    private val dosyaGeldi: (String) -> Unit
) {
    companion object {
        const val PORT_ILK = 8080
        private const val PORT_SON = 8090
        private const val MAKS_BOYUT = 1L shl 30 // 1 GB
        private const val YANLIS_SINIRI = 8
        private const val KILIT_MS = 60_000L

        private val MIME = mapOf(
            "mp3" to "audio/mpeg",
            "m4a" to "audio/mp4",
            "aac" to "audio/aac",
            "wav" to "audio/x-wav",
            "flac" to "audio/flac",
            "ogg" to "audio/ogg",
            "opus" to "audio/ogg"
        )
    }

    private var soket: ServerSocket? = null
    private var havuz: ExecutorService? = null
    private val aktifler = ConcurrentHashMap.newKeySet<Socket>()
    @Volatile private var acik = false

    var port = 0
        private set

    // Yanlış kod denemesi sınırı (kaba kuvvetle tahmini zorlaştırır)
    private var yanlis = 0
    private var kilitBitis = 0L

    /** 8080'den başlayıp boş bir port arar. Başarısızsa false. */
    fun baslat(): Boolean {
        var s: ServerSocket? = null
        for (p in PORT_ILK..PORT_SON) {
            try {
                s = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(p))
                }
                port = p
                break
            } catch (e: IOException) {
                s?.close()
                s = null
            }
        }
        val kabul: ServerSocket = s ?: return false
        soket = kabul
        acik = true
        val h = Executors.newFixedThreadPool(4)
        havuz = h
        Thread({
            while (acik) {
                try {
                    val istemci = kabul.accept()
                    h.execute { isle(istemci) }
                } catch (e: IOException) {
                    if (!acik) break
                }
            }
        }, "wifi-aktarim-kabul").apply { isDaemon = true }.start()
        return true
    }

    fun durdur() {
        acik = false
        runCatching { soket?.close() }
        aktifler.forEach { runCatching { it.close() } }
        havuz?.shutdownNow()
        soket = null
    }

    // ---------- İstek işleme ----------

    private fun isle(s: Socket) {
        aktifler.add(s)
        try {
            s.soTimeout = 15_000
            val g = BufferedInputStream(s.getInputStream(), 64 * 1024)
            val c = BufferedOutputStream(s.getOutputStream(), 16 * 1024)
            val ilk = satirOku(g) ?: return
            val parca = ilk.split(' ')
            if (parca.size < 2) {
                yanit(c, 400, "Bad Request")
                return
            }
            val yontem = parca[0]
            val yol = parca[1].substringBefore('?')
            val baslik = HashMap<String, String>()
            var sayac = 0
            while (true) {
                val l = satirOku(g) ?: return
                if (l.isEmpty()) break
                if (++sayac > 64) {
                    yanit(c, 431, "Too Many Headers")
                    return
                }
                val i = l.indexOf(':')
                if (i > 0) baslik[l.substring(0, i).trim().lowercase()] = l.substring(i + 1).trim()
            }
            when {
                yontem == "GET" && (yol == "/" || yol == "/index.html") ->
                    yanit(c, 200, govde = sayfa, tip = "text/html; charset=utf-8")
                yontem == "GET" && yol == "/dogrula" -> when (kodDenetle(baslik["x-kod"])) {
                    0 -> yanit(c, 204)
                    2 -> yanit(c, 429, "Too Many Requests")
                    else -> yanit(c, 403, "Forbidden")
                }
                yontem == "POST" && yol == "/yukle" -> yukle(g, c, s, baslik)
                yol == "/" || yol == "/dogrula" || yol == "/yukle" -> yanit(c, 405, "Method Not Allowed")
                else -> yanit(c, 404, "Not Found")
            }
            c.flush()
        } catch (e: Exception) {
            // Bağlantı koptu / zaman aşımı: sessizce kapat
        } finally {
            aktifler.remove(s)
            runCatching { s.close() }
        }
    }

    private fun yukle(g: InputStream, c: OutputStream, s: Socket, baslik: Map<String, String>) {
        when (kodDenetle(baslik["x-kod"])) {
            0 -> Unit
            2 -> return yanit(c, 429, "Too Many Requests")
            else -> return yanit(c, 403, "Forbidden")
        }
        val uzunluk = baslik["content-length"]?.toLongOrNull() ?: return yanit(c, 411, "Length Required")
        if (uzunluk <= 0L) return yanit(c, 400, "Empty Body")
        if (uzunluk > MAKS_BOYUT) return yanit(c, 413, "Payload Too Large")
        val ad = runCatching { URLDecoder.decode(baslik["x-ad"] ?: "", "UTF-8") }.getOrDefault("")
        val temiz = temizAd(ad) ?: return yanit(c, 415, "Unsupported Media Type")
        val mime = MIME[temiz.substringAfterLast('.').lowercase()] ?: return yanit(c, 415, "Unsupported Media Type")
        if (uzunluk > bosYer()) return yanit(c, 507, "Insufficient Storage")

        if (baslik["expect"].equals("100-continue", ignoreCase = true)) {
            c.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray())
            c.flush()
        }
        s.soTimeout = 30_000
        if (dosyayaYaz(g, uzunluk, temiz, mime)) {
            yanit(c, 200, "OK")
            dosyaGeldi(temiz)
        } else {
            yanit(c, 500, "Write Failed")
        }
    }

    /** 0 doğru, 1 yanlış, 2 kilitli. */
    @Synchronized
    private fun kodDenetle(gelen: String?): Int {
        val simdi = SystemClock.elapsedRealtime()
        if (simdi < kilitBitis) return 2
        val dogru = gelen != null && MessageDigest.isEqual(gelen.toByteArray(), kod.toByteArray())
        if (dogru) {
            yanlis = 0
            return 0
        }
        if (++yanlis >= YANLIS_SINIRI) {
            yanlis = 0
            kilitBitis = simdi + KILIT_MS
        }
        return 1
    }

    /** Yol parçalarını ve tehlikeli karakterleri atar; geçerli ad kalmazsa null. */
    private fun temizAd(ham: String): String? {
        val ad = ham.substringAfterLast('/').substringAfterLast('\\')
            .filter { it >= ' ' && it !in "<>:\"|?*" }
            .trim()
            .trim('.')
            .take(120)
        return ad.takeIf { it.contains('.') && it.isNotBlank() }
    }

    private fun bosYer(): Long = runCatching {
        StatFs(Environment.getExternalStorageDirectory().path).availableBytes
    }.getOrDefault(Long.MAX_VALUE)

    // ---------- Müzik klasörüne yazma ----------

    /** Gövdeyi tam [uzunluk] bayt okuyup Müzik klasörüne yazar. Yarıda kesilirse kayıt silinir. */
    private fun dosyayaYaz(g: InputStream, uzunluk: Long, ad: String, mime: String): Boolean {
        val cozucu = ctx.contentResolver
        val baslikAd = ad.substringBeforeLast('.')
        val deger = ContentValues().apply {
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            put(MediaStore.Audio.Media.TITLE, baslikAd)
            put(MediaStore.Audio.Media.IS_MUSIC, 1)
        }
        var yol: String? = null
        if (Build.VERSION.SDK_INT >= 29) {
            deger.put(MediaStore.Audio.Media.DISPLAY_NAME, ad) // aynı ad varsa sistem "(1)" ekler
            deger.put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC)
            deger.put(MediaStore.Audio.Media.IS_PENDING, 1)
        } else {
            val klasor = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            klasor.mkdirs()
            var f = File(klasor, ad)
            var n = 1
            while (f.exists()) f = File(klasor, "$baslikAd (${n++}).${ad.substringAfterLast('.')}")
            deger.put(MediaStore.Audio.Media.DISPLAY_NAME, f.name)
            deger.put(MediaStore.MediaColumns.DATA, f.absolutePath)
            yol = f.absolutePath
        }
        val uri = cozucu.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, deger) ?: return false
        try {
            val cikis = cozucu.openOutputStream(uri) ?: throw IOException("yazma açılamadı")
            cikis.use {
                val tampon = ByteArray(64 * 1024)
                var kalan = uzunluk
                while (kalan > 0) {
                    val n = g.read(tampon, 0, min(tampon.size.toLong(), kalan).toInt())
                    if (n < 0) throw EOFException()
                    it.write(tampon, 0, n)
                    kalan -= n
                }
            }
            if (Build.VERSION.SDK_INT >= 29) {
                cozucu.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } else if (yol != null) {
                MediaScannerConnection.scanFile(ctx, arrayOf(yol), arrayOf(mime), null)
            }
            return true
        } catch (e: Exception) {
            runCatching { cozucu.delete(uri, null, null) }
            return false
        }
    }

    // ---------- HTTP yardımcıları ----------

    private fun satirOku(g: InputStream, maks: Int = 8192): String? {
        val b = ByteArrayOutputStream()
        while (true) {
            val x = g.read()
            if (x < 0) return if (b.size() == 0) null else b.toString("ISO-8859-1").trimEnd('\r')
            if (x == '\n'.code) return b.toString("ISO-8859-1").trimEnd('\r')
            b.write(x)
            if (b.size() > maks) throw IOException("satır çok uzun")
        }
    }

    private fun yanit(c: OutputStream, durum: Int, metin: String = "", govde: ByteArray = metin.toByteArray(), tip: String = "text/plain; charset=utf-8") {
        val ad = when (durum) {
            200 -> "OK"; 204 -> "No Content"; 400 -> "Bad Request"; 403 -> "Forbidden"; 404 -> "Not Found"
            405 -> "Method Not Allowed"; 411 -> "Length Required"; 413 -> "Payload Too Large"
            415 -> "Unsupported Media Type"; 429 -> "Too Many Requests"; 431 -> "Request Header Fields Too Large"
            507 -> "Insufficient Storage"; else -> "Error"
        }
        val icerik = if (durum == 204) ByteArray(0) else govde
        val baslik = "HTTP/1.1 $durum $ad\r\n" +
            "Content-Type: $tip\r\n" +
            "Content-Length: ${icerik.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "X-Content-Type-Options: nosniff\r\n" +
            "Connection: close\r\n\r\n"
        c.write(baslik.toByteArray(Charsets.ISO_8859_1))
        c.write(icerik)
        c.flush()
    }
}
