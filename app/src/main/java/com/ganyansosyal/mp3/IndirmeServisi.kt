package com.ganyansosyal.mp3

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat

/** İndirme sürerken uygulama arka plana geçse bile sistemin işlemi öldürmemesi için ön plan servisi. */
class IndirmeServisi : Service() {
    private val el = Handler(Looper.getMainLooper())
    private val kontrol = object : Runnable {
        override fun run() {
            // İndirme kalmadıysa servis kendini kapatır (dışarıdan stopService çağrılmaz: başlamadan durdurmak çökertir)
            if (ParcaliIndirici.aktifSayisi() <= 0) stopSelf() else el.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val kanal = "indirme"
            if (Build.VERSION.SDK_INT >= 26) {
                val nm = getSystemService(NotificationManager::class.java)
                nm.createNotificationChannel(NotificationChannel(kanal, Sabitler.INDIRMELER, NotificationManager.IMPORTANCE_LOW))
            }
            val bildirim: Notification = NotificationCompat.Builder(this, kanal)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(Sabitler.INDIRILIYOR)
                .setProgress(0, 0, true)
                .setOngoing(true)
                .build()
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(4711, bildirim, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else startForeground(4711, bildirim)
        } catch (e: Throwable) {
            stopSelf()
            return START_NOT_STICKY
        }
        el.removeCallbacks(kontrol)
        el.postDelayed(kontrol, 1000)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        el.removeCallbacks(kontrol)
        super.onDestroy()
    }
}
