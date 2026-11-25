package com.ganyansosyal.mp3

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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

    override fun supportsMimeType(mimeType: String): Boolean = varsayilan.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        yurutucu.submit<Bitmap> {
            BitmapFactory.decodeByteArray(data, 0, data.size) ?: throw IllegalStateException("kapak çözülemedi")
        }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        if (uri.scheme == "ozelkapak") {
            val sarkiId = uri.pathSegments.firstOrNull()?.toLongOrNull()
            return yurutucu.submit<Bitmap> {
                (sarkiId?.let { OzelKapak.oku(context, it) }) ?: throw IllegalStateException("özel kapak yok")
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
            b ?: throw IllegalStateException("kapak yok")
        }
    }
}
