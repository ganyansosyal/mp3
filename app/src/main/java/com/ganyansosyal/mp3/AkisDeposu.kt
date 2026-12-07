package com.ganyansosyal.mp3

import androidx.annotation.Keep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** url: arama sonucunda videonun sayfa adresi; çalmadan önce AkisDeposu.sesUrl ile gerçek ses adresine çevrilir. */
@Keep
data class AkisParca(
    val id: String,
    val baslik: String,
    val sanatci: String,
    val sureSn: Long,
    val kapak: String?,
    val url: String
)

/** NewPipeExtractor için OkHttp ile indirici (sunucu gerekmez, YouTube'a telefon doğrudan bağlanır). */
private class OkIndirici(private val istemci: OkHttpClient) : Downloader() {
    override fun execute(request: Request): Response {
        val yontem = request.httpMethod()
        val veri = request.dataToSend()
        val govde = when {
            veri != null -> veri.toRequestBody()
            yontem == "POST" || yontem == "PUT" -> ByteArray(0).toRequestBody()
            else -> null
        }
        val b = okhttp3.Request.Builder().method(yontem, govde).url(request.url())
        b.header("User-Agent", UA)
        for ((ad, degerler) in request.headers()) {
            b.removeHeader(ad)
            for (d in degerler) b.addHeader(ad, d)
        }
        istemci.newCall(b.build()).execute().use { r ->
            if (r.code == 429) throw ReCaptchaException("reCaptcha", request.url())
            return Response(r.code, r.message, r.headers.toMultimap(), r.body?.string(), r.request.url.toString())
        }
    }

    companion object {
        const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
    }
}

object AkisDeposu {
    private val hazir: Boolean by lazy {
        val ok = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
        NewPipe.init(OkIndirici(ok), Localization("tr", "TR"))
        true
    }

    /** Hata olursa fırlatır (arayüz mesajı gösterir). */
    suspend fun ara(sorgu: String): List<AkisParca> {
        return try {
            araBir(sorgu)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            kotlinx.coroutines.delay(800)
            try { araBir(sorgu) } catch (e2: kotlinx.coroutines.CancellationException) { throw e2 } catch (e2: Exception) {
                throw IllegalStateException("Servis yanıt vermiyor. Biraz sonra dene; sürekli oluyorsa uygulamayı güncelle.")
            }
        }
    }

    private suspend fun araBir(sorgu: String): List<AkisParca> = withContext(Dispatchers.IO) {
        check(hazir)
        val kaynak = ServiceList.YouTube.getSearchExtractor(
            sorgu, listOf(YoutubeSearchQueryHandlerFactory.VIDEOS), ""
        )
        kaynak.fetchPage()
        val tumu = ArrayList<StreamInfoItem>()
        var sayfa = kaynak.initialPage
        tumu += sayfa.items.filterIsInstance<StreamInfoItem>()
        // 50 sonuca ulaşana kadar (en fazla 4 sayfa) sıradaki sayfaları çek; sonraki sayfa hatası sonuçları bozmaz
        var deneme = 0
        while (tumu.size < 50 && sayfa.hasNextPage() && deneme < 4) {
            deneme++
            try {
                sayfa = kaynak.getPage(sayfa.nextPage)
                tumu += sayfa.items.filterIsInstance<StreamInfoItem>()
            } catch (e: Exception) {
                break
            }
        }
        tumu
            .distinctBy { it.url }
            .take(50)
            .map { o ->
                AkisParca(
                    id = o.url,
                    baslik = o.name ?: "Bilinmeyen",
                    sanatci = (o.uploaderName ?: "").removeSuffix(" - Topic"),
                    sureSn = o.duration,
                    kapak = (o.thumbnails.maxByOrNull { it.width } ?: o.thumbnails.firstOrNull())?.url,
                    url = o.url
                )
            }
    }

    // Çözülen ses adresleri 30 dk saklanır: indir/çal düğmesine basınca bekleme olmaz
    private val sesOnbellek = ConcurrentHashMap<String, Pair<String, Long>>()
    private const val OMUR = 30L * 60_000L
    private val arkaKapsam = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val onYukKapi = Semaphore(3)

    /** Arama sonuçlarının ses adreslerini arka planda önceden çözer (en fazla 3 eşzamanlı). */
    fun onYukle(parcalar: List<AkisParca>) {
        for (p in parcalar) {
            if (sesOnbellek[p.url]?.let { System.currentTimeMillis() - it.second < OMUR } == true) continue
            arkaKapsam.launch { onYukKapi.withPermit { sesUrl(p.url) } }
        }
    }

    /** Video adresinden doğrudan çalınabilir ses adresini bulur; bulunamazsa null. */
    suspend fun sesUrl(videoUrl: String): String? = withContext(Dispatchers.IO) {
        sesOnbellek[videoUrl]?.let { if (System.currentTimeMillis() - it.second < OMUR) return@withContext it.first }
        val sonuc = sesUrlCoz(videoUrl) ?: sesUrlCoz(videoUrl)
        if (sonuc != null) sesOnbellek[videoUrl] = sonuc to System.currentTimeMillis()
        sonuc
    }

    private fun sesUrlCoz(videoUrl: String): String? {
        return try {
            check(hazir)
            val bilgi = StreamInfo.getInfo(ServiceList.YouTube, videoUrl)
            val sesler: List<AudioStream> = bilgi.audioStreams
                .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && !it.content.isNullOrBlank() }
            // m4a (AAC) ExoPlayer'da sorunsuz çalar; içlerinden en yüksek kaliteli olanı seç
            val sec = sesler.filter { it.format?.suffix == "m4a" }.maxByOrNull { it.averageBitrate }
                ?: sesler.maxByOrNull { it.averageBitrate }
            sec?.content
        } catch (e: Exception) {
            null
        }
    }
}
