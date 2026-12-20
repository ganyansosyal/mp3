package com.ganyansosyal.mp3

import android.app.Application
import android.os.Process

/**
 * Soğuk açılışı hızlandırmak için, ilk ekran çizilirken ana iş parçacığının bekleyeceği
 * disk işlerini önceden arka planda yapar.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Thread {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            // getSharedPreferences dosyayı arka planda okumaya başlatır; ana iş parçacığı sonra
            // aynı dosyayı istediğinde bekleme olmaz. "listeler" içinde tüm kütüphane önbelleği var (en büyük dosya).
            for (ad in listOf("listeler", "durum", "ekolayzer", "ton", "sabit_tema", "kirpilan", "indmeta")) {
                getSharedPreferences(ad, MODE_PRIVATE)
            }
            // Özel kapağı olan şarkıların listesi (yalnızca dosya adları okunur, resim yüklenmez)
            runCatching { OzelKapak.yukle(this) }
            // SimpleCache + SQLite açılışı diske gider; servis (ana iş parçacığı) açılınca hazır olsun
            runCatching { AkisOnbellek.isit(this) }
            // Ses dalgaları: telefon şarjdayken, uygulama kapalıyken hazırlanır
            runCatching { DalgaIsi.planla(this) }
        }.start()
    }
}
