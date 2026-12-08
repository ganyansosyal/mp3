@file:OptIn(UnstableApi::class)

package com.ganyansosyal.mp3

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Video indirme: sesi içinde hazır gelen kalite varsa onu indirir (en güvenilir yol);
 * yoksa görüntü ve sesi ayrı indirip birleştirir. Sonuç: Movies/Mp3 klasörü (Video sekmesinde görünür).
 */
object VideoIndir {
    /** Şarkı numarası -> yüzde (0-99 iniyor, 100 bitti, -1 hata). Arayüz bunu izler. */
    val durumlar = mutableStateMapOf<String, Int>()
    @Volatile var sonHata: String = ""

    /** Mp3Model atar: video inince Video sekmesi listesini yeniler. */
    @Volatile var yenile: (() -> Unit)? = null

    private val isler = ConcurrentHashMap<String, Job>()
    private val kapsam = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun iptal(id: String) {
        isler.remove(id)?.cancel()
        durumlar.remove(id)
    }

    internal fun baslat(context: Context, parca: AkisParca, s: AkisServisi.VideoSecenegi) {
        if (isler.containsKey(parca.id)) return
        val uyg = context.applicationContext
        durumlar[parca.id] = 0
        isler[parca.id] = kapsam.launch {
            val klasor = File(uyg.cacheDir, "video_gecici").also { it.mkdirs() }
            val iz = System.nanoTime()
            val gecici = File(klasor, "v_$iz.mp4")
            val sesDosya = File(klasor, "a_$iz.m4a")
            val birlesik = File(klasor, "o_$iz.mp4")
            val temiz = parca.baslik.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(80).ifBlank { "video" }
            try {
                val ad = temiz + " " + s.kalite + ".mp4"
                val birlestirilecek = s.sesUrl != null
                if (!bekle(ParcaliIndirici.baslat(uyg, s.videoUrl, gecici) { }, parca.id, 0, if (birlestirilecek) 75 else 95)) {
                    throw IOException(ParcaliIndirici.sonHata.ifBlank { "Video inmedi" })
                }
                var sonuc = gecici
                if (s.sesUrl != null) {
                    if (!bekle(ParcaliIndirici.baslat(uyg, s.sesUrl, sesDosya) { }, parca.id, 75, 85)) {
                        throw IOException(ParcaliIndirici.sonHata.ifBlank { "Ses inmedi" })
                    }
                    durumlar[parca.id] = 90
                    birlestirGuvenli(uyg, gecici, sesDosya, birlesik)
                    sonuc = birlesik
                }
                durumlar[parca.id] = 97
                kaydet(uyg, sonuc, ad)
                durumlar[parca.id] = 100
                // Video sekmesindeki liste hemen yenilensin
                android.os.Handler(android.os.Looper.getMainLooper()).post { yenile?.invoke() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sonHata = e.message ?: "Bilinmeyen hata"
                durumlar[parca.id] = -1
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    Toast.makeText(uyg, "Video indirilemedi: " + sonHata, Toast.LENGTH_LONG).show()
                }
            } finally {
                gecici.delete(); sesDosya.delete(); birlesik.delete()
                isler.remove(parca.id)
            }
        }
    }

    private suspend fun bekle(id: Long, parcaId: String, bas: Int, son: Int): Boolean {
        try {
            while (true) {
                when (val d = ParcaliIndirici.durum(id)) {
                    is IndirmeDurumu.Bitti -> return true
                    is IndirmeDurumu.Hata, is IndirmeDurumu.Yok -> return false
                    is IndirmeDurumu.Suruyor -> durumlar[parcaId] = bas + ((d.yuzde ?: 0) * (son - bas) / 100)
                }
                delay(400)
            }
        } catch (e: CancellationException) {
            ParcaliIndirici.iptal(id)
            throw e
        }
    }

    /** Önce Media3 Transformer (ExoPlayer ile aynı okuyucu); olmazsa Android'in kendi birleştiricisi. */
    private suspend fun birlestirGuvenli(uyg: Context, video: File, ses: File, cikti: File) {
        try {
            birlestirTransformer(uyg, video, ses, cikti)
        } catch (e: CancellationException) {
            throw e
        } catch (e1: Exception) {
            cikti.delete()
            try {
                birlestir(video, ses, cikti)
            } catch (e2: Exception) {
                throw IOException("Birleştirilemedi (" + (e1.message ?: "T") + " / " + (e2.message ?: "M") + ")")
            }
        }
    }

    private suspend fun birlestirTransformer(uyg: Context, video: File, ses: File, cikti: File) {
        cikti.delete()
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine<Unit> { devam ->
                val g = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(video))).setRemoveAudio(true).build()
                val s = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(ses))).setRemoveVideo(true).build()
                val kompozisyon = Composition.Builder(
                    listOf(EditedMediaItemSequence(listOf(g)), EditedMediaItemSequence(listOf(s)))
                ).build()
                val donusturucu = Transformer.Builder(uyg)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (devam.isActive) devam.resume(Unit)
                        }

                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                            if (devam.isActive) devam.resumeWithException(exportException)
                        }
                    })
                    .build()
                devam.invokeOnCancellation {
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        try { donusturucu.cancel() } catch (e: Exception) { }
                    }
                }
                donusturucu.start(kompozisyon, cikti.absolutePath)
            }
        }
    }

    /** Görüntü ve sesi iki dosyadan tek mp4'e yazar (yeniden kodlama yok). */
    private fun birlestir(video: File, ses: File, cikti: File) {
        val vx = MediaExtractor()
        val ax = MediaExtractor()
        var mux: MediaMuxer? = null
        try {
            vx.setDataSource(video.absolutePath)
            ax.setDataSource(ses.absolutePath)
            val vi = (0 until vx.trackCount).first { vx.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
            val ai = (0 until ax.trackCount).first { ax.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            vx.selectTrack(vi)
            ax.selectTrack(ai)
            mux = MediaMuxer(cikti.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val vt = mux.addTrack(vx.getTrackFormat(vi))
            val at = mux.addTrack(ax.getTrackFormat(ai))
            mux.start()
            val tampon = ByteBuffer.allocate(4 * 1024 * 1024)
            val bilgi = MediaCodec.BufferInfo()
            vx.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            ax.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            val vBas = vx.sampleTime
            val aBas = ax.sampleTime
            if (vBas < 0) throw IOException("Görüntü dosyası okunamadı")
            if (aBas < 0) throw IOException("Ses dosyası okunamadı (boyut " + ses.length() / 1024 + " KB)")
            var sesAdet = 0
            while (true) {
                val vz = vx.sampleTime
                val az = ax.sampleTime
                if (vz < 0 && az < 0) break
                val vg = if (vz < 0) Long.MAX_VALUE else vz - vBas
                val ag = if (az < 0) Long.MAX_VALUE else az - aBas
                val videoSirasi = vg <= ag
                val ex = if (videoSirasi) vx else ax
                val iz = if (videoSirasi) vt else at
                tampon.clear()
                val n = ex.readSampleData(tampon, 0)
                if (n < 0) {
                    ex.advance()
                    continue
                }
                val zaman = (if (videoSirasi) vg else ag).coerceAtLeast(0L)
                val bayrak = if ((ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                bilgi.set(0, n, zaman, bayrak)
                mux.writeSampleData(iz, tampon, bilgi)
                if (!videoSirasi) sesAdet++
                ex.advance()
            }
            if (sesAdet == 0) throw IOException("Ses birleştirilemedi")
            mux.stop()
        } finally {
            try { vx.release() } catch (e: Exception) { }
            try { ax.release() } catch (e: Exception) { }
            try { mux?.release() } catch (e: Exception) { }
        }
    }

    /** Android 10+ : Movies/Mp3 (izin gerekmez). Eski Android: uygulamanın Movies klasörü. */
    private fun kaydet(uyg: Context, dosya: File, ad: String) {
        if (Build.VERSION.SDK_INT >= 29) {
            val cr = uyg.contentResolver
            val kol = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val deger = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, ad)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Mp3/")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = cr.insert(kol, deger) ?: throw IOException("Video kaydı açılamadı")
            val acik = cr.openOutputStream(uri) ?: throw IOException("Video dosyası açılamadı")
            acik.use { out -> dosya.inputStream().use { it.copyTo(out) } }
            cr.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        } else {
            val k = (uyg.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: File(uyg.filesDir, "video")).also { it.mkdirs() }
            dosya.copyTo(File(k, ad), overwrite = true)
        }
    }
}

/** Video indirme düğmesi: dokun → en yüksek hazır kalite hemen iner (halka yüzde gösterir). */
@Composable
fun VideoIndirDugmesi(parca: AkisParca, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val kapsam = rememberCoroutineScope()
    var yukleniyor by remember(parca.id) { mutableStateOf(false) }
    val d = VideoIndir.durumlar[parca.id]

    IconButton(
        modifier = modifier,
        onClick = {
            when {
                d == null || d < 0 -> {
                    if (!yukleniyor) {
                        yukleniyor = true
                        kapsam.launch {
                            val liste = withContext(Dispatchers.IO) {
                                try { AkisServisi.videoSecenekleri(parca.url) } catch (e: Exception) { emptyList() }
                            }
                            yukleniyor = false
                            if (liste.isEmpty()) Toast.makeText(context, "Bu video indirilemiyor", Toast.LENGTH_SHORT).show()
                            else {
                                // Hazır (sesli) dosya varsa en yükseği; yoksa birleştirilen en yüksek
                                val secim = liste.filter { it.sesUrl == null }.maxByOrNull { it.yukseklik }
                                    ?: liste.maxByOrNull { it.yukseklik }!!
                                VideoIndir.baslat(context, parca, secim)
                            }
                        }
                    }
                }
                d in 0..99 -> VideoIndir.iptal(parca.id)
                else -> Toast.makeText(context, "Video sekmesinde bulabilirsin", Toast.LENGTH_SHORT).show()
            }
        }
    ) {
        when {
            yukleniyor -> CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = Color(0xFF1ED760))
            d != null && d in 0..99 -> CircularProgressIndicator(progress = { d / 100f }, modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = Color(0xFF1ED760))
            d == 100 -> Icon(TamamIkonu, contentDescription = "İndirildi", tint = Color(0xFF1ED760))
            else -> Icon(IndirIkonu, contentDescription = "Video indir", tint = Color.White)
        }
    }
}

/** Arama sonuçlarının üstündeki "Müzik | Video" seçici. */
@Composable
fun SesVideoSecici(video: Boolean, degisti: (Boolean) -> Unit) {
    val ton = LocalTon.current
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        listOf(false to "Müzik", true to "Video").forEach { (v, yazi) ->
            val secili = video == v
            Box(Modifier.padding(bottom = 3.dp)) {
                Box(
                    Modifier
                        .kalinYuzey({ if (secili) Color(0xFF1ED760) else lerp(ton(), Color.Black, 0.35f) }, 20.dp, 3.dp)
                        .clickable { degisti(v) }
                        .padding(horizontal = 22.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(yazi, color = if (secili) Color.Black else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
