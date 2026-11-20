package com.ganyansosyal.mp3

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Mp3Tema { Ana() }
        }
    }
}

@Composable
fun Ana() {
    var sekme by remember { mutableIntStateOf(0) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { UstBar(sekme) { sekme = it } },
        bottomBar = { MiniOynatici() }
    ) { bosluk ->
        Box(
            modifier = Modifier.padding(bosluk).fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(if (sekme == 0) R.string.bos_muzik else R.string.bos_liste),
                color = Color.Gray
            )
        }
    }
}

@Composable
fun UstBar(secili: Int, sec: (Int) -> Unit) {
    Column(Modifier.background(BarMavi).statusBarsPadding()) {
        Text(
            text = stringResource(R.string.app_name),
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        )
        TabRow(
            selectedTabIndex = secili,
            containerColor = BarMavi,
            contentColor = Color.White
        ) {
            Tab(
                selected = secili == 0,
                onClick = { sec(0) },
                text = { Text(stringResource(R.string.sekme_muzik)) }
            )
            Tab(
                selected = secili == 1,
                onClick = { sec(1) },
                text = { Text(stringResource(R.string.sekme_liste)) }
            )
        }
    }
}

@Composable
fun MiniOynatici() {
    Surface(color = BarMavi, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.navigationBarsPadding().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Kart)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.cal_yok),
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(stringResource(R.string.sanatci_yok), color = Color.LightGray)
            }
            Text("⏮", color = Color.White, fontSize = 22.sp, modifier = Modifier.padding(6.dp))
            Text("▶", color = Color.White, fontSize = 26.sp, modifier = Modifier.padding(6.dp))
            Text("⏭", color = Color.White, fontSize = 22.sp, modifier = Modifier.padding(6.dp))
        }
    }
}
