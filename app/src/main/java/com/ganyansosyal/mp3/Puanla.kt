package com.ganyansosyal.mp3

import android.content.Context
import android.content.Intent
import android.net.Uri

/** "Bizi puanla": uygulamanın Play Store sayfasını açar. */
fun bizimPuanla(ctx: Context) {
    val paket = ctx.packageName
    try {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$paket"))
                .setPackage("com.android.vending") // Direkt Google Play, "market seçin" sorulmasın
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {
        // Play Store yoksa tarayıcıda aç
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$paket"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
