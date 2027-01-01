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
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.core.exponentialDecay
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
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
import com.lightwutb.app.data.UpdateCheckState
import com.lightwutb.app.data.UpdateChecker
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

private enum class MiniPlayerAnchor { Expanded, Minimized, Dismissed }

private fun isMusicHostUrl(url: String): Boolean {
    return url.trim().lowercase().startsWith("https://music.youtube.com")
}

private fun isWatchLikeUrl(url: String): Boolean {
    val u = url.trim()
    if (u.isBlank()) return false
    val lower = u.lowercase()
    val isYoutube = lower.startsWith("https://m.youtube.com") ||
        lower.startsWith("https://www.youtube.com") ||
        lower.startsWith("https://youtube.com") ||
        lower.startsWith("https://music.youtube.com")
    if (!isYoutube) return false
    return lower.contains("/watch") ||
        lower.contains("/shorts/") ||
        lower.contains("youtu.be/") ||
        (lower.startsWith("https://music.youtube.com") && (lower.contains("v=") || lower.contains("watch")))
}

private fun applyPlaybackGuards(webView: WebView, pip: Boolean, miniplayer: Boolean) {
    val js = """(function(){function apply(){try{var root=document.documentElement;if(!root)return false;var p=${if (pip) "true" else "false"};var m=${if (miniplayer) "true" else "false"};var compact=p||m;if(m)root.classList.add('light-wutb-miniplayer');else root.classList.remove('light-wutb-miniplayer');if(typeof window.__lightWutbSetPipMode==='function'){try{window.__lightWutbSetPipMode(compact);}catch(_){}}else{if(compact)root.classList.add('light-wutb-pip');else root.classList.remove('light-wutb-pip');}return true;}catch(_){return false;}}if(!apply()){setTimeout(apply,60);setTimeout(apply,250);}})();"""
    runCatching { webView.evaluateJavascript(js, null) }
        .onFailure { Log.w("LightWutbPip", "Failed to apply playback guards pip=$pip mini=$miniplayer", it) }
}

@OptIn(ExperimentalFoundationApi::class)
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
    var updateCheckState by remember { mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle) }
    val currentVersionName = remember(context) { UpdateChecker.installedVersionName(context) }
    var webViewGeneration by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var fullscreenView by remember { mutableStateOf<View?>(null) }
    var fullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    // Player WebView (lazy dual-WebView: Browse + Player)
    var playerGeneration by remember { mutableIntStateOf(0) }
    var playerWebViewRef by remember { mutableStateOf<WebView?>(null) }
    var playerCurrentUrl by remember { mutableStateOf("") }
    var playerPageTitle by remember { mutableStateOf("Now playing") }
    var playerProgress by remember { mutableIntStateOf(0) }
    var playerFullscreenView by remember { mutableStateOf<View?>(null) }
    var playerFullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var playerVisible by remember { mutableStateOf(false) }
    var playerExpanded by remember { mutableStateOf(true) }
    val density = LocalDensity.current
    val playerAnchorState = remember {
        AnchoredDraggableState(
            initialValue = MiniPlayerAnchor.Minimized,
            positionalThreshold = { distance -> distance * 0.35f },
            velocityThreshold = { with(density) { 125.dp.toPx() } },
            snapAnimationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            decayAnimationSpec = exponentialDecay(),
            confirmValueChange = { true }
        )
    }

    val hasPlayer = playerVisible && playerWebViewRef != null
    val isPlayerExpanded = hasPlayer && playerExpanded
    val latestPipMode = remember { mutableStateOf(false) }
    latestPipMode.value = inPipMode
    val latestMiniGuard = remember { mutableStateOf(false) }
    latestMiniGuard.value = hasPlayer && !playerExpanded && !inPipMode
    var miniVideoBounds by remember { mutableStateOf<Rect?>(null) }
    var expandedVideoBounds by remember { mutableStateOf<Rect?>(null) }
    val isFullscreenVideo = fullscreenView != null || playerFullscreenView != null
    val scrollChromeVisible = remember { mutableStateOf(true) }
    val miniVisible = hasPlayer && !isPlayerExpanded && !inPipMode && !isFullscreenVideo
    val chromeVisible = !inPipMode && !isFullscreenVideo && !isPlayerExpanded && (scrollChromeVisible.value || showStatsPanel || showDownloadSheet)
    val dockVisible = chromeVisible && !miniVisible
    val activeDownloadUrl = if (hasPlayer) playerCurrentUrl.ifBlank { currentUrl } else currentUrl
    val downloadableUrl = remember(activeDownloadUrl) { MediaDownloader.downloadableUrl(activeDownloadUrl) }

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

    fun checkForUpdates() {
        if (updateCheckState is UpdateCheckState.Checking) return
        updateCheckState = UpdateCheckState.Checking
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { UpdateChecker.check(currentVersionName) }
            }
            updateCheckState = result.fold(
                onSuccess = { info ->
                    if (info.isUpdateAvailable) {
                        UpdateCheckState.UpdateAvailable(
                            currentVersion = currentVersionName,
                            latestVersion = info.latestVersion,
                            releaseUrl = info.releaseUrl,
                            downloadUrl = info.downloadUrl
                        )
                    } else {
                        UpdateCheckState.UpToDate(currentVersionName)
                    }
                },
                onFailure = { t -> UpdateCheckState.Error(UpdateChecker.friendlyError(t)) }
            )
        }
    }

    fun openUpdateLink(url: String) {
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
        val opened = runCatching { context.startActivity(intent) }.isSuccess
        if (!opened) {
            Toast.makeText(context, "Could not open update link", Toast.LENGTH_SHORT).show()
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

    LaunchedEffect(inPipMode, hasPlayer, playerExpanded, webViewRef, playerWebViewRef) {
        val browse = webViewRef
        val player = playerWebViewRef
        val miniGuard = hasPlayer && !playerExpanded && !inPipMode
        if (browse != null) {
            applyPlaybackGuards(browse, pip = inPipMode, miniplayer = false)
        }
        if (player != null) {
            applyPlaybackGuards(player, pip = inPipMode, miniplayer = miniGuard)
        }
    }


    LaunchedEffect(inPipMode, hasPlayer) {
        if (inPipMode && hasPlayer && !playerExpanded) {
            playerExpanded = true
            scrollChromeVisible.value = true
        }
    }

    var wasInPip by remember { mutableStateOf(false) }
    LaunchedEffect(inPipMode, playerWebViewRef, webViewRef) {
        if (wasInPip && !inPipMode) {
            // Returning from system PiP: force a layout/resize nudge so the YouTube player
            // does not stay stuck in the small PiP viewport.
            listOfNotNull(playerWebViewRef, webViewRef).distinct().forEach { wv ->
                wv.post {
                    runCatching { wv.requestLayout(); wv.invalidate() }
                    runCatching { wv.evaluateJavascript("try{window.__lightWutbSetPipMode&&window.__lightWutbSetPipMode(false);window.dispatchEvent(new Event('resize'));}catch(_){}", null) }
                }
                wv.postDelayed({
                    runCatching { wv.requestLayout(); wv.invalidate() }
                    runCatching { wv.evaluateJavascript("try{window.dispatchEvent(new Event('resize'));}catch(_){}", null) }
                }, 150L)
                wv.postDelayed({
                    runCatching { wv.requestLayout(); wv.invalidate() }
                    runCatching { wv.evaluateJavascript("try{window.dispatchEvent(new Event('resize'));}catch(_){}", null) }
                }, 600L)
            }
        }
        wasInPip = inPipMode
    }

    LaunchedEffect(isPlayerExpanded, hasPlayer, playerWebViewRef, inPipMode) {
        val wv = playerWebViewRef ?: return@LaunchedEffect
        if (!hasPlayer) return@LaunchedEffect
        // Reparenting between expanded and miniplayer surfaces changes the WebView viewport.
        val miniGuard = !isPlayerExpanded && !inPipMode
        val delays = longArrayOf(0L, 120L, 350L, 700L)
        delays.forEach { delayMs ->
            wv.postDelayed({
                runCatching { wv.onResume() }
                runCatching { wv.requestLayout(); wv.invalidate() }
                runCatching { applyPlaybackGuards(wv, pip = inPipMode, miniplayer = miniGuard) }
                runCatching {
                    wv.evaluateJavascript(
                        "try{window.dispatchEvent(new Event('resize'));}catch(_){}",
                        null
                    )
                }
            }, delayMs)
        }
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

    LaunchedEffect(playerGeneration) {
        if (playerGeneration > 0) {
            playerFullscreenView = null
            playerFullscreenCallback = null
        }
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

    val effectiveProgress = if (isPlayerExpanded) playerProgress else progress
    val effectiveTitle = if (isPlayerExpanded) playerPageTitle.ifBlank { "Now playing" } else pageTitle
    val animatedProgress by animateFloatAsState(
        targetValue = (effectiveProgress / 100f).coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "loadProgress"
    )
    val railAlpha by animateFloatAsState(
        targetValue = if (effectiveProgress in 1..99) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "railAlpha"
    )

    val browseNavInterceptor = remember { object { var intercept: ((String, Boolean) -> Boolean)? = null } }
    var lastBrowseNonWatchUrl by remember { mutableStateOf(mode.homeUrl) }
    var lastRoutedWatchUrl by remember { mutableStateOf("") }

    val webView = remember(webViewGeneration) {
        createWutbWebView(
            context = context,
            statsStore = statsStore,
            initialUrl = mode.homeUrl,
            onProgressChanged = { progress = it },
            onPageTitleChanged = { pageTitle = it.ifBlank { "Light Wutb" } },
            onRendererGone = { webViewGeneration += 1 },
            onUrlChanged = { url ->
                val previousUrl = currentUrl
                currentUrl = url
                scrollChromeVisible.value = true
                if (isWatchLikeUrl(url) && !isMusicHostUrl(url)) {
                    // SPA navigation to watch/shorts: route to player and keep browse on feed.
                    // cameFromNonWatch distinguishes a fresh tap from a goBack() history bounce.
                    val cameFromNonWatch = !isWatchLikeUrl(previousUrl)
                    if (url != previousUrl || cameFromNonWatch) {
                        browseNavInterceptor.intercept?.invoke(url, cameFromNonWatch)
                    }
                } else if (!isWatchLikeUrl(url) && url.isNotBlank()) {
                    lastBrowseNonWatchUrl = url
                }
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
            },
            onInterceptNavigation = { url -> browseNavInterceptor.intercept?.invoke(url, true) == true },
            onApplyPlaybackGuards = { wv -> applyPlaybackGuards(wv, pip = latestPipMode.value, miniplayer = false) }
        ).also { webViewRef = it }
    }

    val playerWebView = remember(playerGeneration) {
        if (!playerVisible && playerCurrentUrl.isBlank()) return@remember null
        createWutbWebView(
            context = context,
            statsStore = statsStore,
            initialUrl = playerCurrentUrl.ifBlank { mode.homeUrl },
            onProgressChanged = { playerProgress = it },
            onPageTitleChanged = { playerPageTitle = it.ifBlank { "Now playing" } },
            onRendererGone = { playerGeneration += 1 },
            onUrlChanged = { url -> playerCurrentUrl = url },
            onFullscreenViewChanged = { view, callback ->
                playerFullscreenView = view
                playerFullscreenCallback = callback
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
            onScroll = { _, _ -> },
            onApplyPlaybackGuards = { wv -> applyPlaybackGuards(wv, pip = latestPipMode.value, miniplayer = latestMiniGuard.value) }
        ).also { wv ->
            playerWebViewRef = wv
            PlaybackCoordinator.bindWebCommands(wv) { command ->
                runCatching {
                    wv.evaluateJavascript(
                        "window.__lightWutbMediaCommand && window.__lightWutbMediaCommand('$command');",
                        null
                    )
                }.onFailure { Log.w("LightWutbPlayback", "Media command '$command' failed", it) }
            }
        }
    }

    browseNavInterceptor.intercept = intercept@{ url, userInitiated ->
        if (!isWatchLikeUrl(url) || isMusicHostUrl(url)) return@intercept false
        val sameAsPlayer = hasPlayer && (url == playerCurrentUrl || url == lastRoutedWatchUrl)
        val shouldRouteToPlayer = when {
            sameAsPlayer -> false
            hasPlayer && !userInitiated -> false // history bounce from our own goBack(); don't hijack player
            else -> true
        }

        if (shouldRouteToPlayer) {
            lastRoutedWatchUrl = url
            val existing = playerWebViewRef
            if (existing != null) {
                playerCurrentUrl = url
                playerVisible = true
                playerExpanded = true
                playerPageTitle = "Now playing"
                PlaybackCoordinator.bindWebCommands(existing) { command ->
                    runCatching {
                        existing.evaluateJavascript(
                            "window.__lightWutbMediaCommand && window.__lightWutbMediaCommand('$command');",
                            null
                        )
                    }.onFailure { Log.w("LightWutbPlayback", "Media command '$command' failed", it) }
                }
                existing.loadUrl(url)
            } else {
                playerCurrentUrl = url
                playerVisible = true
                playerExpanded = true
                playerPageTitle = "Now playing"
                playerGeneration += 1
            }
        } else if (sameAsPlayer) {
            // Same video already in player: bring player up, don't reload.
            playerVisible = true
            playerExpanded = true
        }
        // else: history bounce to an old watch URL while player is active; just pull browse back.

        // Keep browse WebView on the feed (SPA navigations would otherwise land on watch page).
        val browse = webViewRef
        if (browse != null) {
            val routedUrl = url
            val fallback = lastBrowseNonWatchUrl.ifBlank { mode.homeUrl }
            browse.post {
                val now = browse.url.orEmpty()
                // Only pull browse back if this routing is still active. Avoid stale runnables
                // pausing/yanking the browse WebView after dismiss or a newer navigation.
                val routingStillActive = lastRoutedWatchUrl == routedUrl && playerVisible
                if (routingStillActive && isWatchLikeUrl(now)) {
                    if (browse.canGoBack()) {
                        browse.goBack()
                    } else {
                        browse.loadUrl(fallback)
                    }
                }
            }
        }
        scrollChromeVisible.value = true
        true
    }

    // Route lock-screen / notification transport commands into the active media WebView.
    val commandTargetWebView = if (hasPlayer) playerWebViewRef else webViewRef
    LaunchedEffect(commandTargetWebView) {
        val target = commandTargetWebView ?: return@LaunchedEffect
        PlaybackCoordinator.bindWebCommands(target) { command ->
            runCatching {
                target.evaluateJavascript(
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
                webView.stopLoading()
                webView.destroy()
            }
        }
    }

    DisposableEffect(playerWebView) {
        val wv = playerWebView ?: return@DisposableEffect onDispose {}
        onDispose {
            PlaybackCoordinator.unbindWebCommands(wv)
            runCatching { (wv.parent as? ViewGroup)?.removeView(wv) }
            runCatching { wv.stopLoading() }
            runCatching { wv.destroy() }
        }
    }

    fun dismissPlayer() {
        val wv = playerWebViewRef
        if (wv != null) {
            PlaybackCoordinator.unbindWebCommands(wv)
        }
        val playerFsCallback = playerFullscreenCallback
        playerFullscreenView = null
        playerFullscreenCallback = null
        runCatching { playerFsCallback?.onCustomViewHidden() }
        playerVisible = false
        playerExpanded = false
        playerCurrentUrl = ""
        playerPageTitle = "Now playing"
        playerProgress = 0
        playerWebViewRef = null
        lastRoutedWatchUrl = ""
        miniVideoBounds = null
        expandedVideoBounds = null
        PlaybackCoordinator.onPlayerDismissed()
        // Trigger remember(playerGeneration) to return null; DisposableEffect destroys old WebView.
        playerGeneration += 1
        // Restore command routing to browse webview (key may not change if browse is still active target).
        val browse = webViewRef
        if (browse != null) {
            PlaybackCoordinator.bindWebCommands(browse) { command ->
                runCatching {
                    browse.evaluateJavascript(
                        "window.__lightWutbMediaCommand && window.__lightWutbMediaCommand('$command');",
                        null
                    )
                }.onFailure { Log.w("LightWutbPlayback", "Media command '$command' failed", it) }
            }
            // If browse got stuck on a watch page (stale routing), return it to feed.
            val browseNow = browse.url.orEmpty()
            if (isWatchLikeUrl(browseNow)) {
                val fallback = lastBrowseNonWatchUrl.ifBlank { mode.homeUrl }
                if (browse.canGoBack()) {
                    browse.goBack()
                } else {
                    browse.loadUrl(fallback)
                }
            }
        }
    }

    fun minimizePlayer() {
        if (!hasPlayer) return
        playerExpanded = false
        scrollChromeVisible.value = true
        showStatsPanel = false
        if (downloadState !is DownloadUiState.Enqueuing) showDownloadSheet = false
        // Apply pause guard before reparenting the WebView into the mini surface.
        playerWebViewRef?.let { applyPlaybackGuards(it, pip = inPipMode, miniplayer = true) }
        // Keep feed visible behind the miniplayer.
        val browse = webViewRef
        if (browse != null) {
            val now = browse.url.orEmpty()
            if (isWatchLikeUrl(now)) {
                val fallback = lastBrowseNonWatchUrl.ifBlank { mode.homeUrl }
                if (browse.canGoBack()) browse.goBack() else browse.loadUrl(fallback)
            }
        }
    }

    fun expandPlayer() {
        if (!hasPlayer) return
        playerExpanded = true
        scrollChromeVisible.value = true
        playerWebViewRef?.let { applyPlaybackGuards(it, pip = inPipMode, miniplayer = false) }
    }

    val shouldHandleBack = !inPipMode && (
        playerFullscreenView != null ||
            fullscreenView != null ||
            showDownloadSheet ||
            showStatsPanel ||
            isPlayerExpanded ||
            webViewRef?.canGoBack() == true ||
            (hasPlayer && !isPlayerExpanded)
        )
    BackHandler(enabled = shouldHandleBack) {
        when {
            playerFullscreenView != null -> {
                playerFullscreenCallback?.onCustomViewHidden()
                playerFullscreenView = null
                playerFullscreenCallback = null
            }
            fullscreenView != null -> {
                fullscreenCallback?.onCustomViewHidden()
                fullscreenView = null
                fullscreenCallback = null
            }
            showDownloadSheet -> {
                if (downloadState !is DownloadUiState.Enqueuing) showDownloadSheet = false
            }
            showStatsPanel -> showStatsPanel = false
            isPlayerExpanded -> {
                // Non-destructive: minimize instead of stopping playback.
                minimizePlayer()
            }
            webViewRef?.canGoBack() == true -> {
                scrollChromeVisible.value = true
                webViewRef?.goBack()
            }
            hasPlayer -> {
                // Minimized player with nowhere to go back: dismiss player.
                dismissPlayer()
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
                visible = chromeVisible,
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
                StatusStrip(pageTitle = effectiveTitle, progress = animatedProgress, railAlpha = railAlpha)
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

                // Expanded player (lazy dual-WebView: Browse + Player)
                // In PiP show the player surface even if "minimized" in-app.
                val showExpandedPlayerUi = hasPlayer && (isPlayerExpanded || inPipMode)
                val expandedPlayer = if (showExpandedPlayerUi) playerWebView else null
                if (expandedPlayer != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Obsidian)
                    ) {
                        // Drag handle / minimize affordance (1:1 vertical drag)
                        if (!inPipMode) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Elevated)
                                    .pointerInput(hasPlayer) {
                                        var dragTotal = 0f
                                        detectVerticalDragGestures(
                                            onDragEnd = {
                                                if (dragTotal > 90f) minimizePlayer() else if (dragTotal < -90f) expandPlayer()
                                                dragTotal = 0f
                                            },
                                            onVerticalDrag = { _, dragAmount ->
                                                dragTotal += dragAmount
                                            }
                                        )
                                    }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp, bottom = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(36.dp)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(Hairline)
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .padding(horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = { minimizePlayer() }) {
                                        Icon(
                                            imageVector = Icons.Outlined.KeyboardArrowDown,
                                            contentDescription = "Minimize player",
                                            tint = TextPrimary
                                        )
                                    }
                                    Text(
                                        text = playerPageTitle.ifBlank { "Now playing" },
                                        color = TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.W500,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { dismissPlayer() }) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Close player",
                                            tint = TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Obsidian)
                                .onGloballyPositioned { coords ->
                                    val b = coords.boundsInRoot()
                                    if (b.width > 0f && b.height > 0f && b != expandedVideoBounds) {
                                        expandedVideoBounds = b
                                    }
                                }
                        )
                    }
                }


                StatsOverlay(
                    visible = showStatsPanel && dockVisible,
                    stats = stats,
                    backgroundPlay = backgroundPlay,
                    currentVersionName = currentVersionName,
                    updateCheckState = updateCheckState,
                    onToggleBackgroundPlay = { enabled ->
                        backgroundPlay = enabled
                        settings.backgroundPlayEnabled = enabled
                        PlaybackCoordinator.onBackgroundPlaySettingChanged()
                        if (enabled) PlaybackCoordinator.askForNotificationPermissionOnce()
                    },
                    onOpenBatterySettings = {
                        val intent = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = android.net.Uri.parse("package:${context.packageName}")
                        }
                        val opened = runCatching { context.startActivity(intent) }.isSuccess
                        if (!opened) {
                            Toast.makeText(context, "Could not open app settings", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onCheckForUpdates = { checkForUpdates() },
                    onOpenRelease = { url -> openUpdateLink(url) },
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

            // Miniplayer bar (docked) — 1:1 draggable via AnchoredDraggableState
            if (miniVisible) {
                val miniBarHeight = 72.dp
                val miniBarHeightPx = with(density) { miniBarHeight.toPx() }
                var miniAnchorsReady by remember(playerGeneration) { mutableStateOf(false) }
                LaunchedEffect(miniBarHeightPx, hasPlayer, isPlayerExpanded) {
                    miniAnchorsReady = false
                    val anchors = DraggableAnchors {
                        MiniPlayerAnchor.Expanded at -with(density) { 96.dp.toPx() }
                        MiniPlayerAnchor.Minimized at 0f
                        MiniPlayerAnchor.Dismissed at miniBarHeightPx * 2.4f
                    }
                    playerAnchorState.updateAnchors(anchors, MiniPlayerAnchor.Minimized)
                    runCatching { playerAnchorState.animateTo(MiniPlayerAnchor.Minimized) }
                    miniAnchorsReady = true
                }
                LaunchedEffect(playerAnchorState.currentValue, miniAnchorsReady) {
                    if (!miniAnchorsReady) return@LaunchedEffect
                    when (playerAnchorState.currentValue) {
                        MiniPlayerAnchor.Expanded -> if (hasPlayer && !isPlayerExpanded) expandPlayer()
                        MiniPlayerAnchor.Dismissed -> if (hasPlayer) dismissPlayer()
                        MiniPlayerAnchor.Minimized -> Unit
                    }
                }

                val dragOffset = runCatching { playerAnchorState.offset }.getOrDefault(0f)
                val safeOffset = if (dragOffset.isNaN()) 0f else dragOffset
                var miniIsPlaying by remember { mutableStateOf(PlaybackCoordinator.currentVideoState().isPlaying) }
                LaunchedEffect(hasPlayer, isPlayerExpanded) {
                    while (true) {
                        miniIsPlaying = PlaybackCoordinator.currentVideoState().isPlaying
                        delay(500)
                    }
                }

                val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = if (navBottom > 0.dp) navBottom else 6.dp)
                        .height(miniBarHeight)
                        .offset { IntOffset(0, safeOffset.roundToInt()) }
                        .anchoredDraggable(playerAnchorState, Orientation.Vertical)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Elevated)
                        .border(1.dp, Hairline, RoundedCornerShape(16.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { expandPlayer() }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Mini video surface placeholder (actual WebView is rendered once at root to avoid reparenting).
                    Box(
                        modifier = Modifier
                            .width(96.dp)
                            .height(54.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Obsidian)
                            .onGloballyPositioned { coords ->
                                val b = coords.boundsInRoot()
                                if (b.width > 0f && b.height > 0f && b != miniVideoBounds) {
                                    miniVideoBounds = b
                                }
                            }
                    )

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playerPageTitle.ifBlank { "Now playing" },
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.W500,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Swipe up to expand",
                            color = TextTertiary,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }

                    IconButton(onClick = {
                        PlaybackCoordinator.onCommand(com.lightwutb.app.playback.PlaybackService.CMD_TOGGLE)
                    }) {
                        Icon(
                            imageVector = if (miniIsPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = if (miniIsPlaying) "Pause" else "Play",
                            tint = TextPrimary
                        )
                    }
                    IconButton(onClick = { dismissPlayer() }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close miniplayer",
                            tint = TextSecondary
                        )
                    }
                }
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
                val dockNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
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
                        if (isPlayerExpanded) {
                            minimizePlayer()
                        }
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
                        .padding(
                            start = 12.dp,
                            end = 12.dp,
                            top = 10.dp,
                            bottom = if (dockNavBottom > 0.dp) dockNavBottom else 10.dp
                        )
                )
            }
        }

        // Single mounted player WebView (no reparenting). Positioned over the expanded or mini placeholder.
        val playerWv = playerWebViewRef
        if (hasPlayer && playerWv != null) {
            val showExpandedSurface = isPlayerExpanded || inPipMode
            val isMiniSurface = miniVisible && !showExpandedSurface
            val rawBounds = when {
                showExpandedSurface -> expandedVideoBounds ?: miniVideoBounds
                miniVisible -> miniVideoBounds ?: expandedVideoBounds
                // Keep attached during transient states like fullscreen to avoid detach/black video.
                else -> miniVideoBounds ?: expandedVideoBounds
            }
            val b = rawBounds ?: Rect(-2000f, -2000f, 1f, 1f)
            val widthDp = with(density) { b.width.toDp() }
            val heightDp = with(density) { b.height.toDp() }
            val miniTapSource = remember { MutableInteractionSource() }
            key(playerGeneration) {
                AndroidView(
                    factory = { ctx ->
                        (playerWv.parent as? ViewGroup)?.removeView(playerWv)
                        FrameLayout(ctx).apply {
                            setBackgroundColor(android.graphics.Color.BLACK)
                            isClickable = false
                            isFocusable = false
                            addView(
                                playerWv,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                        }.also {
                            playerWv.post {
                                runCatching { playerWv.onResume() }
                                runCatching { playerWv.requestLayout(); playerWv.invalidate() }
                            }
                        }
                    },
                    update = { container ->
                        val miniNow = miniVisible && !(isPlayerExpanded || inPipMode)
                        container.isClickable = false
                        container.isFocusable = false
                        container.isEnabled = !miniNow
                        playerWv.isEnabled = !miniNow
                        playerWv.isClickable = false
                        playerWv.isFocusable = false
                        if (playerWv.parent !== container) {
                            (playerWv.parent as? ViewGroup)?.removeView(playerWv)
                            container.removeAllViews()
                            container.addView(
                                playerWv,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                        }
                        runCatching { playerWv.onResume() }
                        playerWv.requestLayout()
                        playerWv.invalidate()
                    },
                    modifier = Modifier
                        .offset { IntOffset(b.left.roundToInt(), b.top.roundToInt()) }
                        .size(widthDp, heightDp)
                        .then(if (isMiniSurface) Modifier.clip(RoundedCornerShape(10.dp)) else Modifier)
                        .then(
                            if (isMiniSurface) Modifier.anchoredDraggable(
                                state = playerAnchorState,
                                orientation = Orientation.Vertical
                            ) else Modifier
                        )
                        .then(
                            if (isMiniSurface) Modifier.clickable(
                                interactionSource = miniTapSource,
                                indication = null
                            ) { expandPlayer() } else Modifier
                        )
                )
            }
        }

        // Native fullscreen video host rendered above all chrome.
        val activeFullscreenView = fullscreenView ?: playerFullscreenView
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
        if (mode != WatchMode.MUSIC) {
            DockIconButton(
                icon = Icons.Outlined.PictureInPictureAlt,
                label = "Picture in picture",
                onClick = onPip,
                modifier = Modifier.weight(1f)
            )
        }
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
    currentVersionName: String,
    updateCheckState: UpdateCheckState,
    onToggleBackgroundPlay: (Boolean) -> Unit,
    onOpenBatterySettings: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenRelease: (String) -> Unit,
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

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = Hairline, thickness = 1.dp)
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Battery optimization",
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.W400
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Some phones stop background playback. Allow unrestricted battery use for Light Wutb.",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.W400
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    PressableTextAction(label = "Open settings", onClick = onOpenBatterySettings, color = TextPrimary)
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = Hairline, thickness = 1.dp)
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "App update",
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.W400
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = when (updateCheckState) {
                                is UpdateCheckState.Idle -> "Version $currentVersionName"
                                is UpdateCheckState.Checking -> "Version $currentVersionName · Checking for updates"
                                is UpdateCheckState.UpToDate -> "Version $currentVersionName · Up to date"
                                is UpdateCheckState.UpdateAvailable -> "Version $currentVersionName · Update available: ${updateCheckState.latestVersion}"
                                is UpdateCheckState.Error -> updateCheckState.message
                            },
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.W400
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    when (val state = updateCheckState) {
                        is UpdateCheckState.UpdateAvailable -> {
                            PressableTextAction(
                                label = "Open release",
                                onClick = { onOpenRelease(state.downloadUrl ?: state.releaseUrl) },
                                color = TextPrimary
                            )
                        }
                        is UpdateCheckState.Checking -> {
                            Text(
                                text = "Checking",
                                color = TextTertiary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.W400
                            )
                        }
                        else -> {
                            PressableTextAction(
                                label = "Check for updates",
                                onClick = onCheckForUpdates,
                                color = TextPrimary
                            )
                        }
                    }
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
                                text = "Audio only",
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
