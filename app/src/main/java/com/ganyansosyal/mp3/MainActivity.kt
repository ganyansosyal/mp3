package com.ganyansosyal.mp3

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            Mp3Tema {
                val model: Mp3Model = viewModel()
                val ctx = LocalContext.current
                val ses = if (Build.VERSION.SDK_INT >= 33) {
                    Manifest.permission.READ_MEDIA_AUDIO
                } else {
                    Manifest.permission.READ_EXTERNAL_STORAGE
                }
                val istek = if (Build.VERSION.SDK_INT >= 33) {
                    arrayOf(ses, Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    arrayOf(ses)
                }
                val baslat = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { sonuc ->
                    val ok = sonuc[ses] == true
                    model.izinVar = ok
                    if (ok) model.tara()
                }
                LaunchedEffect(Unit) {
                    val verildi = ContextCompat.checkSelfPermission(ctx, ses) ==
                        PackageManager.PERMISSION_GRANTED
                    model.izinVar = verildi
                    if (verildi) model.tara() else baslat.launch(istek)
                }
                Ana(model) { baslat.launch(istek) }
            }
        }
    }
}
