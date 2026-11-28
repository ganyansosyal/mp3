package com.ganyansosyal.mp3

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Dışa aktarma penceresi. Önce aktif modu özetler ("Spektrumlu Video Klip • 1080p Full HD" veya
 * "Sadece Arka Plan + Ses • 1080p Full HD") ve ayrıntıları listeler; başlatınca aynı pencerede ilerleme gösterir.
 */
@Composable
internal fun StudyoDisaAktar(
    ozet: String,
    ayrintilar: List<Pair<String, String>>,
    kaydediliyor: Boolean,
    ilerleme: Float,
    basla: () -> Unit,
    iptal: () -> Unit,
    kapat: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val yazi = cs.onSurface
    AltSayfa(stringResource(R.string.vk_disa_aktar), Ikon.Esitleyici, { if (!kaydediliyor) kapat() }) {
        if (!kaydediliyor) {
            // Aktif mod özeti
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.primary.copy(alpha = 0.16f))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text(ozet, color = cs.primary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            for ((ad, deger) in ayrintilar) {
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(ad, color = yazi.copy(alpha = 0.6f), fontSize = 13.sp)
                    Spacer(Modifier.width(16.dp))
                    Text(
                        deger, color = yazi, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.vk_export_not), color = yazi.copy(alpha = 0.55f), fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))
            SarkiKirpDugme(stringResource(R.string.vk_export_basla), true, Modifier.fillMaxWidth(), basla)
        } else {
            Text(ozet, color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.sv_isleniyor), color = yazi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { ilerleme.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = cs.primary,
                trackColor = yazi.copy(alpha = 0.15f)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "%" + (ilerleme * 100).toInt(),
                color = yazi.copy(alpha = 0.7f), fontSize = 13.sp,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.sv_bekle), color = yazi.copy(alpha = 0.6f), fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            SarkiKirpDugme(stringResource(R.string.iptal), false, Modifier.fillMaxWidth(), iptal)
        }
    }
}
