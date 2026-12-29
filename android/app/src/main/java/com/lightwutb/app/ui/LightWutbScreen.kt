package com.lightwutb.app.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.lightwutb.app.data.AppSettings
import com.lightwutb.app.data.DailyUsageSnapshot
import com.lightwutb.app.data.UsageStatsStore
import com.lightwutb.app.data.WatchMode
import com.lightwutb.app.download.DownloadKind
import com.lightwutb.app.download.DownloadOption
import com.lightwutb.app.download.DownloadTargetKind
import com.lightwutb.app.download.DownloadUiState
import com.lightwutb.app.download.MediaDownloader
import com.lightwutb.app.playback.PlaybackCoordinator
import com.lightwutb.app.web.createWutbWebView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val DockHeight = 64.dp

@Composable
fun LightWutbScreen(
    statsStore: UsageStatsStore,
    isForeground: Boolean,
    inPipMode: Boolean,
    onEnterPip: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    val stats by statsStore.stats.collectAsState()
    val settings = remember(context) { AppSettings(context.applicationContext) }

    var mode by remember { mutableStateOf(settings.lastMode) }
    var backgroundPlay by remember { mutableStateOf(settings.backgroundPlayEnabled) }
    var progress by remember { mutableIntStateOf(0) }
    var pageTitle by remember { mutableStateOf("Light Wutb") }
    var currentUrl by remember { mutableStateOf("") }
    var showStatsPanel by remember { mutableStateOf(false) }
    var showDownloadSheet by remember { mutableStateOf(false) }
    var webViewGeneration by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var fullscreenView by remember { mutableStateOf<View?>(null) }
    var fullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    val isFullscreenVideo = fullscreenView != null
    val scrollChromeVisible = remember { mutableStateOf(true) }
    val dockVisible = !inPipMode && !isFullscreenVideo && (scrollChromeVisible.value || showStatsPanel || showDownloadSheet)
    val downloadableUrl = remember(currentUrl) { MediaDownloader.downloadableUrl(currentUrl) }

    // Debug-only linkage self-test for the download extractor (emulator smoke test hook).
    val downloadSelfTest = remember(activity) {
        val act = activity
        act != null &&
            (act.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 &&
            act.intent?.getBooleanExtra("lightwutb_download_selftest", false) == true
    }
    LaunchedEffect(downloadSelfTest) {
        if (downloadSelfTest) {
            withContext(Dispatchers.IO) {
                MediaDownloader.runSelfTest("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
            }
        }
    }

    // ---- Download state ----
    var downloadState by remember { mutableStateOf<DownloadUiState>(DownloadUiState.Idle) }
    var downloadRetryKey by remember { mutableIntStateOf(0) }
    var pendingStorageAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val runEnqueue: (DownloadOption, String) -> Unit = runEnqueue@{ option, title ->
        val current = downloadState
        if (current is DownloadUiState.Enqueuing) return@runEnqueue
        val ready = current as? DownloadUiState.Ready ?: return@runEnqueue
        if (option.targetKind == DownloadTargetKind.PLAYLIST) {
            downloadState = DownloadUiState.Enqueuing(ready.media, option.kind, 0, ready.media.playlistItems.coerceAtLeast(1))
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        MediaDownloader.enqueuePlaylist(
                            context.applicationContext,
                            option.url,
                            option.kind
                        ) { done, total ->
                            scope.launch {
                                downloadState = DownloadUiState.Enqueuing(ready.media, option.kind, done, total)
                            }
                        }
                    }
                }
                result.onSuccess { count ->
                    showDownloadSheet = false
                    downloadState = DownloadUiState.Idle
                    Toast.makeText(
                        context,
                        "Queued $count items in Downloads/LightWutb",
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure { t ->
                    downloadState = DownloadUiState.Ready(ready.media)
                    Toast.makeText(context, MediaDownloader.friendlyError(t), Toast.LENGTH_LONG).show()
                }
            }
        } else {
            downloadState = DownloadUiState.Enqueuing(ready.media, option.kind, 0, 1)
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { MediaDownloader.enqueue(context.applicationContext, option, title) }
                }
                result.onSuccess {
                    showDownloadSheet = false
                    downloadState = DownloadUiState.Idle
                    val folder = if (option.kind == DownloadKind.AUDIO) "Music" else "Videos"
                    Toast.makeText(
                        context,
                        "Saving to Downloads/LightWutb/$folder",
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure { t ->
                    downloadState = DownloadUiState.Ready(ready.media)
                    Toast.makeText(context, MediaDownloader.friendlyError(t), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingStorageAction
        pendingStorageAction = null
        if (granted) {
            pending?.invoke()
        } else {
            Toast.makeText(
                context,
                "Storage permission is needed to save downloads on this Android version",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val pendingMicWebRequest = remember { mutableStateOf<android.webkit.PermissionRequest?>(null) }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val req = pendingMicWebRequest.value
        pendingMicWebRequest.value = null
        if (granted && req != null) {
            runCatching {
                req.grant(arrayOf(android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE))
            }.onFailure {
                runCatching { req.deny() }
            }
        } else {
            runCatching { req?.deny() }
        }
    }

    fun enqueueWithPermission(option: DownloadOption, title: String) {
        val needsLegacyStoragePermission =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) != PackageManager.PERMISSION_GRANTED
        if (needsLegacyStoragePermission) {
            pendingStorageAction = { runEnqueue(option, title) }
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            runEnqueue(option, title)
        }
    }

    LaunchedEffect(showDownloadSheet, downloadableUrl, downloadRetryKey) {
        val source = downloadableUrl
        if (!showDownloadSheet || source == null) {
            if (!showDownloadSheet) downloadState = DownloadUiState.Idle
            return@LaunchedEffect
        }
        downloadState = DownloadUiState.Resolving
        downloadState = try {
            val resolved = withContext(Dispatchers.IO) { MediaDownloader.resolve(source) }
            DownloadUiState.Ready(resolved)
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            DownloadUiState.Error(MediaDownloader.friendlyError(t))
        }
    }

    LaunchedEffect(isForeground) {
        while (isForeground) {
            delay(1000L)
            statsStore.addScreenTimeSecond()
        }
    }

    LaunchedEffect(inPipMode) {
        if (inPipMode) {
            showStatsPanel = false
            showDownloadSheet = false
        }
    }

    LaunchedEffect(downloadableUrl) {
        if (downloadableUrl == null) showDownloadSheet = false
    }

    LaunchedEffect(inPipMode, webViewRef) {
        val view = webViewRef ?: return@LaunchedEffect
        val js = "window.__lightWutbSetPipMode && window.__lightWutbSetPipMode(${if (inPipMode) "true" else "false"});"
        runCatching { view.evaluateJavascript(js, null) }
            .onFailure { Log.w("LightWutbPip", "Failed to toggle PiP CSS mode", it) }
    }

    LaunchedEffect(webViewGeneration) {
        if (webViewGeneration > 0) {
            showStatsPanel = false
            showDownloadSheet = false
            scrollChromeVisible.value = true
        }
        fullscreenView = null
        fullscreenCallback = null
    }

    // Keep mode in sync if the user navigates across hosts inside the WebView.
    LaunchedEffect(currentUrl) {
        val detected = when {
            currentUrl.contains("music.youtube.com") -> WatchMode.MUSIC
            currentUrl.contains("m.youtube.com") || currentUrl.contains("www.youtube.com") -> WatchMode.VIDEO
            else -> null
        }
        if (detected != null && detected != mode) {
            mode = detected
            settings.lastMode = detected
        }
    }

    // Immersive fullscreen video: hide system bars and rotate to sensor-landscape while the
    // player is fullscreen; restore bars + sensor orientation when it exits.
    DisposableEffect(isFullscreenVideo) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (isFullscreenVideo) {
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
            runCatching {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
        onDispose {
            if (isFullscreenVideo) {
                controller?.show(WindowInsetsCompat.Type.systemBars())
                runCatching {
                    activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
        }
    }

    val animatedProgress by animateFloatAsState(
        targetValue = (progress / 100f).coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "loadProgress"
    )
    val railAlpha by animateFloatAsState(
        targetValue = if (progress in 1..99) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "railAlpha"
    )

    val webView = remember(webViewGeneration) {
        createWutbWebView(
            context = context,
            statsStore = statsStore,
            initialUrl = mode.homeUrl,
            onProgressChanged = { progress = it },
            onPageTitleChanged = { pageTitle = it.ifBlank { "Light Wutb" } },
            onRendererGone = { webViewGeneration += 1 },
            onUrlChanged = { url ->
                currentUrl = url
                scrollChromeVisible.value = true
            },
            onFullscreenViewChanged = { view, callback ->
                fullscreenView = view
                fullscreenCallback = callback
                if (view != null) {
                    showStatsPanel = false
                    showDownloadSheet = false
                }
            },
            onMicrophonePermissionRequest = { request ->
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                ) {
                    runCatching {
                        request.grant(arrayOf(android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                    }.onFailure {
                        runCatching { request.deny() }
                    }
                } else {
                    pendingMicWebRequest.value = request
                    runCatching {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }.onFailure {
                        pendingMicWebRequest.value = null
                        runCatching { request.deny() }
                    }
                }
            },
            onScroll = { scrollY, oldScrollY ->
                val dy = scrollY - oldScrollY
                val atTop = scrollY <= 24
                val next = when {
                    atTop -> true
                    dy > 14 -> false
                    dy < -14 -> true
                    else -> scrollChromeVisible.value
                }
                if (next != scrollChromeVisible.value) {
                    scrollChromeVisible.value = next
                }
            }
        ).also { webViewRef = it }
    }

    // Route lock-screen / notification transport commands into this WebView's media bridge.
    LaunchedEffect(webView) {
        PlaybackCoordinator.bindWebCommands(webView) { command ->
            runCatching {
                webView.evaluateJavascript(
                    "window.__lightWutbMediaCommand && window.__lightWutbMediaCommand('$command');",
                    null
                )
            }.onFailure { Log.w("LightWutbPlayback", "Media command '$command' failed", it) }
        }
    }

    DisposableEffect(webView) {
        onDispose {
            PlaybackCoordinator.unbindWebCommands(webView)
            if (webViewRef === webView) webViewRef = null
            runCatching {
                (webView.parent as? ViewGroup)?.removeView(webView)
                webView.destroy()
            }
        }
    }

    BackHandler(enabled = !inPipMode) {
        when {
            fullscreenView != null -> {
                fullscreenCallback?.onCustomViewHidden()
                fullscreenView = null
                fullscreenCallback = null
            }
            showDownloadSheet -> showDownloadSheet = false
            showStatsPanel -> showStatsPanel = false
            webViewRef?.canGoBack() == true -> {
                scrollChromeVisible.value = true
                webViewRef?.goBack()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Obsidian)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Obsidian)
                .then(if (!inPipMode && !isFullscreenVideo) Modifier.statusBarsPadding() else Modifier)
        ) {
            AnimatedVisibility(
                visible = dockVisible,
                enter = slideInVertically(
                    animationSpec = spring(
                        dampingRatio = 0.84f,
                        stiffness = 420f,
                        visibilityThreshold = IntOffset.VisibilityThreshold
                    )
                ) { -it },
                exit = slideOutVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 520f,
                        visibilityThreshold = IntOffset.VisibilityThreshold
                    )
                ) { -it }
            ) {
                StatusStrip(pageTitle = pageTitle, progress = animatedProgress, railAlpha = railAlpha)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                key(webViewGeneration) {
                    AndroidView(
                        factory = { webView },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                StatsOverlay(
                    visible = showStatsPanel && dockVisible,
                    stats = stats,
                    backgroundPlay = backgroundPlay,
                    onToggleBackgroundPlay = { enabled ->
                        backgroundPlay = enabled
                        settings.backgroundPlayEnabled = enabled
                        PlaybackCoordinator.onBackgroundPlaySettingChanged()
                        if (enabled) PlaybackCoordinator.askForNotificationPermissionOnce()
                    },
                    onDismiss = { showStatsPanel = false },
                    onReset = { statsStore.resetToday() },
                    modifier = Modifier.matchParentSize()
                )

                DownloadOverlay(
                    visible = showDownloadSheet && dockVisible,
                    state = downloadState,
                    onDismiss = { if (downloadState !is DownloadUiState.Enqueuing) showDownloadSheet = false },
                    onRetry = { downloadRetryKey += 1 },
                    onChoose = { option, title -> enqueueWithPermission(option, title) },
                    modifier = Modifier.matchParentSize()
                )
            }

            AnimatedVisibility(
                visible = dockVisible,
                enter = slideInVertically(
                    animationSpec = spring(
                        dampingRatio = 0.84f,
                        stiffness = 420f,
                        visibilityThreshold = IntOffset.VisibilityThreshold
                    )
                ) { it },
                exit = slideOutVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 520f,
                        visibilityThreshold = IntOffset.VisibilityThreshold
                    )
                ) { it }
            ) {
                BottomDock(
                    mode = mode,
                    statsActive = showStatsPanel,
                    downloadActive = showDownloadSheet,
                    downloadReady = downloadableUrl != null,
                    onModeChange = { next ->
                        if (next != mode) {
                            mode = next
                            settings.lastMode = next
                            showStatsPanel = false
                            showDownloadSheet = false
                            scrollChromeVisible.value = true
                            webViewRef?.loadUrl(next.homeUrl)
                        }
                    },
                    onHome = {
                        showStatsPanel = false
                        showDownloadSheet = false
                        scrollChromeVisible.value = true
                        val wv = webViewRef
                        if (wv != null) {
                            val onYouTube = currentUrl.startsWith("https://m.youtube.com") ||
                                currentUrl.startsWith("https://music.youtube.com")
                            if (onYouTube) {
                                // SPA navigation keeps YouTube's in-page miniplayer alive when a
                                // video is playing (instead of hard-loading home and killing playback).
                                wv.evaluateJavascript(
                                    """
                                    (function(){
                                      try {
                                        var home = document.querySelector('ytm-pivot-bar-item-renderer a[href="/"], a[href="/"][aria-label="Home"], a[href="/"]');
                                        if (home) { home.click(); return; }
                                      } catch(_){}
                                      try { window.location.href = '/'; } catch(_){}
                                    })();
                                    """.trimIndent(),
                                    null
                                )
                            } else {
                                wv.loadUrl(mode.homeUrl)
                            }
                        }
                    },
                    onToggleStats = {
                        val next = !showStatsPanel
                        showStatsPanel = next
                        if (next) showDownloadSheet = false
                    },
                    onDownload = {
                        if (showDownloadSheet) {
                            if (downloadState !is DownloadUiState.Enqueuing) showDownloadSheet = false
                        } else if (downloadableUrl == null) {
                            showStatsPanel = false
                            Toast.makeText(context, "Open a video, short, or playlist to download", Toast.LENGTH_SHORT).show()
                        } else {
                            showStatsPanel = false
                            downloadState = DownloadUiState.Resolving
                            showDownloadSheet = true
                        }
                    },
                    onReload = { webViewRef?.reload() },
                    onPip = onEnterPip,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }

        // Native fullscreen video host rendered above all chrome.
        val activeFullscreenView = fullscreenView
        if (activeFullscreenView != null) {
            key(activeFullscreenView) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            setBackgroundColor(android.graphics.Color.BLACK)
                            (activeFullscreenView.parent as? ViewGroup)?.removeView(activeFullscreenView)
                            addView(
                                activeFullscreenView,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                        }
                    },
                    onRelease = { container ->
                        (activeFullscreenView.parent as? ViewGroup)?.removeView(activeFullscreenView)
                        container.removeAllViews()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun StatusStrip(pageTitle: String, progress: Float, railAlpha: Float) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Elevated)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = pageTitle,
                color = TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.W400,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Hairline)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .graphicsLayer { alpha = railAlpha }
                    .background(Accent)
            )
        }
    }
}

@Composable
private fun BottomDock(
    mode: WatchMode,
    statsActive: Boolean,
    downloadActive: Boolean,
    downloadReady: Boolean,
    onModeChange: (WatchMode) -> Unit,
    onHome: () -> Unit,
    onToggleStats: () -> Unit,
    onDownload: () -> Unit,
    onReload: () -> Unit,
    onPip: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(DockHeight)
            .clip(CornerMedium)
            .background(Elevated)
            .border(1.dp, Hairline, CornerMedium)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ModeSwitch(
            mode = mode,
            onModeChange = onModeChange,
            modifier = Modifier.padding(start = 2.dp, end = 4.dp)
        )

        DockIconButton(
            icon = Icons.Outlined.Home,
            label = "Home",
            onClick = onHome,
            modifier = Modifier.weight(1f)
        )
        DockIconButton(
            icon = Icons.Outlined.Refresh,
            label = "Reload",
            onClick = onReload,
            modifier = Modifier.weight(1f)
        )
        DockIconButton(
            icon = Icons.Outlined.Download,
            label = "Download",
            onClick = onDownload,
            active = downloadActive,
            muted = !downloadReady && !downloadActive,
            modifier = Modifier.weight(1f)
        )
        DockIconButton(
            icon = Icons.Outlined.PictureInPictureAlt,
            label = "Picture in picture",
            onClick = onPip,
            modifier = Modifier.weight(1f)
        )
        StatsDockButton(
            active = statsActive,
            onClick = onToggleStats,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp)
        )
    }
}

@Composable
private fun ModeSwitch(
    mode: WatchMode,
    onModeChange: (WatchMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    BoxWithConstraints(
        modifier = modifier
            .width(132.dp)
            .height(40.dp)
            .clip(CornerSmall)
            .background(Obsidian)
            .border(1.dp, Hairline, CornerSmall)
            .padding(3.dp)
    ) {
        val segmentWidth = maxWidth / 2
        val indicatorOffset by animateFloatAsState(
            targetValue = if (mode == WatchMode.MUSIC) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
            label = "modeIndicator"
        )
        Box(
            modifier = Modifier
                .offset { IntOffset((segmentWidth.toPx() * indicatorOffset).roundToInt(), 0) }
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(CornerSmall)
                .background(Overlay)
        )
        Row(modifier = Modifier.fillMaxSize()) {
            ModeSegment(
                label = "Video",
                icon = Icons.Outlined.PlayArrow,
                selected = mode == WatchMode.VIDEO,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onModeChange(WatchMode.VIDEO)
                },
                modifier = Modifier.weight(1f)
            )
            ModeSegment(
                label = "Music",
                icon = Icons.Outlined.MusicNote,
                selected = mode == WatchMode.MUSIC,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onModeChange(WatchMode.MUSIC)
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ModeSegment(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val color by animateColorAsState(
        targetValue = if (selected) TextPrimary else TextTertiary,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "modeSegmentColor"
    )
    Row(
        modifier = modifier
            .fillMaxHeight()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            color = color,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.W500 else FontWeight.W400,
            maxLines = 1
        )
    }
}

@Composable
private fun DockIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    muted: Boolean = false
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 700f),
        label = "dockIconScale"
    )
    val tint by animateColorAsState(
        targetValue = when {
            active -> Accent
            muted -> TextTertiary
            else -> TextSecondary
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "dockIconTint"
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun StatsDockButton(
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 700f),
        label = "statsButtonScale"
    )
    val bg by animateColorAsState(
        targetValue = if (active) Overlay else Color.Transparent,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "statsButtonBg"
    )
    val border by animateColorAsState(
        targetValue = if (active) Accent.copy(alpha = 0.45f) else Hairline,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "statsButtonBorder"
    )
    val textColor by animateColorAsState(
        targetValue = if (active) TextPrimary else TextSecondary,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "statsButtonText"
    )

    Box(
        modifier = modifier
            .height(36.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CornerSmall)
            .background(bg)
            .border(1.dp, border, CornerSmall)
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "Stats",
            color = textColor,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.W500 else FontWeight.W400,
            maxLines = 1
        )
    }
}

@Composable
private fun StatsOverlay(
    visible: Boolean,
    stats: DailyUsageSnapshot,
    backgroundPlay: Boolean,
    onToggleBackgroundPlay: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val sheetOffset = remember { Animatable(0f) }
    var sheetHeightPx by remember { mutableStateOf(with(density) { 420.dp.toPx() }) }
    var rendered by remember { mutableStateOf(false) }
    var dismissing by remember { mutableStateOf(false) }

    fun animateDismiss(velocity: Float = 0f) {
        if (dismissing) return
        dismissing = true
        scope.launch {
            val target = sheetHeightPx.coerceAtLeast(with(density) { 240.dp.toPx() })
            sheetOffset.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = 0.96f,
                    stiffness = 560f
                ),
                initialVelocity = velocity
            )
            dismissing = false
            rendered = false
            onDismiss()
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            dismissing = false
            rendered = true
            val start = sheetHeightPx.coerceAtLeast(with(density) { 240.dp.toPx() })
            sheetOffset.snapTo(start)
            sheetOffset.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.9f,
                    stiffness = 420f
                )
            )
        } else if (rendered && !dismissing) {
            animateDismiss()
        }
    }

    if (!rendered) return

    Box(modifier = modifier) {
        val scrimAlpha by animateFloatAsState(
            targetValue = if (visible && !dismissing) 1f else 0.1f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 320f),
            label = "statsScrim"
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = scrimAlpha * 0.52f }
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { animateDismiss() }
                )
        )

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { sheetHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                    .offset { IntOffset(0, sheetOffset.value.roundToInt().coerceAtLeast(0)) }
                    .pointerInput(visible, dismissing) {
                        val velocityTracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = { velocityTracker.resetTracking() },
                            onVerticalDrag = { change, dragAmount ->
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val next = (sheetOffset.value + dragAmount).coerceAtLeast(0f)
                                scope.launch { sheetOffset.snapTo(next) }
                                change.consume()
                            },
                            onDragEnd = {
                                val velocity = velocityTracker.calculateVelocity().y
                                val dismissThreshold = sheetHeightPx * 0.22f
                                val shouldDismiss = sheetOffset.value > dismissThreshold || velocity > 1400f
                                scope.launch {
                                    if (shouldDismiss) {
                                        animateDismiss(velocity)
                                    } else {
                                        sheetOffset.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = 0.86f,
                                                stiffness = 520f
                                            ),
                                            initialVelocity = velocity
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    sheetOffset.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 520f)
                                    )
                                }
                            }
                        )
                    }
                    .background(Elevated, CornerSheet)
                    .border(1.dp, HairlineStrong, CornerSheet)
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(32.dp)
                        .height(3.dp)
                        .background(HairlineStrong, CornerSmall)
                )
                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Screen time",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.W400
                )
                Spacer(modifier = Modifier.height(6.dp))
                RollingNumberText(
                    value = UsageStatsStore.formatHeroDuration(stats.screenTimeSeconds),
                    color = TextPrimary,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.W500
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Today · ${stats.dateKey}",
                    color = TextTertiary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.W400,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = Hairline, thickness = 1.dp)
                Spacer(modifier = Modifier.height(14.dp))

                Row(modifier = Modifier.fillMaxWidth()) {
                    StatItem(
                        label = "Videos",
                        value = stats.videosWatched.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    StatItem(
                        label = "Shorts",
                        value = stats.shortsWatched.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    StatItem(
                        label = "Tracks",
                        value = stats.tracksPlayed.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    StatItem(
                        label = "Ads blocked",
                        value = stats.adsBlocked.toString(),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))
                HorizontalDivider(color = Hairline, thickness = 1.dp)
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Background play",
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.W400
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = if (backgroundPlay) "Audio keeps playing when you leave the app" else "Playback pauses when you leave the app",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.W400
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    QuietToggle(
                        checked = backgroundPlay,
                        onCheckedChange = onToggleBackgroundPlay
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    PressableTextAction(label = "Reset today", onClick = onReset)
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun StatItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        RollingNumberText(
            value = value,
            color = TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.W500
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = TextTertiary,
            fontSize = 12.sp,
            fontWeight = FontWeight.W400
        )
    }
}

@Composable
private fun RollingNumberText(
    value: String,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = value,
        transitionSpec = {
            (slideInVertically(
                animationSpec = spring(
                    dampingRatio = 0.82f,
                    stiffness = 500f,
                    visibilityThreshold = IntOffset.VisibilityThreshold
                )
            ) { it } + fadeIn(animationSpec = tween(120))) togetherWith
                (slideOutVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 500f,
                        visibilityThreshold = IntOffset.VisibilityThreshold
                    )
                ) { -it } + fadeOut(animationSpec = tween(90)))
        },
        label = "rollingValue",
        modifier = modifier
    ) { target ->
        Text(
            text = target,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            style = TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun QuietToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) Accent.copy(alpha = 0.28f) else Overlay,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "toggleTrack"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) Accent.copy(alpha = 0.6f) else HairlineStrong,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "toggleBorder"
    )
    val thumbOffset by animateFloatAsState(
        targetValue = if (checked) 18f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
        label = "toggleThumb"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) Accent else TextTertiary,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "toggleThumbColor"
    )

    Box(
        modifier = Modifier
            .width(42.dp)
            .height(24.dp)
            .clip(CornerSmall)
            .background(trackColor)
            .border(1.dp, borderColor, CornerSmall)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            }
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbOffset.dp.roundToPx(), 0) }
                .size(16.dp)
                .clip(CornerSmall)
                .background(thumbColor)
        )
    }
}

@Composable
private fun PressableTextAction(
    label: String,
    onClick: () -> Unit,
    color: Color = TextSecondary
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 700f),
        label = "textActionScale"
    )
    val tint by animateColorAsState(
        targetValue = if (pressed) TextPrimary else color,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "textActionTint"
    )
    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CornerSmall)
            .clickable(interactionSource = interactionSource, indication = null) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = tint,
            fontSize = 13.sp,
            fontWeight = FontWeight.W400
        )
    }
}

@Composable
private fun DownloadOverlay(
    visible: Boolean,
    state: DownloadUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onChoose: (DownloadOption, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val sheetOffset = remember { Animatable(0f) }
    var sheetHeightPx by remember { mutableStateOf(with(density) { 360.dp.toPx() }) }
    var rendered by remember { mutableStateOf(false) }
    var dismissing by remember { mutableStateOf(false) }

    fun animateDismiss(velocity: Float = 0f) {
        if (dismissing) return
        dismissing = true
        scope.launch {
            val target = sheetHeightPx.coerceAtLeast(with(density) { 220.dp.toPx() })
            sheetOffset.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.96f, stiffness = 560f),
                initialVelocity = velocity
            )
            dismissing = false
            rendered = false
            onDismiss()
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            dismissing = false
            rendered = true
            val start = sheetHeightPx.coerceAtLeast(with(density) { 220.dp.toPx() })
            sheetOffset.snapTo(start)
            sheetOffset.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f)
            )
        } else if (rendered && !dismissing) {
            animateDismiss()
        }
    }

    if (!rendered) return

    Box(modifier = modifier) {
        val scrimAlpha by animateFloatAsState(
            targetValue = if (visible && !dismissing) 1f else 0.1f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 320f),
            label = "downloadScrim"
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = scrimAlpha * 0.52f }
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { if (state !is DownloadUiState.Enqueuing) animateDismiss() }
                )
        )

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { sheetHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                    .offset { IntOffset(0, sheetOffset.value.roundToInt().coerceAtLeast(0)) }
                    .pointerInput(visible, dismissing, state is DownloadUiState.Enqueuing) {
                        val velocityTracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = { velocityTracker.resetTracking() },
                            onVerticalDrag = { change, dragAmount ->
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val next = (sheetOffset.value + dragAmount).coerceAtLeast(0f)
                                scope.launch { sheetOffset.snapTo(next) }
                                change.consume()
                            },
                            onDragEnd = {
                                val velocity = velocityTracker.calculateVelocity().y
                                val dismissThreshold = sheetHeightPx * 0.22f
                                val shouldDismiss = sheetOffset.value > dismissThreshold || velocity > 1400f
                                scope.launch {
                                    if (shouldDismiss && state !is DownloadUiState.Enqueuing) {
                                        animateDismiss(velocity)
                                    } else {
                                        sheetOffset.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = 0.86f,
                                                stiffness = 520f
                                            ),
                                            initialVelocity = velocity
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    sheetOffset.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 520f)
                                    )
                                }
                            }
                        )
                    }
                    .background(Elevated, CornerSheet)
                    .border(1.dp, HairlineStrong, CornerSheet)
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(32.dp)
                        .height(3.dp)
                        .background(HairlineStrong, CornerSmall)
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Download",
                            color = TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.W500
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Saves to Downloads/LightWutb",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.W400
                        )
                    }
                    if (state !is DownloadUiState.Enqueuing) {
                        IconButtonPlain(icon = Icons.Outlined.Close, label = "Close", onClick = { animateDismiss() })
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = Hairline, thickness = 1.dp)
                Spacer(modifier = Modifier.height(14.dp))

                when (state) {
                    DownloadUiState.Idle, DownloadUiState.Resolving -> {
                        Text(
                            text = "Reading streams…",
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.W400
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Checking available formats for this page.",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.W400
                        )
                    }

                    is DownloadUiState.Error -> {
                        Text(
                            text = state.message,
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.W400
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        PressableTextAction(label = "Try again", onClick = onRetry, color = TextPrimary)
                    }

                    is DownloadUiState.Ready -> {
                        Text(
                            text = state.media.title,
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.W500,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        val videoOptions = state.media.videoOptions
                        val audioOption = state.media.audioOption

                        if (videoOptions.isNotEmpty()) {
                            Text(
                                text = if (state.media.targetKind == DownloadTargetKind.PLAYLIST) "Video" else "Video quality",
                                color = TextTertiary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.W500,
                                letterSpacing = 0.4.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            videoOptions.forEachIndexed { index, option ->
                                DownloadChoiceRow(
                                    option = option,
                                    onClick = { onChoose(option, state.media.title) }
                                )
                                if (index != videoOptions.lastIndex) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                }
                            }
                        }

                        if (audioOption != null) {
                            if (videoOptions.isNotEmpty()) Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "Audio",
                                color = TextTertiary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.W500,
                                letterSpacing = 0.4.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            DownloadChoiceRow(
                                option = audioOption,
                                onClick = { onChoose(audioOption, state.media.title) }
                            )
                        }

                        if (videoOptions.isEmpty() && audioOption == null) {
                            Text(
                                text = "No downloadable streams were found for this page.",
                                color = TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.W400
                            )
                        }

                        if (state.media.targetKind == DownloadTargetKind.PLAYLIST) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Playlist downloads are queued one by one in Downloads/LightWutb.",
                                color = TextTertiary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.W400
                            )
                        }
                    }

                    is DownloadUiState.Enqueuing -> {
                        Text(
                            text = "Queuing downloads",
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.W400
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${state.done} of ${state.total}",
                            color = TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.W400,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun DownloadChoiceRow(
    option: DownloadOption,
    onClick: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 700f),
        label = "downloadChoiceScale"
    )
    val bg by animateColorAsState(
        targetValue = if (pressed) Overlay else Color.Transparent,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "downloadChoiceBg"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CornerSmall)
            .background(bg)
            .border(1.dp, Hairline, CornerSmall)
            .clickable(interactionSource = interactionSource, indication = null) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = option.label,
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.W400
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = option.detail,
                color = TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.W400
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = "Save",
            color = Accent,
            fontSize = 13.sp,
            fontWeight = FontWeight.W500
        )
    }
}

@Composable
private fun IconButtonPlain(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 700f),
        label = "iconButtonScale"
    )
    Box(
        modifier = Modifier
            .size(36.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CornerSmall)
            .clickable(interactionSource = interactionSource, indication = null) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = TextSecondary,
            modifier = Modifier.size(18.dp)
        )
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
