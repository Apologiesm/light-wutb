package com.lightwutb.app

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.Rational
import android.webkit.CookieManager
import android.webkit.WebView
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
import com.lightwutb.app.data.AppSettings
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
    private var wasPlayingBeforePip = false
    private var pipAutoEnterRequestedAtMs = 0L
    private lateinit var statsStore: UsageStatsStore
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pipResumeHandler = Handler(Looper.getMainLooper())
    private val pipResumeCallbacks = mutableListOf<Runnable>()

    @Volatile private var browseWebViewRef: WebView? = null
    @Volatile private var playerWebViewRef: WebView? = null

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

    @Volatile private var lastPlayingSeenAtMs: Long = 0L
    @Volatile private var lastPipResumeScheduleAtMs: Long = 0L
    @Volatile private var pipExitAtMs: Long = 0L

    private val videoStateListener: (VideoPlaybackState) -> Unit = { state ->
        if (state.isPlaying && state.hasMedia) {
            lastPlayingSeenAtMs = SystemClock.elapsedRealtime()
        }
        updatePipParams(state)
        // If playback drops while in/entering PiP (YouTube/page pause), nudge resume.
        val inPipNow = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) isInPictureInPictureMode else inPipMode
        val inPipTransition = pipEnterRequested ||
            (pipAutoEnterRequestedAtMs > 0L &&
                (SystemClock.elapsedRealtime() - pipAutoEnterRequestedAtMs) <= AUTO_PIP_TRANSITION_GRACE_MS)
        if ((inPipNow || inPipTransition) && state.hasMedia && !state.isPlaying &&
            wasPlayingBeforePip && !PlaybackCoordinator.isUserExplicitlyPaused()
        ) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastPipResumeScheduleAtMs > 1_500L) {
                lastPipResumeScheduleAtMs = now
                schedulePipResumeChecks()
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
                        onEnterPip = { enterVideoPip() },
                        onBrowseWebViewChanged = { browseWebViewRef = it },
                        onPlayerWebViewChanged = { playerWebViewRef = it }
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
        val state = PlaybackCoordinator.currentVideoState()
        Log.i(
            TAG,
            "onPause() isPip=$isInPictureInPictureMode pipEnterRequested=$pipEnterRequested " +
                "isChangingConfigurations=$isChangingConfigurations isFinishing=$isFinishing " +
                "hasMedia=${state.hasMedia} isPlaying=${state.isPlaying} " +
                "userPaused=${PlaybackCoordinator.isUserExplicitlyPaused()} " +
                "bgPlay=${AppSettings.isBackgroundPlayEnabled(this)}"
        )
        isForeground = false
        PlaybackCoordinator.bindPermissionRequester(null)
        // Never pause media in onPause(): PiP transitions and background audio both need it alive.
        // (No webView.onPause()/pauseTimers()/JS pause() here by design.)
        runCatching { CookieManager.getInstance().flush() }
            .onFailure { Log.w(TAG, "Cookie flush failed", it) }
        super.onPause()
    }

    private fun wasRecentlyPlaying(windowMs: Long = 8_000L): Boolean {
        val last = lastPlayingSeenAtMs
        return last > 0L && (SystemClock.elapsedRealtime() - last) <= windowMs
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val state = PlaybackCoordinator.currentVideoState()
        val userPaused = PlaybackCoordinator.isUserExplicitlyPaused()
        val recentlyPlaying = wasRecentlyPlaying()
        Log.i(
            PIP_TAG,
            "onUserLeaveHint() sdk=${Build.VERSION.SDK_INT} isPip=$isInPictureInPictureMode " +
                "pipEnterRequested=$pipEnterRequested hasMedia=${state.hasMedia} isPlaying=${state.isPlaying} " +
                "position=${state.positionSec} userPaused=$userPaused recentlyPlaying=$recentlyPlaying " +
                "bgPlay=${AppSettings.isBackgroundPlayEnabled(this)}"
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        // Enter PiP when media is playing, or when it looks like playback was active but got
        // paused by a visibility transition (not by the user). Never fight an explicit user pause.
        val looksLikeActivePlayback =
            state.hasMedia && (
                state.isPlaying ||
                    (!userPaused && state.positionSec > 0.5 && recentlyPlaying) ||
                    (!userPaused && recentlyPlaying)
                )
        if (!looksLikeActivePlayback) return

        wasPlayingBeforePip = !userPaused && (state.isPlaying || recentlyPlaying)
        // API 26-30: no auto-enter PiP. Enter manually when a video is playing.
        // API 31+: auto-enter is armed via PictureInPictureParams.setAutoEnterEnabled,
        // but also attempt manual entry as a defensive fallback for OEM quirks.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            maybeEnterPipForLeaveHint()
        } else {
            // Prevent onStop() from pausing during the system auto-enter PiP transition.
            pipEnterRequested = true
            pipAutoEnterRequestedAtMs = SystemClock.elapsedRealtime()
            Log.i(
                PIP_TAG,
                "Armed auto-PiP transition (API31+) wasPlayingBeforePip=$wasPlayingBeforePip " +
                    "userPaused=$userPaused"
            )
            // Defensive fallback: some OEMs ignore auto-enter; manual enter is safe here.
            // Do not clear grace flags on failure (system auto-enter may already be in flight).
            val params = buildPipParams(state)
            if (params != null) {
                runCatching { enterPictureInPictureMode(params) }
                    .onFailure { Log.w(PIP_TAG, "Manual PiP fallback on API31+ failed (auto-enter may still proceed)", it) }
            }
        }
        // If YouTube paused due to visibility/focus transitions, nudge it back (only when
        // we believe the user was playing and did not explicitly pause).
        if (wasPlayingBeforePip) {
            schedulePipResumeChecks()
        }
    }

    override fun onStop() {
        val state = PlaybackCoordinator.currentVideoState()
        val inPip = isInPictureInPictureMode || pipEnterRequested
        val autoPipTransitionPending =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                pipAutoEnterRequestedAtMs > 0L &&
                (SystemClock.elapsedRealtime() - pipAutoEnterRequestedAtMs) <= AUTO_PIP_TRANSITION_GRACE_MS &&
                state.hasMedia &&
                (state.isPlaying || wasPlayingBeforePip)
        val bgPlay = AppSettings.isBackgroundPlayEnabled(this)
        val shouldPauseForBackground =
            !inPip && !autoPipTransitionPending && !isChangingConfigurations && !bgPlay
        Log.i(
            TAG,
            "onStop() isPip=$isInPictureInPictureMode pipEnterRequested=$pipEnterRequested " +
                "autoPipTransitionPending=$autoPipTransitionPending changing=$isChangingConfigurations " +
                "finishing=$isFinishing bgPlay=$bgPlay hasMedia=${state.hasMedia} isPlaying=${state.isPlaying} " +
                "userPaused=${PlaybackCoordinator.isUserExplicitlyPaused()} wasPlayingBeforePip=$wasPlayingBeforePip " +
                "shouldPauseForBackground=$shouldPauseForBackground"
        )
        pipEnterRequested = false
        if (inPip) {
            // Keep a short grace window so a follow-up lifecycle edge doesn't pause mid-transition.
            pipAutoEnterRequestedAtMs = SystemClock.elapsedRealtime()
        } else if (!autoPipTransitionPending) {
            pipAutoEnterRequestedAtMs = 0L
        }
        if (shouldPauseForBackground) {
            // No webView.onPause()/pauseTimers() here; coordinator only dispatches JS pause
            // when background play is OFF and we're not in/entering PiP.
            PlaybackCoordinator.onAppBackgrounded()
        }
        super.onStop()
    }

    private fun cancelPipResumeChecks(reason: String) {
        if (pipResumeCallbacks.isEmpty()) return
        val count = pipResumeCallbacks.size
        pipResumeCallbacks.forEach { pipResumeHandler.removeCallbacks(it) }
        pipResumeCallbacks.clear()
        Log.i(PIP_TAG, "PiP resume checks cancelled ($count): $reason")
    }

    private fun shouldAttemptPipResume(): Boolean {
        val state = PlaybackCoordinator.currentVideoState()
        val autoPipTransitionPending =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                pipAutoEnterRequestedAtMs > 0L &&
                (SystemClock.elapsedRealtime() - pipAutoEnterRequestedAtMs) <= AUTO_PIP_TRANSITION_GRACE_MS
        val justLeftPip = pipExitAtMs > 0L &&
            (SystemClock.elapsedRealtime() - pipExitAtMs) <= AUTO_PIP_TRANSITION_GRACE_MS
        val inPipOrTransition = inPipMode || pipEnterRequested || autoPipTransitionPending || justLeftPip
        val bgPlay = AppSettings.isBackgroundPlayEnabled(this)
        return !isFinishing &&
            !isDestroyed &&
            wasPlayingBeforePip &&
            !PlaybackCoordinator.isUserExplicitlyPaused() &&
            state.hasMedia &&
            (inPipOrTransition || bgPlay)
    }

    private fun schedulePipResumeChecks() {
        cancelPipResumeChecks("reschedule")
        val delays = longArrayOf(150L, 450L, 900L, 1600L)
        delays.forEach { delayMs ->
            val callback = Runnable {
                val state = PlaybackCoordinator.currentVideoState()
                val userPaused = PlaybackCoordinator.isUserExplicitlyPaused()
                Log.i(
                    PIP_TAG,
                    "PiP resume tick delay=${delayMs}ms inPip=$inPipMode pipEnterRequested=$pipEnterRequested " +
                        "wasPlayingBeforePip=$wasPlayingBeforePip userPaused=$userPaused " +
                        "isPlaying=${state.isPlaying} hasMedia=${state.hasMedia} " +
                        "isFinishing=$isFinishing isDestroyed=$isDestroyed"
                )
                if (!shouldAttemptPipResume()) {
                    if (userPaused || state.isPlaying || isFinishing || isDestroyed) {
                        cancelPipResumeChecks("condition-met")
                    }
                    return@Runnable
                }
                if (state.isPlaying) {
                    cancelPipResumeChecks("already-playing")
                    return@Runnable
                }
                PlaybackCoordinator.requestResumeForPip()
            }
            pipResumeCallbacks.add(callback)
            pipResumeHandler.postDelayed(callback, delayMs)
        }
        Log.i(
            PIP_TAG,
            "Scheduled PiP resume checks delays=${delays.joinToString()} " +
                "wasPlayingBeforePip=$wasPlayingBeforePip userPaused=${PlaybackCoordinator.isUserExplicitlyPaused()}"
        )
    }

    private fun enterVideoPip() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val state = PlaybackCoordinator.currentVideoState()
        wasPlayingBeforePip = state.hasMedia && state.isPlaying
        Log.i(
            PIP_TAG,
            "enterVideoPip() wasPlayingBeforePip=$wasPlayingBeforePip hasMedia=${state.hasMedia} " +
                "isPlaying=${state.isPlaying} userPaused=${PlaybackCoordinator.isUserExplicitlyPaused()}"
        )
        val params = buildPipParams(state) ?: return
        pipEnterRequested = true
        runCatching {
            enterPictureInPictureMode(params)
        }.onFailure {
            pipEnterRequested = false
            wasPlayingBeforePip = false
            Log.w(PIP_TAG, "enterPictureInPictureMode failed", it)
        }
    }

    private fun maybeEnterPipForLeaveHint() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (isInPictureInPictureMode) return
        val state = PlaybackCoordinator.currentVideoState()
        val userPaused = PlaybackCoordinator.isUserExplicitlyPaused()
        val recentlyPlaying = wasRecentlyPlaying()
        val looksLikeActivePlayback =
            state.hasMedia && (
                state.isPlaying ||
                    (!userPaused && state.positionSec > 0.5 && recentlyPlaying) ||
                    (!userPaused && recentlyPlaying)
                )
        if (!looksLikeActivePlayback) return
        wasPlayingBeforePip = !userPaused && (state.isPlaying || recentlyPlaying)
        Log.i(
            PIP_TAG,
            "maybeEnterPipForLeaveHint() entering PiP wasPlayingBeforePip=$wasPlayingBeforePip " +
                "userPaused=$userPaused pos=${state.positionSec} recentlyPlaying=$recentlyPlaying"
        )
        val params = buildPipParams(state) ?: return
        pipEnterRequested = true
        runCatching { enterPictureInPictureMode(params) }
            .onFailure {
                pipEnterRequested = false
                wasPlayingBeforePip = false
                Log.w(PIP_TAG, "Auto PiP on leave failed", it)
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
            val userPaused = PlaybackCoordinator.isUserExplicitlyPaused()
            val recentlyPlaying = wasRecentlyPlaying(6_000L)
            val autoEnter = state.hasMedia && (state.isPlaying || (!userPaused && recentlyPlaying))
            builder.setAutoEnterEnabled(autoEnter)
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
        pipAutoEnterRequestedAtMs = 0L
        inPipMode = isInPictureInPictureMode
        val state = PlaybackCoordinator.currentVideoState()
        Log.i(
            PIP_TAG,
            "onPictureInPictureModeChanged(isInPip=$isInPictureInPictureMode) " +
                "wasPlayingBeforePip=$wasPlayingBeforePip userPaused=${PlaybackCoordinator.isUserExplicitlyPaused()} " +
                "isPlaying=${state.isPlaying} hasMedia=${state.hasMedia} pos=${state.positionSec}"
        )

        if (isInPictureInPictureMode) {
            pipExitAtMs = 0L
            if (wasPlayingBeforePip && !PlaybackCoordinator.isUserExplicitlyPaused()) {
                schedulePipResumeChecks()
            } else {
                cancelPipResumeChecks("enter-pip-no-resume-needed")
            }
        } else {
            val shouldResume = wasPlayingBeforePip && !PlaybackCoordinator.isUserExplicitlyPaused()
            pipExitAtMs = SystemClock.elapsedRealtime()
            cancelPipResumeChecks("left-pip")
            if (shouldResume) {
                // Returning from PiP can leave playback paused on some WebView/YouTube builds.
                schedulePipResumeChecks()
                val clearFlags = Runnable {
                    wasPlayingBeforePip = false
                    pipExitAtMs = 0L
                }
                pipResumeCallbacks.add(clearFlags)
                pipResumeHandler.postDelayed(clearFlags, 1800L)
            } else {
                wasPlayingBeforePip = false
                pipExitAtMs = 0L
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level < ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) return
        val browse = browseWebViewRef ?: return
        if (playerWebViewRef == null) return
        if (!isForeground || inPipMode) {
            runCatching { browse.onPause() }
                .onFailure { Log.w(TAG, "Failed to pause inactive browse WebView on trim level=$level", it) }
            Log.i(TAG, "Paused inactive browse WebView (trim memory level=$level)")
        }
    }

    override fun onDestroy() {
        cancelPipResumeChecks("destroy")
        pipResumeHandler.removeCallbacksAndMessages(null)
        wasPlayingBeforePip = false
        pipExitAtMs = 0L
        browseWebViewRef = null
        playerWebViewRef = null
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
        private const val PIP_TAG = "LightWutbPip"
        private const val MAX_PIP_ASPECT = 2.39f
        private const val MIN_PIP_ASPECT = 1f / 2.39f
        private const val AUTO_PIP_TRANSITION_GRACE_MS = 1500L
    }
}
