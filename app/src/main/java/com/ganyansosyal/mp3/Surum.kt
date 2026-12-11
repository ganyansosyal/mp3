package com.ganyansosyal.mp3

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Uygulama açılınca internetteki surum.json'a bakar; yeni sürüm varsa güncelleme ekranı çıkar.
 * Play Store önbelleğine bağlı değildir, yayın biter bitmez çalışır.
 *
 * Dosya gizli Gist'te durur (repo gizli olduğu için oradan okunamıyordu).
 * İçeriği sadece sürüm numarası olabilir:  11
 * ya da ayrıntılı:  {"surum": 11, "zorunlu": true, "mesaj": "Yeni sürüm hazır."}
 *  - surum   : Play'e yüklediğin en son versionCode
 *  - zorunlu : true ise ekran kapatılamaz, false ise "Sonra" düğmesi olur
 */
private const val SURUM_URL =
    "https://gist.githubusercontent.com/ganyansosyal/82cb297e35dd1b4fe28ec1287f384bce/raw/surum.txt"

private class YeniSurum(val zorunlu: Boolean, val mesaj: String)

private fun sonSurumuOku(): Triple<Long, Boolean, String>? = try {
    // ?t= : GitHub'ın önbelleğini atlayıp her zaman en güncel numarayı al
    val c = URL(SURUM_URL + "?t=" + System.currentTimeMillis()).openConnection() as HttpURLConnection
    c.connectTimeout = 8000
    c.readTimeout = 8000
    c.useCaches = false
    val metin = c.inputStream.bufferedReader().use { it.readText() }.trim()
    val sade = metin.toLongOrNull()
    if (sade != null) {
        Triple(sade, true, "")
    } else {
        val j = JSONObject(metin)
        Triple(j.getLong("surum"), j.optBoolean("zorunlu", true), j.optString("mesaj", ""))
    }
} catch (_: Exception) {
    null
}

@Composable
fun SurumKontrol() {
    val ctx = LocalContext.current
    var yeni by remember { mutableStateOf<YeniSurum?>(null) }

    LaunchedEffect(Unit) {
        val bende = runCatching {
            PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0))
        }.getOrDefault(Long.MAX_VALUE)
        val son = withContext(Dispatchers.IO) { sonSurumuOku() } ?: return@LaunchedEffect
        if (son.first > bende) yeni = YeniSurum(son.second, son.third)
    }

    val y = yeni ?: return
    ModernDiyalog(
        baslik = "Yeni sürüm var",
        simge = Ikon.Asagi,
        // Zorunluda dışarı dokunma / geri tuşu ekranı kapatmaz
        kapat = { if (!y.zorunlu) yeni = null },
        aciklama = y.mesaj.ifBlank { "Uygulamayı kullanmaya devam etmek için güncelle." }
    ) {
        if (!y.zorunlu) DiyalogDugme("Sonra") { yeni = null }
        DiyalogDugme("Güncelle", birincil = true) {
            val id = ctx.packageName
            val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id"))
                .setPackage("com.android.vending") // Direkt Google Play, "market seçin" sorulmasın
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { ctx.startActivity(market) }.onFailure {
                runCatching {
                    ctx.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$id"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        }
    }
}
