package com.ganyansosyal.mp3

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Menü kartı ve pencere için Wi-Fi simgesi (Ikon.kt ile aynı yöntem; o dosyaya dokunmadan). */
object WifiIkon {
    val Wifi: ImageVector = ImageVector.Builder("wifi", 24.dp, 24.dp, 24f, 24f)
        .addPath(
            PathParser().parsePathString(
                "M1 9l2 2c4.97-4.97 13.03-4.97 18 0l2-2C16.93 2.93 7.08 2.93 1 9zm8 8l3 3 3-3c-1.65-1.66-4.34-1.66-6 0zm-4-4l2 2c2.76-2.76 7.24-2.76 10 0l2-2C15.14 9.14 8.87 9.14 5 13z"
            ).toNodes(),
            fill = SolidColor(androidx.compose.ui.graphics.Color.Black)
        )
        .build()
}

/**
 * Sol menüdeki kart. Ekolayzer / Ses güçlendirici / Uyku zamanlayıcısı ile aynı [MenuSatiri] bileşenidir,
 * bu yüzden tasarımı ve tema uyumu birebir aynıdır. Sunucu açıkken kart "aktif" (vurgulu) görünür.
 */
@Composable
fun WifiMenuKarti(tikla: () -> Unit) {
    MenuSatiri(
        WifiIkon.Wifi,
        stringResource(R.string.wifi_baslik),
        stringResource(R.string.wifi_alt),
        WifiAktarim.calisiyor || WifiAktarim.baslatiliyor,
        tikla
    )
}

/**
 * Kart tıklanınca açılan pencere: Başlat/Durdur anahtarı, büyük adres, erişim kodu, Kopyala ve bilgi metni.
 * Pencere kapansa da sunucu (ön plan servisi) çalışmaya devam eder; yalnızca anahtar veya bildirimdeki
 * Durdur kapatır.
 */
@Composable
fun WifiAktarimDialogu(kapat: () -> Unit) {
    val ctx = LocalContext.current
    val pano = LocalClipboardManager.current
    val yazi = MaterialTheme.colorScheme.onSurface
    val vurgu = MaterialTheme.colorScheme.primary
    val ton = LocalTon.current()
    val acik = WifiAktarim.calisiyor || WifiAktarim.baslatiliyor
    val adres = WifiAktarim.adres

    // Tarayıcı sayfası da aynı temayı kullansın
    val renkler = SayfaRenkleri(
        vurgu = vurgu.toArgb(),
        vurguYazi = MaterialTheme.colorScheme.onPrimary.toArgb(),
        zemin = altTon(ton).toArgb(),
        kart = yuzeyZemin(ton).toArgb(),
        yazi = yazi.toArgb()
    )

    AltSayfa(stringResource(R.string.wifi_baslik), WifiIkon.Wifi, kapat) {
        // Başlat / Durdur
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.wifi_sunucu), color = yazi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(
                        when {
                            WifiAktarim.calisiyor -> R.string.wifi_acik
                            WifiAktarim.baslatiliyor -> R.string.wifi_baslatiliyor
                            else -> R.string.wifi_kapali
                        }
                    ),
                    color = if (WifiAktarim.calisiyor) vurgu else yazi.copy(alpha = 0.65f),
                    fontSize = 13.sp
                )
            }
            Switch(
                checked = acik,
                onCheckedChange = { if (it) WifiAktarim.baslat(ctx, renkler) else WifiAktarim.durdur(ctx) }
            )
        }
        Spacer(Modifier.height(14.dp))

        // Adres paneli
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(yazi.copy(alpha = 0.08f))
                .padding(horizontal = 16.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            val hata = WifiAktarim.hata
            when {
                hata != null -> Text(
                    stringResource(hata),
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center
                )
                WifiAktarim.calisiyor && adres != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(fontSize = 16.sp, color = yazi.copy(alpha = 0.6f))) { append("http://") }
                            append(adres.removePrefix("http://"))
                        },
                        color = vurgu,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.wifi_kod), color = yazi.copy(alpha = 0.65f), fontSize = 13.sp)
                    Text(
                        WifiAktarim.kod.chunked(3).joinToString(" "),
                        color = yazi,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 4.sp
                    )
                }
                WifiAktarim.baslatiliyor -> Text(
                    stringResource(R.string.wifi_baslatiliyor),
                    color = yazi.copy(alpha = 0.7f),
                    fontSize = 15.sp
                )
                else -> Text(
                    stringResource(R.string.wifi_kapali_metin),
                    color = yazi.copy(alpha = 0.7f),
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center
                )
            }
        }

        if (WifiAktarim.calisiyor && adres != null) {
            Spacer(Modifier.height(12.dp))
            SarkiKirpDugme(stringResource(R.string.wifi_kopyala), true, Modifier.fillMaxWidth()) {
                pano.setText(AnnotatedString(adres))
                Toast.makeText(ctx, ctx.getString(R.string.wifi_kopyalandi), Toast.LENGTH_SHORT).show()
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.wifi_bilgi), color = yazi, fontSize = 14.sp)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.wifi_ayni_ag), color = yazi.copy(alpha = 0.65f), fontSize = 13.sp)
            if (WifiAktarim.gelenSayisi > 0) {
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.wifi_gelen, WifiAktarim.gelenSayisi) +
                        (WifiAktarim.sonDosya?.let { " · " + stringResource(R.string.wifi_son, it) } ?: ""),
                    color = vurgu,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2
                )
            }
        } else {
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.wifi_bilgi), color = yazi.copy(alpha = 0.7f), fontSize = 14.sp)
        }
        Spacer(Modifier.height(14.dp))
        SarkiKirpDugme(stringResource(R.string.tamam), false, Modifier.fillMaxWidth()) { kapat() }
    }
}
