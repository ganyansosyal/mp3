package com.ganyansosyal.mp3

import android.util.Base64
import java.net.URI

object KaynakDogrulayici {
    private fun ac(s: String): String =
        String(Base64.decode(s, Base64.DEFAULT), Charsets.UTF_8)

    fun hariciKaynakMi(url: String): Boolean {
        val host = try {
            URI(url.trim()).host?.lowercase()
        } catch (e: Exception) {
            null
        } ?: return false

        val tekil = ac("eW91dHUuYmU=")
        val ana = ac("eW91dHViZS5jb20=")
        val alt = ".$ana"
        return host == tekil || host == ana || host.endsWith(alt)
    }
}
