package com.ganyansosyal.mp3

import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.Equalizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/** Sistem ekolayzeri. Bant değerleri -1..1 arasında oran olarak tutulur, cihazın dB aralığına çevrilir. */
object Ekolayzer {
    class OnAyar(val id: String, val ad: Int, val deger: List<Float>)

    val populer = listOf(
        OnAyar("duz", R.string.eko_duz, listOf(0f, 0f, 0f, 0f, 0f)),
        OnAyar("normal", R.string.eko_normal, listOf(0.2f, 0.1f, 0f, 0.1f, 0.2f)),
        OnAyar("vokal", R.string.eko_vokal, listOf(-0.3f, 0f, 0.4f, 0.3f, 0f)),
        OnAyar("bas_tiz", R.string.eko_bas_tiz, listOf(0.6f, 0.3f, -0.2f, 0.3f, 0.6f)),
        OnAyar("parlak", R.string.eko_parlak, listOf(-0.3f, -0.1f, 0.1f, 0.4f, 0.6f)),
        OnAyar("bas", R.string.eko_bas, listOf(0.7f, 0.5f, 0f, 0f, 0f)),
        OnAyar("gelenek", R.string.eko_gelenek, listOf(0.3f, 0.2f, 0.1f, 0.2f, 0.3f))
    )
    val turler = listOf(
        OnAyar("pop", R.string.eko_pop, listOf(-0.2f, 0.2f, 0.4f, 0.2f, -0.2f)),
        OnAyar("kaya", R.string.eko_kaya, listOf(0.5f, 0.3f, -0.2f, 0.3f, 0.5f)),
        OnAyar("hiphop", R.string.eko_hiphop, listOf(0.5f, 0.3f, 0f, 0.1f, 0.3f)),
        OnAyar("dans", R.string.eko_dans, listOf(0.6f, 0.3f, 0f, 0.2f, 0.4f)),
        OnAyar("caz", R.string.eko_caz, listOf(0.3f, 0.1f, -0.2f, 0.2f, 0.4f)),
        OnAyar("elektronik", R.string.eko_elektronik, listOf(0.5f, 0.3f, -0.1f, 0.3f, 0.5f)),
        OnAyar("agirmetal", R.string.eko_agirmetal, listOf(0.4f, 0.1f, 0.3f, 0.2f, -0.1f)),
        OnAyar("halk", R.string.eko_halk, listOf(0.2f, 0f, 0.2f, 0.3f, 0.1f)),
        OnAyar("klasik", R.string.eko_klasik, listOf(0.4f, 0.2f, -0.1f, 0.3f, 0.4f)),
        OnAyar("gospel", R.string.eko_gospel, listOf(0.2f, 0.1f, 0.4f, 0.4f, 0.2f)),
        OnAyar("latin", R.string.eko_latin, listOf(0.3f, 0.1f, 0.2f, 0.4f, 0.3f)),
        OnAyar("maviler", R.string.eko_maviler, listOf(0.2f, 0.3f, 0.1f, 0.2f, 0.1f))
    )
    val ton = listOf(
        OnAyar("canli", R.string.eko_canli, listOf(-0.2f, 0.1f, 0.3f, 0.4f, 0.3f)),
        OnAyar("yumusak", R.string.eko_yumusak, listOf(0.2f, 0.1f, 0f, -0.2f, -0.4f)),
        OnAyar("podcast", R.string.eko_podcast, listOf(-0.4f, -0.1f, 0.4f, 0.3f, -0.2f))
    )
    val hepsi = populer + turler + ton

    // Son kullanılan ön ayarlar (en yeni başta, en çok 5)
    var son by mutableStateOf(listOf<String>())
        private set

    var acik by mutableStateOf(false)
        private set
    var secili by mutableStateOf("duz") // boşsa elle ayarlanmış
        private set
    var bantlar by mutableStateOf(List(5) { 0f })
        private set
    var frekans by mutableStateOf(listOf(60000, 230000, 910000, 3600000, 14000000)) // miliHertz
        private set
    var enFazlaMb by mutableIntStateOf(1500)
        private set

    private var enAzMb = -1500
    private var efekt: Equalizer? = null
    private var videoEfekt: Equalizer? = null
    private var sonOturum = 0
    private var prefs: SharedPreferences? = null

    fun yukle(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("ekolayzer", Context.MODE_PRIVATE)
        prefs = p
        acik = p.getBoolean("acik", false)
        secili = p.getString("secili", "duz") ?: "duz"
        son = p.getString("son", "")?.split(",")?.filter { id -> id.isNotEmpty() && hepsi.any { it.id == id } } ?: emptyList()
        val kayitli = p.getString("bantlar", "")?.split(",")?.mapNotNull { it.toFloatOrNull() } ?: emptyList()
        bantlar = if (kayitli.isNotEmpty()) kayitli else uydur(hepsi.first { it.id == "duz" }.deger, 5)
    }

    /** Aynı oturuma yeniden bağlanır (bazı cihazlarda efekt, ses hattı oluşunca bağlanmazsa diye). */
    @Synchronized
    fun yenile() {
        if (sonOturum > 0) bagla(sonOturum)
    }

    @Synchronized
    fun bagla(oturumId: Int) {
        efekt?.release()
        efekt = null
        sonOturum = oturumId
        if (oturumId <= 0) return
        efekt = try {
            val e = Equalizer(0, oturumId)
            val n = e.numberOfBands.toInt()
            val aralik = e.bandLevelRange
            enAzMb = aralik[0].toInt()
            enFazlaMb = aralik[1].toInt()
            frekans = List(n) { e.getCenterFreq(it.toShort()) }
            if (bantlar.size != n) {
                val hazir = hepsi.firstOrNull { it.id == secili }
                bantlar = uydur(hazir?.deger ?: bantlar, n)
            }
            uygula(e)
            e
        } catch (x: Exception) {
            null
        }
    }

    @Synchronized
    fun birak() {
        efekt?.release()
        efekt = null
        sonOturum = 0
    }

    /** Video oynatıcısının ses oturumuna ayrı bir ekolayzer bağlar. */
    @Synchronized
    fun baglaVideo(oturumId: Int) {
        videoEfekt?.release()
        videoEfekt = null
        if (oturumId <= 0) return
        videoEfekt = try {
            val e = Equalizer(0, oturumId)
            if (e.numberOfBands.toInt() == bantlar.size) uygula(e)
            else {
                for (i in 0 until e.numberOfBands.toInt()) {
                    val oran = bantlar.getOrElse(i * bantlar.size / e.numberOfBands) { 0f }
                    e.setBandLevel(i.toShort(), mb(oran).toShort())
                }
                e.enabled = acik
            }
            e
        } catch (x: Exception) {
            null
        }
    }

    @Synchronized
    fun birakVideo() {
        videoEfekt?.release()
        videoEfekt = null
    }

    private fun hepsineUygula() {
        efekt?.let { uygula(it) }
        videoEfekt?.let { if (it.numberOfBands.toInt() == bantlar.size) uygula(it) }
    }

    fun acikDegistir() {
        acik = !acik
        efekt?.let { try { it.enabled = acik } catch (x: Exception) { } }
        videoEfekt?.let { try { it.enabled = acik } catch (x: Exception) { } }
        kaydet()
    }

    fun onAyarSec(id: String) {
        val p = hepsi.firstOrNull { it.id == id } ?: return
        secili = id
        son = (listOf(id) + son).distinct().take(5)
        bantlar = uydur(p.deger, bantlar.size)
        hepsineUygula()
        kaydet()
    }

    /** Ön ayar penceresinde vazgeçilirse önceki ayara döner. */
    fun geriYukle(id: String, eskiBantlar: List<Float>) {
        secili = id
        bantlar = eskiBantlar
        hepsineUygula()
        kaydet()
    }

    fun bantAyarla(i: Int, oran: Float) {
        if (i !in bantlar.indices) return
        val yeni = bantlar.toMutableList()
        yeni[i] = oran.coerceIn(-1f, 1f)
        bantlar = yeni
        secili = ""
        efekt?.let { try { it.setBandLevel(i.toShort(), mb(yeni[i]).toShort()) } catch (x: Exception) { } }
        videoEfekt?.let { try { if (i < it.numberOfBands) it.setBandLevel(i.toShort(), mb(yeni[i]).toShort()) } catch (x: Exception) { } }
    }

    fun kaydet() {
        prefs?.edit()
            ?.putBoolean("acik", acik)
            ?.putString("secili", secili)
            ?.putString("son", son.joinToString(","))
            ?.putString("bantlar", bantlar.joinToString(","))
            ?.apply()
    }

    fun db(oran: Float): Int = (oran * (if (oran >= 0) enFazlaMb else -enAzMb) / 100f).roundToInt()

    private fun mb(oran: Float): Int = (oran * (if (oran >= 0) enFazlaMb else -enAzMb)).roundToInt()

    private fun uygula(e: Equalizer) {
        try {
            for (i in bantlar.indices) e.setBandLevel(i.toShort(), mb(bantlar[i]).toShort())
            e.enabled = acik
        } catch (x: Exception) {
        }
    }

    /** Herhangi bir uzunluktaki listeyi n banda doğrusal olarak yayar. */
    private fun uydur(kaynak: List<Float>, n: Int): List<Float> {
        if (kaynak.size == n) return kaynak
        if (n <= 1 || kaynak.size <= 1) return List(n) { kaynak.firstOrNull() ?: 0f }
        return List(n) { i ->
            val konum = i * (kaynak.size - 1).toFloat() / (n - 1)
            val alt = konum.toInt().coerceAtMost(kaynak.size - 2)
            val kesir = konum - alt
            kaynak[alt] * (1 - kesir) + kaynak[alt + 1] * kesir
        }
    }
}
