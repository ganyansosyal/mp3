package com.ganyansosyal.mp3

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Önizleme sabit bir resimdir; kendi kendine çizilmez. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoYapSayfasi(s: Sarki, yenile: () -> Unit, kapat: () -> Unit) {
    val ctx = LocalContext.current
    val ton = LocalTon.current
    val tema = remember { ton() } // bir kez okunur, renk geçişlerinde yeniden hazırlanmaz
    val vurgu = Vurgu
    var fotoUri by remember { mutableStateOf<Uri?>(null) }
    var arka by remember { mutableStateOf<Bitmap?>(null) }
    var stil by remember { mutableIntStateOf(0) }
    var saniye by remember { mutableIntStateOf(30) }
    var bas by remember { mutableFloatStateOf(0f) }
    val sureMs = min(saniye * 1000L, s.sure.coerceAtLeast(1000L))
    val enGec = max(0L, s.sure - sureMs).toFloat()
    val secici = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        if (it != null) fotoUri = it
    }

    LaunchedEffect(fotoUri, tema) {
        arka = withContext(Dispatchers.IO) {
            val foto = fotoUri?.let { u ->
                runCatching {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, u)) { d, bilgi, _ ->
                        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        d.setTargetSampleSize(max(1, min(bilgi.size.width / VG, bilgi.size.height / VY)))
                    }
                }.getOrNull()
            }
            arkaPlan(foto, lerp(tema, Color.Black, 0.2f).toArgb(), s.baslik)
        }
    }
    val bitis = VideoYapDurum.bitenSayisi
    val ilkBitis = remember { bitis }
    LaunchedEffect(bitis) { if (bitis != ilkBitis) yenile() }
    BackHandler(onBack = kapat)

    Column(
        Modifier.fillMaxSize()
            .background(lerp(tema, Color.Black, 0.55f))
            .pointerInput(Unit) { detectTapGestures { } }
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Video yap", color = Color.White, fontSize = 22.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = kapat) { Text("Kapat", color = Color.White) }
        }
        val resim = arka
        Canvas(Modifier.width(180.dp).height(320.dp)) {
            if (resim != null) drawImage(resim.asImageBitmap(), dstSize = IntSize(size.width.toInt(), size.height.toInt()))
            val k = size.width / VG
            val ornek = FloatArray(BANT) { 0.15f + 0.7f * abs(sin(it * 0.45f)) }
            for (d in cubuklar(ornek, stil)) {
                drawRect(vurgu, Offset(d[0] * k, d[1] * k), Size((d[2] - d[0]) * k, (d[3] - d[1]) * k))
            }
        }
        if (VideoYapDurum.calisiyor) {
            Text("Hazırlanıyor: %${VideoYapDurum.yuzde}", color = Color.White)
            LinearProgressIndicator(progress = { VideoYapDurum.yuzde / 100f }, color = vurgu, modifier = Modifier.fillMaxWidth())
            Text("Bitene kadar uygulamayı kapatma.", color = Soluk, fontSize = 13.sp)
            TextButton(onClick = { VideoYapDurum.iptal() }) { Text("İptal", color = Color.White) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Çubuk", "Ayna", "Blok").forEachIndexed { i, ad ->
                    FilterChip(stil == i, { stil = i }, { Text(ad, color = if (stil == i) Color.Black else Color.White) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = vurgu))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30, 60).forEach { n ->
                    FilterChip(saniye == n, { saniye = n; bas = 0f }, { Text("$n sn", color = if (saniye == n) Color.Black else Color.White) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = vurgu))
                }
            }
            val b = (bas / 1000).toInt()
            Text("Başlangıç: %d:%02d".format(b / 60, b % 60), color = Color.White)
            Slider(bas.coerceAtMost(enGec), { bas = it }, valueRange = 0f..max(1f, enGec), enabled = enGec > 0f)
            OutlinedButton(onClick = {
                secici.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { Text("Fotoğraf seç", color = Color.White) }
            Button(
                onClick = {
                    VideoYapDurum.basla(ctx, s.uri, s.baslik, arka!!, vurgu.toArgb(), stil, bas.coerceAtMost(enGec).toLong(), sureMs)
                },
                enabled = arka != null,
                colors = ButtonDefaults.buttonColors(containerColor = vurgu, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Oluştur") }
        }
    }
}
