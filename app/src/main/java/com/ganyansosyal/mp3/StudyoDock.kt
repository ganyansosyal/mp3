package com.ganyansosyal.mp3

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Düz renk arka plan seçenekleri; null = kapak tonundan gradyan (eski varsayılan). */
internal val DuzRenkler: List<Color?> = listOf(
    null, Color(0xFF000000), Color(0xFF0D1B2A), Color(0xFF2B0A3D), Color(0xFF3D0A12), Color(0xFF0A3D26)
)

/** Hazır spektrum yerleşimleri. */
internal enum class YerSablonu { ALT_SERIT, ORTA_SAHNE, SAG_ALT, UST_BASLIK }

/**
 * Hazır şablonu uygular ve spektrumu açar. [oran] = kare en/boy; halka stilinde kutu kare yapılır, daire bozulmasın.
 * Kutu her zaman kare sınırları içinde kalır.
 */
internal fun SpektrumAyar.yerlestir(s: YerSablonu, oran: Float): SpektrumAyar {
    // Şerit/blok için (merkezX, merkezY, genislik, yukseklik); halka için (merkezX, merkezY, genislik)
    val cx: Float
    val cy: Float
    var w: Float
    var h: Float
    val halka = stil == SpektrumStil.HALKA
    when (s) {
        YerSablonu.ALT_SERIT -> { cx = 0.5f; cy = 0.89f; w = if (halka) 0.30f else 0.94f; h = 0.16f }
        YerSablonu.ORTA_SAHNE -> { cx = 0.5f; cy = 0.5f; w = if (halka) 0.70f else 0.80f; h = 0.30f }
        YerSablonu.SAG_ALT -> { cx = 0.80f; cy = 0.91f; w = if (halka) 0.30f else 0.36f; h = 0.12f }
        YerSablonu.UST_BASLIK -> { cx = 0.5f; cy = 0.11f; w = if (halka) 0.30f else 0.90f; h = 0.14f }
    }
    if (halka) {
        h = w * oran
        if (h > 0.9f) { h = 0.9f; w = h / oran }
    }
    return copy(
        acik = true,
        x = cx.coerceIn(w / 2f, 1f - w / 2f),
        merkezY = cy.coerceIn(h / 2f, 1f - h / 2f),
        genislik = w,
        yukseklik = h
    )
}

private val KART_KAYDIRMA_PAYI = 24.dp

/**
 * Alt kart: üstte 4 sekme, altında kayan içerik. Kart ekranın altına kadar uzanır (kenardan kenara),
 * dokunulacak hiçbir şey ekranın en altında durmaz. İçeriğin sonunda [altBosluk] + 24dp kaydırma payı vardır:
 * telefon alt çubuğu yanlış bildirse bile son satır yukarı çekilip erişilebilir.
 */
@Composable
internal fun StudyoKart(
    sekme: Int,
    degis: (Int) -> Unit,
    altBosluk: Dp,
    icerikMaks: Dp,
    panel: @Composable ColumnScope.() -> Unit
) {
    val ton = LocalTon.current
    val r = 22.dp
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                // Alt köşeler düz: kart ekranın alt kenarına yapışır
                val rp = r.toPx()
                drawRect(yuzeyZemin(ton()), Offset(0f, size.height - rp), Size(size.width, rp))
            }
            .kalinYuzey({ yuzeyZemin(ton()) }, r, 3.dp)
    ) {
        StudyoSekmeler(sekme, degis, Modifier.padding(horizontal = 8.dp).padding(top = 8.dp, bottom = 6.dp))
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(0.5.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
        )
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = icerikMaks)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 10.dp)
        ) {
            panel()
            Spacer(Modifier.height(altBosluk + KART_KAYDIRMA_PAYI))
        }
    }
}

/** Sabit 4 ikonlu sekme çubuğu (Medya, Spektrum, Yerleşim, Format); StudyoKart içinde kullanılır. */
@Composable
internal fun StudyoSekmeler(sekme: Int, degis: (Int) -> Unit, modifier: Modifier = Modifier) {
    val sekmeler = listOf(
        Triple(Ikon.ResimEkle, R.string.vk_tab_medya, 0),
        Triple(Ikon.Esitleyici, R.string.vk_tab_spektrum, 1),
        Triple(Ikon.Yerlesim, R.string.vk_tab_yerlesim, 2),
        Triple(Ikon.Oran, R.string.vk_tab_format, 3)
    )
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        for ((simge, ad, i) in sekmeler) {
            DockSekme(simge, stringResource(ad), sekme == i, Modifier.weight(1f)) { degis(i) }
        }
    }
}

/** Tek dock sekmesi: ikon + etiket; seçili olan neon vurgu pilini alır. */
@Composable
private fun DockSekme(simge: ImageVector, ad: String, secili: Boolean, modifier: Modifier, tikla: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = tikla).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(width = 52.dp, height = 28.dp)
                .clip(RoundedCornerShape(50))
                .background(if (secili) cs.primary else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            Icon(simge, null, tint = if (secili) cs.onPrimary else cs.onSurface.copy(alpha = 0.75f), modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.height(2.dp))
        Text(
            ad,
            color = if (secili) cs.primary else cs.onSurface.copy(alpha = 0.7f),
            fontSize = 11.sp, fontWeight = if (secili) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

// ---------------------------------------------------------------------------------------------
// 1) MEDYA
// ---------------------------------------------------------------------------------------------

@Composable
internal fun MedyaPaneli(
    muzikAd: String, sarkiSec: () -> Unit,
    arkaTur: StudyoArka, arkaAd: String?, videoSec: () -> Unit, gorselSec: () -> Unit, duzSec: () -> Unit,
    duzRenkNo: Int, duzRenkDegis: (Int) -> Unit, ton: Color,
    karartma: Boolean, karartmaDegis: (Boolean) -> Unit,
    ritim: Boolean, ritimDegis: (Boolean) -> Unit,
    uzunMuzik: Boolean
) {
    val yazi = MaterialTheme.colorScheme.onSurface
    SecimKarti(Ikon.Nota, stringResource(R.string.sv_sarki), muzikAd, sarkiSec)
    if (uzunMuzik) {
        Text(stringResource(R.string.sv_uzun), color = yazi.copy(alpha = 0.6f), fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
    }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StudyoHap(stringResource(R.string.vk_arka_video), arkaTur == StudyoArka.VIDEO, Modifier.weight(1f), videoSec)
        StudyoHap(stringResource(R.string.vk_arka_gorsel), arkaTur == StudyoArka.GORSEL, Modifier.weight(1f), gorselSec)
        StudyoHap(stringResource(R.string.vk_arka_duz), arkaTur == StudyoArka.DUZ, Modifier.weight(1f), duzSec)
    }
    if (arkaTur != StudyoArka.DUZ && arkaAd != null) {
        Text(
            arkaAd, color = yazi.copy(alpha = 0.6f), fontSize = 11.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)
        )
    }
    if (arkaTur == StudyoArka.DUZ) {
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DuzRenkler.forEachIndexed { i, c ->
                val secili = duzRenkNo == i
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (c != null) Brush.linearGradient(listOf(c, c)) else Brush.verticalGradient(listOf(ton, altTon(ton))))
                        .border(if (secili) 3.dp else 1.dp, if (secili) yazi else yazi.copy(alpha = 0.3f), CircleShape)
                        .clickable { duzRenkDegis(i) }
                )
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    // İki ayar yan yana kompakt kutu: açıklama yazısı yok, yükseklik yaklaşık yarıya iner
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AnahtarKutusu(stringResource(R.string.vk_karartma), karartma, karartmaDegis, Modifier.weight(1f))
        AnahtarKutusu(stringResource(R.string.vk_ritim), ritim, ritimDegis, Modifier.weight(1f))
    }
}

/** Yan yana iki ayar için kompakt kutu: üstte başlık (en çok 2 satır), altta anahtar. */
@Composable
private fun AnahtarKutusu(baslik: String, acik: Boolean, degis: (Boolean) -> Unit, modifier: Modifier) {
    val ton = LocalTon.current
    val cs = MaterialTheme.colorScheme
    Box(modifier.padding(bottom = 3.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ lerp(ton(), Color.White, 0.08f) }, 16.dp, 3.dp)
                .clickable { degis(!acik) }
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                baslik, color = cs.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                lineHeight = 15.sp, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Switch(checked = acik, onCheckedChange = degis)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// 2) SPEKTRUM
// ---------------------------------------------------------------------------------------------

@Composable
internal fun SpektrumPaneli(ayar: SpektrumAyar, palet: List<Color>, degis: (SpektrumAyar) -> Unit) {
    val yazi = MaterialTheme.colorScheme.onSurface
    AnahtarSatiri(
        stringResource(R.string.vk_spektrum_ekle), null, ayar.acik, { degis(ayar.copy(acik = it)) }, durumYazisi = true
    )
    if (!ayar.acik) {
        Text(stringResource(R.string.vk_spektrum_kapali_not), color = yazi.copy(alpha = 0.6f), fontSize = 12.sp)
        return
    }
    Spacer(Modifier.height(6.dp))
    Text(stringResource(R.string.vk_stil), color = yazi.copy(alpha = 0.7f), fontSize = 12.sp)
    Spacer(Modifier.height(4.dp))
    val stiller = listOf(
        SpektrumStil.KLASIK to R.string.vk_stil_klasik,
        SpektrumStil.NEON_DALGA to R.string.vk_stil_neon,
        SpektrumStil.HALKA to R.string.vk_stil_halka,
        SpektrumStil.AYNA to R.string.vk_stil_ayna
    )
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((stil, ad) in stiller) {
            StudyoHap(stringResource(ad), ayar.stil == stil, Modifier) { degis(ayar.copy(stil = stil)) }
        }
    }
    Spacer(Modifier.height(10.dp))
    Text(stringResource(R.string.sv_renk), color = yazi.copy(alpha = 0.7f), fontSize = 12.sp)
    Spacer(Modifier.height(6.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        palet.forEachIndexed { i, c ->
            val secili = ayar.renkNo == i
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(c)
                    .border(if (secili) 3.dp else 1.dp, if (secili) yazi else yazi.copy(alpha = 0.3f), CircleShape)
                    .clickable { degis(ayar.copy(renkNo = i)) }
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// 3) YERLEŞİM
// ---------------------------------------------------------------------------------------------

@Composable
internal fun YerlesimPaneli(oran: Float, sec: (YerSablonu) -> Unit) {
    val yazi = MaterialTheme.colorScheme.onSurface
    Text(stringResource(R.string.vk_yerlesim_not), color = yazi.copy(alpha = 0.65f), fontSize = 12.sp)
    Spacer(Modifier.height(8.dp))
    val liste = listOf(
        YerSablonu.ALT_SERIT to R.string.vk_yer_alt,
        YerSablonu.ORTA_SAHNE to R.string.vk_yer_orta,
        YerSablonu.SAG_ALT to R.string.vk_yer_sag_alt,
        YerSablonu.UST_BASLIK to R.string.vk_yer_ust
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((s, ad) in liste) {
            YerlesimKarti(stringResource(ad), s, oran, Modifier.weight(1f)) { sec(s) }
        }
    }
}

/** Şablon kartı: sahnenin küçük resmi üzerinde spektrumun duracağı yer neon yeşille gösterilir. */
@Composable
private fun YerlesimKarti(ad: String, sablon: YerSablonu, oran: Float, modifier: Modifier, tikla: () -> Unit) {
    val ton = LocalTon.current
    val cs = MaterialTheme.colorScheme
    // Küçük resimde klasik kutuyu göster (halka seçiliyse de yer aynı)
    val ornek = SpektrumAyar().yerlestir(sablon, oran)
    Box(modifier.padding(bottom = 3.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ lerp(ton(), Color.White, 0.08f) }, 16.dp, 3.dp)
                .clickable(onClick = tikla)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val tw = 30.dp
            val th = tw / oran
            Canvas(Modifier.size(tw, th.coerceAtMost(54.dp)).clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = 0.4f))) {
                val kw = size.width * ornek.genislik
                val kh = size.height * ornek.yukseklik
                drawRoundRect(
                    cs.primary,
                    Offset(size.width * ornek.x - kw / 2f, size.height * ornek.merkezY - kh / 2f),
                    Size(kw, kh),
                    CornerRadius(2.dp.toPx())
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                ad, color = cs.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center, maxLines = 2, lineHeight = 13.sp
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// 4) FORMAT
// ---------------------------------------------------------------------------------------------

@Composable
internal fun FormatPaneli(
    bicim: SpektrumBicim, bicimDegis: (SpektrumBicim) -> Unit,
    kalite: SpektrumKalite, kaliteDegis: (SpektrumKalite) -> Unit
) {
    val yazi = MaterialTheme.colorScheme.onSurface
    Text(stringResource(R.string.vk_oran), color = yazi.copy(alpha = 0.7f), fontSize = 12.sp)
    Spacer(Modifier.height(4.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StudyoSegment(stringResource(R.string.vk_dikey), bicim == SpektrumBicim.DIKEY, Modifier.weight(1f)) { bicimDegis(SpektrumBicim.DIKEY) }
        StudyoSegment(stringResource(R.string.vk_yatay_oran), bicim == SpektrumBicim.YATAY, Modifier.weight(1f)) { bicimDegis(SpektrumBicim.YATAY) }
    }
    Spacer(Modifier.height(10.dp))
    Text(stringResource(R.string.vk_cozunurluk), color = yazi.copy(alpha = 0.7f), fontSize = 12.sp)
    Spacer(Modifier.height(4.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (k in SpektrumKalite.values()) {
            StudyoSegment(k.etiket, kalite == k, Modifier.weight(1f)) { kaliteDegis(k) }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Ortak küçük bileşenler (uygulamanın kalın yüzey stiliyle)
// ---------------------------------------------------------------------------------------------

/** Etiket + (isteğe bağlı) alt yazı + sağda anahtar. Satırın tamamı dokunulabilir. */
@Composable
internal fun AnahtarSatiri(
    baslik: String, alt: String?, acik: Boolean, degis: (Boolean) -> Unit, durumYazisi: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { degis(!acik) }
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(baslik, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (alt != null) Text(alt, color = cs.onSurface.copy(alpha = 0.6f), fontSize = 11.sp)
        }
        if (durumYazisi) {
            Text(
                stringResource(if (acik) R.string.vk_acik else R.string.vk_kapali),
                color = if (acik) cs.primary else cs.onSurface.copy(alpha = 0.6f),
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.width(8.dp))
        }
        Switch(checked = acik, onCheckedChange = degis)
    }
}

/** Seçim çipi; seçili olan tema vurgu rengini alır. */
@Composable
internal fun StudyoHap(yazi: String, secili: Boolean, modifier: Modifier, tikla: () -> Unit) {
    val ton = LocalTon.current
    val cs = MaterialTheme.colorScheme
    Box(modifier.padding(bottom = 3.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ if (secili) cs.primary else lerp(ton(), Color.White, 0.10f) }, 50.dp, 3.dp)
                .clickable(onClick = tikla)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                yazi,
                color = if (secili) cs.onPrimary else cs.onSurface,
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Format paneli için biraz daha büyük segment düğmesi. */
@Composable
private fun StudyoSegment(yazi: String, secili: Boolean, modifier: Modifier, tikla: () -> Unit) {
    val ton = LocalTon.current
    val cs = MaterialTheme.colorScheme
    Box(modifier.padding(bottom = 3.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ if (secili) cs.primary else lerp(ton(), Color.White, 0.14f) }, 50.dp, 3.dp)
                .clickable(onClick = tikla)
                .padding(vertical = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                yazi,
                color = if (secili) cs.onPrimary else cs.onSurface,
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
            )
        }
    }
}

/** Dosya/şarkı seçme satırı: solda simge, başlık ve seçilen öğenin adı. */
@Composable
internal fun SecimKarti(simge: ImageVector, baslik: String, deger: String, tikla: () -> Unit) {
    val ton = LocalTon.current
    val yazi = MaterialTheme.colorScheme.onSurface
    Box(Modifier.fillMaxWidth().padding(bottom = 3.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .kalinYuzey({ lerp(ton(), Color.White, 0.08f) }, 18.dp, 3.dp)
                .clickable(onClick = tikla)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(simge, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(baslik, color = yazi.copy(alpha = 0.65f), fontSize = 11.sp)
                Text(
                    deger, color = yazi, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
