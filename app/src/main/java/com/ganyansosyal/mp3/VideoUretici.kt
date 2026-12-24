package com.ganyansosyal.mp3

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.media.*
import android.net.Uri
import android.opengl.*
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

const val VG = 720
const val VY = 1280
private const val KARE = 30
const val BANT = 32

/** Çubuk dikdörtgenleri (sol, üst, sağ, alt). Önizleme ve video aynı hesabı kullanır. */
fun cubuklar(d: FloatArray, stil: Int): List<IntArray> {
    val liste = ArrayList<IntArray>(BANT * 8)
    val adim = (VG - 64) / BANT
    for (i in 0 until BANT) {
        val x = 32 + i * adim
        val sag = x + adim - 6
        val h = 8 + (d[i] * 300).toInt()
        when (stil) {
            0 -> liste.add(intArrayOf(x, 1100 - h, sag, 1100))          // Çubuk
            1 -> liste.add(intArrayOf(x, 940 - h / 2, sag, 940 + h / 2)) // Ayna
            else -> for (k in 0..(h / 22)) {                              // Blok
                liste.add(intArrayOf(x, 1100 - k * 22 - 14, sag, 1100 - k * 22))
            }
        }
    }
    return liste
}

/** Fotoğrafı (yoksa renk geçişini) videoya sığdırır, üstüne şarkı adını yazar. */
fun arkaPlan(foto: Bitmap?, ton: Int, baslik: String): Bitmap {
    val b = Bitmap.createBitmap(VG, VY, Bitmap.Config.ARGB_8888)
    val c = Canvas(b)
    val boya = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    if (foto != null) {
        val olcek = max(VG.toFloat() / foto.width, VY.toFloat() / foto.height)
        val g = foto.width * olcek
        val y = foto.height * olcek
        c.drawBitmap(foto, null, RectF((VG - g) / 2, (VY - y) / 2, (VG + g) / 2, (VY + y) / 2), boya)
        c.drawColor(0x55000000)
    } else {
        boya.shader = LinearGradient(0f, 0f, 0f, VY.toFloat(), ton, android.graphics.Color.BLACK, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, VG.toFloat(), VY.toFloat(), boya)
        boya.shader = null
    }
    boya.color = android.graphics.Color.WHITE
    boya.textSize = 40f
    boya.textAlign = Paint.Align.CENTER
    boya.typeface = Typeface.DEFAULT_BOLD
    boya.setShadowLayer(8f, 0f, 2f, android.graphics.Color.BLACK)
    var ad = baslik
    while (ad.length > 4 && boya.measureText(ad) > VG - 80) ad = ad.dropLast(2).trimEnd() + "…"
    c.drawText(ad, VG / 2f, 1190f, boya)
    return b
}

/** Video hazırlama işi. Yalnızca "Oluştur" denince ayrı bir iş parçacığında çalışır. */
object VideoYapDurum {
    var acik by mutableStateOf<Sarki?>(null)
    var calisiyor by mutableStateOf(false)
        private set
    var yuzde by mutableIntStateOf(0)
        private set
    var bitenSayisi by mutableIntStateOf(0)
        private set
    @Volatile private var iptalEdildi = false

    fun iptal() { iptalEdildi = true }

    fun basla(ctx: Context, uri: Uri, ad: String, arka: Bitmap, renk: Int, stil: Int, basMs: Long, sureMs: Long) {
        if (calisiyor) return
        calisiyor = true
        yuzde = 0
        iptalEdildi = false
        val uyg = ctx.applicationContext
        Thread {
            val gecici = File(uyg.cacheDir, "video_yap.mp4")
            val sonuc = runCatching {
                val ses = sesCoz(uyg, uri, basMs * 1000, sureMs * 1000)
                uret(gecici, ses, arka, renk, stil)
                kaydet(uyg, gecici, ad)
            }
            gecici.delete()
            Handler(Looper.getMainLooper()).post {
                calisiyor = false
                val mesaj = when {
                    iptalEdildi -> null
                    sonuc.isSuccess -> "Video hazır: Videolar sekmesinde"
                    else -> "Video oluşturulamadı: " + sonuc.exceptionOrNull()?.message
                }
                if (sonuc.isSuccess) bitenSayisi++
                if (mesaj != null) Toast.makeText(uyg, mesaj, Toast.LENGTH_LONG).show()
            }
        }.apply { priority = Thread.NORM_PRIORITY - 1 }.start()
    }

    private fun kontrol() { check(!iptalEdildi) { "iptal" } }

    private class Ses(val pcm: ShortArray, val boy: Int, val hiz: Int, val kanal: Int)

    /** Seçilen kesiti PCM olarak açar (en fazla 2 kanal, 48 kHz). */
    private fun sesCoz(ctx: Context, uri: Uri, basUs: Long, sureUs: Long): Ses {
        val oku = MediaExtractor()
        var cozucu: MediaCodec? = null
        try {
            oku.setDataSource(ctx, uri, null)
            val iz = (0 until oku.trackCount).first {
                oku.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/")
            }
            val bicim = oku.getTrackFormat(iz)
            oku.selectTrack(iz)
            oku.seekTo(basUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val c = MediaCodec.createDecoderByType(bicim.getString(MediaFormat.KEY_MIME)!!)
            cozucu = c
            c.configure(bicim, null, null, 0)
            c.start()
            val bilgi = MediaCodec.BufferInfo()
            var pcm = ShortArray(0)
            var boy = 0
            var hiz = 0
            var kanal = 0
            var atla = 1
            var sayac = 0
            var ondalik = false
            var girisBitti = false
            var bos = 0
            while (true) {
                kontrol()
                if (!girisBitti) {
                    val i = c.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val n = oku.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (n < 0) {
                            c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            girisBitti = true
                        } else {
                            c.queueInputBuffer(i, 0, n, oku.sampleTime, 0)
                            oku.advance()
                        }
                    }
                }
                val o = c.dequeueOutputBuffer(bilgi, 10_000)
                if (o < 0) {
                    check(++bos < 1000) { "ses açılamadı" }
                    continue
                }
                bos = 0
                if (hiz == 0) {
                    val f = c.outputFormat
                    val asilHiz = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    kanal = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    ondalik = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    atla = (asilHiz + 47999) / 48000
                    hiz = asilHiz / atla
                    pcm = ShortArray((sureUs * hiz / 1_000_000).toInt() * min(kanal, 2))
                }
                val veri = c.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                veri.position(bilgi.offset)
                val bayt = if (ondalik) 4 else 2
                val kareSayisi = bilgi.size / (bayt * kanal)
                for (k in 0 until kareSayisi) {
                    val t = bilgi.presentationTimeUs + k * 1_000_000L / (hiz * atla)
                    val al = t >= basUs && sayac++ % atla == 0
                    for (n in 0 until kanal) {
                        val deger = if (ondalik) (veri.float.coerceIn(-1f, 1f) * 32767).toInt().toShort() else veri.short
                        if (al && n < 2 && boy < pcm.size) pcm[boy++] = deger
                    }
                }
                c.releaseOutputBuffer(o, false)
                if (boy >= pcm.size || bilgi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            check(boy > 0) { "ses boş" }
            return Ses(pcm, boy, hiz, min(kanal, 2))
        } finally {
            cozucu?.release()
            oku.release()
        }
    }

    private class Parca(val veri: ByteArray, val zaman: Long, val bayrak: Int)

    private fun sesSikistir(ses: Ses): Pair<MediaFormat, List<Parca>> {
        val bicim = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, ses.hiz, ses.kanal).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            c.configure(bicim, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            c.start()
            val bilgi = MediaCodec.BufferInfo()
            val parcalar = ArrayList<Parca>()
            var cikis: MediaFormat? = null
            var yer = 0
            var girisBitti = false
            var bos = 0
            while (true) {
                kontrol()
                if (!girisBitti) {
                    val i = c.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val tampon = c.getInputBuffer(i)!!
                        tampon.clear()
                        val n = min(ses.boy - yer, tampon.capacity() / (2 * ses.kanal) * ses.kanal)
                        tampon.order(ByteOrder.nativeOrder()).asShortBuffer().put(ses.pcm, yer, n)
                        val zaman = (yer / ses.kanal) * 1_000_000L / ses.hiz
                        yer += n
                        girisBitti = n == 0
                        c.queueInputBuffer(i, 0, n * 2, zaman, if (girisBitti) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    }
                }
                val o = c.dequeueOutputBuffer(bilgi, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) cikis = c.outputFormat
                if (o < 0) {
                    check(++bos < 1000) { "ses sıkıştırılamadı" }
                    continue
                }
                bos = 0
                if (bilgi.size > 0 && bilgi.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    val tampon = c.getOutputBuffer(o)!!
                    tampon.position(bilgi.offset)
                    val veri = ByteArray(bilgi.size)
                    tampon.get(veri)
                    parcalar.add(Parca(veri, bilgi.presentationTimeUs, bilgi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv()))
                }
                c.releaseOutputBuffer(o, false)
                if (bilgi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            return cikis!! to parcalar
        } finally {
            c.release()
        }
    }

    /** Her video karesi için BANT adet ses şiddeti (0..1). */
    private fun spektrum(ses: Ses): Array<FloatArray> {
        val n = 1024
        val toplam = ses.boy / ses.kanal
        val kareler = max(1, (toplam.toLong() * KARE / ses.hiz).toInt())
        val re = FloatArray(n)
        val im = FloatArray(n)
        val pencere = FloatArray(n) { (0.5 - 0.5 * cos(2 * PI * it / (n - 1))).toFloat() }
        val sinirlar = IntArray(BANT + 1) {
            (60.0 * (14000.0 / 60.0).pow(it.toDouble() / BANT) * n / ses.hiz).toInt().coerceIn(1, n / 2 - 1)
        }
        val db = Array(kareler) { k ->
            kontrol()
            val bas = (k.toLong() * ses.hiz / KARE).toInt() - n / 2
            for (i in 0 until n) {
                val s = bas + i
                re[i] = if (s in 0 until toplam) ses.pcm[s * ses.kanal] * pencere[i] else 0f
                im[i] = 0f
            }
            fft(re, im)
            FloatArray(BANT) { b ->
                var en = 0f
                for (i in sinirlar[b]..max(sinirlar[b], sinirlar[b + 1] - 1)) en = max(en, re[i] * re[i] + im[i] * im[i])
                10f * log10(en + 1f)
            }
        }
        var tepe = 1f
        for (kare in db) for (v in kare) tepe = max(tepe, v)
        var onceki = FloatArray(BANT)
        return Array(kareler) { k ->
            val eski = onceki
            FloatArray(BANT) { b -> max(((db[k][b] - tepe + 45f) / 45f).coerceIn(0f, 1f), eski[b] * 0.82f) }
                .also { onceki = it }
        }
    }

    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j or bit
            if (i < j) {
                re[i] = re[j].also { re[j] = re[i] }
                im[i] = im[j].also { im[j] = im[i] }
            }
        }
        var boy = 2
        while (boy <= n) {
            val aci = -2 * PI / boy
            for (k in 0 until boy / 2) {
                val wr = cos(aci * k).toFloat()
                val wi = sin(aci * k).toFloat()
                var i = k
                while (i < n) {
                    val e = i + boy / 2
                    val tr = re[e] * wr - im[e] * wi
                    val ti = re[e] * wi + im[e] * wr
                    re[e] = re[i] - tr; im[e] = im[i] - ti
                    re[i] += tr; im[i] += ti
                    i += boy
                }
            }
            boy = boy shl 1
        }
    }

    /** Kareleri ekran kartıyla çizer, donanım kodlayıcısıyla MP4 yapar. */
    private fun uret(dosya: File, ses: Ses, arka: Bitmap, renk: Int, stil: Int) {
        val (sesBicimi, sesParcalari) = sesSikistir(ses)
        val kareler = spektrum(ses)
        val bicim = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, VG, VY).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, KARE)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val kodlayici = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var cizici: Cizici? = null
        var yazici: MediaMuxer? = null
        var yaziyor = false
        try {
            kodlayici.configure(bicim, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val yuzey = kodlayici.createInputSurface()
            kodlayici.start()
            cizici = Cizici(yuzey, arka)
            val m = MediaMuxer(dosya.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            yazici = m
            val bilgi = MediaCodec.BufferInfo()
            var videoIzi = -1

            fun bosalt(son: Boolean) {
                var bos = 0
                while (true) {
                    val o = kodlayici.dequeueOutputBuffer(bilgi, if (son) 10_000L else 0L)
                    if (o == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (!son) return
                        kontrol()
                        check(++bos < 1000) { "video kodlanamadı" }
                    } else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        videoIzi = m.addTrack(kodlayici.outputFormat)
                        val sesIzi = m.addTrack(sesBicimi)
                        m.start()
                        yaziyor = true
                        val sesBilgi = MediaCodec.BufferInfo()
                        for (p in sesParcalari) {
                            sesBilgi.set(0, p.veri.size, p.zaman, p.bayrak)
                            m.writeSampleData(sesIzi, ByteBuffer.wrap(p.veri), sesBilgi)
                        }
                    } else if (o >= 0) {
                        if (bilgi.size > 0 && bilgi.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            m.writeSampleData(videoIzi, kodlayici.getOutputBuffer(o)!!, bilgi)
                        }
                        kodlayici.releaseOutputBuffer(o, false)
                        if (bilgi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }

            for (k in kareler.indices) {
                kontrol()
                cizici.ciz(cubuklar(kareler[k], stil), renk, k * 1_000_000_000L / KARE)
                bosalt(false)
                val y = k * 100 / kareler.size
                if (y != yuzde) yuzde = y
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

    private class Cizici(private val yuzey: android.view.Surface, arka: Bitmap) {
        private val ekran = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        private val baglam: EGLContext
        private val hedef: EGLSurface

        init {
            val surum = IntArray(2)
            check(EGL14.eglInitialize(ekran, surum, 0, surum, 1))
            val ayar = intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                0x3142 /* EGL_RECORDABLE_ANDROID */, 1, EGL14.EGL_NONE
            )
            val secenek = arrayOfNulls<EGLConfig>(1)
            val adet = IntArray(1)
            check(EGL14.eglChooseConfig(ekran, ayar, 0, secenek, 0, 1, adet, 0) && adet[0] > 0)
            baglam = EGL14.eglCreateContext(ekran, secenek[0], EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            hedef = EGL14.eglCreateWindowSurface(ekran, secenek[0], yuzey, intArrayOf(EGL14.EGL_NONE), 0)
            check(EGL14.eglMakeCurrent(ekran, hedef, hedef, baglam))

            fun golgelendirici(tur: Int, kod: String) = GLES20.glCreateShader(tur).also {
                GLES20.glShaderSource(it, kod)
                GLES20.glCompileShader(it)
            }
            val program = GLES20.glCreateProgram()
            GLES20.glAttachShader(program, golgelendirici(GLES20.GL_VERTEX_SHADER,
                "attribute vec2 p; attribute vec2 t; varying vec2 v; void main(){ v=t; gl_Position=vec4(p,0.0,1.0); }"))
            GLES20.glAttachShader(program, golgelendirici(GLES20.GL_FRAGMENT_SHADER,
                "precision mediump float; varying vec2 v; uniform sampler2D s; void main(){ gl_FragColor=texture2D(s,v); }"))
            GLES20.glLinkProgram(program)
            GLES20.glUseProgram(program)

            fun dizi(vararg d: Float) = ByteBuffer.allocateDirect(d.size * 4).order(ByteOrder.nativeOrder())
                .asFloatBuffer().apply { put(d); position(0) }
            val p = GLES20.glGetAttribLocation(program, "p")
            val t = GLES20.glGetAttribLocation(program, "t")
            GLES20.glVertexAttribPointer(p, 2, GLES20.GL_FLOAT, false, 0, dizi(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            GLES20.glVertexAttribPointer(t, 2, GLES20.GL_FLOAT, false, 0, dizi(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f))
            GLES20.glEnableVertexAttribArray(p)
            GLES20.glEnableVertexAttribArray(t)

            val doku = IntArray(1)
            GLES20.glGenTextures(1, doku, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, doku[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, arka, 0)
            GLES20.glViewport(0, 0, VG, VY)
        }

        fun ciz(dikdortgenler: List<IntArray>, renk: Int, zamanNs: Long) {
            GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
            GLES20.glClearColor(
                android.graphics.Color.red(renk) / 255f, android.graphics.Color.green(renk) / 255f,
                android.graphics.Color.blue(renk) / 255f, 1f
            )
            for (d in dikdortgenler) {
                GLES20.glScissor(d[0], VY - d[3], d[2] - d[0], d[3] - d[1])
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            }
            EGLExt.eglPresentationTimeANDROID(ekran, hedef, zamanNs)
            EGL14.eglSwapBuffers(ekran, hedef)
        }

        fun birak() {
            EGL14.eglMakeCurrent(ekran, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(ekran, hedef)
            EGL14.eglDestroyContext(ekran, baglam)
            EGL14.eglReleaseThread()
            yuzey.release()
        }
    }

    private fun kaydet(ctx: Context, dosya: File, ad: String) {
        kontrol()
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
            cozucu.openOutputStream(uri)!!.use { cikis -> dosya.inputStream().use { it.copyTo(cikis) } }
            cozucu.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            cozucu.delete(uri, null, null)
            throw e
        }
    }
}
