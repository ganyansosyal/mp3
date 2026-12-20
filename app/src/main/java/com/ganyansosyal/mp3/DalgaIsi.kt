package com.ganyansosyal.mp3

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Ses dalgalarını uygulama kapalıyken, telefon şarjdayken hazırlar.
 * Hazır olanlar atlanır. Çalışmazsa kırpma ekranı dalgayı yine anında hesaplar.
 */
class DalgaIsi(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val liste = try { sarkilariTara(applicationContext) } catch (e: Exception) { return Result.success() }
        for (s in liste) {
            if (isStopped) return Result.retry()
            if (s.sure <= 0L || s.sure > 15 * 60_000L) continue
            dalgaCikar(applicationContext, s.uri)
        }
        return Result.success()
    }

    companion object {
        fun planla(ctx: Context) {
            val kosul = Constraints.Builder().setRequiresCharging(true).setRequiresBatteryNotLow(true).build()
            val istek = PeriodicWorkRequestBuilder<DalgaIsi>(1, TimeUnit.DAYS).setConstraints(kosul).build()
            WorkManager.getInstance(ctx.applicationContext)
                .enqueueUniquePeriodicWork("dalga_hazirla", ExistingPeriodicWorkPolicy.KEEP, istek)
        }
    }
}
