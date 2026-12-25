package com.ganyansosyal.mp3

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.*
import android.net.Uri
import android.opengl.*
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

/** Menüden açılan şarkı. */
object VideoYapDurum {
    var acik by mutableStateOf<Sarki?>(null)
}

private const val VIDEO_BIT = 3_000_000
private const val SES_BIT = 128_000

fun tahminiBoyut(sureMs: Long): Long = sureMs / 1000 * (VIDEO_BIT + SES_BIT) / 8

/**
 * Seçilen aralığı MP4 yapar. Askıya alınmaz: çağıran tek bir arka plan iş parçacığında kalır (EGL bunu ister).
 * [iptal] iş iptal edildiyse istisna atar.
 */
fun videoUret(
    ctx: Context, uri: Uri, ad: String, analiz: Analiz, ayar: Ayar, arka: Bitmap,
    basMs: Long, bitMs: Long, iptal: () -> Unit, ilerleme: (Float) -> Unit
) {
    check(ctx.cacheDir.usableSpace > tahminiBoyut(bitMs - basMs) * 2 + 50_000_000) { "telefonda yeterli boş alan yok" }
    val ses = File.createTempFile("vs_ses", ".m4a", ctx.cacheDir)
    val goruntu = File.createTempFile("vs_goruntu", ".mp4", ctx.cacheDir)
    val video = File.createTempFile("vs_video", ".mp4", ctx.cacheDir)
    // Ses ayrı iş parçacığında, görüntüyle aynı anda hazırlanır
    val dur = AtomicBoolean(false)
    var sesHatasi: Throwable? = null
    val sesIsi = Thread {
        try {
            sesYaz(ctx, uri, ses, basMs * 1000, bitMs * 1000, { iptal(); check(!dur.get()) }) {}
        } catch (e: Throwable) {
            sesHatasi = e
        }
    }
    try {
        sesIsi.start()
        goruntuYaz(goruntu, analiz, ayar, arka, basMs, bitMs, iptal) { ilerleme(it * 0.92f) }
        sesIsi.join()
        iptal()
        // Ses kodlayıcı bazen ilk seferde takılıyor: görüntü bittikten sonra bir kez daha denenir
        if (sesHatasi != null) {
            ses.delete()
            sesYaz(ctx, uri, ses, basMs * 1000, bitMs * 1000, iptal) {}
        }
        birlestir(goruntu, ses, video, iptal)
        ilerleme(0.96f)
        galeriyeKoy(ctx, video, ad, iptal)
        ilerleme(1f)
    } finally {
        dur.set(true)
        sesIsi.join()
        ses.delete()
        goruntu.delete()
        video.delete()
    }
}

/** Hazır görüntü ve sesi yeniden kodlamadan tek MP4'e koyar. */
private fun birlestir(goruntu: File, ses: File, hedef: File, iptal: () -> Unit) {
    val okuyucular = listOf(MediaExtractor(), MediaExtractor())
    var yazici: MediaMuxer? = null
    try {
        okuyucular[0].setDataSource(goruntu.path)
        okuyucular[1].setDataSource(ses.path)
        val m = MediaMuxer(hedef.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        yazici = m
        val izler = okuyucular.map {
            it.selectTrack(0)
            m.addTrack(it.getTrackFormat(0))
        }
        m.start()
        val tampon = ByteBuffer.allocate(4 * 1024 * 1024)
        val bilgi = MediaCodec.BufferInfo()
        while (true) {
            iptal()
            // Zamanı en geride olan izden sıradaki örnek alınır
            val i = okuyucular.indices.filter { okuyucular[it].sampleTime >= 0 }
                .minByOrNull { okuyucular[it].sampleTime } ?: break
            val oku = okuyucular[i]
            val n = oku.readSampleData(tampon, 0)
            if (n < 0) break
            val anahtar = oku.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
            bilgi.set(0, n, oku.sampleTime, if (anahtar) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
            m.writeSampleData(izler[i], tampon, bilgi)
            oku.advance()
        }
        m.stop()
    } finally {
        yazici?.release()
        okuyucular.forEach { it.release() }
    }
}

/** Kesiti akış halinde AAC (m4a) yapar. */
private fun sesYaz(ctx: Context, uri: Uri, dosya: File, basUs: Long, bitUs: Long, iptal: () -> Unit, ilerleme: (Float) -> Unit) {
    var kodlayici: MediaCodec? = null
    val yazici = MediaMuxer(dosya.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    val bilgi = MediaCodec.BufferInfo()
    var iz = -1
    var hiz = 0
    var kanal = 0
    var verilen = 0L

    fun bosalt(son: Boolean) {
        val c = kodlayici ?: return
        var bos = 0
        while (true) {
            iptal()
            val o = c.dequeueOutputBuffer(bilgi, if (son) 10_000L else 0L)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                iz = yazici.addTrack(c.outputFormat)
                yazici.start()
            } else if (o >= 0) {
                if (bilgi.size > 0 && bilgi.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    yazici.writeSampleData(iz, c.getOutputBuffer(o)!!, bilgi)
                }
                c.releaseOutputBuffer(o, false)
                if (bilgi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            } else if (o == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!son) return
                check(++bos < 1000) { "ses sıkıştırılamadı" }
            }
        }
    }

    fun ver(pcm: ShortArray, adet: Int, son: Boolean) {
        val c = kodlayici!!
        var yer = 0
        var bekleme = 0
        while (true) {
            iptal()
            val i = c.dequeueInputBuffer(10_000)
            if (i < 0) {
                check(++bekleme < 1000) { "ses sıkıştırılamadı" }
                bosalt(false)
                continue
            }
            val tampon = c.getInputBuffer(i)!!
            tampon.clear()
            val n = min(adet - yer, tampon.capacity() / (2 * kanal) * kanal)
            tampon.order(ByteOrder.nativeOrder()).asShortBuffer().put(pcm, yer, n)
            val zaman = verilen * 1_000_000L / hiz
            yer += n
            verilen += n / kanal
            c.queueInputBuffer(i, 0, n * 2, zaman, if (son) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
            bosalt(false)
            if (yer >= adet) break
        }
    }

    try {
        sesAkisi(ctx, uri, basUs, bitUs, iptal) { pcm, adet, h, k, konum ->
            if (kodlayici == null) {
                hiz = h
                kanal = k
                val bicim = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, hiz, kanal).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, SES_BIT)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
                }
                kodlayici = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                    configure(bicim, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    start()
                }
            }
            check(h == hiz && k == kanal) { "ses biçimi değişti" }
            ver(pcm, adet, false)
            ilerleme(((konum - basUs).toFloat() / (bitUs - basUs)).coerceIn(0f, 1f))
        }
        check(kodlayici != null) { "seçilen aralıkta ses yok" }
        ver(ShortArray(0), 0, true)
        bosalt(true)
        yazici.stop()
    } finally {
        kodlayici?.release()
        yazici.release()
    }
}

private fun goruntuYaz(
    dosya: File, analiz: Analiz, ayar: Ayar, arka: Bitmap,
    basMs: Long, bitMs: Long, iptal: () -> Unit, ilerleme: (Float) -> Unit
) {
    val bicim = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, ayar.oran.en, ayar.oran.boy).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BIT)
        setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
    }
    val kodlayici = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    var cizici: Cizici? = null
    var yazici: MediaMuxer? = null
    var yaziyor = false
    try {
        // Kodlayıcıdan tam hız istenir; desteklemeyen telefonda normal ayara dönülür
        try {
            bicim.setInteger(MediaFormat.KEY_OPERATING_RATE, 240)
            kodlayici.configure(bicim, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        } catch (e: Exception) {
            kodlayici.reset()
            bicim.setInteger(MediaFormat.KEY_OPERATING_RATE, FPS)
            kodlayici.configure(bicim, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }
        val yuzey = kodlayici.createInputSurface()
        kodlayici.start()
        val renkler = cubukRenkleri(ayar)
        cizici = Cizici(yuzey, arka, ayar.sayi * 14)
        val m = MediaMuxer(dosya.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        yazici = m
        val bilgi = MediaCodec.BufferInfo()
        var videoIzi = -1

        fun bosalt(son: Boolean) {
            var bos = 0
            while (true) {
                iptal()
                val o = kodlayici.dequeueOutputBuffer(bilgi, if (son) 10_000L else 0L)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    videoIzi = m.addTrack(kodlayici.outputFormat)
                    m.start()
                    yaziyor = true
                } else if (o >= 0) {
                    if (bilgi.size > 0 && bilgi.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        m.writeSampleData(videoIzi, kodlayici.getOutputBuffer(o)!!, bilgi)
                    }
                    kodlayici.releaseOutputBuffer(o, false)
                    if (bilgi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                } else if (o == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!son) return
                    check(++bos < 1000) { "video kodlanamadı" }
                }
            }
        }

        val duzen = duzenle(ayar)
        val seviye = FloatArray(ayar.sayi)
        val ilkKare = (basMs * FPS / 1000).toInt()
        val toplam = ((bitMs - basMs) * FPS / 1000).toInt().coerceAtLeast(1)
        for (k in 0 until toplam) {
            iptal()
            analiz.seviyeler(ilkKare + k, seviye)
            cizici.basla()
            cubukCiz(ayar, duzen, seviye, renkler) { l, t, r, b, renk -> cizici.ekle(l, t, r, b, renk, ayar.oran) }
            cizici.bitir(k * 1_000_000_000L / FPS)
            bosalt(false)
            if (k % FPS == 0) ilerleme(k.toFloat() / toplam)
        }
        kodlayici.signalEndOfInputStream()
        bosalt(true)
        m.stop()
        yaziyor = false
    } finally {
        if (yaziyor) runCatching { yazici?.stop() }
        yazici?.release()
        cizici?.birak()
        kodlayici.release()
    }
}

/** Sabit katman doku olarak bir kez yüklenir; her karede yalnızca çubuklar ekran kartıyla çizilir. */
private class Cizici(private val yuzey: android.view.Surface, arka: Bitmap, enFazla: Int) {
    private val ekran = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val baglam: EGLContext
    private val hedef: EGLSurface
    private val resimProgrami: Int
    private val renkProgrami: Int
    private val kose = dizi(16).apply {
        put(floatArrayOf(-1f, -1f, 0f, 1f, 1f, -1f, 1f, 1f, -1f, 1f, 0f, 0f, 1f, 1f, 1f, 0f))
    }
    /** Dikdörtgen başına 6 köşe, köşe başına x, y, r, g, b, a. */
    private val cubuklar = dizi(enFazla * 36)

    private fun dizi(n: Int): FloatBuffer =
        ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    init {
        val surum = IntArray(2)
        check(EGL14.eglInitialize(ekran, surum, 0, surum, 1)) { "ekran kartı açılamadı" }
        val istek = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            0x3142 /* EGL_RECORDABLE_ANDROID */, 1, EGL14.EGL_NONE
        )
        val secenek = arrayOfNulls<EGLConfig>(1)
        val adet = IntArray(1)
        check(EGL14.eglChooseConfig(ekran, istek, 0, secenek, 0, 1, adet, 0) && adet[0] > 0)
        baglam = EGL14.eglCreateContext(
            ekran, secenek[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        hedef = EGL14.eglCreateWindowSurface(ekran, secenek[0], yuzey, intArrayOf(EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(ekran, hedef, hedef, baglam))

        resimProgrami = program(
            "attribute vec2 p; attribute vec2 t; varying vec2 v; void main(){ v=t; gl_Position=vec4(p,0.0,1.0); }",
            "precision mediump float; varying vec2 v; uniform sampler2D s; void main(){ gl_FragColor=texture2D(s,v); }"
        )
        renkProgrami = program(
            "attribute vec2 p; attribute vec4 c; varying vec4 v; void main(){ v=c; gl_Position=vec4(p,0.0,1.0); }",
            "precision mediump float; varying vec4 v; void main(){ gl_FragColor=v; }"
        )
        val doku = IntArray(1)
        GLES20.glGenTextures(1, doku, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, doku[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, arka, 0)
        GLES20.glViewport(0, 0, arka.width, arka.height)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    private fun program(koseKodu: String, renkKodu: String): Int {
        val p = GLES20.glCreateProgram()
        for ((tur, kod) in listOf(GLES20.GL_VERTEX_SHADER to koseKodu, GLES20.GL_FRAGMENT_SHADER to renkKodu)) {
            val g = GLES20.glCreateShader(tur)
            GLES20.glShaderSource(g, kod)
            GLES20.glCompileShader(g)
            GLES20.glAttachShader(p, g)
        }
        GLES20.glLinkProgram(p)
        return p
    }

    private fun bagla(program: Int, ad: String, boyut: Int, veri: FloatBuffer, kayma: Int, adim: Int): Int {
        val yer = GLES20.glGetAttribLocation(program, ad)
        veri.position(kayma)
        GLES20.glVertexAttribPointer(yer, boyut, GLES20.GL_FLOAT, false, adim * 4, veri)
        GLES20.glEnableVertexAttribArray(yer)
        return yer
    }

    fun basla() {
        cubuklar.clear()
    }

    fun ekle(l: Float, t: Float, r: Float, b: Float, renk: Int, oran: Oran) {
        val x0 = l / oran.en * 2 - 1
        val x1 = r / oran.en * 2 - 1
        val y0 = 1 - t / oran.boy * 2
        val y1 = 1 - b / oran.boy * 2
        val cr = (renk shr 16 and 255) / 255f
        val cg = (renk shr 8 and 255) / 255f
        val cb = (renk and 255) / 255f
        val ca = (renk ushr 24) / 255f
        fun nokta(x: Float, y: Float) {
            cubuklar.put(x).put(y).put(cr).put(cg).put(cb).put(ca)
        }
        nokta(x0, y0); nokta(x1, y0); nokta(x0, y1)
        nokta(x1, y0); nokta(x1, y1); nokta(x0, y1)
    }

    fun bitir(zamanNs: Long) {
        val adet = cubuklar.position() / 6

        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUseProgram(resimProgrami)
        val p = bagla(resimProgrami, "p", 2, kose, 0, 4)
        val t = bagla(resimProgrami, "t", 2, kose, 2, 4)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(p)
        GLES20.glDisableVertexAttribArray(t)

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glUseProgram(renkProgrami)
        val q = bagla(renkProgrami, "p", 2, cubuklar, 0, 6)
        val c = bagla(renkProgrami, "c", 4, cubuklar, 2, 6)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, adet)
        GLES20.glDisableVertexAttribArray(q)
        GLES20.glDisableVertexAttribArray(c)

        EGLExt.eglPresentationTimeANDROID(ekran, hedef, zamanNs)
        check(EGL14.eglSwapBuffers(ekran, hedef)) { "kare yazılamadı" }
    }

    fun birak() {
        EGL14.eglMakeCurrent(ekran, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(ekran, hedef)
        EGL14.eglDestroyContext(ekran, baglam)
        EGL14.eglReleaseThread()
        yuzey.release()
    }
}

private fun galeriyeKoy(ctx: Context, dosya: File, ad: String, iptal: () -> Unit) {
    iptal()
    val temiz = ad.replace(Regex("[\\\\/:*?\"<>|]"), " ").take(60).trim()
    val deger = ContentValues().apply {
        put(MediaStore.Video.Media.DISPLAY_NAME, "${temiz}_video_${System.currentTimeMillis() / 1000}.mp4")
        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES)
        put(MediaStore.Video.Media.IS_PENDING, 1)
    }
    val cozucu = ctx.contentResolver
    val uri = cozucu.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, deger) ?: error("kayıt açılamadı")
    try {
        cozucu.openOutputStream(uri)!!.use { cikis ->
            dosya.inputStream().use { giris ->
                val tampon = ByteArray(256 * 1024)
                while (true) {
                    iptal()
                    val n = giris.read(tampon)
                    if (n < 0) break
                    cikis.write(tampon, 0, n)
                }
            }
        }
        cozucu.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
    } catch (e: Exception) {
        cozucu.delete(uri, null, null)
        throw e
    }
}
