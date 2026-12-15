@file:OptIn(UnstableApi::class)

package com.ganyansosyal.mp3

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume

/** Cihazı yormamak için tek seferde birleştirilebilecek en fazla şarkı sayısı. */
const val BIRLESTIR_MAKS = 10

/**
 * "Şarkıları Birleştir" durumu ve işlemi. Arayüzden bağımsızdır: seçim listesi, 10 şarkı sınırı,
 * ilerleme ve iptal burada; çizim [BirlestirArayuz.kt] dosyasındadır.
 * Seçim sırası = birleştirme sırasıdır (rozetlerdeki numaralar).
 */
@Stable
class BirlestirDenetleyici(
    private val ctx: Context,
    private val model: Mp3Model,
    private val kapsam: CoroutineScope
) {
    /** Seçilen şarkı numaraları, seçim sırasıyla. */
    val idler = mutableStateListOf<Long>()

    var aktif by mutableStateOf(false)
        private set
    var calisiyor by mutableStateOf(false)
        private set
    var ilerleme by mutableFloatStateOf(0f)
        private set

    private var calisma: Job? = null

    /** Menüden çağrılır: dokunulan şarkı seçili olarak çoklu seçim modunu açar. */
    fun baslat(s: Sarki) {
        idler.clear()
        idler.add(s.id)
        aktif = true
    }

    /** Seçimi aç/kapat. Sınıra ulaşılmışsa uyarı verir. Son seçim kaldırılırsa mod kapanır. */
    fun degistir(s: Sarki) {
        when {
            s.id in idler -> {
                idler.remove(s.id)
                if (idler.isEmpty()) aktif = false
            }
            idler.size >= BIRLESTIR_MAKS ->
                Toast.makeText(ctx, ctx.getString(R.string.birlestir_maks, BIRLESTIR_MAKS), Toast.LENGTH_SHORT).show()
            else -> idler.add(s.id)
        }
    }

    /** 1'den başlayan seçim sırası; seçili değilse 0. */
    fun sira(id: Long): Int = idler.indexOf(id) + 1

    fun kapat() {
        idler.clear()
        aktif = false
    }

    /** [secilenler] seçim sırasıyla gelen şarkılardır. Bitince Müzik klasörüne yeni dosya yazılır. */
    fun birlestir(secilenler: List<Sarki>, bitti: () -> Unit = {}) {
        if (calisiyor) return
        if (secilenler.size < 2) {
            Toast.makeText(ctx, ctx.getString(R.string.birlestir_en_az), Toast.LENGTH_SHORT).show()
            return
        }
        calisiyor = true
        ilerleme = 0f
        model.duraklat()
        calisma = kapsam.launch {
            val ad = ctx.getString(R.string.birlestir_ad, secilenler.first().baslik, secilenler.size - 1)
            val tamam = sarkilariBirlestir(ctx, secilenler, ad) { ilerleme = it }
            calisiyor = false
            if (tamam) {
                Toast.makeText(ctx, ctx.getString(R.string.birlestir_hazir, ad), Toast.LENGTH_LONG).show()
                model.tara()
                kapat()
                bitti()
            } else {
                Toast.makeText(ctx, ctx.getString(R.string.birlestir_hata), Toast.LENGTH_LONG).show()
            }
        }
    }

    fun iptalEt() {
        calisma?.cancel()
        calisma = null
        calisiyor = false
    }
}

@Composable
fun rememberBirlestirme(model: Mp3Model): BirlestirDenetleyici {
    val ctx = LocalContext.current
    val kapsam = rememberCoroutineScope()
    return remember(model) { BirlestirDenetleyici(ctx, model, kapsam) }
}

/**
 * Şarkıları sırayla tek ses dosyasında birleştirir ve Müzik klasörüne yazar.
 * İptal edilirse Transformer durur, geçici dosya silinir.
 *
 * Android'de hazır MP3 kodlayıcı yoktur; çıktı AAC (.m4a) olur. Telefonlar, çalar ve paylaşım uygulamaları
 * bunu MP3 gibi çalar.
 */
private suspend fun sarkilariBirlestir(ctx: Context, sarkilar: List<Sarki>, ad: String, ilerleme: (Float) -> Unit): Boolean {
    val gecici = File(ctx.cacheDir, "mix_${System.currentTimeMillis()}.m4a")
    try {
        // Önce hızlı yol (yeniden sıkıştırmadan kopyala); şarkılar uymazsa Transformer ile dönüştür
        var tamam = withContext(Dispatchers.IO) { hizliBirlestir(ctx, sarkilar, gecici, ilerleme, coroutineContext) }
        if (!tamam) {
            gecici.delete()
            ilerleme(0f)
            tamam = withContext(Dispatchers.Main) { birlestirDosya(ctx, sarkilar, gecici, ilerleme) }
        }
        if (!tamam) return false
        // Yeni kayıt ilk şarkının kapağını alır; muzigeYaz geçici dosyayı da siler
        val toplam = sarkilar.sumOf { it.sure }
        val mix = Sarki(-1L, ad, "Mix", toplam, sarkilar.first().albumId)
        return withContext(Dispatchers.IO) { muzigeYaz(ctx, gecici, mix) } != null
    } finally {
        gecici.delete()
    }
}

/** Dosyadaki AAC ses izini seçer; AAC değilse null. */
private fun aacIzi(okuyucu: MediaExtractor): MediaFormat? {
    for (i in 0 until okuyucu.trackCount) {
        val bicim = okuyucu.getTrackFormat(i)
        if (bicim.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC) {
            okuyucu.selectTrack(i)
            return bicim
        }
    }
    return null
}

/** İki AAC izi arka arkaya kopyalanabilir mi: örnekleme hızı, kanal sayısı ve kodek ayarı aynı olmalı. */
private fun ayniSes(a: MediaFormat, b: MediaFormat): Boolean =
    a.getInteger(MediaFormat.KEY_SAMPLE_RATE) == b.getInteger(MediaFormat.KEY_SAMPLE_RATE) &&
        a.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == b.getInteger(MediaFormat.KEY_CHANNEL_COUNT) &&
        a.getByteBuffer("csd-0") == b.getByteBuffer("csd-0")

/**
 * Sesi çözüp yeniden sıkıştırmadan AAC paketlerini tek M4A dosyasına kopyalar.
 * Şarkılardan biri uymazsa (AAC değil, ses ayarı farklı, okunamıyor) false döner.
 */
private fun hizliBirlestir(
    ctx: Context,
    sarkilar: List<Sarki>,
    hedef: File,
    ilerleme: (Float) -> Unit,
    is_: CoroutineContext
): Boolean {
    var yazici: MediaMuxer? = null
    return try {
        // Yazmaya başlamadan hepsini kontrol et
        var ilk: MediaFormat? = null
        for (s in sarkilar) {
            val okuyucu = MediaExtractor()
            try {
                okuyucu.setDataSource(ctx, s.uri, null)
                val bicim = aacIzi(okuyucu) ?: return false
                val once = ilk
                if (once == null) ilk = bicim else if (!ayniSes(once, bicim)) return false
            } finally {
                okuyucu.release()
            }
        }
        val cikis = MediaMuxer(hedef.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        yazici = cikis
        val iz = cikis.addTrack(ilk ?: return false)
        cikis.start()

        val tampon = ByteBuffer.allocate(256 * 1024)
        val bilgi = MediaCodec.BufferInfo()
        val toplamUs = sarkilar.sumOf { it.sure }.coerceAtLeast(1L) * 1000f
        var kayma = 0L // sıradaki şarkının başlayacağı zaman
        var yuzde = 0
        for (s in sarkilar) {
            val okuyucu = MediaExtractor()
            try {
                okuyucu.setDataSource(ctx, s.uri, null)
                aacIzi(okuyucu) ?: return false
                val bas = okuyucu.sampleTime
                var son = kayma - 1
                var adim = 23_220L // bir AAC paketi (44,1 kHz); gerçek aralık okundukça güncellenir
                while (true) {
                    is_.ensureActive()
                    val boy = okuyucu.readSampleData(tampon, 0)
                    if (boy < 0) break
                    val zaman = maxOf(kayma + okuyucu.sampleTime - bas, son + 1)
                    if (son >= kayma) adim = zaman - son
                    son = zaman
                    val bayrak = if (okuyucu.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)
                        MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    bilgi.set(0, boy, zaman, bayrak)
                    cikis.writeSampleData(iz, tampon, bilgi)
                    val y = (zaman / toplamUs * 100).toInt().coerceIn(0, 100)
                    if (y != yuzde) {
                        yuzde = y
                        ilerleme(y / 100f)
                    }
                    okuyucu.advance()
                }
                kayma = son + adim
            } finally {
                okuyucu.release()
            }
        }
        cikis.stop()
        true
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    } finally {
        runCatching { yazici?.release() }
    }
}

/** Media3 Transformer: tek diziye alt alta eklenen şarkılar tek AAC dosyası olur. Ana iş parçacığında çağır. */
private suspend fun birlestirDosya(ctx: Context, sarkilar: List<Sarki>, hedef: File, ilerleme: (Float) -> Unit): Boolean =
    suspendCancellableCoroutine { devam ->
        val ogeler = sarkilar.map { EditedMediaItem.Builder(MediaItem.fromUri(it.uri)).setRemoveVideo(true).build() }
        val kompozisyon = Composition.Builder(listOf(EditedMediaItemSequence(ogeler))).build()
        val ana = Handler(Looper.getMainLooper())
        val tutucu = ProgressHolder()
        val donusturucu = Transformer.Builder(ctx)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (devam.isActive) devam.resume(true)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    if (devam.isActive) devam.resume(false)
                }
            })
            .build()
        val yoklama = object : Runnable {
            override fun run() {
                if (!devam.isActive) return
                if (donusturucu.getProgress(tutucu) == Transformer.PROGRESS_STATE_AVAILABLE) ilerleme(tutucu.progress / 100f)
                ana.postDelayed(this, 200)
            }
        }
        devam.invokeOnCancellation {
            ana.post {
                ana.removeCallbacks(yoklama)
                runCatching { donusturucu.cancel() }
            }
        }
        donusturucu.start(kompozisyon, hedef.absolutePath)
        ana.post(yoklama)
    }
