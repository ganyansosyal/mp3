package com.ganyansosyal.mp3

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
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
import kotlin.math.max
import kotlin.math.roundToInt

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
 * Her video karesinin üstüne müziğin o anki spektrumunu çizen katman.
 * Çizim kare zamanına ([Spektrum.oku]) bağlıdır; bu yüzden video hızından bağımsız ve müzikle senkron kalır.
 * Renk uygulamanın temasından [renk] olarak gelir.
 */
@UnstableApi
internal class SpektrumKatmani(
    private val spektrum: Spektrum,
    private val en: Int,
    private val boy: Int,
    private val renk: Int
) : BitmapOverlay() {
    private val boya = Paint(Paint.ANTI_ALIAS_FLAG)
    private val kutu = RectF()
    private val perde = Paint().apply {
        shader = LinearGradient(0f, boy * 0.55f, 0f, boy.toFloat(), Color.TRANSPARENT, Color.argb(150, 0, 0, 0), Shader.TileMode.CLAMP)
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        // GL katmanı aynı Bitmap nesnesini tekrar yüklemez; bu yüzden her karede yeni nesne üretilir
        val bmp = Bitmap.createBitmap(en, boy, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawRect(0f, boy * 0.55f, en.toFloat(), boy.toFloat(), perde)

        val n = spektrum.bant
        val kenar = en * 0.07f
        val yuva = (en - 2 * kenar) / n
        val cubuk = yuva * 0.62f
        val taban = boy * 0.88f
        val enYuksek = boy * 0.30f
        val minYuk = cubuk
        boya.color = renk
        for (i in 0 until n) {
            val v = spektrum.oku(presentationTimeUs, i)
            val yuk = max(minYuk, v * enYuksek)
            val x = kenar + i * yuva + (yuva - cubuk) / 2f
            boya.alpha = 240
            kutu.set(x, taban - yuk, x + cubuk, taban)
            c.drawRoundRect(kutu, cubuk / 2f, cubuk / 2f, boya)
            // Su yansıması
            boya.alpha = 70
            kutu.set(x, taban + cubuk * 0.6f, x + cubuk, taban + cubuk * 0.6f + yuk * 0.3f)
            c.drawRoundRect(kutu, cubuk / 2f, cubuk / 2f, boya)
        }
        return bmp
    }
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
    renk: Int,
    spektrum: Spektrum,
    ilerleme: (Float) -> Unit
): Boolean {
    val gecici = File(ctx.cacheDir, "spektrum_${System.currentTimeMillis()}.mp4")
    try {
        val tamam = withContext(Dispatchers.Main) { isle(ctx, muzik, arka, arkaBilgi, kalite, renk, spektrum, gecici, ilerleme) }
        if (!tamam) return false
        return withContext(Dispatchers.IO) { galeriyeKaydet(ctx, gecici) }
    } finally {
        gecici.delete()
    }
}

@UnstableApi
private suspend fun isle(
    ctx: Context, muzik: Uri, arka: Uri, bilgi: ArkaBilgi, kalite: SpektrumKalite,
    renk: Int, spektrum: Spektrum, hedef: File, ilerleme: (Float) -> Unit
): Boolean = suspendCancellableCoroutine { devam ->
    val sureMs = spektrum.sureUs / 1000L
    // Katman çözünürlüğü düşük tutulur (hızlı); sahneye gerilir. En-boy oranı arka planla aynı
    val kw = 720
    val kh = ((kw.toFloat() * bilgi.boy / bilgi.en) / 2f).roundToInt() * 2
    val katman = SpektrumKatmani(spektrum, kw, kh.coerceAtLeast(2), renk)
    val gorsel = Effects(emptyList(), listOf(Presentation.createForHeight(kalite.yukseklik), OverlayEffect(ImmutableList.of(katman))))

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
