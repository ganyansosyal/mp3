package com.ganyansosyal.mp3

import android.app.Application
import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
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
    var sarkilar by mutableStateOf<List<Sarki>>(emptyList())
        private set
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

    val calan: Sarki?
        get() = harita[calanId]

    private var kontrol: MediaController? = null
    private val prefs = app.getSharedPreferences("listeler", Context.MODE_PRIVATE)

    private val dinleyici = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            durumuGuncelle(player)
        }
    }

    init {
        guclendirme = prefs.getInt("guc", 0)
        SesGuclendirici.ayarla(guclendirme)
        listeleriYukle()
        baglan()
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
        }, ContextCompat.getMainExecutor(ctx))
    }

    private fun durumuGuncelle(p: Player) {
        caliyor = p.isPlaying
        calanId = p.currentMediaItem?.mediaId?.toLongOrNull() ?: -1L
        sure = if (p.duration > 0) p.duration else 0L
        karistir = p.shuffleModeEnabled
        tekrar = p.repeatMode
        konum = p.currentPosition
    }

    fun konumuYenile() {
        kontrol?.let {
            konum = it.currentPosition
            if (it.duration > 0) sure = it.duration
        }
    }

    fun tara() {
        viewModelScope.launch {
            val sonuc = withContext(Dispatchers.IO) { sarkilariTara(getApplication()) }
            sarkilar = sonuc
            harita = sonuc.associateBy { it.id }
        }
    }

    fun cal(liste: List<Sarki>, bas: Int) {
        val k = kontrol ?: return
        val ogeler = liste.map { s ->
            MediaItem.Builder()
                .setMediaId(s.id.toString())
                .setUri(s.uri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(s.baslik)
                        .setArtist(s.sanatci)
                        .setArtworkUri(albumUri(s.albumId))
                        .build()
                )
                .build()
        }
        k.setMediaItems(ogeler, bas, 0L)
        k.prepare()
        k.play()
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

    fun sonraki() { kontrol?.seekToNext() }

    fun onceki() { kontrol?.seekToPrevious() }

    fun git(ms: Long) {
        kontrol?.seekTo(ms)
        konum = ms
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
        kontrol?.removeListener(dinleyici)
        kontrol?.release()
        kontrol = null
        super.onCleared()
    }
}
