package com.ganyansosyal.mp3

import java.net.URI

/** Kaynak adresin türünü alan adına bakarak belirler. */
object KaynakDogrulayici {
    fun youtubeMu(url: String): Boolean {
        val host = try {
            URI(url.trim()).host?.lowercase()
        } catch (e: Exception) {
            null
        } ?: return false
        return host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")
    }
}
