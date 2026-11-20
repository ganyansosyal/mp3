# AGENTS.md

## Proje
- Ad: Mp3
- Paket: com.ganyansosyal.mp3
- Amaç: Telefondaki müzikleri çalan, liste yapabilen Android müzik oynatıcı.
- Teknoloji: Kotlin, Jetpack Compose, Media3 (ExoPlayer). Flutter yok.
- Sekmeler: Müziklerim, Listelerim. Altta mini oynatıcı (tam ekrana açılır).
- Kapsam dışı: Çevrimiçi kaynaktan indirme özelliği yok.

## Tasarım
- Koyu tema, koyu mavi üst bar ve mini oynatıcı, mavi vurgu.
- Yuvarlak köşeli kalın kartlar: kapak, ad, sanatçı, süre.
- Sade animasyon: sayfa geçişi ve düğme basma.
- Öncelik: optimizasyon (hızlı açılış, düşük pil ve bellek).
- Diller: Türkçe ve İngilizce.

## Çalışma kuralları
- Geliştirici yalnızca telefondan çalışır, bilgisayar yok.
- Cevaplar kısa, adım adım, her adımda onay beklenir.
- "Başlayalım" denmeden uygulama koduna geçilmez.
- Derleme yalnızca elle: Actions → APK. Otomatik derleme yok.
- Kur (kur.yml) iskeleti baştan yazar, yalnızca ilk kurulumda çalıştırılır.
- Dosya içeriği GitHub web arayüzünden yapıştırılır.

## Günlük
### Yapılanlar
- 2026-11-20: Repo açıldı (ganyansosyal/mp3).
- 2026-11-20: Flutter iskeleti denendi, Kotlin + Compose'a geçildi.
- 2026-11-20: kur.yml (elle çalışır, Kotlin iskeleti kurar) ve apk.yml (elle çalışır, debug APK derler) yazıldı.
- 2026-11-20: AGENTS.md eklendi.

### Yapılacaklar
- Kur'un yeşil tik aldığını doğrula.
- Actions → APK ile ilk APK'yı derle ve telefona kur.
- Tema ve renk dosyaları (koyu tema, mavi vurgu).
- Müzik listesi: telefondaki sesleri bulma (izinler dahil).
- Media3 ile oynatma servisi ve bildirim.
- Mini oynatıcı ve tam ekran oynatıcı.
- Listelerim: oluşturma, düzenleme, kalıcı kayıt.
- Türkçe ve İngilizce dil dosyaları.
- Sade animasyonlar ve optimizasyon kontrolü.
