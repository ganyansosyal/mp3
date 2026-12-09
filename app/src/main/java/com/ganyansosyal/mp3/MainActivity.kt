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
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability

class MainActivity : ComponentActivity() {
    private lateinit var guncelleme: AppUpdateManager
    private var guncellemeAcik = false
    private val guncellemeSonuc = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        guncellemeAcik = false
        // Zorunlu güncelleme: kullanıcı vazgeçerse uygulama kapanır
        if (r.resultCode != RESULT_OK) finishAffinity()
    }

    override fun onResume() {
        super.onResume()
        if (guncellemeAcik) return
        guncelleme.appUpdateInfo.addOnSuccessListener { bilgi ->
            val guncellemeVar = bilgi.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE ||
                bilgi.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
            if (guncellemeVar && bilgi.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) && !guncellemeAcik) {
                guncellemeAcik = true
                guncelleme.startUpdateFlowForResult(
                    bilgi, guncellemeSonuc,
                    AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        guncelleme = AppUpdateManagerFactory.create(this)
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
                val video = if (Build.VERSION.SDK_INT >= 33) {
                    Manifest.permission.READ_MEDIA_VIDEO
                } else {
                    Manifest.permission.READ_EXTERNAL_STORAGE
                }
                val istek = if (Build.VERSION.SDK_INT >= 33) {
                    arrayOf(ses, video, Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    arrayOf(ses)
                }
                val baslat = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { sonuc ->
                    val ok = sonuc[ses] == true
                    model.izinVar = ok
                    if (ok) model.tara()
                    val vok = if (Build.VERSION.SDK_INT >= 33) sonuc[video] == true else ok
                    model.videoIzin = vok
                    if (vok) model.videoTara()
                }
                LaunchedEffect(Unit) {
                    val verildi = ContextCompat.checkSelfPermission(ctx, ses) ==
                        PackageManager.PERMISSION_GRANTED
                    model.izinVar = verildi
                    val videoVerildi = ContextCompat.checkSelfPermission(ctx, video) ==
                        PackageManager.PERMISSION_GRANTED
                    model.videoIzin = videoVerildi
                    if (videoVerildi) model.videoTara()
                    if (verildi) model.tara() else baslat.launch(istek)
                }
                androidx.compose.runtime.DisposableEffect(Unit) {
                    val etkinlik = ctx as ComponentActivity
                    val gozcu = androidx.lifecycle.LifecycleEventObserver { _, olay ->
                        if (olay == androidx.lifecycle.Lifecycle.Event.ON_RESUME) model.tamErisimYenile()
                    }
                    etkinlik.lifecycle.addObserver(gozcu)
                    onDispose { etkinlik.lifecycle.removeObserver(gozcu) }
                }
                Ana(model) { baslat.launch(istek) }
                SurumKontrol()
            }
        }
    }
}
