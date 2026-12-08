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

    var sonuclar by mutableStateOf<List<AkisParca>>(emptyList())
        private set
    var yukleniyor by mutableStateOf(false)
        private set
    var hata by mutableStateOf<String?>(null)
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
                    return@collectLatest
                }
                yukleniyor = true
                hata = null
                try {
                    var ilk = true
                    val tam = AkisDeposu.ara(q) { liste ->
                        // İlk sayfa gelince listeyi hemen göster, kalanı arkadan eklenir
                        sonuclar = liste
                        yukleniyor = false
                        if (ilk) { ilk = false; AkisDeposu.onYukle(liste.take(8)) }
                    }
                    sonuclar = tam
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
}
