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

// AkisParca burada tanımlı değil: tek tanım AkisDeposu.kt içinde.
