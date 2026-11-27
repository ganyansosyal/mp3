package com.ganyansosyal.mp3

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom
import java.util.Locale

/** Tarayıcı sayfasının renkleri. Uygulamanın o anki teması (MaterialTheme + kapak tonu) buraya aktarılır. */
class SayfaRenkleri(val vurgu: Int, val vurguYazi: Int, val zemin: Int, val kart: Int, val yazi: Int) {
    companion object {
        /** Tema bilgisi yoksa (ör. servis tek başına başladıysa) uygulama sabitlerine düşer. */
        fun varsayilan() = SayfaRenkleri(Vurgu.toArgb(), Color.Black.toArgb(), Zemin.toArgb(), Kart.toArgb(), Color.White.toArgb())
    }
}

/**
 * "Wi-Fi Müzik Aktarımı" ortak durumu. Arayüz bunu okur (Compose state), servis yazar.
 * Değerler yalnızca ana iş parçacığında değişir.
 */
object WifiAktarim {
    var calisiyor by mutableStateOf(false)
        internal set
    var baslatiliyor by mutableStateOf(false)
        internal set
    /** "http://192.168.1.25:8080" */
    var adres by mutableStateOf<String?>(null)
        internal set
    /** Tarayıcıda girilecek 6 haneli kod; sunucu her açıldığında yenilenir. */
    var kod by mutableStateOf("")
        internal set
    var gelenSayisi by mutableIntStateOf(0)
        internal set
    var sonDosya by mutableStateOf<String?>(null)
        internal set
    /** Hata metninin string kaynağı (R.string.*), yoksa null. */
    var hata by mutableStateOf<Int?>(null)
        internal set

    @Volatile
    internal var renkler: SayfaRenkleri = SayfaRenkleri.varsayilan()

    /** Ana ekran bunu bağlar: dosya geldikçe şarkı listesi yenilenir (arka arkaya gelenler tek yenilemede toplanır). */
    var listeyiYenile: (() -> Unit)? = null

    private val ana = Handler(Looper.getMainLooper())
    private val yenilemeIsi = Runnable { listeyiYenile?.invoke() }

    fun baslat(ctx: Context, renk: SayfaRenkleri) {
        if (calisiyor || baslatiliyor) return
        renkler = renk
        hata = null
        gelenSayisi = 0
        sonDosya = null
        baslatiliyor = true
        ContextCompat.startForegroundService(ctx, Intent(ctx, WifiAktarimServisi::class.java))
    }

    fun durdur(ctx: Context) {
        ctx.stopService(Intent(ctx, WifiAktarimServisi::class.java))
    }

    // --- Servisten (herhangi bir iş parçacığından) çağrılanlar ---

    internal fun acildi(yeniAdres: String, yeniKod: String) = ana.post {
        adres = yeniAdres
        kod = yeniKod
        calisiyor = true
        baslatiliyor = false
    }

    internal fun kapandi(hataKodu: Int? = null) = ana.post {
        calisiyor = false
        baslatiliyor = false
        adres = null
        kod = ""
        if (hataKodu != null) hata = hataKodu
    }

    internal fun dosyaGeldi(ad: String) = ana.post {
        gelenSayisi++
        sonDosya = ad
        ana.removeCallbacks(yenilemeIsi)
        ana.postDelayed(yenilemeIsi, 800)
    }
}

/** 6 haneli rastgele erişim kodu. */
internal fun yeniKod(): String = "%06d".format(SecureRandom().nextInt(1_000_000))

/**
 * Telefonun yerel ağdaki IPv4 adresi (Wi-Fi veya hotspot). Mobil veri arayüzleri sayılmaz;
 * uygun adres yoksa null döner.
 */
internal fun yerelIp(): String? {
    var enIyi: String? = null
    var enIyiPuan = Int.MAX_VALUE
    val arayuzler = NetworkInterface.getNetworkInterfaces() ?: return null
    for (a in arayuzler) {
        if (!a.isUp || a.isLoopback) continue
        val ad = a.name.lowercase()
        val puan = when {
            ad.startsWith("wlan") || ad.startsWith("ap") || ad.startsWith("swlan") -> 0
            ad.startsWith("eth") -> 1
            ad.startsWith("rmnet") || ad.startsWith("ccmni") || ad.startsWith("tun") || ad.startsWith("v4-") -> continue
            else -> 2
        }
        for (ip in a.inetAddresses) {
            if (ip is Inet4Address && ip.isSiteLocalAddress && puan < enIyiPuan) {
                enIyi = ip.hostAddress
                enIyiPuan = puan
            }
        }
    }
    return enIyi
}

/** Tarayıcıya gönderilen sayfa: assets/wifi_aktarim.html içine tema renkleri ve metinler yerleştirilir. */
internal fun wifiSayfasi(ctx: Context, r: SayfaRenkleri): ByteArray {
    fun hex(c: Int) = "#%06X".format(c and 0xFFFFFF)
    val degiskenler = "--vurgu:${hex(r.vurgu)};--vurgu-yazi:${hex(r.vurguYazi)};--zemin:${hex(r.zemin)};--kart:${hex(r.kart)};--yazi:${hex(r.yazi)};"
    val metinler = JSONObject()
        .put("baslik", ctx.getString(R.string.wifi_baslik))
        .put("kodEtiket", ctx.getString(R.string.wifi_web_kod))
        .put("giris", ctx.getString(R.string.wifi_web_giris))
        .put("birak", ctx.getString(R.string.wifi_web_birak))
        .put("sec", ctx.getString(R.string.wifi_web_sec))
        .put("bekliyor", ctx.getString(R.string.wifi_web_bekliyor))
        .put("yukleniyor", ctx.getString(R.string.wifi_web_yukleniyor))
        .put("tamam", ctx.getString(R.string.wifi_web_tamam))
        .put("hata", ctx.getString(R.string.wifi_web_hata))
        .put("kodYanlis", ctx.getString(R.string.wifi_web_kod_yanlis))
        .put("cokDeneme", ctx.getString(R.string.wifi_web_cok_deneme))
        .put("format", ctx.getString(R.string.wifi_web_format))
        .put("buyuk", ctx.getString(R.string.wifi_web_buyuk))
        .toString()
    val sablon = ctx.assets.open("wifi_aktarim.html").use { it.readBytes().toString(Charsets.UTF_8) }
    return sablon
        .replace("{{DIL}}", Locale.getDefault().language)
        .replace("{{BASLIK}}", TextUtils.htmlEncode(ctx.getString(R.string.wifi_baslik)))
        .replace("{{DEGISKENLER}}", degiskenler)
        .replace("{{METINLER}}", metinler)
        .toByteArray(Charsets.UTF_8)
}
