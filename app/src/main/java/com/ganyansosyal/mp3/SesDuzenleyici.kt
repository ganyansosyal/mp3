@file:OptIn(UnstableApi::class)

package com.ganyansosyal.mp3

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.min

private const val EN_AZ_MS = 1000f

// Üstte saniye balonlarına ayrılan yükseklik
private val BalonAlani = 30.dp

// Dalganın iki yanında tutamaç topu için boşluk (top yarım kalmasın, parmak rahat tutsun)
private val TutamacKenari = 18.dp

/**
 * "Şarkıyı Kırp & Zil Sesi Yap" tam ekran düzenleyicisi.
 * Renkler sabit değil: kapaktan gelen [LocalTon] ve [MaterialTheme.colorScheme] kullanılır.
 */
@Composable
fun SesDuzenleyiciSayfasi(model: Mp3Model, s: Sarki, kesmeAc: () -> Unit = {}, kapat: () -> Unit) {
    val ctx = LocalContext.current
    val toplam = s.sure.coerceAtLeast(2000L).toFloat()
    // Varsayılan seçim: tüm şarkı; süreyi kullanıcı tutamaçlarla belirler
    var bas by remember { mutableFloatStateOf(0f) }
    var bit by remember { mutableFloatStateOf(toplam) }
    var oynuyor by remember { mutableStateOf(false) }
    var konum by remember { mutableLongStateOf(0L) }
    var secimAcik by remember { mutableStateOf(false) }
    var tusHedef by remember { mutableStateOf(0) } // 1: başlangıç, 2: bitiş
    var ilerleme by remember { mutableFloatStateOf(0f) }

    // Gerçek dalga yerine şarkıya özgü sabit görünüm: hesap yok, kasma yok, anında hazır
    val dalga = remember(s.id) { sahteDalga(s.id) }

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
        }
    }

    fun git(ms: Long) {
        oynatici.seekTo(ms)
        konum = ms
    }

    // Canlı playhead: çalarken her karede konumu okur; seçili aralıkta döner. Durunca kare üretmez.
    LaunchedEffect(oynatici) {
        while (true) {
            if (oynuyor) {
                withFrameNanos { }
                val p = oynatici.currentPosition
                if (p >= bit) git(bas.toLong()) else konum = p
            } else {
                delay(100)
            }
        }
    }

    fun basAyarla(ms: Float) {
        bas = ms.coerceIn(0f, bit - EN_AZ_MS)
        git(bas.toLong())
    }

    fun bitAyarla(ms: Float) {
        bit = ms.coerceIn(bas + EN_AZ_MS, toplam)
        git((bit - 2000f).coerceAtLeast(bas).toLong())
    }

    fun oynatDuraklat() {
        if (oynuyor) {
            oynatici.pause()
        } else {
            if (oynatici.currentPosition < bas || oynatici.currentPosition >= bit) git(bas.toLong())
            oynatici.play()
        }
    }

    val ton = LocalTon.current()
    val zemin = MaterialTheme.colorScheme.background
    val yazi = MaterialTheme.colorScheme.onSurface
    val vurgu = MaterialTheme.colorScheme.primary
    val vurguYazi = MaterialTheme.colorScheme.onPrimary

    Dialog(
        onDismissRequest = { if (!secimAcik) kapat() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(zemin)
                .drawBehind {
                    drawRect(Brush.verticalGradient(listOf(ton, altTon(ton))))
                    yuvarlaklar(ton)
                }
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SimgeDugme(Ikon.Geri, { kapat() }, yazi)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.sd_baslik),
                        color = yazi,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    s.baslik,
                    color = yazi.copy(alpha = 0.65f),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                )
                Spacer(Modifier.height(20.dp))

                // Büyük süre: ekranın odağı
                Text(
                    videoSure((bit - bas).toLong()),
                    color = yazi,
                    fontSize = 48.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    stringResource(R.string.kirp_sure),
                    color = yazi.copy(alpha = 0.6f),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))

                DalgaAlani(
                    dalga = dalga,
                    toplam = toplam,
                    bas = bas,
                    bit = bit,
                    konum = { konum },
                    onBas = ::basAyarla,
                    onBit = ::bitAyarla,
                    onTik = { ms -> if (ms in bas..bit) git(ms.toLong()) },
                    modifier = Modifier.fillMaxWidth().height(170.dp)
                )
                Spacer(Modifier.height(18.dp))

                // Saniye saniye hassas ayar (tutamaç parmakla kaba, bunlar ince ayar)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ZamanAyari(
                        stringResource(R.string.kirp_baslangic),
                        videoSure(bas.toLong()),
                        { basAyarla(bas - 1000f) },
                        { basAyarla(bas + 1000f) },
                        Modifier.weight(1f),
                        tikla = { tusHedef = 1 }
                    )
                    ZamanAyari(
                        stringResource(R.string.kirp_bitis),
                        videoSure(bit.toLong()),
                        { bitAyarla(bit - 1000f) },
                        { bitAyarla(bit + 1000f) },
                        Modifier.weight(1f),
                        tikla = { tusHedef = 2 }
                    )
                }
                Spacer(Modifier.height(24.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(vurgu)
                            .clickable { oynatDuraklat() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(if (oynuyor) Ikon.Duraklat else Ikon.Oynat, null, tint = vurguYazi, modifier = Modifier.size(30.dp))
                    }
                    DuzDugme(stringResource(R.string.iptal), false, Modifier.weight(1f)) { kapat() }
                    DuzDugme(stringResource(R.string.kirp_kaydet), true, Modifier.weight(1.4f)) {
                        oynatici.pause()
                        secimAcik = true
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (tusHedef != 0) {
        val basMi = tusHedef == 1
        SureTusTakimi(
            stringResource(if (basMi) R.string.kirp_baslangic else R.string.kirp_bitis),
            (if (basMi) bas else bit).toLong() / 1000,
            { tusHedef = 0 }
        ) { sn -> if (basMi) basAyarla(sn * 1000f) else bitAyarla(sn * 1000f) }
    }

    if (secimAcik) {
        ZilSecimSayfasi(
            baslik = s.baslik,
            ilerleme = { ilerleme },
            hazirla = { kirpVeKaydet(ctx, model, s, bas.toLong(), bit.toLong()) { ilerleme = it } },
            tamam = {
                secimAcik = false
                // Kırpılan şarkı Şarkı Kesme'ye kaydedildi: o liste hemen açılır
                kesmeAc()
                kapat()
            },
            kapat = { secimAcik = false }
        )
    }
}

/** Düz, modern buton: gölge ve kalın kenar yok, tam yuvarlak. */
@Composable
private fun DuzDugme(yazi: String, birincil: Boolean, modifier: Modifier, tikla: () -> Unit) {
    val renkYazi = MaterialTheme.colorScheme.onSurface
    val vurgu = MaterialTheme.colorScheme.primary
    Box(
        modifier
            .height(56.dp)
            .clip(CircleShape)
            .background(if (birincil) vurgu else renkYazi.copy(alpha = 0.12f))
            .clickable(onClick = tikla),
        contentAlignment = Alignment.Center
    ) {
        Text(
            yazi,
            color = if (birincil) MaterialTheme.colorScheme.onPrimary else renkYazi,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/** Başlangıç/bitiş için ince ayar: büyük (44dp) − ve + düğmeleri, ortada süre. */
@Composable
private fun ZamanAyari(etiket: String, deger: String, eksi: () -> Unit, arti: () -> Unit, modifier: Modifier, tikla: () -> Unit) {
    val yazi = MaterialTheme.colorScheme.onSurface
    val uzun = deger.length > 5 // saatli süre sığsın
    Column(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(yazi.copy(alpha = 0.08f))
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(etiket, color = yazi.copy(alpha = 0.6f), fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ZamanDugmesi(Ikon.Eksi, if (uzun) 38 else 44, eksi)
            Text(
                deger,
                color = yazi,
                fontSize = if (uzun) 15.sp else 20.sp,
                softWrap = false,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.weight(1f).clickable(onClick = tikla)
            )
            ZamanDugmesi(Ikon.Ekle, if (uzun) 38 else 44, arti)
        }
    }
}

@Composable
private fun ZamanDugmesi(simge: androidx.compose.ui.graphics.vector.ImageVector, boy: Int, tikla: () -> Unit) {
    val yazi = MaterialTheme.colorScheme.onSurface
    Box(
        Modifier.size(boy.dp).clip(CircleShape).background(yazi.copy(alpha = 0.14f)).clickable(onClick = tikla),
        contentAlignment = Alignment.Center
    ) { Icon(simge, null, tint = yazi, modifier = Modifier.size(20.dp)) }
}

/**
 * Dalga + seçili aralık + iki tutamaç + saniye balonları + playhead.
 * İki katman: alttaki (dalga, seçim) yalnız aralık değişince, üstteki (playhead) her karede çizilir.
 */
@Composable
private fun DalgaAlani(
    dalga: FloatArray?,
    toplam: Float,
    bas: Float,
    bit: Float,
    konum: () -> Long,
    onBas: (Float) -> Unit,
    onBit: (Float) -> Unit,
    onTik: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val ton = LocalTon.current()
    val vurgu = MaterialTheme.colorScheme.primary
    val vurguYazi = MaterialTheme.colorScheme.onPrimary
    val yazi = MaterialTheme.colorScheme.onSurface
    val panel = lerp(ton, MaterialTheme.colorScheme.background, 0.45f)
    val olcer = rememberTextMeasurer()
    val balonStil = TextStyle(color = vurguYazi, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    val haptik = LocalHapticFeedback.current

    // Sürükleme lambdaları bir kez kurulur; güncel değerleri buradan okur
    val basG by rememberUpdatedState(bas)
    val bitG by rememberUpdatedState(bit)
    val onBasG by rememberUpdatedState(onBas)
    val onBitG by rememberUpdatedState(onBit)
    val onTikG by rememberUpdatedState(onTik)

    Box(modifier) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = BalonAlani)
                .clip(RoundedCornerShape(18.dp))
                .background(panel)
        )
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(toplam) {
                    // Tutamaç ucundaki top tam görünsün diye dalga iki yandan içeri alınır;
                    // dokunma alanı tüm genişliği ve geniş bir yakalama payını kapsar
                    val kenar = TutamacKenari.toPx()
                    val yakalama = 48.dp.toPx()
                    awaitEachGesture {
                        // Eşik beklemeden anında yakalanır: yavaş ya da hafif kayık çekişte de tutar
                        val ilk = awaitFirstDown(requireUnconsumed = false)
                        val w = size.width.toFloat()
                        val u = (w - 2f * kenar).coerceAtLeast(1f)
                        val xb = kenar + basG / toplam * u
                        val xe = kenar + bitG / toplam * u
                        val eb = abs(ilk.position.x - xb)
                        val ee = abs(ilk.position.x - xe)
                        val aktif = when {
                            min(eb, ee) > yakalama -> 0
                            eb < ee -> 1
                            eb > ee -> 2
                            ilk.position.x < xb -> 1
                            else -> 2
                        }
                        if (aktif == 0) {
                            // Tutamaç dışına dokunuş: bırakılınca oradan oynatır
                            val kalkis = waitForUpOrCancellation()
                            if (kalkis != null) onTikG(((kalkis.position.x - kenar) / u * toplam).coerceIn(0f, toplam))
                            return@awaitEachGesture
                        }
                        haptik.performHapticFeedback(HapticFeedbackType.LongPress)
                        ilk.consume()
                        val fark = (if (aktif == 1) xb else xe) - ilk.position.x
                        drag(ilk.id) { degisim ->
                            degisim.consume()
                            val ms = ((degisim.position.x + fark - kenar) / u * toplam)
                            if (aktif == 1) onBasG(ms) else onBitG(ms)
                        }
                    }
                }
        ) {
            val w = size.width
            val ust = BalonAlani.toPx()
            val yuk = size.height - ust
            val orta = ust + yuk / 2f
            val kenar = TutamacKenari.toPx()
            val u = w - 2f * kenar
            val xb = kenar + bas / toplam * u
            val xe = kenar + bit / toplam * u

            // Seçili aralığın zemini
            drawRect(vurgu.copy(alpha = 0.14f), Offset(xb, ust), Size(xe - xb, yuk))

            // Dalga çubukları: seçili aralıkta vurgu rengi, dışında soluk
            val n = dalga?.size ?: 120
            val adim = u / n
            val en = 3.dp.toPx()
            for (i in 0 until n) {
                val a = dalga?.get(i) ?: 0.06f
                val h = (a * yuk * 0.9f).coerceAtLeast(en)
                val x = kenar + i * adim + adim * 0.15f
                val icinde = (x + adim / 2f) in xb..xe
                drawRoundRect(
                    color = if (icinde) vurgu else yazi.copy(alpha = 0.28f),
                    topLeft = Offset(x, orta - h / 2f),
                    size = Size(adim * 0.7f, h),
                    cornerRadius = CornerRadius(adim * 0.35f)
                )
            }

            // Tutamaçlar: çizgi + tutma topu
            val kalin = 3.dp.toPx()
            val balonYuk = ust - 4.dp.toPx()
            for (x in floatArrayOf(xb, xe)) {
                drawLine(vurgu, Offset(x, balonYuk), Offset(x, size.height), kalin)
                drawCircle(vurgu, 11.dp.toPx(), Offset(x, orta))
                drawCircle(vurguYazi, 3.5.dp.toPx(), Offset(x, orta))
            }

            // Saniye balonları (çakışırsa ayrılır)
            val yb = olcer.measure(videoSure(bas.toLong()), balonStil)
            val ye = olcer.measure(videoSure(bit.toLong()), balonStil)
            val pad = 8.dp.toPx()
            val bh = balonYuk
            val wb = yb.size.width + 2 * pad
            val we = ye.size.width + 2 * pad
            var xl = (xb - wb / 2f).coerceIn(0f, w - wb)
            var xr = (xe - we / 2f).coerceIn(0f, w - we)
            val bosluk = 4.dp.toPx()
            if (xl + wb + bosluk > xr) {
                xl = xr - wb - bosluk
                if (xl < 0f) {
                    xl = 0f
                    xr = wb + bosluk
                }
            }
            val kose = CornerRadius(bh / 2f)
            drawRoundRect(vurgu, Offset(xl, 0f), Size(wb, bh), kose)
            drawText(yb, topLeft = Offset(xl + pad, (bh - yb.size.height) / 2f))
            drawRoundRect(vurgu, Offset(xr, 0f), Size(we, bh), kose)
            drawText(ye, topLeft = Offset(xr + pad, (bh - ye.size.height) / 2f))
        }

        // Playhead: sadece bu katman her karede yeniden çizilir
        Canvas(Modifier.fillMaxSize()) {
            val p = konum().toFloat()
            if (p in bas..bit) {
                val kenarP = TutamacKenari.toPx()
                val x = kenarP + p / toplam * (size.width - 2f * kenarP)
                val ust = BalonAlani.toPx()
                drawLine(yazi, Offset(x, ust), Offset(x, size.height), 2.dp.toPx())
                drawCircle(yazi, 4.dp.toPx(), Offset(x, ust))
            }
        }
    }
}

/** Seçili aralığı kırpar, Müzik klasörüne yazar ve MediaStore adresini döndürür (null = hata). */
private suspend fun kirpVeKaydet(
    ctx: Context,
    model: Mp3Model,
    s: Sarki,
    bas: Long,
    bit: Long,
    ilerleme: (Float) -> Unit
): Uri? {
    val gecici = File(ctx.cacheDir, "kirp_${System.currentTimeMillis()}.m4a")
    val tamam = withContext(Dispatchers.Main) { kirp(ctx, s.uri, bas, bit, gecici, ilerleme) }
    if (!tamam) {
        gecici.delete()
        return null
    }
    val id = withContext(Dispatchers.IO) { muzigeYaz(ctx, gecici, s) } ?: return null
    // Müziklerim'de değil Şarkı Kesme listesinde görünsün (tara'dan önce işaretlenir)
    model.kesmeEkle(id)
    model.tara()
    return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
}

/** Media3 Transformer ile [bas]..[bit] aralığını AAC olarak [hedef] dosyasına yazar. Ana iş parçacığında çağır. */
private suspend fun kirp(ctx: Context, kaynak: Uri, bas: Long, bit: Long, hedef: File, ilerleme: (Float) -> Unit): Boolean =
    suspendCancellableCoroutine { devam ->
        val klip = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(bas)
            .setEndPositionMs(bit)
            .build()
        val oge = MediaItem.Builder().setUri(kaynak).setClippingConfiguration(klip).build()
        val duzenlenen = EditedMediaItem.Builder(oge).build()
        val ana = Handler(Looper.getMainLooper())
        val tutucu = ProgressHolder()
        val donusturucu = Transformer.Builder(ctx)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (devam.isActive) devam.resume(true)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    if (devam.isActive) devam.resume(false)
                }
            })
            .build()
        val yoklama = object : Runnable {
            override fun run() {
                if (!devam.isActive) return
                if (donusturucu.getProgress(tutucu) == Transformer.PROGRESS_STATE_AVAILABLE) ilerleme(tutucu.progress / 100f)
                ana.postDelayed(this, 150)
            }
        }
        devam.invokeOnCancellation {
            ana.post {
                ana.removeCallbacks(yoklama)
                runCatching { donusturucu.cancel() }
            }
        }
        donusturucu.start(duzenlenen, hedef.absolutePath)
        ana.post(yoklama)
    }


private fun sahteDalga(tohum: Long, n: Int = 200): FloatArray {
    val r = kotlin.random.Random(tohum)
    val f1 = 0.05f + r.nextFloat() * 0.06f
    val f2 = 0.17f + r.nextFloat() * 0.12f
    val p1 = r.nextFloat() * 6.28f
    val p2 = r.nextFloat() * 6.28f
    return FloatArray(n) { i ->
        val v = 0.5f + 0.22f * kotlin.math.sin(i * f1 + p1) + 0.14f * kotlin.math.sin(i * f2 + p2) +
            0.12f * (r.nextFloat() - 0.5f)
        v.coerceIn(0.12f, 0.95f)
    }
}
