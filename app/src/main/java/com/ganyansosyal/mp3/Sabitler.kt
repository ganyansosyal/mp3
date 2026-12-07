package com.ganyansosyal.mp3

import android.util.Base64

/** Akış ve indirme tarafının sabitleri. */
object Sabitler {
    private fun ac(s: String): String =
        String(Base64.decode(s, Base64.DEFAULT), Charsets.UTF_8)

    const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
    val UA_ANDROID: String by lazy { ac("Y29tLmdvb2dsZS5hbmRyb2lkLnlvdXR1YmUvMTkuMDkuMzcgKExpbnV4OyBVOyBBbmRyb2lkIDE0KSBnemlw") }
    val UA_IOS: String by lazy { ac("Y29tLmdvb2dsZS5pb3MueW91dHViZS8xOS4wOS4zIChpUGhvbmUxNiwyOyBVOyBDUFUgaU9TIDE3XzQgbGlrZSBNYWMgT1MgWCk=") }

    const val BAGLANTI_SN = 15L
    const val OKUMA_SN = 25L
    const val SONUC_SINIRI = 50
    const val SAYFA_SINIRI = 4

    const val SERVIS_HATASI = "Servis yanıt vermiyor. Biraz sonra dene; sürekli oluyorsa uygulamayı güncelle."
    const val ARAMA_HATASI = "Arama başarısız"
    const val ARANIYOR = "Aranıyor..."
    const val INTERNET_SONUC_YOK = "İnternette sonuç bulunamadı"
    const val CALINAMADI = "Bu şarkı çalınamadı"
    const val BILINMEYEN = "Bilinmeyen"
    const val CEVRIMDISI_KAYIT = "Çevrimdışı kayıt"
    const val INDIRME_HATASI = "İndirme başarısız: "
    const val INDIRME_BASLAMADI = "İndirme başlatılamadı"
    const val INDIRILDI = "İndirildi"
    const val INDIR = "İndir"
    const val INDIRMELER = "İndirmeler"
    const val INDIRILIYOR = "İndiriliyor"
}
