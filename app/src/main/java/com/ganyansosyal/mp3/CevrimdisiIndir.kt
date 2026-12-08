package com.ganyansosyal.mp3

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** İndirme durumu: düğme bunu çizer. */
sealed interface IndirmeDurumu {
    data object Yok : IndirmeDurumu                       // indirilmemiş
    data class Suruyor(val yuzde: Int?) : IndirmeDurumu   // null = boyut bilinmiyor
    data object Bitti : IndirmeDurumu                     // cihazda çevrimdışı mevcut
    data object Hata : IndirmeDurumu
}

object CevrimdisiIndir {

    private const val TERCIHLER = "cevrimdisi"
    private const val META = "indmeta" // dosya adı -> başlık \u0001 sanatçı \u0001 kapak adresi

    /** Mp3Model atar: indirme bitince/silinince şarkı listesini yeniler. */
    @Volatile
    var yenile: (() -> Unit)? = null

    private fun anaIsParcasi(i: () -> Unit) {
        android.os.Handler(android.os.Looper.getMainLooper()).post(i)
    }

    /** İndirilen şarkının kapağı için uydurma albüm numarası (her zaman -1000'den küçük). */
    fun kapakNo(dosyaAdi: String): Long = -(Math.abs(dosyaAdi.hashCode().toLong()) + 1000L)

    private fun tumDosyaIzni(): Boolean =
        android.os.Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()

    private fun herkeseAcikKlasor(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Mp3")

    /** İndirmelerin gideceği klasör: izin varsa Müzik/Mp3 (müzik çalarlarda da görünür), yoksa özel klasör. */
    fun ozelKlasor(context: Context): File {
        if (tumDosyaIzni()) {
            try {
                val k = herkeseAcikKlasor()
                k.mkdirs()
                File(k, ".nomedia").takeIf { it.exists() }?.delete() // eski sürümden kalmışsa kaldır
                if (k.isDirectory && k.canWrite()) return k
            } catch (e: Exception) { }
        }
        return File(context.filesDir, "muzik").also { it.mkdirs() }
    }

    /** Listelenecek tüm indirme klasörleri (özel + izin varsa Müzik/Mp3). */
    fun tumKlasorler(context: Context): List<File> {
        val l = mutableListOf(ozelKlasor(context))
        val ozel = File(context.filesDir, "muzik").also { it.mkdirs() }
        if (l[0] != ozel) l.add(ozel)
        return l
    }

    /** Tüm dosya erişimi izni yoksa (bir kez) ayar ekranını açar. */
    fun izinIste(context: Context) {
        if (android.os.Build.VERSION.SDK_INT < 30 || tumDosyaIzni()) return
        val tp = context.getSharedPreferences(TERCIHLER, Context.MODE_PRIVATE)
        if (tp.getBoolean("izin_soruldu", false)) return
        tp.edit().putBoolean("izin_soruldu", true).apply()
        try {
            context.startActivity(
                android.content.Intent(
                    android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + context.packageName)
                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) { }
    }

    /** Özel klasördeki şarkının sabit sahte numarası (her zaman negatif; -1 ve -2 ile çakışmaz). */
    fun sarkiNo(dosyaAdi: String): Long = -(Math.abs(dosyaAdi.hashCode().toLong()) + 10_000L)

    fun kapakDosyasi(context: Context, no: Long): File =
        File(File(context.filesDir, "kapak"), "${-no}.jpg")

    /** getExternalFilesDir(DIRECTORY_MUSIC): izin gerektirmez, uygulama silinince dosyalar da silinir. */
    fun klasor(context: Context): File? {
        val k = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Mp3")
        // Artık yeni klasör açılmaz; eski sürümden kalan boş klasör varsa temizlenir
        
        return k.takeIf { it.isDirectory }
    }

    /** "Sanatçı - Başlık.mp3" ; dosya sisteminde sorun çıkaran karakterleri temizler. */
    fun dosyaAdi(baslik: String, sanatci: String): String {
        val ham = if (sanatci.isBlank()) baslik else "$sanatci - $baslik"
        val temiz = ham.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(120)
        return (temiz.ifBlank { "parca" }) + ".mp3"
    }

    /** Yeni indirmelerin gideceği dosya (özel klasör). */
    fun dosya(context: Context, parca: AkisParca): File =
        File(ozelKlasor(context), dosyaAdi(parca.baslik, parca.sanatci))

    /** Eski sürümlerde herkese açık Music/Mp3 klasörüne inenler. */
    private fun eskiDosya(context: Context, parca: AkisParca): File? =
        klasor(context)?.let { File(it, dosyaAdi(parca.baslik, parca.sanatci)) }

    fun indirildiMi(context: Context, parca: AkisParca): Boolean =
        tumKlasorler(context).any { k -> File(k, dosyaAdi(parca.baslik, parca.sanatci)).let { it.exists() && it.length() > 0 } } ||
            (eskiDosya(context, parca)?.let { it.exists() && it.length() > 0 } == true)

    /** Özel klasördeki bir şarkıyı (dosya, ad kaydı, kapak) tamamen siler. */
    fun ozelSarkiSil(context: Context, dosyaYolu: String) {
        val uyg = context.applicationContext
        val f = File(dosyaYolu)
        val ad = f.name
        f.delete()
        uyg.getSharedPreferences(META, Context.MODE_PRIVATE).edit().remove(ad).apply()
        uyg.getSharedPreferences(TERCIHLER, Context.MODE_PRIVATE).edit().remove("id_$ad").apply()
        kapakDosyasi(uyg, kapakNo(ad)).delete()
    }

    /**
     * İndirmeyi parçalı/paralel indiriciyle başlatır (ön plan servisi sayesinde arka planda sürer).
     * @param sesUrl doğrudan ses dosyası adresi (sayfa adresi DEĞİL)
     * @return indirme id'si; başlatılamazsa null
     */
    fun kuyrugaAl(context: Context, sesUrl: String, baslik: String, sanatci: String, kapak: String? = null): Long? {
        izinIste(context)
        val kl = ozelKlasor(context)
        val ad = dosyaAdi(baslik, sanatci)
        val uyg = context.applicationContext
        // Yarım kalmış eski dosya varsa sil
        File(kl, ad).takeIf { it.exists() }?.delete()
        // Ad, sanatçı ve kapak adresini sakla: liste bunları kullanır
        uyg.getSharedPreferences(META, Context.MODE_PRIVATE).edit()
            .putString(ad, "$baslik\u0001$sanatci\u0001${kapak ?: ""}").apply()
        // Kapak, ses inerken paralel insin
        if (!kapak.isNullOrBlank()) {
            Thread {
                if (kapakIndir(kapak, kapakDosyasi(uyg, kapakNo(ad)))) anaIsParcasi { yenile?.invoke() }
            }.start()
        }
        val id = ParcaliIndirici.baslat(uyg, sesUrl, File(kl, ad), { numara ->
            // Yedek: eski yöntem (DownloadManager)
            val istek = DownloadManager.Request(Uri.parse(sesUrl))
                .setTitle(baslik)
                .setDescription(sanatci.ifBlank { "Çevrimdışı kayıt" })
                .setMimeType("audio/mpeg")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
                .setDestinationInExternalFilesDir(uyg, Environment.DIRECTORY_MUSIC, "Mp3/$ad")
            val dm = uyg.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            yedekler[numara] = dm.enqueue(istek)
            true
        }) { yol ->
            try { kapaklariIndir(uyg) } catch (e: Exception) { }
            val hedefYol = File(kl, ad).absolutePath
            if (!hedefYol.startsWith(uyg.filesDir.absolutePath)) {
                // Herkese açık klasör: müzik çalarlarda görünsün diye sisteme tara
                android.media.MediaScannerConnection.scanFile(uyg, arrayOf(hedefYol), arrayOf("audio/mpeg")) { _, _ ->
                    anaIsParcasi { yenile?.invoke() }
                }
            } else anaIsParcasi { yenile?.invoke() }
        }
        uyg.getSharedPreferences(TERCIHLER, Context.MODE_PRIVATE).edit()
            .putLong("id_${parca(baslik, sanatci)}", id).apply()
        return id
    }

    /** Parçanın sayfa adresini (gerekirse) gerçek ses adresine çevirip indirmeyi başlatır. */
    suspend fun parcaIndir(context: Context, parca: AkisParca): Long? {
        val dogrudan = !KaynakDogrulayici.hariciKaynakMi(parca.url)
        val sesUrl = if (dogrudan) parca.url else AkisDeposu.sesUrl(parca.url)
        if (sesUrl.isNullOrBlank()) return null
        return withContext(Dispatchers.IO) { kuyrugaAl(context, sesUrl, parca.baslik, parca.sanatci, parca.kapak) }
    }

    private val kapakIstemci: okhttp3.OkHttpClient by lazy {
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true) // http -> https yönlendirmesi
            .build()
    }

    /** Tek kapağı indirir: User-Agent, durum kodu kontrolü, 3 deneme. Başarılıysa true. */
    private fun kapakIndir(url: String, hedef: File): Boolean {
        if (hedef.exists() && hedef.length() > 0) return true
        val adres = if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url
        for (deneme in 1..3) {
            try {
                hedef.parentFile?.mkdirs()
                val istek = okhttp3.Request.Builder().url(adres).header("User-Agent", Sabitler.UA).build()
                kapakIstemci.newCall(istek).execute().use { r ->
                    val govde = r.body
                    if (r.isSuccessful && govde != null) {
                        val gecici = File(hedef.parentFile, hedef.name + ".part")
                        govde.byteStream().use { gir -> gecici.outputStream().use { gir.copyTo(it) } }
                        // Gerçekten resim mi? (hata sayfası kaydedilmesin)
                        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        android.graphics.BitmapFactory.decodeFile(gecici.absolutePath, o)
                        if (o.outWidth > 0 && gecici.renameTo(hedef)) return true
                        gecici.delete()
                    }
                }
            } catch (e: Exception) {
                hedef.delete()
            }
            try { Thread.sleep(800L * deneme) } catch (e: InterruptedException) { return false }
        }
        return false
    }

    /** Kapak dosyası eksik olan indirilmiş şarkıların kapağını internetten indirir (arka planda çağır). */
    fun kapaklariIndir(context: Context) {
        val meta = context.getSharedPreferences(META, Context.MODE_PRIVATE).all
        val kl = klasor(context)
        val oz = tumKlasorler(context)
        for ((ad, deger) in meta) {
            val url = (deger as? String)?.split('\u0001')?.getOrNull(2).orEmpty()
            if (url.isBlank() || !(oz.any { File(it, ad).exists() } || (kl != null && File(kl, ad).exists()))) continue
            kapakIndir(url, kapakDosyasi(context, kapakNo(ad)))
        }
    }

    /** İndirme bitince: kapağı indirir, dosyayı müzik kütüphanesine işler, listeyi yeniler. */
    fun tamamla(context: Context, indirmeId: Long) {
        val uyg = context.applicationContext
        Thread {
            val yol: String? = try {
                val dm = uyg.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                dm.query(DownloadManager.Query().setFilterById(indirmeId))?.use { c ->
                    if (c.moveToFirst() &&
                        c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_SUCCESSFUL
                    ) Uri.parse(c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))).path
                    else null
                }
            } catch (e: Exception) {
                null
            }
            if (yol == null) return@Thread
            try {
                val kaynak = File(yol)
                val hedef = File(ozelKlasor(uyg), kaynak.name)
                hedef.delete()
                if (!kaynak.renameTo(hedef)) {
                    kaynak.inputStream().use { gir -> hedef.outputStream().use { gir.copyTo(it) } }
                    kaynak.delete()
                }
            } catch (e: Exception) { }
            try { kapaklariIndir(uyg) } catch (e: Exception) { }
            anaIsParcasi { yenile?.invoke() }
        }.start()
    }

    /** İndirilmiş şarkıyı cihazdan siler ve listeden kaldırır. */
    fun sil(context: Context, parca: AkisParca) {
        val uyg = context.applicationContext
        val ad = dosyaAdi(parca.baslik, parca.sanatci)
        val tercih = uyg.getSharedPreferences(TERCIHLER, Context.MODE_PRIVATE)
        val id = tercih.getLong("id_$ad", -1L)
        if (id != -1L) {
            ParcaliIndirici.iptal(id)
        }
        dosya(uyg, parca).delete()
        val eski = eskiDosya(uyg, parca)?.takeIf { it.exists() }
        eski?.delete()
        tercih.edit().remove("id_$ad").apply()
        uyg.getSharedPreferences(META, Context.MODE_PRIVATE).edit().remove(ad).apply()
        kapakDosyasi(uyg, kapakNo(ad)).delete()
        if (eski != null) {
            // Eski (herkese açık) dosyanın sistem kaydı da temizlensin
            android.media.MediaScannerConnection.scanFile(uyg, arrayOf(eski.absolutePath), null) { _, _ ->
                anaIsParcasi { yenile?.invoke() }
            }
        } else anaIsParcasi { yenile?.invoke() }
    }

    fun iptalVeSil(context: Context, id: Long, parca: AkisParca) {
        ParcaliIndirici.iptal(id)
        yedekler[id]?.let { try { (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).remove(it) } catch (e: Exception) { } }
        dosya(context, parca).delete()
        val ad = dosyaAdi(parca.baslik, parca.sanatci)
        context.getSharedPreferences(META, Context.MODE_PRIVATE).edit().remove(ad).apply()
    }

    // Parçalı indirme olmazsa DownloadManager'a geçilen indirmeler: parçalı numara -> DownloadManager numarası
    private val yedekler = java.util.concurrent.ConcurrentHashMap<Long, Long>()

    /** Parçalı indiricinin (ya da yedek DownloadManager'ın) anlık durumunu okur. */
    fun durum(context: Context, id: Long): IndirmeDurumu {
        val dmId = yedekler[id] ?: return ParcaliIndirici.durum(id)
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        dm.query(DownloadManager.Query().setFilterById(dmId))?.use { c ->
            if (!c.moveToFirst()) return IndirmeDurumu.Yok
            val d = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val inen = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val toplam = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            return when (d) {
                DownloadManager.STATUS_SUCCESSFUL -> IndirmeDurumu.Bitti
                DownloadManager.STATUS_FAILED -> IndirmeDurumu.Hata
                else -> IndirmeDurumu.Suruyor(if (toplam > 0) (inen * 100 / toplam).toInt() else null)
            }
        }
        return IndirmeDurumu.Yok
    }

    private fun parca(baslik: String, sanatci: String) = dosyaAdi(baslik, sanatci)
}

private val IndirIkonu: ImageVector =
    ImageVector.Builder("indir", 24.dp, 24.dp, 24f, 24f)
        .addPath(
            PathParser().parsePathString("M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z").toNodes(),
            fill = SolidColor(Color.Black)
        ).build()

private val TamamIkonu: ImageVector =
    ImageVector.Builder("tamam", 24.dp, 24.dp, 24f, 24f)
        .addPath(
            PathParser().parsePathString("M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z").toNodes(),
            fill = SolidColor(Color.Black)
        ).build()

/**
 * İndirme düğmesi:
 *  - indirilmemiş  → indirme ikonu (dokun: başlat)
 *  - iniyor        → yüzdeli ilerleme halkası (dokun: iptal)
 *  - indirilmiş    → tik (dokun: cihazdan sil)
 * Kullanım: IndirDugmesi(parca)
 */
@Composable
fun IndirDugmesi(parca: AkisParca, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val kapsam = rememberCoroutineScope()
    var indirmeId by remember(parca.id) { mutableStateOf<Long?>(null) }
    var durum by remember(parca.id) {
        mutableStateOf<IndirmeDurumu>(
            if (CevrimdisiIndir.indirildiMi(context, parca)) IndirmeDurumu.Bitti else IndirmeDurumu.Yok
        )
    }

    // İndirme sürerken yarım saniyede bir ilerlemeyi yoklar
    LaunchedEffect(indirmeId) {
        val id = indirmeId ?: return@LaunchedEffect
        while (true) {
            val d = withContext(Dispatchers.IO) { CevrimdisiIndir.durum(context, id) }
            durum = d
            if (d is IndirmeDurumu.Bitti || d is IndirmeDurumu.Hata || d is IndirmeDurumu.Yok) {
                if (d is IndirmeDurumu.Hata) {
                    Toast.makeText(context, "İndirme başarısız: " + ParcaliIndirici.sonHata, Toast.LENGTH_LONG).show()
                }
                break
            }
            delay(500)
        }
    }

    IconButton(
        modifier = modifier,
        onClick = {
            when (val d = durum) {
                is IndirmeDurumu.Yok, is IndirmeDurumu.Hata -> {
                    durum = IndirmeDurumu.Suruyor(null)
                    kapsam.launch {
                        val id = CevrimdisiIndir.parcaIndir(context, parca)
                        if (id == null) {
                            durum = IndirmeDurumu.Hata
                            Toast.makeText(context, "İndirme başlatılamadı", Toast.LENGTH_SHORT).show()
                        } else indirmeId = id
                    }
                }
                is IndirmeDurumu.Suruyor -> {
                    indirmeId?.let { CevrimdisiIndir.iptalVeSil(context, it, parca) }
                    indirmeId = null
                    durum = IndirmeDurumu.Yok
                }
                is IndirmeDurumu.Bitti -> {
                    CevrimdisiIndir.sil(context, parca)
                    indirmeId = null
                    durum = IndirmeDurumu.Yok
                }
            }
        }
    ) {
        when (val d = durum) {
            is IndirmeDurumu.Suruyor ->
                if (d.yuzde != null) CircularProgressIndicator(progress = { d.yuzde / 100f }, modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = Color(0xFF1ED760))
                else CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = Color(0xFF1ED760))
            is IndirmeDurumu.Bitti -> Icon(TamamIkonu, contentDescription = "İndirildi", tint = Color(0xFF1ED760))
            else -> Icon(IndirIkonu, contentDescription = "İndir", tint = Color.White)
        }
    }
}
