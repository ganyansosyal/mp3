package com.ganyansosyal.mp3

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Sabit tema: her ekran kullanıcının seçtiği tonu kullanır (kapak rengine göre değişim yok). */
object SabitTema {
    // Tonlar ekran görüntülerinin en üst pikselinden ölçüldü
    private val tonlar = listOf(
        Triple(Color(0xFF576D85), "Mavi gri", "Slate"),
        Triple(Color(0xFF757575), "Gri", "Gray"),
        Triple(Color(0xFF7F4F41), "Kahve", "Brown"),
        Triple(Color(0xFF2D677F), "Petrol", "Teal"),
        Triple(Color(0xFF315249), "Yeşil", "Green"),
        Triple(Color(0xFF382423), "Koyu kahve", "Dark brown")
    )
    val hepsi get() = tonlar

    private const val VARSAYILAN = 3 // Petrol

    var secili by mutableStateOf(VARSAYILAN)
        private set
    private var yuklendi = false

    /** Her ekranın kullandığı ton: Noel/2027 modu açıksa kadife bordo, değilse seçili sabit tema. */
    val ton: Color get() = if (Noel.acik) NoelZemin else tonlar[secili].first

    fun yukle(c: Context) {
        if (yuklendi) return
        yuklendi = true
        val p = c.getSharedPreferences("sabit_tema", Context.MODE_PRIVATE)
        // Eskiden sabit temayı açmış kullanıcı seçtiği rengi korur; diğerleri Yeşil ile başlar
        secili = if (p.getBoolean("acik", false)) p.getInt("secili", VARSAYILAN).coerceIn(0, tonlar.lastIndex)
        else p.getInt("secili_v2", VARSAYILAN).coerceIn(0, tonlar.lastIndex)
    }

    fun ayarla(c: Context, yeniSecili: Int) {
        // Noel döneminde (31 Ocak'a kadar) tema rengi kilitli: seçim yapılamaz
        if (Noel.donemde) return
        secili = yeniSecili
        c.getSharedPreferences("sabit_tema", Context.MODE_PRIVATE).edit()
            .putBoolean("acik", false).putInt("secili_v2", secili).apply()
    }
}

/** Menüdeki kart: solda simge, ortada başlık + seçili renk adı, sağda aç/kapa anahtarı. Açılınca renkler görünür. */
@Composable
fun SabitTemaKarti() {
    val c = LocalContext.current
    val ton = LocalTon.current
    val turkce = c.resources.configuration.locales[0].language == "tr"
    var acik by remember { mutableStateOf(false) }
    val secili = SabitTema.hepsi[SabitTema.secili]
    val noel = Noel.acik
    val kilit = Noel.donemde // Noel dönemi: renkler kilitli

    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)
            .kalinYuzey({ kartZemin(ton(), acik) }, 24.dp, 4.dp)
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(if (acik) AktifIkonZemin else Yuzey),
                contentAlignment = Alignment.Center
            ) {
                Icon(Ikon.Palet, null, tint = if (acik) Vurgu else Color.White, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (turkce) "Tema rengi" else "Theme color", color = Color.White, fontSize = 15.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if (noel) NoelZemin else secili.first))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (noel) "Noel 2027" else if (turkce) secili.second else secili.third,
                        color = if (acik) Vurgu else Soluk, fontSize = 12.sp
                    )
                }
            }
            Switch(
                checked = acik,
                onCheckedChange = { acik = it },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.Black,
                    checkedTrackColor = Vurgu,
                    uncheckedThumbColor = Soluk,
                    uncheckedTrackColor = Yuzey
                )
            )
        }
        AnimatedVisibility(acik) {
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp)
                    .then(if (kilit) Modifier.alpha(0.4f) else Modifier),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SabitTema.hepsi.forEachIndexed { i, (renk, ad, adEn) ->
                    val secildi = !noel && SabitTema.secili == i
                    Column(
                        if (kilit) Modifier else Modifier.selectable(secildi, role = Role.RadioButton) { SabitTema.ayarla(c, i) },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier
                                .size(32.dp)
                                .border(2.dp, if (secildi) Vurgu else Color(0x55FFFFFF), CircleShape)
                                .padding(4.dp)
                                .clip(CircleShape)
                                .background(renk)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(if (turkce) ad else adEn, color = if (secildi) Color.White else Soluk, fontSize = 10.sp, maxLines = 1)
                    }
                }
            }
        }
        if (acik && kilit) {
            Text(
                if (turkce) "Noel süresince kilitli (31 Ocak'a kadar)" else "Locked during Christmas (until Jan 31)",
                color = Soluk, fontSize = 11.sp,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
    }
}
