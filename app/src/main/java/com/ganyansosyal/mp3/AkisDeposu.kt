package com.ganyansosyal.mp3

import androidx.annotation.Keep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@Keep
data class AkisParca(
    val id: String,
    val baslik: String,
    val sanatci: String,
    val sureSn: Long,
    val kapak: String?,
    val url: String
)

@Keep
data class PipedAramaYanit(
    val items: List<PipedItem>?
)

@Keep
data class PipedItem(
    val url: String?,
    val title: String?,
    val uploaderName: String?,
    val duration: Long?,
    val thumbnail: String?
)

@Keep
data class PipedStreamYanit(
    val audioStreams: List<PipedAudioStream>?
)

@Keep
data class PipedAudioStream(
    val url: String?,
    val quality: String?,
    val mimeType: String?,
    val bitrate: Int?
)

object AkisAyar {
    // Biri kapalıysa sıradaki denenir.
    val SUNUCULAR = listOf(
        "https://pipedapi.kavin.rocks/",
        "https://pipedapi.leptons.xyz/",
        "https://pipedapi.nosebs.ru/",
        "https://pipedapi-libre.kavin.rocks/",
        "https://piped-api.privacy.com.de/",
        "https://pipedapi.adminforge.de/",
        "https://api.piped.yt/"
    )
}

@Keep
interface PipedApi {
    @GET("search")
    suspend fun ara(
        @Query("q") sorgu: String,
        @Query("filter") filtre: String = "music_songs"
    ): PipedAramaYanit

    @GET("streams/{videoId}")
    suspend fun detay(
        @Path("videoId") videoId: String
    ): PipedStreamYanit
}

object AkisDeposu {
    private val istemci: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private val apiler = HashMap<String, PipedApi>()

    private fun api(taban: String): PipedApi = synchronized(apiler) {
        apiler.getOrPut(taban) {
            Retrofit.Builder()
                .baseUrl(taban)
                .client(istemci)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(PipedApi::class.java)
        }
    }

    /** Son çalışan sunucu başa alınır, sonraki aramalar hızlı olur. */
    @Volatile private var sonCalisan: String? = null

    private fun sira(): List<String> {
        val s = sonCalisan
        return if (s == null) AkisAyar.SUNUCULAR else listOf(s) + AkisAyar.SUNUCULAR.filter { it != s }
    }

    suspend fun ara(sorgu: String): List<AkisParca> = withContext(Dispatchers.IO) {
        for (taban in sira()) {
            val a = api(taban)
            val items = try {
                var yanit = a.ara(sorgu).items.orEmpty()
                if (yanit.isEmpty()) yanit = a.ara(sorgu, "videos").items.orEmpty()
                yanit
            } catch (e: Exception) {
                continue
            }
            if (items.isEmpty()) continue

            val liste = coroutineScope {
                items.take(10).map { item ->
                    async {
                        try {
                            val videoId = item.url?.substringAfter("v=", "").orEmpty()
                            if (videoId.isBlank()) return@async null
                            val detay = a.detay(videoId)
                            val ses = detay.audioStreams.orEmpty()
                                .filter { !it.url.isNullOrBlank() }
                                // ExoPlayer m4a (AAC) sesini sorunsuz çalar; önce onu seç
                                .sortedByDescending { if (it.mimeType?.contains("mp4") == true) 1 else 0 }
                                .firstOrNull() ?: return@async null
                            AkisParca(
                                id = videoId,
                                baslik = item.title ?: "Bilinmeyen",
                                sanatci = (item.uploaderName ?: "").removeSuffix(" - Topic"),
                                sureSn = item.duration ?: 0L,
                                kapak = item.thumbnail,
                                url = ses.url!!
                            )
                        } catch (e: Exception) {
                            null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            if (liste.isNotEmpty()) {
                sonCalisan = taban
                return@withContext liste
            }
        }
        emptyList()
    }
}
