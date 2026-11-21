package com.ganyansosyal.mp3

import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

// Model tanımları diğer dosyalarla birebir uyumlu hale getirildi
data class AkisParca(
    val id: String,
    val baslik: String,
    val sanatci: String,
    val sureSn: Long,
    val kapak: String?,
    val url: String
)

data class PipedAramaYanit(
    val items: List<PipedItem>?
)

data class PipedItem(
    val url: String,
    val title: String,
    val uploaderName: String,
    val duration: Long?,
    val thumbnail: String?
)

data class PipedStreamYanit(
    val audioStreams: List<PipedAudioStream>?
)

data class PipedAudioStream(
    val url: String,
    val quality: String?
)

object AkisAyar {
    const val TABAN = "https://pipedapi.kavin.rocks/"
}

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
    private val api: PipedApi by lazy {
        val ok = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        Retrofit.Builder()
            .baseUrl(AkisAyar.TABAN)
            .client(ok)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(PipedApi::class.java)
    }

    suspend fun ara(sorgu: String): List<AkisParca> {
        return try {
            val aramaSonucu = api.ara(sorgu)
            val items = aramaSonucu.items ?: emptyList()
            
            val liste = mutableListOf<AkisParca>()
            for (item in items.take(15)) {
                try {
                    val videoId = item.url.substringAfter("v=")
                    if (videoId.isBlank()) continue
                    
                    val streamVerisi = api.detay(videoId)
                    val sesUrl = streamVerisi.audioStreams?.firstOrNull()?.url
                    
                    if (!sesUrl.isNullOrBlank()) {
                        liste.add(
                            AkisParca(
                                id = videoId,
                                baslik = item.title,
                                sanatci = item.uploaderName,
                                sureSn = item.duration ?: 0L,
                                kapak = item.thumbnail,
                                url = sesUrl
                            )
                        )
                    }
                } catch (e: Exception) {
                    // Tekil video çözümleme hataları listeyi patlatmaz
                }
            }
            liste
        } catch (e: Exception) {
            emptyList()
        }
    }
}
