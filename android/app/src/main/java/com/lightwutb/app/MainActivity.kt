package com.lightwutb.app

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.webkit.CookieManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.lightwutb.app.data.UsageStatsStore
import com.lightwutb.app.ForegroundService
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Build the Rust adblock engine off the main thread so the first frame is instant.
        ioScope.launch {
            AdBlockBridge.initialize(applicationContext)
        }
        statsStore = UsageStatsStore(applicationContext)

        // Start foreground media service so audio survives Home press / lock-screen
        ForegroundService.startForeground(this)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#04060A")),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#04060A"))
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
    }

    override fun onPause() {
        isForeground = false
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
        ioScope.cancel()
        super.onDestroy()
    }
}
