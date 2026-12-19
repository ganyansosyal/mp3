package com.ganyansosyal.mp3

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * DownloadManager yerine: dosyayı 3 MB'lık Range parçalarına bölüp paralel bağlantıyla indirir.
 * Tek parça/tek bağlantı istekleri yavaşlatabildiği için hız daha sabit olur.
 * Sunucu Range desteklemezse tek akışla indirir.
 *
 * Not: OkHttp'nin varsayılan Dispatcher/ConnectionPool'u aynı host'a en fazla 5 eşzamanlı
 * bağlantıya izin verir; bu da ISCI sayısı kaç olursa olsun gerçek paralelliği 5'e düşürür.
 * Bu yüzden aşağıda özel bir Dispatcher ve daha geniş bir ConnectionPool tanımlanıyor.
 */
object ParcaliIndirici {
    private const val PARCA = 3L * 1024 * 1024
    private const val ISCI = 8
    private const val DENEME = 3
    private const val HOST_ESZAMANLI_SINIR = 16

    private class Is(val id: Long) {
        val inen = AtomicLong(0)
        @Volatile var toplam = -1L
        @Volatile var durum = 0 // 0 sürüyor, 1 bitti, 2 hata
        @Volatile var iptal = false
    }

    private val isler = ConcurrentHashMap<Long, Is>()
    @Volatile var sonHata: String = ""
    private val sayac = AtomicLong(System.currentTimeMillis())
    private val aktif = AtomicInteger(0)

    private val istemci: OkHttpClient by lazy {
        val dagitici = Dispatcher().apply {
            maxRequests = HOST_ESZAMANLI_SINIR * 2
            maxRequestsPerHost = HOST_ESZAMANLI_SINIR
        }
        OkHttpClient.Builder()
            .dispatcher(dagitici)
            .connectionPool(ConnectionPool(HOST_ESZAMANLI_SINIR, 5, TimeUnit.MINUTES))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS) // Takılan bağlantı 30 sn değil 10 sn'de bırakılıp yeniden denenir
            .retryOnConnectionFailure(true)
            .build()
    }

    fun durum(id: Long): IndirmeDurumu {
        val i = isler[id] ?: return IndirmeDurumu.Yok
        return when (i.durum) {
            1 -> IndirmeDurumu.Bitti
            2 -> IndirmeDurumu.Hata
            else -> IndirmeDurumu.Suruyor(if (i.toplam > 0) (i.inen.get() * 100 / i.toplam).toInt().coerceIn(0, 100) else null)
        }
    }

    /** (inen bayt, toplam bayt); toplam bilinmiyorsa -1. İş yoksa null. */
    fun bayt(id: Long): Pair<Long, Long>? {
        val i = isler[id] ?: return null
        return i.inen.get() to i.toplam
    }

    fun iptal(id: Long) { isler[id]?.iptal = true }

    fun aktifSayisi(): Int = aktif.get()

    /** İndirmeyi arka planda başlatır; bitince [bitti] dosya yoluyla çağrılır. Dönen sayı indirme numarasıdır. */
    fun baslat(context: Context, url: String, hedef: File, bitti: (String) -> Unit): Long {
        val uyg = context.applicationContext
        val i = Is(sayac.incrementAndGet())
        isler[i.id] = i
        if (aktif.getAndIncrement() == 0) {
            // Servis başlatılamazsa (sistem kısıtı) indirme yine de sürer; uygulama çökmesin
            try { ContextCompat.startForegroundService(uyg, Intent(uyg, IndirmeServisi::class.java)) } catch (e: Throwable) { }
        }
        Thread {
            // Geçici dosya uygulamanın kendi klasöründe (herkese açık Music klasörüne .part yazmak izinsiz engelleniyor)
            val gecici = File(File(uyg.filesDir, "indirme"), hedef.name + ".part")
            try {
                yurut(i, url, gecici)
                if (i.iptal) throw IOException("iptal")
                // Bitince asıl yere taşı (olmazsa kopyala)
                hedef.parentFile?.mkdirs()
                hedef.delete()
                if (!gecici.renameTo(hedef)) {
                    gecici.inputStream().use { gir -> hedef.outputStream().use { gir.copyTo(it) } }
                    gecici.delete()
                }
                i.durum = 1
                try { bitti(hedef.absolutePath) } catch (x: Throwable) { }
            } catch (e: Throwable) {
                gecici.delete()
                if (!i.iptal) {
                    val ham = e.message ?: e.javaClass.simpleName
                    // Dosya yolu mesajı doldurmasın: "... open failed: EACCES" -> "EACCES"
                    sonHata = ham.substringAfter("open failed: ", ham).takeLast(80)
                    i.durum = 2
                }
            } finally {
                aktif.decrementAndGet() // servis, sayaç 0 olunca kendi kendini kapatır
                // İptal edilenleri listeden hemen kaldır (arayüz Yok görür)
                if (i.iptal) isler.remove(i.id)
            }
        }.start()
        return i.id
    }

    // YouTube adresi hangi istemciyle üretildiyse o istemci gibi bağlanmak hız kısmayı azaltır
    private fun ua(url: String): String = when {
        url.contains("c=ANDROID") -> Sabitler.UA_ANDROID
        url.contains("c=IOS") -> Sabitler.UA_IOS
        else -> Sabitler.UA
    }

    private fun istek(url: String, bas: Long, son: Long): okhttp3.Response =
        istemci.newCall(
            Request.Builder().url(url)
                .header("User-Agent", ua(url))
                .header("Range", "bytes=$bas-$son")
                .build()
        ).execute()

    private fun yaz(kanal: java.nio.channels.FileChannel, ham: ByteArray, n: Int, konum: Long) {
        val tampon = ByteBuffer.wrap(ham, 0, n)
        var k = konum
        while (tampon.hasRemaining()) k += kanal.write(tampon, k)
    }

    private fun yurut(i: Is, url: String, dosya: File) {
        dosya.parentFile?.mkdirs()
        RandomAccessFile(dosya, "rw").use { raf ->
            val kanal = raf.channel
            val ham = ByteArray(128 * 1024)
            // 1) Küçük yoklama: boyutu öğren, hemen ardından tüm parçaları paralel indir
            // Yoklama da tek hatada pes etmesin: 3 deneme
            var yoklama: okhttp3.Response? = null
            for (d in 1..DENEME) {
                val r = try { istek(url, 0, 0) } catch (e: IOException) { if (d == DENEME) throw e; null }
                if (r != null && (r.code == 206 || r.code == 200)) { yoklama = r; break }
                if (d == DENEME) { val kod = r?.code; r?.close(); throw IOException("HTTP $kod") }
                r?.close()
                Thread.sleep(500L * d)
            }
            yoklama!!.use { r ->
                when {
                    r.code == 206 -> {
                        val cr = r.header("Content-Range") ?: throw IOException("boyut yok")
                        i.toplam = cr.substringAfter('/').trim().toLongOrNull() ?: throw IOException("boyut yok")
                        raf.setLength(i.toplam)
                    }
                    r.code == 200 -> {
                        // Sunucu Range'i yok saydı: tek akışla indir
                        i.toplam = r.body?.contentLength() ?: -1L
                        val g = r.body?.byteStream() ?: throw IOException("gövde yok")
                        var konum = 0L
                        while (true) {
                            if (i.iptal) return
                            val n = g.read(ham); if (n < 0) break
                            yaz(kanal, ham, n, konum); konum += n; i.inen.addAndGet(n.toLong())
                        }
                        return
                    }
                    else -> throw IOException("HTTP ${r.code}")
                }
            }
            // 2) Tüm parçalar: ISCI kadar paralel işçi (gerçek paralellik artık Dispatcher/ConnectionPool ile sınırlı değil)
            val toplam = i.toplam
            if (toplam > 0) {
                val sira = AtomicLong(0L)
                val hata = java.util.concurrent.atomic.AtomicReference<Exception?>(null)
                val iscilar = (1..minOf(ISCI.toLong(), (toplam + PARCA - 1) / PARCA).toInt()).map {
                    Thread {
                        val tmp = ByteArray(128 * 1024)
                        while (hata.get() == null && !i.iptal) {
                            val bas = sira.getAndAdd(PARCA)
                            if (bas >= toplam) break
                            val son = minOf(bas + PARCA, toplam) - 1
                            var basarili = false
                            var deneme = 0
                            // Kopan parça baştan değil, kaldığı yerden devam eder (sondaki bekleme kısalır)
                            var konum = bas
                            while (!basarili && deneme < DENEME && !i.iptal) {
                                try {
                                    istek(url, konum, son).use { r ->
                                        if (r.code != 206) throw IOException("HTTP ${r.code}")
                                        val g = r.body?.byteStream() ?: throw IOException("gövde yok")
                                        while (true) {
                                            if (i.iptal) return@use
                                            val n = g.read(tmp); if (n < 0) break
                                            yaz(kanal, tmp, n, konum); konum += n
                                            i.inen.addAndGet(n.toLong())
                                        }
                                        if (konum != son + 1 && !i.iptal) throw IOException("eksik parça")
                                    }
                                    basarili = true
                                } catch (e: Exception) {
                                    deneme++
                                    if (deneme >= DENEME) hata.compareAndSet(null, e) else Thread.sleep(500L * deneme)
                                }
                            }
                            if (!basarili && hata.get() == null && !i.iptal) hata.compareAndSet(null, IOException("parça indirilemedi"))
                        }
                    }.also { it.start() }
                }
                iscilar.forEach { it.join() }
                hata.get()?.let { throw it }
            }
            if (!i.iptal && toplam > 0 && i.inen.get() != toplam) throw IOException("boyut uyuşmuyor")
        }
    }
}
