package com.ganyansosyal.mp3

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/** Yazılım ekolayzeri (EkoIslemci ile doğrudan ses verisine uygulanır, cihaz/üretici efektine bağlı değildir). Bant değerleri -1..1 arasında oran olarak tutulur, cihazın dB aralığına çevrilir. */
object Ekolayzer {
    class OnAyar(val id: String, val ad: Int, val deger: List<Float>)

    val populer = listOf(
        OnAyar("duz", R.string.eko_duz, listOf(0f, 0f, 0f, 0f, 0f)),
        OnAyar("normal", R.string.eko_normal, listOf(0.2f, 0.1f, 0f, 0.1f, 0.2f)),
        OnAyar("vokal", R.string.eko_vokal, listOf(-0.8f, -0.4f, 0.7f, 0.9f, -0.2f)),
        OnAyar("bas_tiz", R.string.eko_bas_tiz, listOf(1f, 0.5f, -0.5f, 0.6f, 1f)),
        OnAyar("parlak", R.string.eko_parlak, listOf(-0.6f, -0.4f, 0.2f, 0.9f, 1f)),
        OnAyar("bas", R.string.eko_bas, listOf(1f, 0.9f, 0.2f, -0.3f, -0.5f)),
        OnAyar("gelenek", R.string.eko_gelenek, listOf(0.7f, 0.5f, -0.2f, 0.2f, 0.4f))
    )
    val turler = listOf(
        OnAyar("pop", R.string.eko_pop, listOf(-0.5f, 0.4f, 0.9f, 0.6f, -0.3f)),
        OnAyar("kaya", R.string.eko_kaya, listOf(0.8f, 0.4f, -0.7f, 0.7f, 0.8f)),
        OnAyar("hiphop", R.string.eko_hiphop, listOf(1f, 0.7f, -0.2f, -0.5f, 0.1f)),
        OnAyar("dans", R.string.eko_dans, listOf(0.7f, -0.3f, -0.6f, 0.5f, 0.9f)),
        OnAyar("caz", R.string.eko_caz, listOf(0.2f, 0.8f, 0.3f, -0.5f, 0.5f)),
        OnAyar("elektronik", R.string.eko_elektronik, listOf(1f, -0.2f, -0.8f, 0.3f, 1f)),
        OnAyar("agirmetal", R.string.eko_agirmetal, listOf(0.6f, -0.3f, -1f, 0.8f, 0.6f)),
        OnAyar("halk", R.string.eko_halk, listOf(-0.6f, 0.5f, 0.9f, 0.7f, 0.0f)),
        OnAyar("klasik", R.string.eko_klasik, listOf(0.3f, 0.0f, -0.3f, 0.4f, 0.8f)),
        OnAyar("gospel", R.string.eko_gospel, listOf(0.0f, 0.5f, 1f, 0.7f, 0.3f)),
        OnAyar("latin", R.string.eko_latin, listOf(0.6f, -0.1f, 0.4f, 0.9f, 0.7f)),
        OnAyar("maviler", R.string.eko_maviler, listOf(0.4f, 0.9f, 0.5f, -0.4f, -0.7f))
    )
    val ton = listOf(
        OnAyar("canli", R.string.eko_canli, listOf(-0.2f, 0.2f, 0.5f, 0.9f, 0.8f)),
        OnAyar("yumusak", R.string.eko_yumusak, listOf(0.6f, 0.4f, 0f, -0.7f, -1f)),
        OnAyar("podcast", R.string.eko_podcast, listOf(-1f, -0.4f, 0.7f, 0.7f, -0.5f))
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

    /** Bant merkez frekansları, miliHertz (ekranda gösterim için). */
    val frekans = listOf(60000, 230000, 910000, 3600000, 14000000)
    val enFazlaMb = 1500 // +15 dB
    private val enAzMb = -1500

    /** Ses iş parçacığının okuduğu anlık değerler (dB). */
    @Volatile var kazancDb: FloatArray = FloatArray(5)
        private set
    @Volatile var etkin: Boolean = false
        private set
    @Volatile var surum: Int = 0
        private set

    // Teşhis: ses işlemcisi gerçekten çalışıyor mu?
    @Volatile var islenenBlok: Long = 0L
    @Volatile var formatBilgi: String = "bağlanmadı"
    @Volatile var sonDegisimBlok: Long = 0L

    private var prefs: SharedPreferences? = null

    fun yukle(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("ekolayzer", Context.MODE_PRIVATE)
        prefs = p
        acik = p.getBoolean("acik", false)
        secili = p.getString("secili", "duz") ?: "duz"
        son = p.getString("son", "")?.split(",")?.filter { id -> id.isNotEmpty() && hepsi.any { it.id == id } } ?: emptyList()
        val kayitli = p.getString("bantlar", "")?.split(",")?.mapNotNull { it.toFloatOrNull() } ?: emptyList()
        bantlar = if (kayitli.isNotEmpty()) uydur(kayitli, 5) else uydur(hepsi.first { it.id == "duz" }.deger, 5)
        guncelle()
    }

    /** Eski sistem efekti çağrıları için boş bırakıldı; artık oturuma bağlanmaya gerek yok. */
    fun bagla(oturumId: Int) {}
    fun baglaVideo(oturumId: Int) {}
    fun birakVideo() {}
    fun birak() {}

    private fun guncelle() {
        kazancDb = FloatArray(5) { i -> bantlar.getOrElse(i) { 0f } * (if (bantlar.getOrElse(i) { 0f } >= 0) enFazlaMb else -enAzMb) / 100f }
        etkin = acik
        surum++
    }

    fun acikDegistir() {
        acik = !acik
        guncelle()
        kaydet()
    }

    fun onAyarSec(id: String) {
        val p = hepsi.firstOrNull { it.id == id } ?: return
        secili = id
        son = (listOf(id) + son).distinct().take(5)
        bantlar = uydur(p.deger, bantlar.size)
        guncelle()
        kaydet()
    }

    /** Ön ayar penceresinde vazgeçilirse önceki ayara döner. */
    fun geriYukle(id: String, eskiBantlar: List<Float>) {
        secili = id
        bantlar = eskiBantlar
        guncelle()
        kaydet()
    }

    fun bantAyarla(i: Int, oran: Float) {
        if (i !in bantlar.indices) return
        val yeni = bantlar.toMutableList()
        yeni[i] = oran.coerceIn(-1f, 1f)
        bantlar = yeni
        secili = ""
        guncelle()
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
