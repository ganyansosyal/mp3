package com.ganyansosyal.mp3

import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

object AkisAyar {
    // developer.jamendo.com adresinden ücretsiz "client_id" alıp buraya yapıştırın.
    const val JAMENDO_ID = "BURAYA_CLIENT_ID"
    const val TABAN = "https://api.jamendo.com/v3.0/"
}

interface JamendoApi {
    @GET("tracks/")
    suspend fun ara(
        @Query("client_id") id: String,
        @Query("format") format: String,
        @Query("limit") limit: Int,
        @Query("search") arama: String,
        @Query("audioformat") sesFormat: String
    ): JamendoYanit
}

/** Arama servisi: Retrofit ile Jamendo'dan (lisanslı müzik) parça meta verisi + akış adresi getirir. */
object AkisDeposu {
    private val api: JamendoApi by lazy {
        val ok = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        Retrofit.Builder()
            .baseUrl(AkisAyar.TABAN)
            .client(ok)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(JamendoApi::class.java)
    }

    suspend fun ara(sorgu: String): List<AkisParca> {
        check(AkisAyar.JAMENDO_ID != "BURAYA_CLIENT_ID") { "Jamendo client_id girilmemiş" }
        return api.ara(AkisAyar.JAMENDO_ID, "json", 30, sorgu, "mp32").sonuclar
            .filter { !it.akisUrl.isNullOrBlank() }
            .map {
                AkisParca(
                    id = it.id,
                    baslik = it.ad,
                    sanatci = it.sanatci,
                    sureSn = it.sure,
                    kapak = it.kapak,
                    url = it.akisUrl!!
                )
            }
    }
}
