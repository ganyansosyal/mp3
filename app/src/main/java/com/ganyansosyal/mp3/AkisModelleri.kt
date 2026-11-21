package com.ganyansosyal.mp3

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName

/** Jamendo API yanıtı (ham). */
@Keep
data class JamendoYanit(
    @SerializedName("results") val sonuclar: List<JamendoParca> = emptyList()
)

@Keep
data class JamendoParca(
    @SerializedName("id") val id: String = "",
    @SerializedName("name") val ad: String = "",
    @SerializedName("artist_name") val sanatci: String = "",
    @SerializedName("duration") val sure: Int = 0,
    @SerializedName("image") val kapak: String? = null,
    @SerializedName("audio") val akisUrl: String? = null
)

/** Uygulamanın kendi parça modeli (arama sonucu). */
data class AkisParca(
    val id: String,
    val baslik: String,
    val sanatci: String,
    val sureSn: Int,
    val kapak: String?,
    val url: String
)
