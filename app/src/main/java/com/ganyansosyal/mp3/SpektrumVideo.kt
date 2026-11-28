package com.ganyansosyal.mp3

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/** Çıkış kalitesi: kısa kenar yüksekliği ve hedef bit hızı. */
enum class SpektrumKalite(val yukseklik: Int, val bitHizi: Int, val etiket: String) {
    HD(720, 6_000_000, "720p HD"),
    FULL_HD(1080, 10_000_000, "1080p Full HD")
}

/** Arka plan medyasının (görsel veya video) görüntü boyutu; döndürme uygulanmış hâli. */
internal class ArkaBilgi(val en: Int, val boy: Int, val video: Boolean)

internal fun arkaBilgisi(ctx: Context, uri: Uri, video: Boolean): ArkaBilgi? = runCatching {
    if (video) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: return null
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: return null
            val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() ?: 0
            if (d == 90 || d == 270) ArkaBilgi(h, w, true) else ArkaBilgi(w, h, true)
        } finally {
            r.release()
        }
    } else {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth > 0 && o.outHeight > 0) ArkaBilgi(o.outWidth, o.outHeight, false) else null
    }
}.getOrNull()

/**
 * Her video karesinin üstüne müziğin o anki spektrumunu çizen katman. Çizimi [SpektrumCizici] yapar
 * (önizlemeyle aynı kod), bu yüzden video hızından bağımsız ve müzikle senkron kalır.
 */
@UnstableApi
internal class SpektrumKatmani(
    private val spektrum: Spektrum,
    private val en: Int,
    private val boy: Int,
    private val ayar: SpektrumAyar,
    private val renk: Int
) : BitmapOverlay() {
    private val cizici = SpektrumCizici()

    // Katman çıkış karesiyle AYNI boyutta olmalı (Media3 katmanı piksel boyutuyla yerleştirir; küçük olursa ortada küçük kalır).
    // GL katmanı aynı Bitmap nesnesini tekrar yüklemez; bu yüzden iki bitmap sırayla kullanılır (her karede nesne farklı).
    private val bitmapler = arrayOf(
        Bitmap.createBitmap(en, boy, Bitmap.Config.ARGB_8888),
        Bitmap.createBitmap(en, boy, Bitmap.Config.ARGB_8888)
    )
    private var sira = 0

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        sira = 1 - sira
        val bmp = bitmapler[sira]
        bmp.eraseColor(android.graphics.Color.TRANSPARENT)
        cizici.ciz(Canvas(bmp), en, boy, spektrum, presentationTimeUs, ayar, renk)
        return bmp
    }
}

/**
 * Arka planı kullanıcının büyütme/kaydırma ayarına göre yerleştirir ve bas vuruşlarıyla hafifçe yakınlaştırır.
 * Önizleme aynı formülü kullanır. Sunum (kırpma) efektinden SONRA çalışır; yani oranlar hedef kareye göredir.
 * NDC'de kare -1..1 olduğundan kaydırma kare oranının 2 katıdır; y ekseni yukarı doğrudur.
 */
@UnstableApi
internal class ArkaEfekti(private val spektrum: Spektrum, private val a: SpektrumAyar) : MatrixTransformation {
    override fun getMatrix(presentationTimeUs: Long): Matrix {
        val s = a.arkaYakin * (1f + RITIM_ORANI * a.ritim * spektrum.bas(presentationTimeUs))
        return Matrix().apply {
            setScale(s, s)
            postTranslate(2f * a.arkaX, -2f * a.arkaY)
        }
    }
}

/** Ritim hareketinde en fazla yakınlaşma (siddet 1 iken %12). */
internal const val RITIM_ORANI = 0.12f

/** Arka plan seçilmediyse tema renklerinden 1280x720 düz gradyan görsel üretir. */
internal fun gradyanArka(ctx: Context, ust: Int, alt: Int): Pair<Uri, ArkaBilgi> {
    val bmp = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
    val boya = Paint().apply { shader = LinearGradient(0f, 0f, 0f, 720f, ust, alt, Shader.TileMode.CLAMP) }
    Canvas(bmp).drawRect(0f, 0f, 1280f, 720f, boya)
    val dosya = File(ctx.cacheDir, "spektrum_arka.png")
    dosya.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bmp.recycle()
    return Uri.fromFile(dosya) to ArkaBilgi(1280, 720, false)
}

/**
 * Müzik + arka plan + spektrum efektini tek MP4'e işler ve galeriye (Movies) kaydeder.
 * Yazılım kodlayıcı gerekmez: Media3 Transformer cihazın donanım H.264/AAC kodlayıcısını kullanır.
 * Başarılıysa true döner. Coroutine iptal edilirse Transformer durur, geçici dosya silinir.
 */
@UnstableApi
internal suspend fun spektrumVideoUret(
    ctx: Context,
    muzik: Uri,
    arka: Uri,
    arkaBilgi: ArkaBilgi,
    kalite: SpektrumKalite,
    bicim: SpektrumBicim,
    renk: Int,
    ayar: SpektrumAyar,
    spektrum: Spektrum,
    ilerleme: (Float) -> Unit
): Boolean {
    val gecici = File(ctx.cacheDir, "spektrum_${System.currentTimeMillis()}.mp4")
    try {
        val tamam = withContext(Dispatchers.Main) { isle(ctx, muzik, arka, arkaBilgi, kalite, bicim, renk, ayar, spektrum, gecici, ilerleme) }
        if (!tamam) return false
        return withContext(Dispatchers.IO) { galeriyeKaydet(ctx, gecici) }
    } finally {
        gecici.delete()
    }
}

@UnstableApi
private suspend fun isle(
    ctx: Context, muzik: Uri, arka: Uri, bilgi: ArkaBilgi, kalite: SpektrumKalite, bicim: SpektrumBicim,
    renk: Int, ayar: SpektrumAyar, spektrum: Spektrum, hedef: File, ilerleme: (Float) -> Unit
): Boolean = suspendCancellableCoroutine { devam ->
    val sureMs = spektrum.sureUs / 1000L
    // Seçilen biçime (9:16, 1:1, 4:5, 16:9 veya orijinal) göre çıkış boyutu; kalite kısa kenarı belirler
    val oran = bicim.oran(bilgi.en.toFloat() / bilgi.boy)
    val (cw, ch) = cikisBoyutu(kalite.yukseklik, oran)
    val efektler = mutableListOf<androidx.media3.common.Effect>()
    // Arka plan kareyi doldurur, taşan kısım ortadan kırpılır
    efektler += Presentation.createForWidthAndHeight(cw, ch, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)
    if (ayar.ritim > 0f || ayar.arkaYakin > 1.001f) efektler += ArkaEfekti(spektrum, ayar)
    // Spektrum da karartma da yoksa video yalnızca arka plan + müzik olur
    if (ayar.katmanVar) efektler += OverlayEffect(ImmutableList.of(SpektrumKatmani(spektrum, cw, ch, ayar, renk)))
    val gorsel = Effects(emptyList(), efektler)

    val kirpma = MediaItem.ClippingConfiguration.Builder().setEndPositionMs(sureMs).build()
    val arkaSira = if (bilgi.video) {
        val oge = EditedMediaItem.Builder(MediaItem.Builder().setUri(arka).setClippingConfiguration(kirpma).build())
            .setRemoveAudio(true)
            .setEffects(gorsel)
            .build()
        // Video müzikten kısaysa başa sarıp devam eder; dizi müziğin bittiği anda biter
        EditedMediaItemSequence(listOf(oge), true)
    } else {
        val oge = EditedMediaItem.Builder(MediaItem.fromUri(arka))
            .setDurationUs(spektrum.sureUs)
            .setFrameRate(30)
            .setEffects(gorsel)
            .build()
        EditedMediaItemSequence(listOf(oge))
    }
    val sesOge = EditedMediaItem.Builder(MediaItem.Builder().setUri(muzik).setClippingConfiguration(kirpma).build())
        .setRemoveVideo(true)
        .build()
    val kompozisyon = Composition.Builder(listOf(arkaSira, EditedMediaItemSequence(listOf(sesOge)))).build()

    val ana = Handler(Looper.getMainLooper())
    val tutucu = ProgressHolder()
    val kodlayici = DefaultEncoderFactory.Builder(ctx)
        .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(kalite.bitHizi).build())
        .build()
    val donusturucu = Transformer.Builder(ctx)
        .setVideoMimeType(MimeTypes.VIDEO_H264)
        .setAudioMimeType(MimeTypes.AUDIO_AAC)
        .setEncoderFactory(kodlayici)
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
            ana.postDelayed(this, 250)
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

/** Geçici MP4'ü galeriye (Movies/Spektrum) yazar. */
@Suppress("DEPRECATION")
private fun galeriyeKaydet(ctx: Context, dosya: File): Boolean = try {
    val ad = "Spektrum_" + System.currentTimeMillis()
    val deger = ContentValues().apply {
        put(MediaStore.Video.Media.DISPLAY_NAME, "$ad.mp4")
        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        if (Build.VERSION.SDK_INT >= 29) {
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        } else {
            val klasor = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            klasor.mkdirs()
            put(MediaStore.MediaColumns.DATA, File(klasor, "$ad.mp4").absolutePath)
        }
    }
    val cozucu = ctx.contentResolver
    val uri = cozucu.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, deger)
    if (uri == null) {
        false
    } else {
        val yazildi = cozucu.openOutputStream(uri)?.use { cikis -> dosya.inputStream().use { it.copyTo(cikis) } } != null
        if (!yazildi) {
            cozucu.delete(uri, null, null)
            false
        } else {
            if (Build.VERSION.SDK_INT >= 29) {
                cozucu.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            }
            true
        }
    }
} catch (e: Exception) {
    false
}
