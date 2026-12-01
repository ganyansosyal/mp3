package com.ganyansosyal.mp3

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.media3.common.util.BitmapLoader
import androidx.media3.datasource.DataSourceBitmapLoader
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Executors

/**
 * Bildirim / kilit ekranı kapağı için: albumart adreslerini (negatif sahte numaralar dahil)
 * uygulamanın kendi kapak yükleyicisiyle çözer. İnternet kapakları varsayılan yükleyiciye gider.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class KapakYukleyici(private val context: Context) : BitmapLoader {
    private val yurutucu = MoreExecutors.listeningDecorator(Executors.newFixedThreadPool(2))
    private val varsayilan = DataSourceBitmapLoader(context)

    /** Kapağı olmayan şarkılar için bildirim/kilit ekranı kapağı: beyaz yuvarlak zeminde maskot (bir kez üretilir). */
    private val maskot: Bitmap by lazy {
        val boy = 512
        val cikti = Bitmap.createBitmap(boy, boy, Bitmap.Config.ARGB_8888)
        val tuval = Canvas(cikti)
        tuval.drawCircle(boy / 2f, boy / 2f, boy / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_launcher)?.let {
            tuval.drawBitmap(it, null, android.graphics.RectF(0f, 0f, boy.toFloat(), boy.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        cikti
    }

    override fun supportsMimeType(mimeType: String): Boolean = varsayilan.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        yurutucu.submit<Bitmap> {
            BitmapFactory.decodeByteArray(data, 0, data.size) ?: throw IllegalStateException("kapak çözülemedi")
        }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        if (uri.scheme == "ozelkapak") {
            val sarkiId = uri.pathSegments.firstOrNull()?.toLongOrNull()
            return yurutucu.submit<Bitmap> {
                (sarkiId?.let { OzelKapak.oku(context, it) }) ?: maskot
            }
        }
        val yol = uri.toString()
        if (!yol.contains("/audio/albumart/")) return varsayilan.loadBitmap(uri)
        val albumId = uri.lastPathSegment?.toLongOrNull()
            ?: return varsayilan.loadBitmap(uri)
        return yurutucu.submit<Bitmap> {
            var b: Bitmap? = null
            var deneme = 0
            // Başka iş parçacığı çözüyorsa kısa bekleyip tekrar dene
            while (b == null && deneme < 30) {
                b = KapakOnbellek.al(context, albumId)
                if (b != null || KapakOnbellek.yokMu(albumId)) break
                Thread.sleep(100); deneme++
            }
            b ?: maskot
        }
    }
}
