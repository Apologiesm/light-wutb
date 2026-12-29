package com.lightwutb.app

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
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
import com.lightwutb.app.playback.PlaybackActionReceiver
import com.lightwutb.app.playback.PlaybackCoordinator
import com.lightwutb.app.playback.PlaybackService
import com.lightwutb.app.playback.VideoPlaybackState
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
    private var pipEnterRequested = false
    private lateinit var statsStore: UsageStatsStore
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Registered at construction time (before STARTED); launched lazily on the first playback
    // or when the user enables background play, never during cold start.
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        Log.i(TAG, "POST_NOTIFICATIONS granted=$granted")
    }

    private val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }.onFailure {
                Log.w(TAG, "Notification permission request failed", it)
            }
        }
    }

    private val videoStateListener: (VideoPlaybackState) -> Unit = { state ->
        updatePipParams(state)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Build the Rust adblock engine off the main thread so the first frame is instant.
        ioScope.launch {
            AdBlockBridge.initialize(applicationContext)
        }
        statsStore = UsageStatsStore(applicationContext)
        PlaybackCoordinator.init(applicationContext)
        PlaybackCoordinator.bindVideoStateListener(videoStateListener)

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
        pipEnterRequested = false
        isForeground = true
        PlaybackCoordinator.init(applicationContext)
        PlaybackCoordinator.bindPermissionRequester(requestNotificationPermission)
        updatePipParams(PlaybackCoordinator.currentVideoState())
    }

    override fun onPause() {
        isForeground = false
        PlaybackCoordinator.bindPermissionRequester(null)
        // Never pause media in onPause(): PiP transitions and background audio both need it alive.
        runCatching { CookieManager.getInstance().flush() }
            .onFailure { Log.w(TAG, "Cookie flush failed", it) }
        super.onPause()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val state = PlaybackCoordinator.currentVideoState()
        if (!state.hasMedia || !state.isPlaying) return

        // API 26-30: no auto-enter PiP. Enter manually when a video is playing.
        // API 31+: auto-enter is armed via PictureInPictureParams.setAutoEnterEnabled.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            maybeEnterPipForLeaveHint()
        } else {
            // Prevent onStop() from pausing during the system auto-enter PiP transition.
            pipEnterRequested = true
        }
    }

    override fun onStop() {
        // Pause only when background play is OFF and we are not in PiP. This runs after PiP
        // transitions settle, so it won't kill audio during auto-enter PiP.
        val inPip = isInPictureInPictureMode || pipEnterRequested
        pipEnterRequested = false
        if (!inPip && !isChangingConfigurations) {
            PlaybackCoordinator.onAppBackgrounded()
        }
        super.onStop()
    }

    private fun enterVideoPip() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val params = buildPipParams(PlaybackCoordinator.currentVideoState()) ?: return
        pipEnterRequested = true
        runCatching {
            enterPictureInPictureMode(params)
        }.onFailure {
            pipEnterRequested = false
            Log.w(TAG, "enterPictureInPictureMode failed", it)
        }
    }

    private fun maybeEnterPipForLeaveHint() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (isInPictureInPictureMode) return
        val state = PlaybackCoordinator.currentVideoState()
        if (!state.hasMedia || !state.isPlaying) return
        val params = buildPipParams(state) ?: return
        pipEnterRequested = true
        runCatching { enterPictureInPictureMode(params) }
            .onFailure {
                pipEnterRequested = false
                Log.w(TAG, "Auto PiP on leave failed", it)
            }
    }

    private fun updatePipParams(state: VideoPlaybackState) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val params = buildPipParams(state) ?: return
        runCatching { setPictureInPictureParams(params) }
            .onFailure { Log.w(TAG, "setPictureInPictureParams failed", it) }
    }

    private fun buildPipParams(state: VideoPlaybackState): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(pipAspectRatio(state.width, state.height))
            .setActions(pipActions(state.isPlaying && state.hasMedia))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(state.hasMedia && state.isPlaying)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun pipAspectRatio(width: Int, height: Int): Rational {
        val safeWidth = width.coerceAtLeast(1)
        val safeHeight = height.coerceAtLeast(1)
        val ratio = safeWidth.toFloat() / safeHeight.toFloat()
        val clamped = ratio.coerceIn(MIN_PIP_ASPECT, MAX_PIP_ASPECT)
        return Rational((clamped * 10000f).toInt().coerceAtLeast(1), 10000)
    }

    private fun pipActions(isPlaying: Boolean): List<RemoteAction> {
        val playPauseAction = if (isPlaying) {
            RemoteAction(
                Icon.createWithResource(this, R.drawable.ic_notif_pause),
                "Pause",
                "Pause",
                pipActionPendingIntent(PlaybackService.CMD_PAUSE, 20)
            )
        } else {
            RemoteAction(
                Icon.createWithResource(this, R.drawable.ic_notif_play),
                "Play",
                "Play",
                pipActionPendingIntent(PlaybackService.CMD_PLAY, 21)
            )
        }

        val seekBack = RemoteAction(
            Icon.createWithResource(this, android.R.drawable.ic_media_rew),
            "Back 10 seconds",
            "Back 10 seconds",
            pipActionPendingIntent(PlaybackService.CMD_SEEK_BACK, 22)
        )

        val seekForward = RemoteAction(
            Icon.createWithResource(this, android.R.drawable.ic_media_ff),
            "Forward 10 seconds",
            "Forward 10 seconds",
            pipActionPendingIntent(PlaybackService.CMD_SEEK_FORWARD, 23)
        )

        return listOf(seekBack, playPauseAction, seekForward)
    }

    private fun pipActionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, PlaybackActionReceiver::class.java).apply {
            this.action = action
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(this, requestCode, intent, flags)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipEnterRequested = false
        inPipMode = isInPictureInPictureMode
    }

    override fun onDestroy() {
        PlaybackCoordinator.bindPermissionRequester(null)
        PlaybackCoordinator.bindVideoStateListener(null)
        // Finishing for good (Back / removed task): stop audio and tear the notification down.
        if (isFinishing) {
            PlaybackCoordinator.shutdown()
        }
        ioScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LightWutbActivity"
        private const val MAX_PIP_ASPECT = 2.39f
        private const val MIN_PIP_ASPECT = 1f / 2.39f
    }
}