package com.lightwutb.app.ui

import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.outlined.Home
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.lightwutb.app.AdBlockBridge
import com.lightwutb.app.data.UsageStatsStore
import com.lightwutb.app.web.createWutbWebView
import kotlinx.coroutines.delay

@Composable
fun LightWutbScreen(
    statsStore: UsageStatsStore,
    isForeground: Boolean,
    inPipMode: Boolean,
    onEnterPip: () -> Unit
) {
    val context = LocalContext.current
    val stats by statsStore.stats.collectAsState()
    var progress by remember { mutableIntStateOf(0) }
    var pageTitle by remember { mutableStateOf("LIGHT WUTB") }
    var showStatsPanel by remember { mutableStateOf(false) }
    var webViewGeneration by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(isForeground) {
        while (isForeground) {
            delay(1000L)
            statsStore.addScreenTimeSecond()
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
        animationSpec = tween(durationMillis = 220),
        label = "railAlpha"
    )

    // Subtle sharp scan-line opacity pulse on the active engine indicator bar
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
            onRendererGone = { webViewGeneration += 1 }
        ).also { webViewRef = it }
    }

    DisposableEffect(webView) {
        onDispose {
            // Only clear the ref if it still points at this instance; a renderer-gone
            // recreation already assigned the replacement WebView.
            if (webViewRef === webView) webViewRef = null
            runCatching {
                (webView.parent as? android.view.ViewGroup)?.removeView(webView)
                webView.destroy()
            }
        }
    }

    BackHandler(enabled = true) {
        when {
            showStatsPanel -> showStatsPanel = false
            webViewRef?.canGoBack() == true -> webViewRef?.goBack()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TrueBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Hard-edged top command bar (auto-hides in Picture-in-Picture)
        AnimatedVisibility(
            visible = !inPipMode,
            enter = slideInVertically(tween(240, easing = FastOutSlowInEasing)) { -it } + fadeIn(),
            exit = slideOutVertically(tween(180)) { -it } + fadeOut()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(Obsidian)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left cluster: sharp shield counter + sharp timer + title
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        val panelBorder by animateColorAsState(
                            targetValue = if (showStatsPanel) Cobalt else Hairline,
                            animationSpec = tween(180),
                            label = "panelBorder"
                        )
                        val panelBg by animateColorAsState(
                            targetValue = if (showStatsPanel) Cobalt.copy(alpha = 0.14f) else CarbonPanel,
                            animationSpec = tween(180),
                            label = "panelBg"
                        )

                        // Combined Shield + Live Timer razor-edged telemetry trigger
                        Row(
                            modifier = Modifier
                                .height(28.dp)
                                .background(panelBg)
                                .border(1.dp, panelBorder)
                                .clickable { showStatsPanel = !showStatsPanel },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Vertical live cobalt bar (zero circles!)
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .alpha(if (AdBlockBridge.isUsingRustEngine) indicatorGlow else 0.7f)
                                    .background(if (AdBlockBridge.isUsingRustEngine) Cobalt else CobaltBright)
                            )

                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Shield,
                                    contentDescription = "Blocked ads",
                                    tint = CobaltBright,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                AnimatedContent(
                                    targetState = stats.adsBlocked,
                                    transitionSpec = {
                                        (slideInVertically(tween(180)) { it / 2 } + fadeIn(tween(140))) togetherWith
                                            (slideOutVertically(tween(120)) { -it / 2 } + fadeOut(tween(100)))
                                    },
                                    label = "adsRoll"
                                ) { count ->
                                    Text(
                                        text = "$count",
                                        style = TextStyle(
                                            color = SignalWhite,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = FontFamily.Monospace,
                                            fontFeatureSettings = "tnum"
                                        )
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(14.dp)
                                    .background(Hairline)
                            )

                            Box(modifier = Modifier.padding(horizontal = 7.dp)) {
                                Text(
                                    text = UsageStatsStore.formatDuration(stats.screenTimeSeconds),
                                    style = TextStyle(
                                        color = CobaltBright,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        fontFamily = FontFamily.Monospace,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Text(
                            text = pageTitle.uppercase(),
                            color = SteelMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.2.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Right cluster: crisp square hairline controls (no round ripple circles)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SharpIconButton(
                            icon = Icons.Outlined.Home,
                            contentDescription = "Home",
                            onClick = { webViewRef?.loadUrl("https://m.youtube.com/") }
                        )
                        SharpIconButton(
                            icon = Icons.Outlined.Refresh,
                            contentDescription = "Reload",
                            onClick = { webViewRef?.reload() }
                        )
                        SharpIconButton(
                            icon = Icons.Outlined.PictureInPictureAlt,
                            contentDescription = "Picture in Picture",
                            tint = CobaltBright,
                            onClick = onEnterPip
                        )
                    }
                }

                // Expandable telemetry HUD panel — sharp vertical wipe, zero rounded corners
                AnimatedVisibility(
                    visible = showStatsPanel,
                    enter = expandVertically(
                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                        expandFrom = Alignment.Top
                    ) + fadeIn(tween(180)),
                    exit = shrinkVertically(
                        animationSpec = tween(180, easing = FastOutSlowInEasing),
                        shrinkTowards = Alignment.Top
                    ) + fadeOut(tween(120))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CarbonPanel)
                            .border(width = 1.dp, color = Hairline)
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .width(6.dp)
                                        .height(6.dp)
                                        .background(if (AdBlockBridge.isUsingRustEngine) Cobalt else CobaltBright)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (AdBlockBridge.isUsingRustEngine) {
                                        "RUST ENGINE  •  ${stats.dateKey}"
                                    } else {
                                        "FALLBACK GUARD  •  ${stats.dateKey}"
                                    },
                                    color = SteelMuted,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 1.4.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .border(1.dp, Hairline)
                                    .clickable { statsStore.resetToday() }
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "RESET",
                                    color = SteelMuted,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 1.2.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SharpStatCell(
                                label = "SCREEN TIME",
                                value = UsageStatsStore.formatDuration(stats.screenTimeSeconds),
                                modifier = Modifier.weight(1f)
                            )
                            SharpStatCell(
                                label = "VIDEOS",
                                value = "${stats.videosWatched}",
                                modifier = Modifier.weight(1f)
                            )
                            SharpStatCell(
                                label = "SHORTS",
                                value = "${stats.shortsWatched}",
                                modifier = Modifier.weight(1f)
                            )
                            SharpStatCell(
                                label = "BLOCKED",
                                value = "${stats.adsBlocked}",
                                valueColor = CobaltBright,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Razor-thin bottom hairline + animated cobalt loading beam
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Hairline)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedProgress)
                            .alpha(railAlpha)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(Cobalt.copy(alpha = 0.25f), Cobalt, CobaltBright)
                                )
                            )
                    )
                }
            }
        }

        key(webViewGeneration) {
            AndroidView(
                factory = { webView },
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun SharpIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = SignalWhite,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val borderColor by animateColorAsState(
        targetValue = if (pressed) Cobalt else Hairline,
        animationSpec = tween(100),
        label = "btnBorder"
    )
    val bgColor by animateColorAsState(
        targetValue = if (pressed) Cobalt.copy(alpha = 0.22f) else CarbonPanel,
        animationSpec = tween(100),
        label = "btnBg"
    )

    Box(
        modifier = Modifier
            .size(28.dp)
            .background(bgColor)
            .border(1.dp, borderColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
private fun SharpStatCell(
    label: String,
    value: String,
    valueColor: Color = SignalWhite,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(Obsidian)
            .border(1.dp, Hairline)
            .padding(horizontal = 8.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = SteelMuted,
            fontSize = 8.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.sp,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(3.dp))
        AnimatedContent(
            targetState = value,
            transitionSpec = {
                (slideInVertically(tween(180)) { it / 2 } + fadeIn(tween(140))) togetherWith
                    (slideOutVertically(tween(120)) { -it / 2 } + fadeOut(tween(100)))
            },
            label = "statRoll"
        ) { displayed ->
            Text(
                text = displayed,
                style = TextStyle(
                    color = valueColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 1
            )
        }
    }
}
