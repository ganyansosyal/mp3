@file:OptIn(UnstableApi::class)

package com.ganyansosyal.mp3

import android.content.ContentValues
import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Kırpılan geçici ses dosyasını Müzik klasörüne yazar; orijinal dosya silinmez. Başarılıysa yeni kaydın id'sini, değilse null döndürür. */
@Suppress("DEPRECATION")
internal fun muzigeYaz(ctx: Context, dosya: File, s: Sarki): Long? {
    return try {
        val temiz = s.baslik.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "sarki" }
        val ad = temiz
        val deger = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "$ad.m4a")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
            put(MediaStore.Audio.Media.TITLE, s.baslik)
            if (s.sanatci.isNotEmpty()) put(MediaStore.Audio.Media.ARTIST, s.sanatci)
            put(MediaStore.Audio.Media.IS_MUSIC, 1)
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            } else {
                val klasor = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
                klasor.mkdirs()
                put(MediaStore.MediaColumns.DATA, File(klasor, "$ad.m4a").absolutePath)
            }
        }
        val cozucu = ctx.contentResolver
        val uri = cozucu.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, deger) ?: return null
        cozucu.openOutputStream(uri)?.use { cikis -> dosya.inputStream().use { it.copyTo(cikis) } } ?: return null
        if (Build.VERSION.SDK_INT >= 29) {
            val bitti = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
            cozucu.update(uri, bitti, null, null)
        }
        // Dosyanın içinde etiket yok; MediaStore taramada adı/sanatçıyı boşaltabilir. Uygulama içinde
        // orijinalin adı, sanatçısı ve kapağı bu kayıttan okunur (Sarki.kt).
        val yeniId = ContentUris.parseId(uri)
        ctx.getSharedPreferences("kirpilan", Context.MODE_PRIVATE).edit()
            .putString("s$yeniId", s.baslik + "\u0001" + s.sanatci + "\u0001" + s.albumId)
            .apply()
        runCatching {
            val etiket = ContentValues().apply {
                put(MediaStore.Audio.Media.TITLE, s.baslik)
                if (s.sanatci.isNotEmpty()) put(MediaStore.Audio.Media.ARTIST, s.sanatci)
            }
            cozucu.update(uri, etiket, null, null)
        }
        yeniId
    } catch (e: Exception) {
        null
    } finally {
        dosya.delete()
    }
}

/** Alttan açılan şarkı kırpma sayfası: ± ile saniye saniye ayar, tek çubukta iki tutamaç, önizleme. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SarkiKirpSayfasi(model: Mp3Model, s: Sarki, kapat: () -> Unit) {
    val ctx = LocalContext.current
    val kapsam = rememberCoroutineScope()
    val toplam = s.sure.coerceAtLeast(2000L).toFloat()
    var bas by remember { mutableFloatStateOf(0f) }
    var bit by remember { mutableFloatStateOf(toplam) }
    var oynuyor by remember { mutableStateOf(false) }
    // 0 hazır, 1 kaydediliyor, 2 tamam, 3 hata
    var durum by remember { mutableIntStateOf(0) }
    var ilerleme by remember { mutableFloatStateOf(0f) }
    var donusturucu by remember { mutableStateOf<Transformer?>(null) }

    val oynatici = remember {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(s.uri))
            prepare()
            playWhenReady = false
        }
    }
    LaunchedEffect(Unit) { model.duraklat() }
    DisposableEffect(oynatici) {
        val dinleyici = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                oynuyor = isPlaying
            }
        }
        oynatici.addListener(dinleyici)
        onDispose {
            oynatici.removeListener(dinleyici)
            oynatici.release()
            donusturucu?.cancel()
        }
    }
    // Önizleme seçilen aralıkta döner: bitişe gelince durur, başa sarar
    LaunchedEffect(oynatici) {
        while (true) {
            if (oynatici.isPlaying && oynatici.currentPosition >= bit) {
                oynatici.pause()
                oynatici.seekTo(bas.toLong())
            }
            delay(100)
        }
    }
    LaunchedEffect(durum) {
        if (durum == 1) {
            val tutucu = ProgressHolder()
            while (durum == 1) {
                val d = donusturucu?.getProgress(tutucu)
                if (d == Transformer.PROGRESS_STATE_AVAILABLE) ilerleme = tutucu.progress / 100f
                delay(200)
            }
        }
    }

    fun bitisDinle() {
        oynatici.seekTo((bit - 2000f).coerceAtLeast(bas).toLong())
    }

    fun kaydet() {
        if (durum == 1) return
        durum = 1
        ilerleme = 0f
        oynatici.pause()
        val gecici = File(ctx.cacheDir, "kirp_${System.currentTimeMillis()}.m4a")
        val klip = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(bas.toLong())
            .setEndPositionMs(bit.toLong())
            .build()
        val oge = MediaItem.Builder().setUri(s.uri).setClippingConfiguration(klip).build()
        val duzenlenen = EditedMediaItem.Builder(oge).build()
        val t = Transformer.Builder(ctx)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    kapsam.launch {
                        val yeniId = withContext(Dispatchers.IO) { muzigeYaz(ctx, gecici, s) }
                        durum = if (yeniId != null) 2 else 3
                        if (yeniId != null) model.tara()
                    }
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    gecici.delete()
                    durum = 3
                }
            })
            .build()
        donusturucu = t
        t.start(duzenlenen, gecici.absolutePath)
    }

    AltSayfa(stringResource(R.string.kirp_sarki_baslik), Ikon.Makas, { if (durum != 1) kapat() }) {
        Text(
            s.baslik,
            color = Color.White.copy(alpha = 0.65f),
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AyarKarti(
                stringResource(R.string.kirp_baslangic),
                videoSure(bas.toLong()),
                {
                    bas = (bas - 1000f).coerceAtLeast(0f)
                    oynatici.seekTo(bas.toLong())
                },
                {
                    bas = (bas + 1000f).coerceAtMost(bit - 1000f).coerceAtLeast(0f)
                    oynatici.seekTo(bas.toLong())
                },
                Modifier.weight(1f)
            )
            AyarKarti(
                stringResource(R.string.kirp_bitis),
                videoSure(bit.toLong()),
                {
                    bit = (bit - 1000f).coerceAtLeast(bas + 1000f)
                    bitisDinle()
                },
                {
                    bit = (bit + 1000f).coerceAtMost(toplam)
                    bitisDinle()
                },
                Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        val sliderRenk = SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = Vurgu,
            inactiveTrackColor = Color.White.copy(alpha = 0.2f)
        )
        val kaynakBas = remember { MutableInteractionSource() }
        val kaynakBit = remember { MutableInteractionSource() }
        RangeSlider(
            value = bas..bit,
            onValueChange = { r ->
                val en = minOf(1000f, toplam)
                var b = r.start
                var e = r.endInclusive
                if (e - b < en) {
                    if (b != bas) b = e - en else e = b + en
                }
                b = b.coerceAtLeast(0f)
                e = e.coerceAtMost(toplam)
                val basDegisti = b != bas
                bas = b
                bit = e
                if (basDegisti) oynatici.seekTo(b.toLong()) else oynatici.seekTo((e - 2000f).coerceAtLeast(b).toLong())
            },
            valueRange = 0f..toplam,
            colors = sliderRenk,
            startInteractionSource = kaynakBas,
            endInteractionSource = kaynakBit,
            startThumb = { SliderDefaults.Thumb(interactionSource = kaynakBas, colors = sliderRenk, thumbSize = DpSize(30.dp, 30.dp)) },
            endThumb = { SliderDefaults.Thumb(interactionSource = kaynakBit, colors = sliderRenk, thumbSize = DpSize(30.dp, 30.dp)) },
            modifier = Modifier.fillMaxWidth().height(44.dp)
        )
        Text(
            stringResource(R.string.kirp_sure) + " " + videoSure((bit - bas).toLong()),
            color = Vurgu,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))

        when (durum) {
            1 -> {
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(ilerleme.coerceIn(0f, 1f)).background(Vurgu))
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.kirp_kaydediliyor) + " %" + (ilerleme * 100).toInt(),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            2 -> Text(
                stringResource(R.string.kirp_tamam),
                color = Vurgu,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            3 -> Text(
                stringResource(R.string.kirp_hata),
                color = Color(0xFFFF6B6B),
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (durum != 0) Spacer(Modifier.height(12.dp))

        if (durum == 2) {
            SarkiKirpDugme(stringResource(R.string.tamam), true, Modifier.fillMaxWidth()) { kapat() }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable {
                            if (oynuyor) {
                                oynatici.pause()
                            } else {
                                if (oynatici.currentPosition < bas || oynatici.currentPosition >= bit) oynatici.seekTo(bas.toLong())
                                oynatici.play()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (oynuyor) Ikon.Duraklat else Ikon.Oynat, null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
                SarkiKirpDugme(stringResource(R.string.iptal), false, Modifier.weight(1f)) { if (durum != 1) kapat() }
                SarkiKirpDugme(stringResource(R.string.kirp_kaydet), true, Modifier.weight(1.6f)) { kaydet() }
            }
        }
    }
}

@Composable
fun AyarKarti(etiket: String, deger: String, eksi: () -> Unit, arti: () -> Unit, modifier: Modifier) {
    val ton = LocalTon.current
    Box(modifier.padding(bottom = 3.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ lerp(ton(), Color.White, 0.08f) }, 20.dp, 3.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(etiket, color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Adim(Ikon.Eksi, eksi)
                Text(
                    deger,
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                Adim(Ikon.Ekle, arti)
            }
        }
    }
}

@Composable
fun Adim(simge: ImageVector, tikla: () -> Unit) {
    Box(
        Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).clickable(onClick = tikla),
        contentAlignment = Alignment.Center
    ) { Icon(simge, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
}

@Composable
fun SarkiKirpDugme(yazi: String, birincil: Boolean, modifier: Modifier, tikla: () -> Unit) {
    val ton = LocalTon.current
    Box(modifier.padding(bottom = 3.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ if (birincil) Vurgu else lerp(ton(), Color.White, 0.14f) }, 50.dp, 3.dp)
                .clickable(onClick = tikla)
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(yazi, color = if (birincil) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}
