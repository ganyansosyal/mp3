package com.ganyansosyal.mp3

import android.content.Context
import android.util.Base64
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** PIN düz yazı saklanmaz: tuzlanmış özeti tutulur. */
object GizliPin {
    private fun p(c: Context) = c.getSharedPreferences("gizli_pin", Context.MODE_PRIVATE)

    private fun ozet(pin: String, tuz: ByteArray): String = Base64.encodeToString(
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
            .generateSecret(PBEKeySpec(pin.toCharArray(), tuz, 10000, 160)).encoded,
        Base64.NO_WRAP
    )

    fun varMi(c: Context) = p(c).contains("ozet")

    fun kaydet(c: Context, pin: String) {
        val tuz = ByteArray(16).also { SecureRandom().nextBytes(it) }
        p(c).edit().putString("tuz", Base64.encodeToString(tuz, Base64.NO_WRAP))
            .putString("ozet", ozet(pin, tuz)).remove("sifirla").apply()
    }

    private const val BEKLEME_MS = 60L * 60L * 1000L

    /** Unuttum denince 1 saatlik bekleme başlar; zaten başlamışsa süre yeniden başlamaz. */
    fun sifirlaBaslat(c: Context) {
        if (!p(c).contains("sifirla")) p(c).edit().putLong("sifirla", System.currentTimeMillis()).apply()
    }

    fun sifirlaIptal(c: Context) { p(c).edit().remove("sifirla").apply() }

    /** Bekleme yoksa null; varsa kalan milisaniye (0 = süre doldu). Saat geri alınırsa süre baştan başlar. */
    fun sifirlaKalan(c: Context): Long? {
        val bas = p(c).getLong("sifirla", -1L)
        if (bas < 0) return null
        val simdi = System.currentTimeMillis()
        if (simdi < bas) { p(c).edit().putLong("sifirla", simdi).apply(); return BEKLEME_MS }
        return (bas + BEKLEME_MS - simdi).coerceAtLeast(0L)
    }

    fun dogru(c: Context, pin: String): Boolean {
        val tuz = p(c).getString("tuz", null) ?: return false
        return ozet(pin, Base64.decode(tuz, Base64.NO_WRAP)) == p(c).getString("ozet", null)
    }
}

/** PIN yoksa oluşturur (iki kez yazdırır), varsa sorar. */
@Composable
fun PinDiyalog(kapat: () -> Unit, tamam: () -> Unit) {
    val ctx = LocalContext.current
    val pinYok = remember { !GizliPin.varMi(ctx) }
    // Sıfırlama süresi (1 saat) dolduysa yeni PIN belirlenir
    var kalan by remember { mutableStateOf(GizliPin.sifirlaKalan(ctx)) }
    LaunchedEffect(Unit) {
        while (true) { kotlinx.coroutines.delay(1000); kalan = GizliPin.sifirlaKalan(ctx) }
    }
    val yeni = pinYok || kalan == 0L
    var pin by remember { mutableStateOf("") }
    var tekrar by remember { mutableStateOf("") }
    var hata by remember { mutableStateOf(0) }
    ModernDiyalog(
        baslik = stringResource(if (yeni) R.string.pin_olustur else R.string.pin_gir),
        simge = Ikon.Kilit,
        kapat = kapat,
        aciklama = if (yeni) stringResource(if (pinYok) R.string.pin_uyari else R.string.pin_yeni_belirle) else null,
        icerik = {
            PinAlani(pin, R.string.pin) { pin = it; hata = 0 }
            if (yeni) PinAlani(tekrar, R.string.pin_tekrar) { tekrar = it; hata = 0 }
            if (hata != 0) Text(stringResource(hata), color = Color(0xFFFF8A80))
            if (!yeni) {
                val k = kalan
                if (k == null) Text(
                    stringResource(R.string.pin_unuttum), color = Color.White,
                    modifier = Modifier.clickable { GizliPin.sifirlaBaslat(ctx); kalan = GizliPin.sifirlaKalan(ctx) }.padding(vertical = 8.dp)
                ) else Text(
                    stringResource(R.string.pin_kalan, ((k + 59_999L) / 60_000L).toInt()), color = Soluk,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        }
    ) {
        DiyalogDugme(stringResource(R.string.iptal)) { kapat() }
        DiyalogDugme(stringResource(R.string.pin_tamam), birincil = true) {
            when {
                pin.length < 4 -> hata = R.string.pin_kisa
                yeni && pin != tekrar -> hata = R.string.pin_uyusmuyor
                yeni -> { GizliPin.kaydet(ctx, pin); tamam() }
                GizliPin.dogru(ctx, pin) -> { GizliPin.sifirlaIptal(ctx); tamam() }
                else -> { hata = R.string.pin_yanlis; pin = "" }
            }
        }
    }
}

@Composable
private fun PinAlani(deger: String, etiket: Int, degisti: (String) -> Unit) {
    OutlinedTextField(
        value = deger,
        onValueChange = { v -> if (v.length <= 8 && v.all { it.isDigit() }) degisti(v) },
        label = { Text(stringResource(etiket)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
            focusedLabelColor = Color.White, unfocusedLabelColor = Color.White,
            focusedBorderColor = Color.White, cursorColor = Color.White
        ),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
    )
}

@Suppress("DEPRECATION")
@Composable
fun GizliEkrani(model: Mp3Model, geri: () -> Unit) {
    var acik by remember { mutableStateOf(false) }
    val sahip = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(sahip) {
        // Ekran kapanınca veya uygulamadan çıkınca tekrar kilitlenir
        val izleyici = LifecycleEventObserver { _, olay -> if (olay == Lifecycle.Event.ON_STOP) acik = false }
        sahip.lifecycle.addObserver(izleyici)
        onDispose {
            sahip.lifecycle.removeObserver(izleyici)
            // Gizli bölümden ayrılınca gizli şarkılar mini oynatıcıda kalmasın
            model.gizlileriKuyruktanCikar()
        }
    }
    Column(Modifier.fillMaxSize()) {
        GeriBaslik(stringResource(R.string.gizli), geri)
        if (acik) {
            val liste = model.gizliSarkilar
            if (liste.isEmpty()) Text(stringResource(R.string.gizli_bos), color = Soluk, modifier = Modifier.padding(16.dp))
            else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 8.dp)) {
                itemsIndexed(liste, key = { _, s -> s.id }) { i, s ->
                    SarkiSatiri(s, s.id == model.calanId, s.id == model.calanId && model.caliyor, i > 0, { model.cal(liste, i) }, -1, Modifier) {
                        SimgeDugme(Ikon.KilitAcik, { model.gizlemeyiKaldir(s.id) }, Color.White, boyut = 22.dp)
                    }
                }
            }
        }
    }
    if (!acik) PinDiyalog(kapat = geri) { acik = true }
}
