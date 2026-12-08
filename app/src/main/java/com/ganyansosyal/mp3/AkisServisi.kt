package com.ganyansosyal.mp3

import android.util.Base64
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.TimeUnit

internal object AkisServisi {
    private val hazir: Boolean by lazy {
        val ok = OkHttpClient.Builder()
            .connectTimeout(Sabitler.BAGLANTI_SN, TimeUnit.SECONDS)
            .readTimeout(Sabitler.OKUMA_SN, TimeUnit.SECONDS)
            .build()
        NewPipe.init(OkIndirici(ok), Localization("tr", "TR"))
        true
    }

    private fun ac(s: String) = String(Base64.decode(s, Base64.DEFAULT), Charsets.UTF_8)
    private fun servis() = ServiceList.all()[0]

    private fun donustur(tumu: List<StreamInfoItem>): List<AkisParca> =
        tumu
            .distinctBy { it.url }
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

    /** [ilerleme]: ilk sayfa gelince ve her yeni sayfada o ana kadarki sonuçlarla çağrılır. */
    fun ara(sorgu: String, ilerleme: (List<AkisParca>) -> Unit = {}): List<AkisParca> {
        check(hazir)
        val filtre = listOf(ac("dmlkZW9z"))
        val kaynak = servis().getSearchExtractor(sorgu, filtre, "")
        kaynak.fetchPage()
        val tumu = ArrayList<StreamInfoItem>()
        var sayfa = kaynak.initialPage
        tumu += sayfa.items.filterIsInstance<StreamInfoItem>()
        ilerleme(donustur(tumu)) // ilk sayfa hemen görünsün
        var deneme = 0
        while (tumu.size < Sabitler.SONUC_SINIRI && sayfa.hasNextPage() && deneme < Sabitler.SAYFA_SINIRI) {
            deneme++
            try {
                sayfa = kaynak.getPage(sayfa.nextPage)
                tumu += sayfa.items.filterIsInstance<StreamInfoItem>()
                ilerleme(donustur(tumu))
            } catch (e: Exception) {
                break
            }
        }
        return donustur(tumu)
    }

    /** Sayfa sayfa arama: aşağı inildikçe [sonraki] ile devamı gelir (sayı sınırı yok). */
    class Oturum(sorgu: String) {
        private val kaynak = servis().getSearchExtractor(sorgu, listOf(ac("dmlkZW9z")), "")
        private var sayfa: org.schabi.newpipe.extractor.ListExtractor.InfoItemsPage<org.schabi.newpipe.extractor.InfoItem>? = null
        @Volatile var devamVar = false
            private set

        fun ilk(): List<AkisParca> {
            check(hazir)
            kaynak.fetchPage()
            val s = kaynak.initialPage
            sayfa = s
            devamVar = s.hasNextPage()
            return donustur(s.items.filterIsInstance<StreamInfoItem>())
        }

        fun sonraki(): List<AkisParca> {
            val onceki = sayfa ?: return emptyList()
            if (!onceki.hasNextPage()) { devamVar = false; return emptyList() }
            val s = kaynak.getPage(onceki.nextPage)
            sayfa = s
            devamVar = s.hasNextPage()
            return donustur(s.items.filterIsInstance<StreamInfoItem>())
        }
    }

    /** Video kalitesi. [sesUrl] doluysa görüntü ve ses ayrı iner, sonra birleştirilir; boşsa sesi içinde hazır gelir. */
    class VideoSecenegi(val kalite: String, val yukseklik: Int, val videoUrl: String, val sesUrl: String? = null)

    /** Videonun indirilebilir mp4 kalitelerini döndürür (düşükten yükseğe, her çözünürlük bir kez). */
    fun videoSecenekleri(videoUrl: String): List<VideoSecenegi> {
        check(hazir)
        val bilgi = StreamInfo.getInfo(servis(), videoUrl)
        val ses = bilgi.audioStreams
            .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && !it.content.isNullOrBlank() && it.format?.suffix == "m4a" }
            .maxByOrNull { it.averageBitrate }
        val liste = mutableListOf<VideoSecenegi>()
        // Sesi içinde olan hazır mp4'ler (birleştirme gerekmez)
        for (v in bilgi.videoStreams) {
            if (v.isUrl && v.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && !v.content.isNullOrBlank() && v.format?.suffix == "mp4" && v.height > 0) {
                liste.add(VideoSecenegi(v.height.toString() + "p", v.height, v.content))
            }
        }
        // Hazır dosya olmayan videolar için: yalnızca görüntü (H.264) + ses, indirince birleştirilir (en çok 720p)
        if (ses != null) {
            for (v in bilgi.videoOnlyStreams) {
                if (v.isUrl && v.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && !v.content.isNullOrBlank() &&
                    v.format?.suffix == "mp4" && v.height in 1..720 && v.codec?.startsWith("avc1") == true
                ) {
                    liste.add(VideoSecenegi(v.height.toString() + "p", v.height, v.content, ses.content))
                }
            }
        }
        // Her çözünürlük bir kez (hazır olan önde), düşükten yükseğe
        return liste.sortedBy { it.sesUrl != null }.distinctBy { it.yukseklik }.sortedBy { it.yukseklik }
    }

    /** Yazarken çıkan arama önerileri (YouTube öneri servisi). */
    fun oneri(sorgu: String): List<String> {
        check(hazir)
        return servis().suggestionExtractor.suggestionList(sorgu).orEmpty().take(8)
    }

    fun sesUrlCoz(videoUrl: String): String? {
        return try {
            check(hazir)
            val bilgi = StreamInfo.getInfo(servis(), videoUrl)
            val sesler: List<AudioStream> = bilgi.audioStreams
                .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && !it.content.isNullOrBlank() }
            val sec = sesler.filter { it.format?.suffix == "m4a" }.maxByOrNull { it.averageBitrate }
                ?: sesler.maxByOrNull { it.averageBitrate }
            sec?.content
        } catch (e: Exception) {
            null
        }
    }
}
