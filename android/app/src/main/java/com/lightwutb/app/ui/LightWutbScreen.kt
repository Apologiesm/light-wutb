package com.lightwutb.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.MusicNoteOff
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.lightwutb.app.AdBlockBridge
import com.lightwutb.app.data.DailyUsageSnapshot
import com.lightwutb.app.data.UsageStatsStore
import com.lightwutb.app.web.createWutbWebView
import kotlinx.coroutines.delay

private val DockHeight = 58.dp

@Composable
fun LightWutbScreen(
    statsStore: UsageStatsStore,
    isForeground: Boolean,
    inPipMode: Boolean,
    onEnterPip: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val stats by statsStore.stats.collectAsState()
    var progress by remember { mutableIntStateOf(0) }
    var pageTitle by remember { mutableStateOf("LIGHT WUTB") }
    var showStatsPanel by remember { mutableStateOf(false) }
    var webViewGeneration by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var fullscreenView by remember { mutableStateOf<View?>(null) }
    var fullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    val isFullscreenVideo = fullscreenView != null
    // Chrome (status strip + dock) tucks away in PiP and fullscreen video.
    val isMusicMode = remember { prefsString("music_mode", "0") == "1" }
    val dockVisible = !inPipMode && !isFullscreenVideo
    val rustEngine = AdBlockBridge.isUsingRustEngine
    val isMusicMode = remember { prefsString("music_mode", "0") == "1" }

    LaunchedEffect(isForeground) {
        webViewRef?.loadUrl(if (isMusicMode) "https://music.youtube.com/" else "https://m.youtube.com/")
    }

    LaunchedEffect(isMusicMode) {
        webViewRef?.loadUrl(if (isMusicMode) "https://music.youtube.com/" else "https://m.youtube.com/")
    }
        while (isForeground) {
            delay(1000L)
            statsStore.addScreenTimeSecond()
        }
    }
    LaunchedEffect(isMusicMode) {
        webViewRef?.loadUrl(if (isMusicMode) "https://music.youtube.com/" else "https://m.youtube.com/")
    }

    LaunchedEffect(inPipMode) {
        if (inPipMode) showStatsPanel = false
    }

    LaunchedEffect(webViewGeneration) {
        if (webViewGeneration > 0) showStatsPanel = false
        fullscreenView = null
        fullscreenCallback = null
    }

    // Immersive fullscreen video: hide system bars while the player is fullscreen.
    DisposableEffect(isFullscreenVideo) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (isFullscreenVideo) {
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (isFullscreenVideo) controller?.show(WindowInsetsCompat.Type.systemBars())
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
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "railAlpha"
    )

    // Subtle engine heartbeat pulse on the cobalt accent bars.
    val infiniteTransition = rememberInfiniteTransition(label = "enginePulse")
    val indicatorGlow by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "indicatorGlow"
    )

    val webView = remember(webViewGeneration) {
        createWutbWebView(
            context = context,
            statsStore = statsStore,
            onProgressChanged = { progress = it },
            onPageTitleChanged = { pageTitle = it },
            onRendererGone = { webViewGeneration += 1 },
            onFullscreenViewChanged = { view, callback ->
                fullscreenView = view
                fullscreenCallback = callback
                if (view != null) showStatsPanel = false
            }
        ).also { webViewRef = it }
    }

    DisposableEffect(webView) {
        onDispose {
            // Only clear the ref if it still points at this instance; a renderer-gone
            // recreation already assigned the replacement WebView.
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
            showStatsPanel -> showStatsPanel = false
            webViewRef?.canGoBack() == true -> webViewRef?.goBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BaseDeep)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BaseDeep)
                .then(if (dockVisible) Modifier.statusBarsPadding() else Modifier)
        ) {
            // Slim obsidian status strip + animated cobalt loading beam.
            AnimatedVisibility(
                visible = dockVisible,
                enter = slideInVertically(
                    animationSpec = spring(
                        dampingRatio = 0.72f,
                        stiffness = 420f,
                        visibilityThreshold = IntOffset.VisibilityThreshold
                    )
                ) { -it } + fadeIn(animationSpec = tween(180)),
                exit = slideOutVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 520f,
                        visibilityThreshold = IntOffset.VisibilityThreshold
                    )
                ) { -it } + fadeOut(animationSpec = tween(120))
            ) {
                Column {
                    TopStatusStrip(
                        pageTitle = pageTitle,
                        rustEngine = rustEngine,
                        indicatorGlow = indicatorGlow
                    )
                    LoadingBeam(progress = animatedProgress, alpha = railAlpha)
                }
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

                // Stats scrim + telemetry sheet live above the web content, below the dock.
                StatsOverlay(
                    visible = showStatsPanel && dockVisible,
                    stats = stats,
                    rustEngine = rustEngine,
                    indicatorGlow = indicatorGlow,
                    onDismiss = { showStatsPanel = false },
                    onReset = { statsStore.resetToday() },
                    modifier = Modifier.matchParentSize()
                )
            }

            // Thumb-first bottom command dock.
            AnimatedVisibility(
                visible = dockVisible,
                enter = slideInVertically(
                    animationSpec = spring(
                        dampingRatio = 0.72f,
                        stiffness = 400f,
                        visibilityThreshold = IntOffset.VisibilityThreshold
                    )
                ) { it } + fadeIn(animationSpec = tween(200)),
                exit = slideOutVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 500f,
                        visibilityThreshold = IntOffset.VisibilityThreshold
                    )
                ) { it } + fadeOut(animationSpec = tween(120))
            ) {
                BottomCommandDock(
                    stats = stats,
                    statsActive = showStatsPanel,
                    rustEngine = rustEngine,
                    indicatorGlow = indicatorGlow,
                    onHome = { webViewRef?.loadUrl("https://m.youtube.com/") },
                    onToggleStats = { showStatsPanel = !showStatsPanel },
                    onReload = { webViewRef?.reload() },
                    onPip = onEnterPip,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)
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
private fun TopStatusStrip(
    pageTitle: String,
    rustEngine: Boolean,
    indicatorGlow: Float
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .background(SurfaceElevated)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .height(13.dp)
                .alpha(if (rustEngine) indicatorGlow else 0.55f)
                .background(if (rustEngine) CobaltBright else Cobalt)
        )
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = "LIGHT WUTB",
            color = SignalWhite,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.6.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(11.dp)
                .background(HairlineStrong)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = pageTitle.uppercase(),
            color = SteelMuted,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .background(if (rustEngine) CobaltBright else Danger)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = if (rustEngine) "RUST ENGINE" else "FALLBACK",
                color = if (rustEngine) CobaltBright else TextSecondary,
                fontSize = 8.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LoadingBeam(progress: Float, alpha: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp)
            .background(Hairline)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .alpha(alpha)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Cobalt.copy(alpha = 0.12f), Cobalt, CobaltBright)
                    )
                ),
            contentAlignment = Alignment.CenterEnd
        ) {
            // Bright cobalt leading tip of the beam.
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(3.dp)
                    .background(CobaltPale)
            )
        }
    }
}

@Composable
private fun BottomCommandDock(
    stats: DailyUsageSnapshot,
    statsActive: Boolean,
    rustEngine: Boolean,
    indicatorGlow: Float,
    onHome: () -> Unit,
    onToggleStats: () -> Unit,
    onReload: () -> Unit,
    onPip: () -> Unit,
    onModeToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(DockHeight)
            .background(SurfaceElevated)
            .border(1.dp, Hairline),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DockAction(
            icon = Icons.Outlined.Home,
            label = "HOME",
            onClick = onHome,
            modifier = Modifier.weight(0.85f)
        )
        DockDivider()
        // Mode toggle: YouTube ⇄ YouTube Music
        DockAction(
            icon = if (isMusicMode) Icons.Outlined.MusicNoteOff else Icons.Outlined.MusicNote,
            label = if (isMusicMode) "MUSIC" else "YOUTUBE",
            tint = if (isMusicMode) CobaltBright else Cobalt,
            onClick = { toggleMusicMode() },
            modifier = Modifier.weight(0.7f)
        )
        DockDivider()
        DockTelemetry(
            adsBlocked = stats.adsBlocked,
            timer = UsageStatsStore.formatDuration(stats.screenTimeSeconds),
            active = statsActive,
            rustEngine = rustEngine,
            indicatorGlow = indicatorGlow,
            onClick = onToggleStats,
            modifier = Modifier.weight(1.8f)
        )
        DockDivider()
        DockAction(
            icon = Icons.Outlined.Refresh,
            label = "RELOAD",
            onClick = onReload,
            modifier = Modifier.weight(0.85f)
        )
        DockDivider()
        DockAction(
            icon = Icons.Outlined.FileDownload,
            label = "DOWNLOAD",
            tint = CobaltBright,
            onClick = { showDownloadActionSheet() },
            modifier = Modifier.weight(0.85f)
        )
        DockDivider()
        DockAction(
            icon = Icons.Outlined.PictureInPictureAlt,
            label = "PIP",
            tint = CobaltBright,
            onClick = onPip,
            modifier = Modifier.weight(0.85f)
        )
    }
}

@Composable
private fun DockDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .fillMaxHeight()
            .background(Hairline)
    )
}

@Composable
private fun DockAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = SignalWhite
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
        label = "dockPressScale"
    )
    val bg by animateColorAsState(
        targetValue = if (pressed) SurfaceOverlay else Color.Transparent,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "dockBg"
    )
    val contentTint by animateColorAsState(
        targetValue = if (pressed) CobaltBright else tint,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "dockTint"
    )

    Column(
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .background(bg)
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentTint,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = if (pressed) SignalWhite else SteelMuted,
            fontSize = 8.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.1.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
    }
}

@Composable
private fun DockTelemetry(
    adsBlocked: Int,
    timer: String,
    active: Boolean,
    rustEngine: Boolean,
    indicatorGlow: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
        label = "telemetryPressScale"
    )
    val bg by animateColorAsState(
        targetValue = when {
            pressed -> SurfaceOverlay
            active -> Cobalt.copy(alpha = 0.18f)
            else -> SurfaceSecondary
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "telemetryBg"
    )
    val border by animateColorAsState(
        targetValue = when {
            active -> Cobalt
            pressed -> HairlineActive
            else -> Hairline
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "telemetryBorder"
    )
    val accentAlpha by animateFloatAsState(
        targetValue = when {
            active -> 1f
            rustEngine -> indicatorGlow
            else -> 0.55f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "telemetryAccent"
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(horizontal = 5.dp, vertical = 6.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .background(bg)
            .border(1.dp, border)
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(28.dp)
                    .alpha(accentAlpha)
                    .background(if (rustEngine) CobaltBright else Cobalt)
            )
            Spacer(modifier = Modifier.width(7.dp))
            Column(verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = "Ads blocked",
                        tint = CobaltBright,
                        modifier = Modifier.size(11.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    RollingValue(
                        value = adsBlocked.toString(),
                        color = SignalWhite,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "BLOCKED",
                        color = SteelMuted,
                        fontSize = 7.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.9.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RollingValue(
                        value = timer,
                        color = if (active) CobaltPale else CobaltBright,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "TIME",
                        color = SteelMuted,
                        fontSize = 7.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.9.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun RollingValue(
    value: String,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = value,
        modifier = modifier,
        transitionSpec = {
            (slideInVertically(
                animationSpec = spring(
                    dampingRatio = 0.68f,
                    stiffness = 520f,
                    visibilityThreshold = IntOffset.VisibilityThreshold
                )
            ) { height -> height } + fadeIn(animationSpec = tween(140))) togetherWith
                (slideOutVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 640f,
                        visibilityThreshold = IntOffset.VisibilityThreshold
                    )
                ) { height -> -height } + fadeOut(animationSpec = tween(100)))
        },
        label = "rollingValue"
    ) { displayed ->
        Text(
            text = displayed,
            style = TextStyle(
                color = color,
                fontSize = fontSize,
                fontWeight = fontWeight,
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = "tnum",
                lineHeight = fontSize * 1.08f,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun StatsOverlay(
    visible: Boolean,
    stats: DailyUsageSnapshot,
    rustEngine: Boolean,
    indicatorGlow: Float,
    onDismiss: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        // Scrim covers the web content only, so the bottom dock stays interactive.
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ),
            exit = fadeOut(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        // Telemetry sheet rises above the dock with a subtle spatial spring.
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            enter = slideInVertically(
                animationSpec = spring(
                    dampingRatio = 0.68f,
                    stiffness = 340f,
                    visibilityThreshold = IntOffset.VisibilityThreshold
                )
            ) { it } + fadeIn(animationSpec = tween(160)),
            exit = slideOutVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = 480f,
                    visibilityThreshold = IntOffset.VisibilityThreshold
                )
            ) { it } + fadeOut(animationSpec = tween(120))
        ) {
            StatsSheet(
                stats = stats,
                rustEngine = rustEngine,
                indicatorGlow = indicatorGlow,
                onReset = onReset
            )
        }
    }
}

@Composable
private fun StatsSheet(
    stats: DailyUsageSnapshot,
    rustEngine: Boolean,
    indicatorGlow: Float,
    onReset: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceElevated)
            .border(1.dp, HairlineStrong)
    ) {
        // Sharp cobalt top beam.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Cobalt, CobaltBright, Cobalt.copy(alpha = 0.35f))
                    )
                )
        )
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(24.dp)
                            .alpha(if (rustEngine) indicatorGlow else 0.6f)
                            .background(if (rustEngine) CobaltBright else Danger)
                    )
                    Spacer(modifier = Modifier.width(9.dp))
                    Column {
                        Text(
                            text = if (rustEngine) "RUST ADBLOCK ENGINE" else "FALLBACK GUARD",
                            color = SignalWhite,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.3.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "TODAY  •  ${stats.dateKey}",
                            color = SteelMuted,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.1.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1
                        )
                    }
                }
                TactileResetButton(onClick = onReset)
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatCell(
                    label = "SCREEN TIME",
                    value = UsageStatsStore.formatDuration(stats.screenTimeSeconds),
                    modifier = Modifier.weight(1f)
                )
                StatCell(
                    label = "BLOCKED ADS",
                    value = stats.adsBlocked.toString(),
                    valueColor = CobaltBright,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatCell(
                    label = "VIDEOS WATCHED",
                    value = stats.videosWatched.toString(),
                    modifier = Modifier.weight(1f)
                )
                StatCell(
                    label = "SHORTS WATCHED",
                    value = stats.shortsWatched.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = SignalWhite
) {
    Column(
        modifier = modifier
            .background(SurfaceSecondary)
            .border(1.dp, Hairline)
            .padding(horizontal = 11.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            color = SteelMuted,
            fontSize = 8.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.1.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(5.dp))
        RollingValue(
            value = value,
            color = valueColor,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun TactileResetButton(onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
        label = "resetPressScale"
    )
    val bg by animateColorAsState(
        targetValue = if (pressed) Cobalt.copy(alpha = 0.34f) else Cobalt.copy(alpha = 0.16f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "resetBg"
    )
    val border by animateColorAsState(
        targetValue = if (pressed) CobaltBright else HairlineActive,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "resetBorder"
    )
    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .background(bg)
            .border(1.dp, border)
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 11.dp, vertical = 7.dp)
    ) {
        Text(
            text = "RESET",
            color = CobaltPale,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.3.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

private fun toggleMusicMode() {
        val current = prefsString("music_mode", "0")
        val newMode = when (current) {
            "0" -> "1"
            "1" -> "0"
            else -> "0"
        }
        val ctx = applicationContext
        ctx.getSharedPreferences("light_wutb_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("music_mode", newMode)
            .apply()
    }

    private fun showDownloadActionSheet() {
        val dialog = androidx.appcompat.app.AlertDialog.Builder(applicationContext)
            .setTitle("Download")
            .setItems(arrayOf("Video (MP4)", "Audio only (M4A/MP3)", "Album/Playlist")) { which ->
                when (which) {
                    0 -> "Video"
                    1 -> "Audio"
                    2 -> "Album/Playlist"
                }
                // TODO: initiate download with chosen type
                android.util.Log.i("LightWutb", "Download type selected: $which")
            }
            .create()
        dialog.show()
    }

private fun prefsString(key: String, default: String): String {
        val ctx = applicationContext
        return ctx.getSharedPreferences("light_wutb_prefs", Context.MODE_PRIVATE)
            .getString(key, default)
    }
private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
