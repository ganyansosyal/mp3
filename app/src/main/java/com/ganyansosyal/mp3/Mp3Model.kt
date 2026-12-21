package com.ganyansosyal.mp3

import androidx.compose.runtime.derivedStateOf
import android.app.Application
import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class Mp3Model(app: Application) : AndroidViewModel(app) {
    var izinVar by mutableStateOf(true)
    var yukleniyor by mutableStateOf(true)
        private set
    /** Telefondaki tüm şarkılar (gizliler dahil). */
    private var tum by mutableStateOf<List<Sarki>>(emptyList())
    var gizliIdler by mutableStateOf<Set<Long>>(emptySet())
        private set
    /** Ekranlarda görünen şarkılar: gizliler hariç. */
    val sarkilar: List<Sarki> by derivedStateOf {
        if (gizliIdler.isEmpty()) tum else tum.filter { it.id !in gizliIdler }
    }
    val gizliSarkilar: List<Sarki> get() = tum.filter { it.id in gizliIdler }
    var harita by mutableStateOf<Map<Long, Sarki>>(emptyMap())
        private set
    var listeler by mutableStateOf<Map<String, List<Long>>>(emptyMap())
        private set

    var calanId by mutableLongStateOf(-1L)
        private set
    var caliyor by mutableStateOf(false)
        private set
    var konum by mutableLongStateOf(0L)
        private set
    var sure by mutableLongStateOf(0L)
        private set
    var karistir by mutableStateOf(false)
        private set
    var tekrar by mutableIntStateOf(Player.REPEAT_MODE_OFF)
        private set

    var guclendirme by mutableIntStateOf(0)
        private set
    var hiz by mutableFloatStateOf(1f)
        private set

    var favoriler by mutableStateOf<Set<Long>>(emptySet())
    /** Kırpılarak oluşturulan şarkılar: Müziklerim'de değil Listelerim > Şarkı Kesme'de görünür. */
    var kesmeIdler by mutableStateOf<Set<Long>>(emptySet())
        private set

    // Kullanıcının sürükleyerek verdiği şarkı sırası (şarkı kimlikleri); boşsa varsayılan sıra
    private var ozelSira: List<Long> = emptyList()

    /** Kayıtlı sıraya göre dizer; sırada olmayan yeni şarkılar en üstte, kendi sırasıyla kalır. */
    private fun siraUygula(liste: List<Sarki>): List<Sarki> {
        if (ozelSira.isEmpty()) return liste
        val yer = HashMap<Long, Int>(ozelSira.size * 2)
        ozelSira.forEachIndexed { i, id -> yer[id] = i }
        val (bilinen, yeni) = liste.partition { it.id in yer }
        return yeni + bilinen.sortedBy { yer[it.id] ?: Int.MAX_VALUE }
    }

    /** Sürükleme bitince çağrılır: verilen şarkılar listedeki kendi yerlerine yeni sırayla yerleşir. */
    fun siraKaydet(yeniSira: List<Long>) {
        val kume = yeniSira.toSet()
        val it2 = yeniSira.iterator()
        val tam = tum.map { if (it.id in kume && it2.hasNext()) it2.next() else it.id }
        ozelSira = tam
        prefs.edit().putString("sira", tam.joinToString(",")).apply()
        val sonuc = tam.mapNotNull { harita[it] }
        if (sonuc.size == tum.size) {
            tum = sonuc
            onbellegeYaz(sonuc)
        }
    }

    var aramaAcik by mutableStateOf(false)
        private set
    var ara by mutableStateOf("")
        private set

    var videolar by mutableStateOf<List<Video>>(emptyList())
        private set
    var videoYukleniyor by mutableStateOf(true)
        private set
    var videoIzin by mutableStateOf(true)

    /** İnternetten (akış) çalan parça; mini oynatıcıda göstermek için. */
    var akisParca by mutableStateOf<AkisParca?>(null)
        private set
    var akisMi by mutableStateOf(false)
        private set

    val calan: Sarki?
        get() = harita[calanId] ?: akisParca?.takeIf { akisMi }?.let {
            Sarki(-2L, it.baslik, "", it.sureSn * 1000L, -1L)
        }

    private var kontrol: MediaController? = null
    private val prefs = app.getSharedPreferences("listeler", Context.MODE_PRIVATE)
    // Çalma durumu (kuyruk/sıra/konum) AYRI ve küçük dosyada: "listeler" dosyasında tüm kütüphane
    // önbelleği var, her kayıtta o dosyanın tamamı yeniden yazılıyordu
    private val durumPrefs = app.getSharedPreferences("durum", Context.MODE_PRIVATE)
    // Eski sürümden gelen kayıt varsa ilk açılışta oradan okunur
    private fun durumKaynagi() = if (durumPrefs.contains("son_kuyruk")) durumPrefs else prefs

    private val dinleyici = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            durumuGuncelle(player)
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED
                )
            ) durumKaydet()
        }
    }

    // İndirme bitince (ekran açık olmasa da, uygulama çalışırken) listeyi yeniler
    private val indirmeAlici = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: android.content.Intent) {
            val id = intent.getLongExtra(android.app.DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (id != -1L) CevrimdisiIndir.tamamla(context, id)
        }
    }

    // init bloğundan ÖNCE tanımlı olmalı (Kotlin alanları sırayla başlatır)
    private val el = android.os.Handler(android.os.Looper.getMainLooper())

    init {
        CevrimdisiIndir.yenile = { tara() }
        VideoIndir.yenile = { videoTara() }
        ContextCompat.registerReceiver(
            app, indirmeAlici,
            android.content.IntentFilter(android.app.DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED
        )
        guclendirme = prefs.getInt("guc", 0)
        favoriler = prefs.getString("fav", "")?.split(",")?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()
        gizliIdler = prefs.getString("gizli", "")?.split(",")?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()
        kesmeIdler = prefs.getString("kesme", "")?.split(",")?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()
        ozelSira = prefs.getString("sira", "")?.split(",")?.mapNotNull { it.toLongOrNull() } ?: emptyList()
        SesGuclendirici.ayarla(guclendirme)
        Ekolayzer.yukle(app)
        onbellekten()
        sonCalaniGeriKoy()
        listeleriYukle()
        // Oynatıcı servisi (ExoPlayer, önbellek, medya oturumu) ana iş parçacığında kurulur; ilk kareler
        // çizilirken aynı anda başlarsa açılış takılır. Ekran çizildikten kısa süre sonra bağlanır.
        // Son çalan şarkı zaten sonCalaniGeriKoy ile ekranda görünür, bu yüzden kullanıcı farkı görmez.
        el.postDelayed({ baglan() }, 350)
    }


    // Açılışta son çalan şarkı hemen gösterilir: alttaki mini oynatıcı sonradan çıkıp listeyi kaydırmaz,
    // arka plan rengi de sonradan değişmez
    private fun sonCalaniGeriKoy() {
        val kay = durumKaynagi()
        val idler = kay.getString("son_kuyruk", null)
            ?.split(",")?.mapNotNull { it.toLongOrNull() } ?: return
        val id = idler.getOrNull(kay.getInt("son_sira", 0)) ?: return
        val s = harita[id] ?: return
        if (id in gizliIdler) return
        calanId = id
        sure = s.sure
        konum = kay.getLong("son_konum", 0L)
    }

    private fun baglan() {
        val ctx = getApplication<Application>()
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val gelecek = MediaController.Builder(ctx, token).buildAsync()
        gelecek.addListener({
            val k = gelecek.get()
            kontrol = k
            k.addListener(dinleyici)
            durumuGuncelle(k)
            geriYukle()
        }, ContextCompat.getMainExecutor(ctx))
    }

    private fun durumuGuncelle(p: Player) {
        caliyor = p.isPlaying
        akisMi = p.currentMediaItem?.mediaId?.startsWith("akis_") == true
        // Kuyruk geri yüklenene kadar boş oynatıcı, açılışta gösterilen son şarkıyı silmesin
        if (p.currentMediaItem != null || geriYuklendi) {
            calanId = p.currentMediaItem?.mediaId?.toLongOrNull() ?: -1L
            sure = if (p.duration > 0) p.duration else 0L
            konum = p.currentPosition
        }
        karistir = p.shuffleModeEnabled
        tekrar = p.repeatMode
        hiz = p.playbackParameters.speed
    }

    fun konumuYenile() {
        kontrol?.let {
            konum = it.currentPosition
            if (it.duration > 0) sure = it.duration
        }
        val simdi = System.currentTimeMillis()
        if (simdi - sonKayit > 5000) {
            sonKayit = simdi
            durumKaydet(kuyrukDahil = false)
        }
    }

    fun tara() {
        viewModelScope.launch {
            var sonuc = withContext(Dispatchers.IO) { siraUygula(sarkilariTara(getApplication(), hizli = true)) }
            // Liste önbellektekiyle aynıysa dokunma: ekran yeniden çizilmez, kapaklar yeniden yüklenmez
            if (sonuc != tum) {
                tum = sonuc
                harita = sonuc.associateBy { it.id }
                KapakOnbellek.yokTemizle()
                onbellegeYaz(sonuc)
            }
            // İlk kurulum: liste göründü, şimdi gömülü kapaklar arka planda çıkarılıp liste yenilenir
            if (kapakBekleyen) {
                yukleniyor = false
                val tam = withContext(Dispatchers.IO) { siraUygula(sarkilariTara(getApplication())) }
                if (tam != sonuc) {
                    sonuc = tam
                    tum = tam
                    harita = tam.associateBy { it.id }
                    KapakOnbellek.yokTemizle()
                    onbellegeYaz(tam)
                }
            }
            // Liste değişmese de kapaklar önceden yüklenir (açılışta önbellekten gelen listede eskiden hiç yüklenmiyordu)
            kapaklariIsit(sonuc)
            yukleniyor = false
            geriYukle()
        }
    }

    // Liste son taramadan önbelleğe yazılır; açılışta ekran boş kalmaz, kayma olmaz
    // İlk ekrandaki kapaklar önceden yüklenir, tek tek belirmez
    private fun kapaklariIsit(liste: List<Sarki>) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            liste.take(50).map { it.albumId }.distinct().forEach { KapakOnbellek.al(ctx, it) }
        }
    }

    private fun onbellegeYaz(liste: List<Sarki>) {
        // JSON hazırlama arka planda: büyük kütüphanede ana iş parçacığını tutmasın
        viewModelScope.launch(Dispatchers.IO) {
            val dizi = JSONArray()
            liste.forEach {
                dizi.put(
                    JSONObject().put("i", it.id).put("b", it.baslik).put("s", it.sanatci)
                        .put("d", it.sure).put("a", it.albumId).put("f", it.dosya ?: "").put("k", it.klasor)
                )
            }
            prefs.edit().putString("onbellek", dizi.toString()).apply()
        }
    }

    private fun onbellekten() {
        val metin = prefs.getString("onbellek", null)
        if (metin == null) return
        try {
            val dizi = JSONArray(metin)
            val liste = List(dizi.length()) {
                val o = dizi.getJSONObject(it)
                Sarki(o.getLong("i"), o.getString("b"), o.getString("s"), o.getLong("d"), o.getLong("a"), o.optString("f", "").ifBlank { null }, o.optString("k", ""))
            }
            if (liste.isNotEmpty()) {
                val dizili = siraUygula(liste)
                tum = dizili
                harita = dizili.associateBy { it.id }
                yukleniyor = false
                kapaklariIsit(liste)
            }
        } catch (e: Exception) {
        }
    }

    fun cal(liste: List<Sarki>, bas: Int) {
        val k = kontrol ?: return
        val ogeler = liste.map { ogeYap(it) }
        k.setMediaItems(ogeler, bas, 0L)
        k.prepare()
        k.play()
    }

    /** Özel kapak eklenince/silinince sıradaki öğenin kapak adresini yeniler (bildirim ve kilit ekranı güncellenir). */
    fun kapakGuncelle(sarkiId: Long) {
        val k = kontrol ?: return
        val s = harita[sarkiId] ?: return
        for (i in 0 until k.mediaItemCount) {
            if (k.getMediaItemAt(i).mediaId == sarkiId.toString()) k.replaceMediaItem(i, ogeYap(s))
        }
    }

    /** İnternetten arama sonucunu akış olarak çalar (indirmez). */
    fun akisCal(liste: List<AkisParca>, bas: Int) {
        val k = kontrol ?: return
        akisParca = liste.getOrNull(bas)
        val ogeler = liste.map { p ->
            MediaItem.Builder()
                .setMediaId("akis_" + p.id)
                .setUri(p.url)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(p.baslik)
                        .setArtworkUri(p.kapak?.let { android.net.Uri.parse(it) })
                        .build()
                )
                .build()
        }
        k.setMediaItems(ogeler, bas, 0L)
        k.prepare()
        k.play()
    }

    private fun ogeYap(s: Sarki): MediaItem =
        MediaItem.Builder()
            .setMediaId(s.id.toString())
            .setUri(s.uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(s.baslik)
                    .setArtist(s.sanatci)
                    .setArtworkUri(
                        if (OzelKapak.varMi(s.id)) OzelKapak.adres(getApplication<Application>(), s.id) else albumUri(s.albumId)
                    )
                    .build()
            )
            .build()

    // Kalınan yerden devam: son kuyruk, sıra ve konum kaydedilir
    private var sonKayit = 0L
    private var geriYuklendi = false

    private fun durumKaydet(kuyrukDahil: Boolean = true) {
        val k = kontrol ?: return
        if (!geriYuklendi || k.mediaItemCount == 0) return
        if ((0 until k.mediaItemCount).any { k.getMediaItemAt(it).mediaId.startsWith("akis_") }) return
        val e = durumPrefs.edit()
        if (kuyrukDahil) {
            // Kuyruk sadece değiştiğinde yazılır; konum güncellemelerinde yalnızca sıra ve konum
            e.putString("son_kuyruk", (0 until k.mediaItemCount).joinToString(",") { k.getMediaItemAt(it).mediaId })
        } else if (!durumPrefs.contains("son_kuyruk")) {
            // Eski sürümden geçişte kuyruk henüz yeni dosyada yoksa bir kez yaz
            e.putString("son_kuyruk", (0 until k.mediaItemCount).joinToString(",") { k.getMediaItemAt(it).mediaId })
        }
        e.putInt("son_sira", k.currentMediaItemIndex)
            .putLong("son_konum", k.currentPosition)
            .apply()
    }

    private fun geriYukle() {
        val k = kontrol ?: return
        if (geriYuklendi || harita.isEmpty()) return
        geriYuklendi = true
        if (k.mediaItemCount > 0) return
        val kay = durumKaynagi()
        val idler = kay.getString("son_kuyruk", null)
            ?.split(",")?.mapNotNull { it.toLongOrNull() } ?: return
        val liste = idler.filter { it !in gizliIdler }.mapNotNull { harita[it] }
        if (liste.isEmpty()) return
        val sira = kay.getInt("son_sira", 0)
        val hedefId = idler.getOrNull(sira)
        val yeniSira = liste.indexOfFirst { it.id == hedefId }.coerceAtLeast(0)
        k.setMediaItems(liste.map { ogeYap(it) }, yeniSira, kay.getLong("son_konum", 0L))
        k.prepare()
    }

    fun videoTara() {
        viewModelScope.launch {
            videolar = withContext(Dispatchers.IO) { videolariTara(getApplication()) }
            videoYukleniyor = false
        }
    }

    fun duraklat() { kontrol?.pause() }

    fun adDegistir(id: Long, ad: String) {
        sarkiAdiKaydet(getApplication(), id, ad)
        tara()
    }

    fun oynatDuraklat() {
        val k = kontrol ?: return
        if (k.isPlaying) k.pause() else k.play()
    }

    fun guclendirmeAyarla(yuzde: Int) {
        guclendirme = yuzde.coerceIn(0, 100)
        SesGuclendirici.ayarla(guclendirme)
        prefs.edit().putInt("guc", guclendirme).apply()
    }

    fun gizle(id: Long) {
        if (id == calanId) kontrol?.pause()
        gizliIdler = gizliIdler + id
        prefs.edit().putString("gizli", gizliIdler.joinToString(",")).apply()
        gizlileriKuyruktanCikar()
    }

    fun gizlemeyiKaldir(id: Long) {
        gizliIdler = gizliIdler - id
        prefs.edit().putString("gizli", gizliIdler.joinToString(",")).apply()
    }

    fun gizlileriKuyruktanCikar() {
        val k = kontrol ?: return
        for (i in k.mediaItemCount - 1 downTo 0) {
            if (k.getMediaItemAt(i).mediaId.toLongOrNull() in gizliIdler) k.removeMediaItem(i)
        }
    }

    fun kesmeEkle(id: Long) {
        kesmeIdler = kesmeIdler + id
        prefs.edit().putString("kesme", kesmeIdler.joinToString(",")).apply()
    }

    /** Favori bildirimi: 0 yok, 1 Favorilere taşındı, 2 Müziklerim'e taşındı, 3 eklendi, 4 çıkarıldı. */
    var favoriMesaj by mutableStateOf(0)
    var favoriMesajSayac by mutableStateOf(0)

    fun favoriDegistir(id: Long) {
        val ekle = id !in favoriler
        favoriler = if (ekle) favoriler + id else favoriler - id
        prefs.edit().putString("fav", favoriler.joinToString(",")).apply()
        // Mix ve Kesme şarkıları Müziklerim'de zaten yok: "taşındı" yerine "eklendi/çıkarıldı"
        val tasinir = sarkilar.firstOrNull { it.id == id }?.let { !it.mixMi && it.id !in kesmeIdler } ?: true
        favoriMesaj = if (tasinir) (if (ekle) 1 else 2) else (if (ekle) 3 else 4)
        favoriMesajSayac++
    }

    fun aramaDegistir() {
        aramaAcik = !aramaAcik
        if (!aramaAcik) ara = ""
    }

    fun aramaYaz(metin: String) { ara = metin }

    fun sonraki() { kontrol?.seekToNext() }

    fun onceki() { kontrol?.seekToPrevious() }

    fun git(ms: Long) {
        kontrol?.seekTo(ms)
        konum = ms
    }

    fun hizDegistir() {
        val k = kontrol ?: return
        val liste = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        val sira = liste.indexOfFirst { it == k.playbackParameters.speed }
        k.setPlaybackSpeed(liste[(sira + 1) % liste.size])
    }

    fun karistirDegistir() {
        val k = kontrol ?: return
        k.shuffleModeEnabled = !k.shuffleModeEnabled
    }

    fun tekrarDegistir() {
        val k = kontrol ?: return
        k.repeatMode = when (k.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun listeOlustur(ad: String) {
        val temiz = ad.trim()
        if (temiz.isEmpty() || listeler.containsKey(temiz)) return
        listeler = listeler + (temiz to emptyList())
        listeleriKaydet()
    }

    fun listeSil(ad: String) {
        listeler = listeler - ad
        listeleriKaydet()
    }

    fun listeyeEkle(ad: String, id: Long) {
        val mevcut = listeler[ad] ?: return
        if (mevcut.contains(id)) return
        listeler = listeler + (ad to (mevcut + id))
        listeleriKaydet()
    }

    /** Özel listede sürükleyerek verilen yeni sıra; telefonda bulunamayan şarkılar listeden silinmez. */
    fun listeSirala(ad: String, yeniSira: List<Long>) {
        val mevcut = listeler[ad] ?: return
        listeler = listeler + (ad to (yeniSira + (mevcut - yeniSira.toSet())))
        listeleriKaydet()
    }

    fun listedenCikar(ad: String, id: Long) {
        val mevcut = listeler[ad] ?: return
        listeler = listeler + (ad to (mevcut - id))
        listeleriKaydet()
    }

    private fun listeleriYukle() {
        val metin = prefs.getString("veri", null) ?: return
        try {
            val js = JSONObject(metin)
            val sonuc = LinkedHashMap<String, List<Long>>()
            for (ad in js.keys()) {
                val dizi = js.getJSONArray(ad)
                sonuc[ad] = (0 until dizi.length()).map { dizi.getLong(it) }
            }
            listeler = sonuc
        } catch (e: Exception) {
        }
    }

    private fun listeleriKaydet() {
        val js = JSONObject()
        for ((ad, idler) in listeler) {
            js.put(ad, JSONArray(idler))
        }
        prefs.edit().putString("veri", js.toString()).apply()
    }

    override fun onCleared() {
        el.removeCallbacksAndMessages(null)
        CevrimdisiIndir.yenile = null
        VideoIndir.yenile = null
        try { getApplication<Application>().unregisterReceiver(indirmeAlici) } catch (e: Exception) { }
        durumKaydet()
        kontrol?.removeListener(dinleyici)
        kontrol?.release()
        kontrol = null
        super.onCleared()
    }
}
