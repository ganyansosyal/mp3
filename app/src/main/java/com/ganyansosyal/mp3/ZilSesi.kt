package com.ganyansosyal.mp3

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sesin nereye atanacağı: telefon zil sesi, alarm veya bildirim sesi. */
enum class ZilTuru(
    val ringtoneType: Int,
    val klasor: String,
    @StringRes val etiket: Int,
    @StringRes val basariMesaji: Int
) {
    ZIL(RingtoneManager.TYPE_RINGTONE, Environment.DIRECTORY_RINGTONES, R.string.sd_zil, R.string.zil_ok_zil),
    ALARM(RingtoneManager.TYPE_ALARM, Environment.DIRECTORY_ALARMS, R.string.sd_alarm, R.string.zil_ok_alarm),
    BILDIRIM(RingtoneManager.TYPE_NOTIFICATION, Environment.DIRECTORY_NOTIFICATIONS, R.string.sd_bildirim, R.string.zil_ok_bildirim)
}

enum class ZilSonuc { BASARILI, IZIN_YOK, HATA }

/** "Sistem ayarlarını değiştir" (WRITE_SETTINGS) izni verilmiş mi? Özel izindir, çalışma anında dialogla istenemez. */
fun yazmaIzniVarMi(ctx: Context): Boolean = Settings.System.canWrite(ctx)

/** Uygulamaya özel "Sistem ayarlarını değiştir" ekranını açar; kullanıcı izni orada verir. */
fun yazmaIzniAyariniAc(ctx: Context) {
    val ozel = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val acildi = runCatching { ctx.startActivity(ozel) }.isSuccess
    if (!acildi) {
        // Bazı üreticilerde uygulamaya özel ekran yok; genel listeyi aç
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/**
 * [kaynak] (MediaStore ses adresi) dosyasını seçilen türde sistem sesi yapar.
 * Arka plan iş parçacığında çağır (dosya kopyalar).
 *
 * - Android 10+: dosya Ringtones/Alarms/Notifications klasörüne kopyalanır (IS_MUSIC=0 olduğundan müzik
 *   listesinde ikinci kez görünmez), sonra RingtoneManager ile atanır.
 * - Android 9 ve altı: doğrudan MediaStore adresi atanır.
 */
fun zilSesiAyarla(ctx: Context, kaynak: Uri, baslik: String, tur: ZilTuru): ZilSonuc {
    if (!yazmaIzniVarMi(ctx)) return ZilSonuc.IZIN_YOK
    return try {
        val hedef = if (Build.VERSION.SDK_INT >= 29) {
            sistemKlasorunaKopyala(ctx, kaynak, baslik, tur) ?: return ZilSonuc.HATA
        } else {
            kaynak
        }
        RingtoneManager.setActualDefaultRingtoneUri(ctx, tur.ringtoneType, hedef)
        ZilSonuc.BASARILI
    } catch (e: Exception) {
        ZilSonuc.HATA
    }
}

@RequiresApi(29)
private fun sistemKlasorunaKopyala(ctx: Context, kaynak: Uri, baslik: String, tur: ZilTuru): Uri? {
    val cozucu = ctx.contentResolver
    var ad = ""
    var mime = ""
    cozucu.query(
        kaynak,
        arrayOf(MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.MIME_TYPE),
        null, null, null
    )?.use { c ->
        if (c.moveToFirst()) {
            ad = c.getString(0) ?: ""
            mime = c.getString(1) ?: ""
        }
    }
    val uzanti = ad.substringAfterLast('.', "").ifEmpty { if (mime == "audio/mpeg") "mp3" else "m4a" }
    if (mime.isEmpty()) {
        mime = when (uzanti.lowercase()) {
            "mp3" -> "audio/mpeg"
            "m4a", "mp4", "aac" -> "audio/mp4"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/x-wav"
            "flac" -> "audio/flac"
            else -> "audio/mpeg"
        }
    }
    val temiz = baslik.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "ses" }
    val dosyaAdi = "$temiz.$uzanti"
    val koleksiyon = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    // Aynı sesi tekrar ayarlayınca çoğaltma: önceki kopya varsa üzerine yaz
    val mevcut = cozucu.query(
        koleksiyon,
        arrayOf(MediaStore.Audio.Media._ID),
        "${MediaStore.Audio.Media.DISPLAY_NAME}=? AND ${MediaStore.Audio.Media.RELATIVE_PATH}=?",
        arrayOf(dosyaAdi, tur.klasor + "/"),
        null
    )?.use { c -> if (c.moveToFirst()) ContentUris.withAppendedId(koleksiyon, c.getLong(0)) else null }

    if (mevcut != null && kopyala(cozucu, kaynak, mevcut)) return mevcut

    val deger = ContentValues().apply {
        put(MediaStore.Audio.Media.DISPLAY_NAME, dosyaAdi)
        put(MediaStore.Audio.Media.MIME_TYPE, mime)
        put(MediaStore.Audio.Media.TITLE, baslik)
        put(MediaStore.Audio.Media.RELATIVE_PATH, tur.klasor)
        put(MediaStore.Audio.Media.IS_PENDING, 1)
        put(MediaStore.Audio.Media.IS_MUSIC, 0)
        put(MediaStore.Audio.Media.IS_RINGTONE, if (tur == ZilTuru.ZIL) 1 else 0)
        put(MediaStore.Audio.Media.IS_ALARM, if (tur == ZilTuru.ALARM) 1 else 0)
        put(MediaStore.Audio.Media.IS_NOTIFICATION, if (tur == ZilTuru.BILDIRIM) 1 else 0)
    }
    val yeni = cozucu.insert(koleksiyon, deger) ?: return null
    if (!kopyala(cozucu, kaynak, yeni)) {
        runCatching { cozucu.delete(yeni, null, null) }
        return null
    }
    cozucu.update(yeni, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
    return yeni
}

private fun kopyala(cozucu: ContentResolver, kaynak: Uri, hedef: Uri): Boolean =
    runCatching {
        cozucu.openInputStream(kaynak)?.use { gir ->
            cozucu.openOutputStream(hedef, "wt")?.use { cik ->
                gir.copyTo(cik)
                true
            }
        } ?: false
    }.getOrDefault(false)

private tailrec fun Context.etkinlik(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.etkinlik()
    else -> null
}

/**
 * Kaydet'e basınca açılan seçim sayfası: Zil Sesi Yap / Alarm Yap / Bildirim Yap (+ sadece müziğe kaydet).
 *
 * [hazirla] kırpılmış sesi üretip MediaStore adresini döndürür (null = hata); seçimden sonra çağrılır, böylece
 * vazgeçilirse boşuna dosya yazılmaz. [ilerleme] 0..1 arası kayıt ilerlemesidir.
 * İzin yoksa önce açıklama gösterilir; kullanıcı izni verip dönünce seçilen işlem kendiliğinden devam eder.
 */
@Composable
fun ZilSecimSayfasi(
    baslik: String,
    ilerleme: () -> Float,
    hazirla: suspend () -> Uri?,
    tamam: () -> Unit,
    kapat: () -> Unit
) {
    val ctx = LocalContext.current
    val kapsam = rememberCoroutineScope()
    var bekleyen by remember { mutableStateOf<ZilTuru?>(null) }
    var calisiyor by remember { mutableStateOf(false) }
    var hazir by remember { mutableStateOf<Uri?>(null) }

    // tur == null: sadece müziğe kaydet
    fun calistir(tur: ZilTuru?) {
        if (calisiyor) return
        calisiyor = true
        kapsam.launch {
            val uri = hazir ?: hazirla()
            if (uri == null) {
                calisiyor = false
                Toast.makeText(ctx, ctx.getString(R.string.kirp_hata), Toast.LENGTH_LONG).show()
                return@launch
            }
            hazir = uri
            if (tur == null) {
                Toast.makeText(ctx, ctx.getString(R.string.kirp_tamam), Toast.LENGTH_LONG).show()
                tamam()
                return@launch
            }
            val sonuc = withContext(Dispatchers.IO) { zilSesiAyarla(ctx, uri, baslik, tur) }
            calisiyor = false
            when (sonuc) {
                ZilSonuc.BASARILI -> {
                    Toast.makeText(ctx, ctx.getString(tur.basariMesaji, baslik), Toast.LENGTH_LONG).show()
                    tamam()
                }
                ZilSonuc.IZIN_YOK -> bekleyen = tur
                ZilSonuc.HATA -> Toast.makeText(ctx, ctx.getString(R.string.zil_hata), Toast.LENGTH_LONG).show()
            }
        }
    }

    // İzin ekranından dönünce: izin verildiyse bekleyen işlemi tamamla
    val etkinlik = remember(ctx) { ctx.etkinlik() }
    DisposableEffect(etkinlik) {
        val gozlemci = LifecycleEventObserver { _, olay ->
            if (olay == Lifecycle.Event.ON_RESUME) {
                val tur = bekleyen
                if (tur != null && yazmaIzniVarMi(ctx)) {
                    bekleyen = null
                    calistir(tur)
                }
            }
        }
        etkinlik?.lifecycle?.addObserver(gozlemci)
        onDispose { etkinlik?.lifecycle?.removeObserver(gozlemci) }
    }

    fun sec(tur: ZilTuru) {
        if (yazmaIzniVarMi(ctx)) calistir(tur) else bekleyen = tur
    }

    val yazi = MaterialTheme.colorScheme.onSurface
    AltSayfa(stringResource(R.string.sd_secim_baslik), Ikon.Nota, { if (!calisiyor) kapat() }) {
        Text(
            baslik,
            color = yazi.copy(alpha = 0.65f),
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(12.dp))
        when {
            calisiyor -> {
                LinearProgressIndicator(
                    progress = { ilerleme().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = yazi.copy(alpha = 0.15f)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.kirp_kaydediliyor) + " %" + (ilerleme() * 100).toInt(),
                    color = yazi.copy(alpha = 0.7f),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            bekleyen != null -> {
                Text(
                    stringResource(R.string.zil_izin_metin),
                    color = yazi,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                SarkiKirpDugme(stringResource(R.string.zil_izin_ac), true, Modifier.fillMaxWidth()) { yazmaIzniAyariniAc(ctx) }
                Spacer(Modifier.height(4.dp))
                SarkiKirpDugme(stringResource(R.string.iptal), false, Modifier.fillMaxWidth()) { kapat() }
            }
            else -> {
                ZilTuru.values().forEach { tur ->
                    SarkiKirpDugme(stringResource(tur.etiket), tur == ZilTuru.ZIL, Modifier.fillMaxWidth()) { sec(tur) }
                    Spacer(Modifier.height(4.dp))
                }
                SarkiKirpDugme(stringResource(R.string.sd_sadece), false, Modifier.fillMaxWidth()) { calistir(null) }
                Spacer(Modifier.height(4.dp))
                SarkiKirpDugme(stringResource(R.string.iptal), false, Modifier.fillMaxWidth()) { kapat() }
            }
        }
    }
}
