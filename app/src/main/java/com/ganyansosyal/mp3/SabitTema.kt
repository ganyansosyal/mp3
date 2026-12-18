package com.ganyansosyal.mp3

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Sabit tema: açıkken her ekran seçilen tonu kullanır, kapalıyken kapak rengi geçerlidir. */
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

    var acik by mutableStateOf(false)
        private set
    var secili by mutableStateOf(0)
        private set
    private var yuklendi = false

    /** Sabit tema kapalıysa null. */
    val ton: Color? get() = if (acik) tonlar[secili].first else null

    fun yukle(c: Context) {
        if (yuklendi) return
        yuklendi = true
        val p = c.getSharedPreferences("sabit_tema", Context.MODE_PRIVATE)
        acik = p.getBoolean("acik", false)
        secili = p.getInt("secili", 0).coerceIn(0, tonlar.lastIndex)
    }

    fun ayarla(c: Context, yeniAcik: Boolean = acik, yeniSecili: Int = secili) {
        acik = yeniAcik
        secili = yeniSecili
        c.getSharedPreferences("sabit_tema", Context.MODE_PRIVATE).edit()
            .putBoolean("acik", acik).putInt("secili", secili).apply()
    }
}

/** Menüdeki düğme; açılınca altında renk seçenekleri görünür. */
@Composable
fun SabitTemaKarti() {
    val c = LocalContext.current
    val ton = LocalTon.current
    val turkce = c.resources.configuration.locales[0].language == "tr"
    val kaydir by animateDpAsState(if (SabitTema.acik) 20.dp else 0.dp, label = "temaDugme")

    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)
            .kalinYuzey({ kartZemin(ton(), false) }, 24.dp, 4.dp)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(SabitTema.acik, role = Role.Switch) { SabitTema.ayarla(c, yeniAcik = it) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(44.dp, 24.dp)
                    .clip(CircleShape)
                    .background(if (SabitTema.acik) Vurgu else Color(0x55FFFFFF))
                    .padding(3.dp)
            ) {
                Box(Modifier.offset(x = kaydir).size(18.dp).clip(CircleShape).background(Color.White))
            }
            Spacer(Modifier.width(8.dp))
            Text(if (turkce) "Sabit tema" else "Fixed theme", color = Color.White, fontSize = 15.sp)
        }
        AnimatedVisibility(SabitTema.acik) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                SabitTema.hepsi.forEachIndexed { i, (renk, ad, adEn) ->
                    val secildi = SabitTema.secili == i
                    Column(
                        Modifier.selectable(secildi, role = Role.RadioButton) { SabitTema.ayarla(c, yeniSecili = i) },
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
    }
}
