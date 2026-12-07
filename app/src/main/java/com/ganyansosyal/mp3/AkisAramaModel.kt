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

/** Arama kutusuna yazılanı bekletip (450 ms) sorgular; yeni yazı gelince eski sorguyu iptal eder. */
@OptIn(FlowPreview::class)
class AkisAramaModel : ViewModel() {
    private val sorgu = MutableStateFlow("")

    var sonuclar by mutableStateOf<List<AkisParca>>(emptyList())
        private set
    var yukleniyor by mutableStateOf(false)
        private set
    var hata by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            sorgu.debounce(450).map { it.trim() }.distinctUntilChanged().collectLatest { q ->
                if (q.length < 2) {
                    sonuclar = emptyList(); hata = null; yukleniyor = false
                    return@collectLatest
                }
                yukleniyor = true
                hata = null
                try {
                    sonuclar = AkisDeposu.ara(q)
                    AkisDeposu.onYukle(sonuclar.take(8))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    sonuclar = emptyList()
                    hata = "Arama başarısız: " + (e.message ?: e.javaClass.simpleName)
                }
                yukleniyor = false
            }
        }
    }

    fun yaz(metin: String) { sorgu.value = metin }
}
