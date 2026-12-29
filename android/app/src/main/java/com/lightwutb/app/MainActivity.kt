package com.lightwutb.app

import android.Manifest
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.Rational
import android.webkit.CookieManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.lightwutb.app.data.UsageStatsStore
import com.lightwutb.app.playback.PlaybackCoordinator
import com.lightwutb.app.ui.CrashScreen
import com.lightwutb.app.ui.LightWutbScreen
import com.lightwutb.app.ui.LightWutbTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var inPipMode by mutableStateOf(false)
    private var isForeground by mutableStateOf(false)
    private lateinit var statsStore: UsageStatsStore
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Registered at construction time (before STARTED); launched lazily on the first playback
    // or when the user enables background play, never during cold start.
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        Log.i("LightWutbPlayback", "POST_NOTIFICATIONS granted=$granted")
    }

    private val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }.onFailure {
                Log.w("LightWutbPlayback", "Notification permission request failed", it)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Build the Rust adblock engine off the main thread so the first frame is instant.
        ioScope.launch {
            AdBlockBridge.initialize(applicationContext)
        }
        statsStore = UsageStatsStore(applicationContext)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#050506")),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#050506"))
        )

        val pendingCrash = CrashCatcher.readPending(applicationContext)

        setContent {
            LightWutbTheme {
                var crashReport by remember { mutableStateOf(pendingCrash) }
                val report = crashReport
                if (report != null) {
                    CrashScreen(
                        report = report,
                        onDismiss = {
                            CrashCatcher.clear(applicationContext)
                            crashReport = null
                        }
                    )
                } else {
                    LightWutbScreen(
                        statsStore = statsStore,
                        isForeground = isForeground,
                        inPipMode = inPipMode,
                        onEnterPip = { enterVideoPip() }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isForeground = true
        PlaybackCoordinator.init(applicationContext)
        PlaybackCoordinator.bindPermissionRequester(requestNotificationPermission)
    }

    override fun onPause() {
        isForeground = false
        PlaybackCoordinator.bindPermissionRequester(null)
        // Background playback ON (default): keep audio + MediaSession running. When OFF, pause
        // as soon as the app leaves the foreground (PiP keeps playing).
        if (!isInPictureInPictureMode) {
            PlaybackCoordinator.onAppBackgrounded()
        }
        // Persist WebView cookies on the UI thread, never let a flush failure crash the app.
        runCatching { CookieManager.getInstance().flush() }
            .onFailure { android.util.Log.w("LightWutb", "Cookie flush failed", it) }
        super.onPause()
    }

    private fun enterVideoPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }.onFailure { android.util.Log.w("LightWutb", "PiP failed", it) }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipMode = isInPictureInPictureMode
    }

    override fun onDestroy() {
        PlaybackCoordinator.bindPermissionRequester(null)
        // Finishing for good (Back / removed task): stop audio and tear the notification down.
        if (isFinishing) {
            PlaybackCoordinator.shutdown()
        }
        ioScope.cancel()
        super.onDestroy()
    }
}

