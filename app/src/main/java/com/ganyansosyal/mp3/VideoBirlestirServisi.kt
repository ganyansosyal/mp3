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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Video birleştirmeyi ön plan servisinde yürütür: uygulama kapansa ya da ekran kilitlense de sürer. */
class VideoBirlestirServisi : Service() {
    private val kapsam = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var is_: Job? = null
    private var kilit: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    private fun kanal() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(KANAL, getString(R.string.vb_baslik), NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun ilerlemeBildirimi(yuzde: Int): Notification {
        val iptal = PendingIntent.getService(
            this, 1, Intent(this, VideoBirlestirServisi::class.java).setAction(IPTAL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, KANAL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(getString(R.string.vb_baslik))
            .setContentText("%$yuzde")
            .setProgress(100, yuzde, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, getString(R.string.iptal), iptal)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == IPTAL) {
            is_?.cancel()
            return START_NOT_STICKY
        }
        val idler = intent?.getLongArrayExtra("idler")
        if (idler == null || idler.size < 2) {
            VideoBirlestirDurum.calisiyor = false
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            kanal()
            val b = ilerlemeBildirimi(0)
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, b, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(ID, b)
        } catch (e: Throwable) {
            VideoBirlestirDurum.calisiyor = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (is_?.isActive == true) return START_NOT_STICKY
        kilit = runCatching {
            (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mp3:vbirlestir").apply { acquire(30 * 60 * 1000L) }
        }.getOrNull()
        val uyg = applicationContext
        is_ = kapsam.launch {
            var sonuc: Boolean? = null
            try {
                val videolar = withContext(Dispatchers.IO) {
                    val tum = videolariTara(uyg)
                    idler.toList().mapNotNull { id -> tum.firstOrNull { it.id == id } }
                }
                if (videolar.size >= 2) {
                    val ad = videolar.first().baslik.substringBeforeLast('.') + " + " + (videolar.size - 1)
                    val nm = getSystemService(NotificationManager::class.java)
                    var son = -1
                    sonuc = videolariBirlestir(uyg, videolar, ad) { p ->
                        VideoBirlestirDurum.ilerleme = p
                        val y = (p * 100).toInt().coerceIn(0, 100)
                        if (y != son) {
                            son = y
                            runCatching { nm.notify(ID, ilerlemeBildirimi(y)) }
                        }
                    }
                } else sonuc = false
            } catch (e: CancellationException) {
                sonuc = null // kullanıcı iptal etti
            } catch (e: Exception) {
                sonuc = false
            } finally {
                VideoBirlestirDurum.calisiyor = false
                VideoBirlestirDurum.bitti++
                if (sonuc == true) VideoBirlestirDurum.yeniMix = true
                runCatching { kilit?.release() }
                stopForeground(STOP_FOREGROUND_REMOVE)
                if (sonuc != null) bitisBildirimi(sonuc)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun bitisBildirimi(basarili: Boolean) {
        runCatching {
            val ac = PendingIntent.getActivity(
                this, 2, packageManager.getLaunchIntentForPackage(packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val b = NotificationCompat.Builder(this, KANAL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(getString(if (basarili) R.string.vb_hazir else R.string.vb_hata))
                .setContentIntent(ac)
                .setAutoCancel(true)
                .build()
            getSystemService(NotificationManager::class.java).notify(ID + 1, b)
        }
    }

    override fun onDestroy() {
        is_?.cancel()
        runCatching { kilit?.release() }
        super.onDestroy()
    }

    companion object {
        const val IPTAL = "com.ganyansosyal.mp3.VIDEO_BIRLESTIR_IPTAL"
        private const val KANAL = "video_birlestir"
        private const val ID = 4721
    }
}
