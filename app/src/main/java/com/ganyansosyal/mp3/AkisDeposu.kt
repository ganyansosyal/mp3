package com.ganyansosyal.mp3

import androidx.annotation.Keep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** url: arama sonucunda videonun sayfa adresi; çalmadan önce AkisDeposu.sesUrl ile gerçek ses adresine çevrilir. */
@Keep
data class AkisParca(
    val id: String,
    val baslik: String,
    val sanatci: String,
    val sureSn: Long,
    val kapak: String?,
    val url: String
)

object AkisDeposu {
    /** Hata olursa fırlatır (arayüz mesajı gösterir). */
    suspend fun ara(sorgu: String, ilerleme: (List<AkisParca>) -> Unit = {}): List<AkisParca> {
        return try {
            araBir(sorgu, ilerleme)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            kotlinx.coroutines.delay(800)
            try { araBir(sorgu, ilerleme) } catch (e2: kotlinx.coroutines.CancellationException) { throw e2 } catch (e2: Exception) {
                throw IllegalStateException(Sabitler.SERVIS_HATASI)
            }
        }
    }

    /** Sayfalı arama oturumu açar ve ilk sayfayı getirir; hata olursa bir kez daha dener. */
    internal suspend fun oturumAc(sorgu: String): Pair<AkisServisi.Oturum, List<AkisParca>> = withContext(Dispatchers.IO) {
        suspend fun dene(): Pair<AkisServisi.Oturum, List<AkisParca>> {
            val o = AkisServisi.Oturum(sorgu)
            return o to o.ilk()
        }
        try {
            dene()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            kotlinx.coroutines.delay(800)
            try { dene() } catch (e2: kotlinx.coroutines.CancellationException) { throw e2 } catch (e2: Exception) {
                throw IllegalStateException(Sabitler.SERVIS_HATASI)
            }
        }
    }

    private suspend fun araBir(sorgu: String, ilerleme: (List<AkisParca>) -> Unit): List<AkisParca> = withContext(Dispatchers.IO) {
        val is_ = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
        // Sorgu iptal edildiyse (yeni yazı geldi) eski sonuçlar ekrana basılmasın
        AkisServisi.ara(sorgu) { liste -> if (is_?.isActive != false) ilerleme(liste) }
    }

    // Çözülen ses adresleri 30 dk saklanır: indir/çal düğmesine basınca bekleme olmaz
    private val sesOnbellek = ConcurrentHashMap<String, Pair<String, Long>>()
    private const val OMUR = 30L * 60_000L
    private val arkaKapsam = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val onYukKapi = Semaphore(3)

    /** Arama sonuçlarının ses adreslerini arka planda önceden çözer (en fazla 3 eşzamanlı). */
    fun onYukle(parcalar: List<AkisParca>) {
        for (p in parcalar) {
            if (sesOnbellek[p.url]?.let { System.currentTimeMillis() - it.second < OMUR } == true) continue
            arkaKapsam.launch { onYukKapi.withPermit { sesUrl(p.url) } }
        }
    }

    /** Bozuk/süresi dolmuş ses adresini önbellekten siler: sonraki istek taze adres çözer. */
    fun sesUrlUnut(videoUrl: String) { sesOnbellek.remove(videoUrl) }

    /** Video adresinden doğrudan çalınabilir ses adresini bulur; bulunamazsa null. */
    suspend fun sesUrl(videoUrl: String): String? = withContext(Dispatchers.IO) {
        sesOnbellek[videoUrl]?.let { if (System.currentTimeMillis() - it.second < OMUR) return@withContext it.first }
        val sonuc = AkisServisi.sesUrlCoz(videoUrl) ?: AkisServisi.sesUrlCoz(videoUrl)
        if (sonuc != null) sesOnbellek[videoUrl] = sonuc to System.currentTimeMillis()
        sonuc
    }
}
