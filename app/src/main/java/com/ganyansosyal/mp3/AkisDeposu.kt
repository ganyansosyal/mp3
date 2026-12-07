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
import java.util.concurrent.TimeUnit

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
    suspend fun ara(sorgu: String): List<AkisParca> = withContext(Dispatchers.IO) {
        check(hazir)
        val kaynak = ServiceList.YouTube.getSearchExtractor(
            sorgu, listOf(YoutubeSearchQueryHandlerFactory.VIDEOS), ""
        )
        kaynak.fetchPage()
        kaynak.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .take(25)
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

    /** Video adresinden doğrudan çalınabilir ses adresini bulur; bulunamazsa null. */
    suspend fun sesUrl(videoUrl: String): String? = withContext(Dispatchers.IO) {
        try {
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
