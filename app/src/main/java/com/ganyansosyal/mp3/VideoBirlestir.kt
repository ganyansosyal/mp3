@file:OptIn(UnstableApi::class)

package com.ganyansosyal.mp3

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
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
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/** Video yeniden kodlandığı için telefonu yormamak adına sınır şarkıdan düşüktür. */
const val VIDEO_BIRLESTIR_MAKS = 5

/** "Videoları Birleştir": seçim sırası = birleştirme sırası. Sonuç Movies klasörüne yazılır, galeride ve listede görünür. */
@Stable
class VideoBirlestirDenetleyici(
    private val ctx: Context,
    private val model: Mp3Model,
    private val kapsam: CoroutineScope
) {
    val idler = mutableStateListOf<Long>()

    var aktif by mutableStateOf(false)
        private set
    var calisiyor by mutableStateOf(false)
        private set
    var ilerleme by mutableFloatStateOf(0f)
        private set

    private var calisma: Job? = null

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

    fun birlestir(secilenler: List<Video>) {
        if (calisiyor) return
        if (secilenler.size < 2) {
            Toast.makeText(ctx, ctx.getString(R.string.vb_en_az), Toast.LENGTH_SHORT).show()
            return
        }
        calisiyor = true
        ilerleme = 0f
        calisma = kapsam.launch {
            val ad = secilenler.first().baslik.substringBeforeLast('.') + " + " + (secilenler.size - 1)
            val tamam = videolariBirlestir(ctx, secilenler, ad) { ilerleme = it }
            calisiyor = false
            if (tamam) {
                Toast.makeText(ctx, ctx.getString(R.string.vb_hazir), Toast.LENGTH_LONG).show()
                model.videoTara()
                kapat()
            } else {
                Toast.makeText(ctx, ctx.getString(R.string.vb_hata), Toast.LENGTH_LONG).show()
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
fun rememberVideoBirlestirme(model: Mp3Model): VideoBirlestirDenetleyici {
    val ctx = LocalContext.current
    val kapsam = rememberCoroutineScope()
    return remember(model) { VideoBirlestirDenetleyici(ctx, model, kapsam) }
}

/** İlk videonun (dönüklüğü hesaba katılmış) boyutu; en uzun kenar 1920 ile sınırlanır, çift sayıya yuvarlanır. */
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
    val kat = minOf(1f, 1920f / maxOf(g, y))
    return Pair(((g * kat).toInt() / 2) * 2, ((y * kat).toInt() / 2) * 2)
}

/** Videoları sırayla tek MP4 yapar, Movies klasörüne yazar. İptal edilirse Transformer durur, geçici dosya silinir. */
private suspend fun videolariBirlestir(ctx: Context, videolar: List<Video>, ad: String, ilerleme: (Float) -> Unit): Boolean {
    val gecici = File(ctx.cacheDir, "vbirlestir_${System.currentTimeMillis()}.mp4")
    try {
        val (g, y) = withContext(Dispatchers.IO) { hedefBoyut(ctx, videolar.first()) }
        val tamam = withContext(Dispatchers.Main) { dosyayaBirlestir(ctx, videolar, g, y, gecici, ilerleme) }
        if (!tamam) return false
        return withContext(Dispatchers.IO) { galeriyeYazAd(ctx, gecici, ad) }
    } finally {
        gecici.delete()
    }
}

/** Farklı boyutlu videolar ilk videonun boyutuna sığdırılır (kenarlara siyah boşluk). Ana iş parçacığında çağır. */
private suspend fun dosyayaBirlestir(ctx: Context, videolar: List<Video>, g: Int, y: Int, hedef: File, ilerleme: (Float) -> Unit): Boolean =
    suspendCancellableCoroutine { devam ->
        val sunum = Presentation.createForWidthAndHeight(g, y, Presentation.LAYOUT_SCALE_TO_FIT)
        val ogeler = videolar.map {
            EditedMediaItem.Builder(MediaItem.fromUri(it.uri))
                .setEffects(Effects(emptyList(), listOf(sunum)))
                .build()
        }
        val kompozisyon = Composition.Builder(listOf(EditedMediaItemSequence(ogeler)))
            .experimentalSetForceAudioTrack(true) // sessiz video olursa da birleşsin
            .build()
        val ana = Handler(Looper.getMainLooper())
        val tutucu = ProgressHolder()
        val donusturucu = Transformer.Builder(ctx)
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

/** Dosyayı galeriye (Movies) yeni video olarak ekler. */
private fun galeriyeYazAd(ctx: Context, dosya: File, ad: String): Boolean {
    return try {
        val temiz = ad.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifEmpty { "Video" }
        val deger = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "$temiz.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            } else {
                val klasor = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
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

/** Birleştirme sürerken açılan ilerleme sayfası; yalnızca İptal ile kapanır. */
@Composable
fun VideoBirlestirIlerlemeSayfasi(adet: Int, ilerleme: () -> Float, iptal: () -> Unit) {
    val yazi = MaterialTheme.colorScheme.onSurface
    AltSayfa(stringResource(R.string.vb_baslik), Ikon.Karistir, {}) {
        Text(stringResource(R.string.vb_adet, adet), color = yazi.copy(alpha = 0.65f), fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { ilerleme().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = yazi.copy(alpha = 0.15f)
        )
        Spacer(Modifier.height(8.dp))
        Text("%" + (ilerleme() * 100).toInt(), color = yazi.copy(alpha = 0.7f), fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        SarkiKirpDugme(stringResource(R.string.iptal), false, Modifier.fillMaxWidth()) { iptal() }
    }
}
