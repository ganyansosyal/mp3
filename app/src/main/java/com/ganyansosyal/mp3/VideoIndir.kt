package com.ganyansosyal.mp3

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.nio.ByteBuffer

/**
 * YouTube'dan video indirme.
 * 360p: sesli tek MP4 indirilir.
 * 720p/1080p: görüntü (H.264) ve ses (AAC) ParcaliIndirici ile hızlıca ayrı ayrı iner,
 * Android'in MediaMuxer'ı ile tek MP4'te birleştirilir.
 * Sonuç Filmler/Mp3 klasörüne kaydedilir; galeride ve Video sekmesinde görünür.
 */
object VideoIndir {

    /** parça id -> durum (arayüz bunu izler) */
    val durumlar = mutableStateMapOf<String, IndirmeDurumu>()

    /** Mp3Model atar: video bitince Video sekmesi yenilenir. */
    @Volatile
    var yenile: (() -> Unit)? = null

    private val kapsam = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val iptaller = java.util.concurrent.ConcurrentHashMap<String, List<Long>>()

    fun iptal(parca: AkisParca) {
        iptaller.remove(parca.id)?.forEach { ParcaliIndirici.iptal(it) }
        durumlar.remove(parca.id)
    }

    fun baslat(context: Context, parca: AkisParca, yukseklik: Int) {
        val uyg = context.applicationContext
        durumlar[parca.id] = IndirmeDurumu.Suruyor(null)
        kapsam.launch {
            val kl = File(uyg.filesDir, "video").also { it.mkdirs() }
            val ad = CevrimdisiIndir.dosyaAdi(parca.baslik, parca.sanatci)
                .substringBeforeLast('.') + " ${yukseklik}p"
            val gFile = File(kl, "$ad.goruntu.mp4")
            val sFile = File(kl, "$ad.ses.m4a")
            val cikis = File(kl, "$ad.mp4")
            // HTTP hatasında taze adreslerle 1 kez otomatik tekrar dener
            for (deneme in 1..2) try {
                val kaynak = AkisServisi.videoUrlCoz(parca.url, yukseklik)
                    ?: AkisServisi.videoUrlCoz(parca.url, yukseklik)
                    ?: throw Exception("video adresi bulunamadı")

                // İndir (ikisi aynı anda)
                val idler = mutableListOf(ParcaliIndirici.baslat(uyg, kaynak.goruntu, gFile) {})
                if (kaynak.ses != null) idler += ParcaliIndirici.baslat(uyg, kaynak.ses, sFile) {}
                iptaller[parca.id] = idler
                while (true) {
                    val d = idler.map { ParcaliIndirici.durum(it) }
                    if (d.any { it is IndirmeDurumu.Yok }) return@launch // iptal edildi
                    if (d.any { it is IndirmeDurumu.Hata }) throw Exception(ParcaliIndirici.sonHata)
                    if (d.all { it is IndirmeDurumu.Bitti }) break
                    val yuzde = d.map { (it as? IndirmeDurumu.Suruyor)?.yuzde ?: if (it is IndirmeDurumu.Bitti) 100 else 0 }
                    durumlar[parca.id] = IndirmeDurumu.Suruyor(yuzde.average().toInt().coerceAtMost(99))
                    delay(400)
                }
                iptaller.remove(parca.id)

                // Birleştir (gerekirse)
                if (kaynak.ses != null) {
                    birlestir(gFile, sFile, cikis)
                    gFile.delete(); sFile.delete()
                } else {
                    cikis.delete(); gFile.renameTo(cikis)
                }

                kaydet(uyg, cikis)
                durumlar[parca.id] = IndirmeDurumu.Bitti
                ana { Toast.makeText(uyg, "Video indirildi", Toast.LENGTH_SHORT).show(); yenile?.invoke() }
                return@launch
            } catch (e: Throwable) {
                // Yarıda kalan diğer indirmeyi de durdur
                iptaller.remove(parca.id)?.forEach { ParcaliIndirici.iptal(it) }
                gFile.delete(); sFile.delete(); cikis.delete()
                if (deneme == 1) { durumlar[parca.id] = IndirmeDurumu.Suruyor(null); delay(800); continue }
                durumlar[parca.id] = IndirmeDurumu.Hata
                ana { Toast.makeText(uyg, "Video indirilemedi: ${e.message ?: ""}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun ana(i: () -> Unit) = android.os.Handler(android.os.Looper.getMainLooper()).post(i)

    /** Görüntü ve sesi tek MP4'te birleştirir (yeniden kodlama yok, hızlı). */
    private fun birlestir(goruntu: File, ses: File, cikis: File) {
        cikis.delete()
        val muxer = MediaMuxer(cikis.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val gEx = MediaExtractor().apply { setDataSource(goruntu.path) }
        val sEx = MediaExtractor().apply { setDataSource(ses.path) }
        try {
            val gIz = iz(gEx, "video/")
            val sIz = iz(sEx, "audio/")
            gEx.selectTrack(gIz); sEx.selectTrack(sIz)
            val gHedef = muxer.addTrack(gEx.getTrackFormat(gIz))
            val sHedef = muxer.addTrack(sEx.getTrackFormat(sIz))
            muxer.start()
            val tampon = ByteBuffer.allocate(8 * 1024 * 1024)
            kopyala(gEx, muxer, gHedef, tampon)
            kopyala(sEx, muxer, sHedef, tampon)
            muxer.stop()
        } finally {
            try { muxer.release() } catch (_: Throwable) { }
            gEx.release(); sEx.release()
        }
    }

    private fun iz(ex: MediaExtractor, tur: String): Int {
        for (i in 0 until ex.trackCount) {
            if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith(tur) == true) return i
        }
        throw Exception("$tur izi yok")
    }

    private fun kopyala(ex: MediaExtractor, muxer: MediaMuxer, hedef: Int, tampon: ByteBuffer) {
        val bilgi = MediaCodec.BufferInfo()
        while (true) {
            tampon.clear()
            val boy = ex.readSampleData(tampon, 0)
            if (boy < 0) break
            bilgi.offset = 0
            bilgi.size = boy
            bilgi.presentationTimeUs = ex.sampleTime
            bilgi.flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
            muxer.writeSampleData(hedef, tampon, bilgi)
            ex.advance()
        }
    }

    /** Filmler/Mp3 klasörüne kaydeder; galeri ve Video sekmesi görür. */
    private fun kaydet(uyg: Context, f: File) {
        if (Build.VERSION.SDK_INT >= 29) {
            val cr = uyg.contentResolver
            val koleksiyon = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val v = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, f.name)
                put(MediaStore.Video.Media.TITLE, f.nameWithoutExtension)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Mp3/")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = cr.insert(koleksiyon, v) ?: throw Exception("kaydedilemedi")
            cr.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
                ?: throw Exception("kaydedilemedi")
            cr.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            f.delete()
        } else {
            // Android 9 ve altı: uygulamanın Filmler klasörü (izin gerekmez), galeriye tanıtılır
            val kl = File(uyg.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "Mp3").also { it.mkdirs() }
            val hedef = File(kl, f.name)
            f.copyTo(hedef, overwrite = true); f.delete()
            MediaScannerConnection.scanFile(uyg, arrayOf(hedef.path), arrayOf("video/mp4"), null)
        }
    }
}
