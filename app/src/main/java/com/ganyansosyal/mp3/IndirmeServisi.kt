package com.ganyansosyal.mp3

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/** İndirme sürerken uygulama arka plana geçse bile sistemin işlemi öldürmemesi için ön plan servisi. */
class IndirmeServisi : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val kanal = "indirme"
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(kanal, "İndirmeler", NotificationManager.IMPORTANCE_LOW))
        }
        val bildirim: Notification = NotificationCompat.Builder(this, kanal)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("İndiriliyor")
            .setProgress(0, 0, true)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(4711, bildirim, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else startForeground(4711, bildirim)
        // İndirme zaten bitmişse (yarış durumu) hemen kapan
        if (ParcaliIndirici.aktifSayisi() == 0) stopSelf()
        return START_NOT_STICKY
    }
}
