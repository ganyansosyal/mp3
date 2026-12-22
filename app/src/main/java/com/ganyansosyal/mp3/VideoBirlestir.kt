@file:OptIn(UnstableApi::class)

package com.ganyansosyal.mp3

import android.content.ContentValues
import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.clickable
import androidx.core.content.ContextCompat
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.CoroutineContext

/** Tek seferde birleştirilebilecek en fazla video sayısı. */
const val VIDEO_BIRLESTIR_MAKS = 5

/** Birleştirilen videoların kaydedildiği klasör (Movies içinde). */
const val VIDEO_MIX_KLASOR = "Video Mix"

/** Birleştirme durumu: servis yazar, ekranlar okur. Uygulama kapansa da iş serviste sürer. */
object VideoBirlestirDurum {
    var calisiyor by mutableStateOf(false)
    var ilerleme by mutableFloatStateOf(0f)
    var adet by mutableIntStateOf(0)
    /** Her bitişte artar; ekran bunu görünce listeyi yeniler. */
    var bitti by mutableIntStateOf(0)
    /** Yeni birleştirme hazır: ekran "Video Mix" klasörünü açar. */
    var yeniMix by mutableStateOf(false)
}

/** "Videoları Birleştir": seçim sırası = birleştirme sırası. İşi [VideoBirlestirServisi] arka planda yürütür. */
@Stable
class VideoBirlestirDenetleyici(
    private val ctx: Context,
    private val model: Mp3Model,
    private val kapsam: CoroutineScope
) {
    val idler = mutableStateListOf<Long>()

    var aktif by mutableStateOf(false)
        private set
    val calisiyor: Boolean get() = VideoBirlestirDurum.calisiyor
    val ilerleme: Float get() = VideoBirlestirDurum.ilerleme

    fun baslat(v: Video) {
        idler.clear()
        idler.add(v.id)
        aktif = true
    }

    fun degistir(v: Video) {
        when {
            v.id in idler -> {
                idler.remove(v.id)
                if (idler.isEmpty()) aktif = false
            }
            idler.size >= VIDEO_BIRLESTIR_MAKS ->
                Toast.makeText(ctx, ctx.getString(R.string.vb_maks, VIDEO_BIRLESTIR_MAKS), Toast.LENGTH_SHORT).show()
            else -> idler.add(v.id)
        }
    }

    fun sira(id: Long): Int = idler.indexOf(id) + 1

    fun kapat() {
        idler.clear()
        aktif = false
    }

    /** Servisi başlatır ve seçim modunu kapatır; kullanıcı beklemeden uygulamayı kullanmaya devam eder. */
    fun birlestir(secilenler: List<Video>) {
        if (calisiyor) return
        if (secilenler.size < 2) {
            Toast.makeText(ctx, ctx.getString(R.string.vb_en_az), Toast.LENGTH_SHORT).show()
            return
        }
        VideoBirlestirDurum.adet = secilenler.size
        VideoBirlestirDurum.ilerleme = 0f
        VideoBirlestirDurum.calisiyor = true
        val i = Intent(ctx, VideoBirlestirServisi::class.java)
            .putExtra("idler", secilenler.map { it.id }.toLongArray())
        try {
            ContextCompat.startForegroundService(ctx, i)
        } catch (e: Throwable) {
            VideoBirlestirDurum.calisiyor = false
            Toast.makeText(ctx, ctx.getString(R.string.vb_hata), Toast.LENGTH_LONG).show()
            return
        }
        kapat()
    }

    fun iptalEt() {
        runCatching {
            ctx.startService(Intent(ctx, VideoBirlestirServisi::class.java).setAction(VideoBirlestirServisi.IPTAL))
        }
    }
}

@Composable
fun rememberVideoBirlestirme(model: Mp3Model): VideoBirlestirDenetleyici {
    val ctx = LocalContext.current
    val kapsam = rememberCoroutineScope()
    return remember(model) { VideoBirlestirDenetleyici(ctx, model, kapsam) }
}

/**
 * Aynı yapıdaki videolar kopyalanır. Farklı olan varsa yalnız o, en uzun videonun yapısına çevrilip
 * diğerlerinin yanına kopyalanır. Bu olmazsa hepsi baştan kodlanır (en fazla 720p).
 */
internal suspend fun videolariBirlestir(ctx: Context, videolar: List<Video>, ad: String, ilerleme: (Float) -> Unit): Boolean {
    val gecici = File(ctx.cacheDir, "vbirlestir_${System.currentTimeMillis()}.mp4")
    try {
        var tamam = akilliBirlestir(ctx, videolar, gecici, ilerleme)
        if (!tamam) {
            gecici.delete()
            ilerleme(0f)
            val (g, y) = withContext(Dispatchers.IO) { hedefBoyut(ctx, videolar.first()) }
            tamam = withContext(Dispatchers.Main) { dosyayaBirlestir(ctx, videolar.map { it.uri }, g, y, gecici, ilerleme) }
        }
        if (!tamam) return false
        return withContext(Dispatchers.IO) { galeriyeYazAd(ctx, gecici, ad, VIDEO_MIX_KLASOR) }
    } finally {
        gecici.delete()
    }
}

private suspend fun akilliBirlestir(ctx: Context, videolar: List<Video>, hedef: File, ilerleme: (Float) -> Unit): Boolean {
    val bilgiler = withContext(Dispatchers.IO) { videolar.map { bilgiAl(ctx, it.uri) } }
    // Örnek alınacak video: en uzun olan, dik döndürülmemiş H.264
    val sira = videolar.indices.filter { i ->
        val b = bilgiler[i]
        b != null && b.donus == 0 && b.g.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_VIDEO_AVC
    }.maxByOrNull { videolar[it].sure } ?: return false
    val ornek = bilgiler[sira] ?: return false
    val cevrilecek = videolar.indices.filter { i -> bilgiler[i].let { it == null || !eklenebilir(ornek, it) } }
    val uriler = videolar.map { it.uri }.toMutableList()
    val toplamMs = videolar.sumOf { it.sure }
    val cevirmePayi = if (cevrilecek.isEmpty()) 0f else 0.9f
    val gecicilar = ArrayList<File>()
    try {
        if (cevrilecek.isNotEmpty()) {
            val g = ornek.g.getInteger(MediaFormat.KEY_WIDTH)
            val y = ornek.g.getInteger(MediaFormat.KEY_HEIGHT)
            // Kalite örnek videoya yakın tutulur, dosya gereksiz büyümesin
            val kaynak = videolar[sira]
            val bitHizi = (kaynak.boyut * 8000 / kaynak.sure.coerceAtLeast(1L)).coerceIn(800_000L, 2_500_000L).toInt()
            val cevrilecekMs = cevrilecek.sumOf { videolar[it].sure }.coerceAtLeast(1L)
            var bitenMs = 0L
            for (i in cevrilecek) {
                val dosya = File(ctx.cacheDir, "vcevir_${System.currentTimeMillis()}_$i.mp4")
                gecicilar.add(dosya)
                val oldu = withContext(Dispatchers.Main) {
                    dosyayaBirlestir(ctx, listOf(videolar[i].uri), g, y, dosya, { p ->
                        ilerleme((bitenMs + p * videolar[i].sure) / cevrilecekMs * cevirmePayi)
                    }, ornek.s, bitHizi)
                }
                if (!oldu) return false
                val uri = Uri.fromFile(dosya)
                val yeni = withContext(Dispatchers.IO) { bilgiAl(ctx, uri) } ?: return false
                if (!eklenebilir(ornek, yeni)) return false
                uriler[i] = uri
                bitenMs += videolar[i].sure
            }
        }
        return withContext(Dispatchers.IO) {
            kopyalaBirlestir(ctx, uriler, toplamMs, hedef, { ilerleme(cevirmePayi + it * (1f - cevirmePayi)) }, coroutineContext)
        }
    } finally {
        gecicilar.forEach { it.delete() }
    }
}

private class VideoBilgi(val g: MediaFormat, val s: MediaFormat?, val donus: Int)

private fun bilgiAl(ctx: Context, uri: Uri): VideoBilgi? {
    val o = MediaExtractor()
    return try {
        o.setDataSource(ctx, uri, null)
        val gi = izBul(o, "video/")
        if (gi < 0) return null
        val si = izBul(o, "audio/")
        val donus = runCatching {
            val r = MediaMetadataRetriever()
            r.setDataSource(ctx, uri)
            val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            r.release()
            d
        }.getOrDefault(0)
        VideoBilgi(o.getTrackFormat(gi), if (si >= 0) o.getTrackFormat(si) else null, donus)
    } catch (e: Exception) {
        null
    } finally {
        o.release()
    }
}

private fun intAyni(a: MediaFormat, b: MediaFormat, k: String) =
    (if (a.containsKey(k)) a.getInteger(k) else -1) == (if (b.containsKey(k)) b.getInteger(k) else -1)

private fun csdAyni(a: MediaFormat, b: MediaFormat, k: String) = a.getByteBuffer(k) == b.getByteBuffer(k)

/** Yeniden kodlamadan arka arkaya eklenebilir mi? Kodlayıcı ayarı (csd) farklı olabilir, o akışın içine yazılır. */
private fun eklenebilir(a: VideoBilgi, b: VideoBilgi): Boolean {
    if (a.g.getString(MediaFormat.KEY_MIME) != b.g.getString(MediaFormat.KEY_MIME)) return false
    if (a.donus != b.donus) return false
    if (!intAyni(a.g, b.g, MediaFormat.KEY_WIDTH) || !intAyni(a.g, b.g, MediaFormat.KEY_HEIGHT)) return false
    val sa = a.s
    val sb = b.s
    if (sa == null || sb == null) return sa == null && sb == null
    return sa.getString(MediaFormat.KEY_MIME) == sb.getString(MediaFormat.KEY_MIME) &&
        intAyni(sa, sb, MediaFormat.KEY_SAMPLE_RATE) && intAyni(sa, sb, MediaFormat.KEY_CHANNEL_COUNT) &&
        aacAyari(sa) == aacAyari(sb)
}

/**
 * AAC ayarının çalmayı belirleyen ilk 13 biti (tür, örnekleme hızı, kanal). Bazı dosyalarda bunun
 * ardına ek baytlar yazılır; telefonun kodlayıcısı yazmadığı için bire bir karşılaştırma tutmaz.
 */
private fun aacAyari(f: MediaFormat): Int {
    val b = f.getByteBuffer("csd-0") ?: return -1
    if (b.remaining() < 2) return -1
    val p = b.position()
    return (((b.get(p).toInt() and 0xFF) shl 8) or (b.get(p + 1).toInt() and 0xFF)) shr 3
}

/** İlk videonun (dönüklüğü hesaba katılmış) boyutu; en fazla 720p (1280x720), çift sayıya yuvarlanır. */
private fun hedefBoyut(ctx: Context, v: Video): Pair<Int, Int> {
    var g = v.genislik
    var y = v.yukseklik
    runCatching {
        val r = MediaMetadataRetriever()
        r.setDataSource(ctx, v.uri)
        val rg = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: g
        val ry = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: y
        val dondur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        r.release()
        if (dondur == 90 || dondur == 270) { g = ry; y = rg } else { g = rg; y = ry }
    }
    if (g <= 0 || y <= 0) { g = 1280; y = 720 }
    val kat = minOf(1f, 1280f / maxOf(g, y), 720f / minOf(g, y))
    return Pair(((g * kat).toInt() / 2) * 2, ((y * kat).toInt() / 2) * 2)
}

/** Donanım (MediaCodec) H.264 kodlayıcı; kare hızı zorlanmaz, ses mümkünse kopyalanır. Ana iş parçacığında çağır. */
private suspend fun dosyayaBirlestir(
    ctx: Context, uriler: List<Uri>, g: Int, y: Int, hedef: File, ilerleme: (Float) -> Unit,
    ses: MediaFormat? = null, bitHizi: Int? = null
): Boolean =
    suspendCancellableCoroutine { devam ->
        val sunum = Presentation.createForWidthAndHeight(g, y, Presentation.LAYOUT_SCALE_TO_FIT)
        val ogeler = uriler.map {
            EditedMediaItem.Builder(MediaItem.fromUri(it))
                .setEffects(Effects(sesAyarlari(ses), listOf(sunum)))
                .build()
        }
        val kompozisyon = Composition.Builder(listOf(EditedMediaItemSequence(ogeler))).build()
        val ana = Handler(Looper.getMainLooper())
        val tutucu = ProgressHolder()
        val kurucu = Transformer.Builder(ctx)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (devam.isActive) devam.resume(true)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    if (devam.isActive) devam.resume(false)
                }
            })
        if (ses != null) kurucu.setAudioMimeType(MimeTypes.AUDIO_AAC)
        if (bitHizi != null) {
            kurucu.setEncoderFactory(
                DefaultEncoderFactory.Builder(ctx)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitHizi).build())
                    .build()
            )
        }
        val donusturucu = kurucu.build()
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

/** Sesi örnek videonun hızına ve kanal sayısına getirir. */
private fun sesAyarlari(ses: MediaFormat?): List<AudioProcessor> {
    if (ses == null) return emptyList()
    val hiz = SonicAudioProcessor()
    hiz.setOutputSampleRateHz(ses.getInteger(MediaFormat.KEY_SAMPLE_RATE))
    val kanal = ses.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
    if (kanal !in 1..2) return listOf(hiz)
    val karistir = ChannelMixingAudioProcessor()
    karistir.putChannelMixingMatrix(ChannelMixingMatrix.create(1, kanal))
    karistir.putChannelMixingMatrix(ChannelMixingMatrix.create(2, kanal))
    return listOf(karistir, hiz)
}

private fun izBul(okuyucu: MediaExtractor, onEk: String): Int {
    for (i in 0 until okuyucu.trackCount) {
        if (okuyucu.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith(onEk) == true) return i
    }
    return -1
}

private fun kopyalaBirlestir(ctx: Context, uriler: List<Uri>, toplamMs: Long, hedef: File, ilerleme: (Float) -> Unit, is_: CoroutineContext): Boolean {
    var yazici: MediaMuxer? = null
    return try {
        // İlk videonun görüntü ayarı çıktının ayarı olur; ses ayarı ilk sesli videodan alınır
        var gFormat: MediaFormat? = null
        var sFormat: MediaFormat? = null
        var ilkAyar: MediaFormat? = null
        var ayarFarkli = false
        for (uri in uriler) {
            val o = MediaExtractor()
            try {
                o.setDataSource(ctx, uri, null)
                val vi = izBul(o, "video/")
                if (vi < 0) return false
                val f = o.getTrackFormat(vi)
                val onceki = ilkAyar
                if (onceki == null) ilkAyar = f
                else if (!csdAyni(onceki, f, "csd-0") || !csdAyni(onceki, f, "csd-1")) ayarFarkli = true
                if (gFormat == null) {
                    val gi = izBul(o, "video/")
                    if (gi < 0) return false
                    gFormat = o.getTrackFormat(gi)
                }
                if (sFormat == null) {
                    val si = izBul(o, "audio/")
                    if (si >= 0) sFormat = o.getTrackFormat(si)
                }
            } finally {
                o.release()
            }
        }
        val donus = runCatching {
            val r = MediaMetadataRetriever()
            r.setDataSource(ctx, uriler.first())
            val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            r.release()
            d
        }.getOrDefault(0)
        val cikis = MediaMuxer(hedef.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        yazici = cikis
        cikis.setOrientationHint(donus)
        val gIz = cikis.addTrack(gFormat ?: return false)
        val sIz = if (sFormat != null) cikis.addTrack(sFormat) else -1
        cikis.start()

        val tampon = ByteBuffer.allocate(4 * 1024 * 1024)
        val bilgi = MediaCodec.BufferInfo()
        val toplamUs = toplamMs.coerceAtLeast(1L) * 1000f
        var kayma = 0L
        var yuzde = 0
        for (uri in uriler) {
            val o = MediaExtractor()
            try {
                o.setDataSource(ctx, uri, null)
                val gi = izBul(o, "video/")
                val si = izBul(o, "audio/")
                if (gi < 0) return false
                o.selectTrack(gi)
                if (si >= 0 && sIz >= 0) o.selectTrack(si)
                val ayar = o.getTrackFormat(gi)
                val basliklar = if (ayarFarkli) listOfNotNull(ayar.getByteBuffer("csd-0"), ayar.getByteBuffer("csd-1")) else emptyList()
                val baslikBoyu = basliklar.sumOf { it.remaining() }
                val bas = o.sampleTime
                var son = 0L
                while (true) {
                    is_.ensureActive()
                    val iz = o.sampleTrackIndex
                    if (iz < 0) break
                    // Kodlayıcı ayarı farklıysa her ana karenin önüne kendi ayarı yazılır
                    val ek = if (iz == gi && o.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) baslikBoyu else 0
                    tampon.clear()
                    val okunan = o.readSampleData(tampon, ek)
                    if (okunan < 0) break
                    if (ek > 0) {
                        val on = tampon.duplicate()
                        on.clear()
                        basliklar.forEach { on.put(it.duplicate()) }
                    }
                    val boy = okunan + ek
                    val zaman = kayma + (o.sampleTime - bas).coerceAtLeast(0L)
                    val bayrak = if (o.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    bilgi.set(0, boy, zaman, bayrak)
                    cikis.writeSampleData(if (iz == gi) gIz else sIz, tampon, bilgi)
                    son = maxOf(son, zaman - kayma) // ses görüntüden uzunsa sonraki video onun da ardından başlasın
                    val y = (zaman / toplamUs * 100).toInt().coerceIn(0, 100)
                    if (y != yuzde) {
                        yuzde = y
                        ilerleme(y / 100f)
                    }
                    o.advance()
                }
                val sureUs = runCatching { o.getTrackFormat(gi).getLong(MediaFormat.KEY_DURATION) }.getOrDefault(0L)
                kayma += maxOf(sureUs, son + 33_000L)
            } finally {
                o.release()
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

/** Dosyayı galeriye (Movies) yeni video olarak ekler. */
internal fun galeriyeYazAd(ctx: Context, dosya: File, ad: String, altKlasor: String? = null): Boolean {
    return try {
        val temiz = ad.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifEmpty { "Video" }
        val deger = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "$temiz.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Video.Media.RELATIVE_PATH, if (altKlasor == null) Environment.DIRECTORY_MOVIES else "${Environment.DIRECTORY_MOVIES}/$altKlasor")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            } else {
                val kok = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
                val klasor = if (altKlasor == null) kok else File(kok, altKlasor)
                klasor.mkdirs()
                put(MediaStore.MediaColumns.DATA, File(klasor, "$temiz.mp4").absolutePath)
            }
        }
        val cozucu = ctx.contentResolver
        val uri = cozucu.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, deger) ?: return false
        cozucu.openOutputStream(uri)?.use { cikis -> dosya.inputStream().use { it.copyTo(cikis) } } ?: return false
        if (Build.VERSION.SDK_INT >= 29) {
            cozucu.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        }
        true
    } catch (e: Exception) {
        false
    }
}

/** Altta görünen işlem çubuğu: "3/5 video", toplam süre ve "Tek Video Yap". */
@Composable
fun VideoBirlestirAltCubugu(sayi: Int, toplamMs: Long, tikla: () -> Unit, modifier: Modifier = Modifier) {
    val ton = LocalTon.current
    val yazi = MaterialTheme.colorScheme.onSurface
    val vurgu = MaterialTheme.colorScheme.primary
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)
            .kalinYuzey({ yuzeyZemin(ton()) }, 24.dp, 3.dp)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.vb_sayac, sayi, VIDEO_BIRLESTIR_MAKS),
                color = if (sayi >= VIDEO_BIRLESTIR_MAKS) vurgu else yazi,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(stringResource(R.string.birlestir_toplam, videoSure(toplamMs)), color = yazi.copy(alpha = 0.65f), fontSize = 13.sp, maxLines = 1)
        }
        SarkiKirpDugme(
            stringResource(R.string.vb_buton),
            true,
            Modifier.width(150.dp).graphicsLayer { alpha = if (sayi >= 2) 1f else 0.45f },
            tikla
        )
    }
}

/** Birleştirme sürerken listenin altında duran ince şerit; ekranı kilitlemez, İptal ile durdurulur. */
@Composable
fun VideoBirlestirSerit(adet: Int, ilerleme: () -> Float, iptal: () -> Unit) {
    val ton = LocalTon.current
    val yazi = MaterialTheme.colorScheme.onSurface
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)
            .kalinYuzey({ yuzeyZemin(ton()) }, 20.dp, 3.dp)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.vb_baslik), color = yazi, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(
                    stringResource(R.string.vb_adet, adet) + " · %" + (ilerleme() * 100).toInt(),
                    color = yazi.copy(alpha = 0.65f), fontSize = 12.sp, maxLines = 1
                )
            }
            Text(
                stringResource(R.string.iptal), color = MaterialTheme.colorScheme.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { iptal() }.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
        LinearProgressIndicator(
            progress = { ilerleme().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(4.dp).padding(end = 8.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = yazi.copy(alpha = 0.15f)
        )
    }
}
