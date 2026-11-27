package com.ganyansosyal.mp3

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/**
 * Sunucuyu ön plan servisi olarak çalıştırır: uygulama arka plana gidince veya ekran kapanınca aktarım sürer.
 * Bildirimdeki "Durdur" düğmesi ve uygulama görev listesinden atılması sunucuyu kapatır.
 */
class WifiAktarimServisi : Service() {
    companion object {
        private const val KANAL = "wifi_aktarim"
        private const val BILDIRIM_NO = 4107
        private const val DURDUR = "com.ganyansosyal.mp3.WIFI_DURDUR"
    }

    private var sunucu: WifiAktarimSunucusu? = null
    private var kilit: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == DURDUR) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (sunucu != null) return START_NOT_STICKY

        // startForegroundService çağrısından sonra 5 sn içinde startForeground şart: önce bildirim
        kanalOlustur()
        onPlanaAl(getString(R.string.wifi_baslatiliyor))

        val ip = runCatching { yerelIp() }.getOrNull()
        if (ip == null) return basarisiz(R.string.wifi_hata_baglanti)

        val kod = yeniKod()
        val s = WifiAktarimSunucusu(applicationContext, kod, wifiSayfasi(applicationContext, WifiAktarim.renkler)) { WifiAktarim.dosyaGeldi(it) }
        if (!s.baslat()) return basarisiz(R.string.wifi_hata_port)
        sunucu = s

        // Ekran kapalıyken de aktarım kesilmesin (sunucu kapanınca bırakılır; en fazla 3 saat)
        kilit = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mp3:wifiaktarim")
            .apply { acquire(3 * 60 * 60 * 1000L) }

        val adres = "http://$ip:${s.port}"
        onPlanaAl(adres)
        WifiAktarim.acildi(adres, kod)
        return START_NOT_STICKY
    }

    private fun basarisiz(hata: Int): Int {
        WifiAktarim.kapandi(hata)
        stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        sunucu?.durdur()
        sunucu = null
        runCatching { if (kilit?.isHeld == true) kilit?.release() }
        kilit = null
        WifiAktarim.kapandi()
        super.onDestroy()
    }

    // Uygulama görev listesinden atılınca sunucu açık kalmasın
    override fun onTaskRemoved(rootIntent: Intent?) {
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    // Android 15+: veri aktarımı türündeki ön plan servislerinin süre sınırı dolunca sistem çağırır
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    private fun kanalOlustur() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(KANAL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(KANAL, getString(R.string.wifi_baslik), NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun onPlanaAl(metin: String) {
        val bildirim = bildirim(metin)
        val tip = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, BILDIRIM_NO, bildirim, tip)
    }

    private fun bildirim(metin: String): Notification {
        val ac = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val durdur = PendingIntent.getService(
            this, 1,
            Intent(this, WifiAktarimServisi::class.java).setAction(DURDUR),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, KANAL)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(getString(R.string.wifi_baslik))
            .setContentText(metin)
            .setContentIntent(ac)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, getString(R.string.wifi_durdur), durdur)
            .build()
    }
}
