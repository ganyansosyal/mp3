package com.ganyansosyal.mp3

import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.TimeUnit

/** NewPipeExtractor çağrıları. Engelleyicidir: Dispatchers.IO üzerinde çağır. */
internal object AkisServisi {
    private val hazir: Boolean by lazy {
        val ok = OkHttpClient.Builder()
            .connectTimeout(Sabitler.BAGLANTI_SN, TimeUnit.SECONDS)
            .readTimeout(Sabitler.OKUMA_SN, TimeUnit.SECONDS)
            .build()
        NewPipe.init(OkIndirici(ok), Localization("tr", "TR"))
        true
    }

    fun ara(sorgu: String): List<AkisParca> {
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
        while (tumu.size < Sabitler.SONUC_SINIRI && sayfa.hasNextPage() && deneme < Sabitler.SAYFA_SINIRI) {
            deneme++
            try {
                sayfa = kaynak.getPage(sayfa.nextPage)
                tumu += sayfa.items.filterIsInstance<StreamInfoItem>()
            } catch (e: Exception) {
                break
            }
        }
        return tumu
            .distinctBy { it.url }
            .take(Sabitler.SONUC_SINIRI)
            .map { o ->
                AkisParca(
                    id = o.url,
                    baslik = o.name ?: Sabitler.BILINMEYEN,
                    sanatci = (o.uploaderName ?: "").removeSuffix(" - Topic"),
                    sureSn = o.duration,
                    kapak = (o.thumbnails.maxByOrNull { it.width } ?: o.thumbnails.firstOrNull())?.url,
                    url = o.url
                )
            }
    }

    fun sesUrlCoz(videoUrl: String): String? {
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
