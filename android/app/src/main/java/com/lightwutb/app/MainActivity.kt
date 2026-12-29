package com.lightwutb.app

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lightwutb.app.data.UsageStatsStore
import com.lightwutb.app.ui.LightWutbScreen
import com.lightwutb.app.ui.LightWutbTheme

class MainActivity : ComponentActivity() {
    private var inPipMode by mutableStateOf(false)
    private var isForeground by mutableStateOf(false)
    private lateinit var statsStore: UsageStatsStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        AdBlockBridge.initialize(applicationContext)
        statsStore = UsageStatsStore(applicationContext)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#0B111C")),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#06080D"))
        )

        setContent {
            LightWutbTheme {
                LightWutbScreen(
                    statsStore = statsStore,
                    isForeground = isForeground,
                    inPipMode = inPipMode,
                    onEnterPip = { enterVideoPip() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isForeground = true
    }

    override fun onPause() {
        isForeground = false
        super.onPause()
    }

    private fun enterVideoPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipMode = isInPictureInPictureMode
    }
}
