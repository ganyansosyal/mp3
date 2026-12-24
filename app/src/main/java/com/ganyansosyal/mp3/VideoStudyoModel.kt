package com.ganyansosyal.mp3

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VideoStudyoModel(app: Application) : AndroidViewModel(app) {
    var sarki by mutableStateOf<Sarki?>(null)
        private set
    var sureMs by mutableLongStateOf(0L)
        private set
    var basMs by mutableLongStateOf(0L)
        private set
    var bitMs by mutableLongStateOf(0L)
        private set
    var ayar by mutableStateOf(Ayar())
    var foto by mutableStateOf<Bitmap?>(null)
        private set
    var kapak by mutableStateOf<Bitmap?>(null)
        private set
    var analiz by mutableStateOf<Analiz?>(null)
        private set
    var analizYuzde by mutableFloatStateOf(0f)
        private set
    var hata by mutableStateOf<String?>(null)
        private set
    /** null: dışa aktarma yok. */
    var aktarma by mutableStateOf<Float?>(null)
        private set
    var bitenSayisi by mutableIntStateOf(0)
        private set

    val maskot: Bitmap by lazy {
        val d = app.getDrawable(R.drawable.ic_launcher)!!
        Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888).also {
            d.setBounds(0, 0, 512, 512)
            d.draw(Canvas(it))
        }
    }

    private var yukleme: Job? = null
    private var aktarmaIsi: Job? = null

    fun ac(s: Sarki) {
        // Dışa aktarma sürerken başka şarkıya geçilmez, ilerlemesi gösterilir
        if (aktarma != null || (sarki?.id == s.id && analiz != null)) return
        yukleme?.cancel()
        sarki = s
        sureMs = 0; basMs = 0; bitMs = 0
        analiz = null; analizYuzde = 0f; hata = null; foto = null; kapak = null
        ayar = ayar.copy(baslik = s.baslik, altYazi = s.sanatci.takeUnless { it == "<unknown>" }.orEmpty())
        val ctx = getApplication<Application>()
        yukleme = viewModelScope.launch {
            try {
                val sure = withContext(Dispatchers.IO) { sureOku(ctx, s.uri) }.takeIf { it > 0 } ?: s.sure
                check(sure > 0) { "süre okunamadı" }
                sureMs = sure
                bitMs = sure
                kapak = withContext(Dispatchers.IO) { kapakOku(s) }
                analiz = withContext(Dispatchers.Default) {
                    analizEt(ctx, s.uri, sure, { ensureActive() }) { analizYuzde = it }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                hata = "Şarkı açılamadı: ${e.message}"
            }
        }
    }

    /** Ekran kapanınca inceleme durur; başlamış dışa aktarma sürer. */
    fun kapandi() {
        yukleme?.cancel()
    }

    private fun kapakOku(s: Sarki): Bitmap? {
        val ctx = getApplication<Application>()
        if (OzelKapak.varMi(s.id)) OzelKapak.oku(ctx, s.id)?.let { return it }
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(ctx, s.uri)
            r.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        } catch (e: Exception) {
            null
        } finally {
            r.release()
        }
    }

    fun aralik(bas: Long, bit: Long) {
        val enAz = minOf(1000L, sureMs)
        basMs = bas.coerceIn(0L, sureMs - enAz)
        bitMs = bit.coerceIn(basMs + enAz, sureMs)
    }

    fun fotoSec(uri: Uri?) {
        if (uri == null) {
            foto = null
            return
        }
        viewModelScope.launch {
            foto = withContext(Dispatchers.IO) { OzelKapak.resimAc(getApplication(), uri) } ?: foto
        }
    }

    fun olustur(tema: Int) {
        val s = sarki ?: return
        val a = analiz ?: return
        if (aktarma != null) return
        val ctx = getApplication<Application>()
        val secim = ayar
        val f = foto
        val k = kapak
        val bas = basMs
        val bit = bitMs
        aktarma = 0f
        aktarmaIsi = viewModelScope.launch {
            try {
                withContext(Dispatchers.Default) {
                    val arka = sabitKatman(secim, f, k, maskot, tema)
                    videoUret(ctx, s.uri, s.baslik, a, secim, arka, bas, bit, { ensureActive() }) { aktarma = it }
                }
                bitenSayisi++
                Toast.makeText(ctx, "Video hazır: Videolar sekmesinde", Toast.LENGTH_LONG).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Toast.makeText(ctx, "Video oluşturulamadı: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                aktarma = null
            }
        }
    }

    fun iptalEt() {
        aktarmaIsi?.cancel()
    }
}
