package com.ganyansosyal.mp3

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Arama kutusuna yazılanı bekletip (300 ms) sorgular; yeni yazı gelince eski sorguyu iptal eder. */
@OptIn(FlowPreview::class)
class AkisAramaModel : ViewModel() {
    private val sorgu = MutableStateFlow("")

    /** Mp3 sekmesinde en son aranan metin. */
    var gonderilen by mutableStateOf("")

    var sonuclar by mutableStateOf<List<AkisParca>>(emptyList())
        private set
    var yukleniyor by mutableStateOf(false)
        private set
    var hata by mutableStateOf<String?>(null)
        private set

    private var oturum: AkisServisi.Oturum? = null
    var devamVar by mutableStateOf(false)
        private set
    var dahaYukleniyor by mutableStateOf(false)
        private set

    private val oneriSorgu = MutableStateFlow("")
    var oneriler by mutableStateOf<List<String>>(emptyList())
        private set

    fun oneriYaz(metin: String) { oneriSorgu.value = metin }

    init {
        viewModelScope.launch {
            oneriSorgu.debounce(150).map { it.trim() }.distinctUntilChanged().collectLatest { q ->
                if (q.length < 2) { oneriler = emptyList(); return@collectLatest }
                oneriler = try {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AkisServisi.oneri(q) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
            }
        }
        viewModelScope.launch {
            sorgu.debounce(50).map { it.trim() }.distinctUntilChanged().collectLatest { q ->
                if (q.length < 2) {
                    sonuclar = emptyList(); hata = null; yukleniyor = false
                    oturum = null; devamVar = false; dahaYukleniyor = false
                    return@collectLatest
                }
                oturum = null; devamVar = false; dahaYukleniyor = false
                yukleniyor = true
                hata = null
                try {
                    val (o, ilk) = AkisDeposu.oturumAc(q)
                    oturum = o
                    sonuclar = ilk
                    devamVar = o.devamVar
                    yukleniyor = false
                    AkisDeposu.onYukle(ilk.take(8))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    sonuclar = emptyList()
                    hata = e.message ?: Sabitler.ARAMA_HATASI
                }
                yukleniyor = false
            }
        }
    }

    fun yaz(metin: String) { sorgu.value = metin }

    /** Listenin sonuna gelince çağrılır: sıradaki sayfayı ekler. */
    fun dahaYukle() {
        val o = oturum ?: return
        if (dahaYukleniyor || !o.devamVar) return
        dahaYukleniyor = true
        viewModelScope.launch {
            try {
                val yeni = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { o.sonraki() }
                if (oturum === o) {
                    sonuclar = (sonuclar + yeni).distinctBy { it.id }
                    devamVar = o.devamVar
                    AkisDeposu.onYukle(yeni.take(3))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (oturum === o) devamVar = false
            } finally {
                dahaYukleniyor = false
            }
        }
    }
}
