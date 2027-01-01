package com.lightwutb.app.web

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.lightwutb.app.AdBlockBridge
import com.lightwutb.app.data.UsageStatsStore
import com.lightwutb.app.playback.PlaybackCoordinator
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private const val TAG = "LightWutbWebView"
const val YOUTUBE_HOME_URL = "https://m.youtube.com/"
const val YOUTUBE_MUSIC_HOME_URL = "https://music.youtube.com/"
private const val MAX_MAIN_FRAME_RETRIES = 3
private const val MAIN_FRAME_RETRY_DELAY_MS = 2500L

private val TRUSTED_YOUTUBE_HOSTS = setOf(
    "m.youtube.com",
    "www.youtube.com",
    "youtube.com",
    "music.youtube.com"
)

private val TRUSTED_PERMISSION_HOSTS = TRUSTED_YOUTUBE_HOSTS + setOf(
    "accounts.google.com",
    "www.google.com",
    "google.com"
)

private fun isTrustedYouTubeHost(url: String?): Boolean {
    val uri = runCatching { Uri.parse(url.orEmpty()) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    val host = uri.host?.lowercase() ?: return false
    return scheme == "https" && host in TRUSTED_YOUTUBE_HOSTS
}

private fun isTrustedPermissionOrigin(origin: String?): Boolean {
    val uri = runCatching { Uri.parse(origin.orEmpty()) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    val host = uri.host?.lowercase() ?: return false
    return scheme == "https" && host in TRUSTED_PERMISSION_HOSTS
}

/** Fresh response per blocked request: a shared stream must never be reused across calls. */
private fun emptyResponse(): WebResourceResponse = WebResourceResponse(
    "text/plain",
    "utf-8",
    204,
    "No Content",
    mapOf("Access-Control-Allow-Origin" to "*"),
    ByteArrayInputStream(ByteArray(0))
)

internal class TrackerJsBridge(
    private val statsStore: UsageStatsStore,
    private val isTrustedPage: () -> Boolean,
    private val routeCallback: (String) -> Unit
) {
    @JavascriptInterface
    fun onVideoOpened(videoId: String) {
        if (!isTrustedPage()) return
        Log.i(TAG, "Tracked video: $videoId")
        statsStore.recordVideo(videoId)
    }

    @JavascriptInterface
    fun onShortOpened(shortId: String) {
        if (!isTrustedPage()) return
        Log.i(TAG, "Tracked short: $shortId")
        statsStore.recordShort(shortId)
    }

    @JavascriptInterface
    fun onTrackOpened(trackId: String) {
        if (!isTrustedPage()) return
        Log.i(TAG, "Tracked track: $trackId")
        statsStore.recordTrack(trackId)
    }

    /** Keeps the Download dock action in sync with YouTube's SPA (pushState) navigation. */
    @JavascriptInterface
    fun onRouteChanged(url: String) {
        if (!isTrustedPage()) return
        if (url.isNotBlank()) routeCallback(url)
    }
}

/** Receives playback state from youtube_clean.js (called on the WebView JavaBridge thread). */
internal class MediaJsBridge(
    private val isTrustedPage: () -> Boolean,
    private val sourceProvider: () -> Any
) {
    @JavascriptInterface
    fun onMediaState(
        title: String?,
        artist: String?,
        artworkUrl: String?,
        isPlaying: Boolean,
        hasMedia: Boolean,
        videoWidth: Int,
        videoHeight: Int,
        positionSec: Double,
        isFullscreen: Boolean,
        isMusic: Boolean
    ) {
        if (!isTrustedPage()) return
        PlaybackCoordinator.onMediaState(
            source = sourceProvider(),
            rawTitle = title,
            rawArtist = artist,
            rawArtworkUrl = artworkUrl,
            playing = isPlaying,
            mediaPresent = hasMedia,
            width = videoWidth,
            height = videoHeight,
            positionSeconds = positionSec,
            fullscreen = isFullscreen,
            music = isMusic
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
fun createWutbWebView(
    context: Context,
    statsStore: UsageStatsStore,
    initialUrl: String = YOUTUBE_HOME_URL,
    onProgressChanged: (Int) -> Unit,
    onPageTitleChanged: (String) -> Unit,
    onRendererGone: () -> Unit,
    onUrlChanged: (String) -> Unit = {},
    onFullscreenViewChanged: (View?, WebChromeClient.CustomViewCallback?) -> Unit = { _, _ -> },
    onMicrophonePermissionRequest: (PermissionRequest) -> Unit = { it.deny() },
    onScroll: (scrollY: Int, oldScrollY: Int) -> Unit = { _, _ -> },
    onInterceptNavigation: ((String) -> Boolean) = { false },
    onApplyPlaybackGuards: (WebView) -> Unit = {}
): WebView {
    val cleanScript = runCatching {
        context.assets.open("youtube_clean.js").bufferedReader().use { it.readText() }
    }.getOrDefault("")
    val visibilityShieldScript = runCatching {
        context.assets.open("document_start_visibility.js").bufferedReader().use { it.readText() }
    }.getOrDefault("")

    if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
        runCatching { WebView.setWebContentsDebuggingEnabled(true) }
    }

    val mainHandler = Handler(Looper.getMainLooper())
    val currentPageUrl = AtomicReference(initialUrl)
    val isTrustedPage: () -> Boolean = { isTrustedYouTubeHost(currentPageUrl.get()) }

    return object : WebView(context) {
        override fun onWindowVisibilityChanged(visibility: Int) {
            // Keep HTML5 media alive for background playback / PiP transitions.
            // YouTube's page visibility is already spoofed in youtube_clean.js and
            // app-level pause policy is handled by Activity/PlaybackCoordinator.
            if (visibility != View.VISIBLE) {
                super.onWindowVisibilityChanged(View.VISIBLE)
                return
            }
            super.onWindowVisibilityChanged(visibility)
        }
    }.apply {
        val webView = this
        val firstBlockLogged = AtomicBoolean(false)

        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        setBackgroundColor(android.graphics.Color.parseColor("#050506"))

        // CookieManager must only be touched on the UI thread (WebView is created on main).
        runCatching {
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
        }.onFailure { Log.w(TAG, "CookieManager setup failed", it) }

        addJavascriptInterface(
            TrackerJsBridge(statsStore, isTrustedPage) { url ->
                mainHandler.post {
                    val normalized = url.trim()
                    if (isTrustedYouTubeHost(normalized)) {
                        currentPageUrl.set(normalized)
                        onUrlChanged(normalized)
                    }
                }
            },
            "LightWutbTracker"
        )
        addJavascriptInterface(MediaJsBridge(isTrustedPage) { webView }, "LightWutbMedia")

        val baseUserAgent = settings.userAgentString
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            setSupportZoom(false)
            displayZoomControls = false
            setSupportMultipleWindows(false)
            userAgentString = baseUserAgent
                .replace("; wv", "")
                .replace("Version/4.0 ", "")
        }

        setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
            onScroll(scrollY, oldScrollY)
        }

        if (visibilityShieldScript.isNotBlank() &&
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        ) {
            runCatching {
                WebViewCompat.addDocumentStartJavaScript(
                    webView,
                    visibilityShieldScript,
                    setOf(
                        "https://m.youtube.com",
                        "https://www.youtube.com",
                        "https://music.youtube.com"
                    )
                )
            }.onFailure {
                Log.w(TAG, "Failed to register document-start visibility shield", it)
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                onProgressChanged(newProgress)
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                    onPageTitleChanged(title.replace(" - YouTube", "").replace(" - YouTube Music", ""))
                }
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view != null && callback != null) {
                    onFullscreenViewChanged(view, callback)
                } else {
                    super.onShowCustomView(view, callback)
                }
            }

            override fun onHideCustomView() {
                onFullscreenViewChanged(null, null)
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                val req = request ?: return
                val wantsAudio = req.resources.any { it == PermissionRequest.RESOURCE_AUDIO_CAPTURE }
                val trusted = wantsAudio && isTrustedPermissionOrigin(req.origin?.toString())
                if (trusted) {
                    onMicrophonePermissionRequest(req)
                } else {
                    runCatching { req.deny() }
                }
            }
        }

        webViewClient = object : WebViewClient() {
            /**
             * Page URL cache lives in the outer AtomicReference so JS bridges and request
             * interception can share it without calling WebView getters off the UI thread.
             */

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString().orEmpty()
                if (url.isNotBlank() && onInterceptNavigation(url)) {
                    return true
                }
                return super.shouldOverrideUrlLoading(view, request)
            }

            private var mainFrameRetryCount = 0
            private var retryScheduled = false
            private var loadFailedMainFrame = false

            private fun updateUrl(url: String?) {
                if (url.isNullOrBlank()) return
                if (!url.startsWith("http", ignoreCase = true)) return
                currentPageUrl.set(url)
                onUrlChanged(url)
            }

            private fun injectCleanScript(view: WebView?) {
                if (view == null || cleanScript.isEmpty()) return
                try {
                    view.evaluateJavascript(cleanScript, null)
                } catch (t: Throwable) {
                    Log.w(TAG, "Clean script injection failed", t)
                }
            }

            private fun injectVisibilityShield(view: WebView?, reason: String, url: String?) {
                val target = url ?: return
                if (!isYouTubeHomeHost(target)) return
                if (view == null) return
                if (visibilityShieldScript.isNotBlank()) {
                    try {
                        view.evaluateJavascript(visibilityShieldScript, null)
                        Log.i(TAG, "Visibility shield injected ($reason): $target")
                    } catch (t: Throwable) {
                        Log.w(TAG, "Visibility shield injection failed ($reason)", t)
                    }
                }
                runCatching { onApplyPlaybackGuards(view) }
                    .onFailure { Log.w(TAG, "Playback guard apply failed ($reason)", it) }
            }

            private fun isYouTubeHomeHost(url: String): Boolean {
                val lower = url.lowercase()
                return lower.startsWith("https://m.youtube.com") ||
                    lower.startsWith("https://www.youtube.com") ||
                    lower.startsWith("https://music.youtube.com")
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                return try {
                    val req = request ?: return null
                    val url = req.url?.toString() ?: return null
                    val reqType = inferRequestType(url, req.isForMainFrame)
                    val sourceUrl = currentPageUrl.get()

                    if (AdBlockBridge.shouldBlock(url, sourceUrl, reqType)) {
                        statsStore.recordAdBlocked()
                        if (firstBlockLogged.compareAndSet(false, true)) {
                            Log.i(TAG, "Blocked ad/tracker request: $url ($reqType)")
                        }
                        emptyResponse()
                    } else {
                        null
                    }
                } catch (t: Throwable) {
                    // Never let a blocker failure take down the page load.
                    Log.w(TAG, "shouldInterceptRequest failed", t)
                    null
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (!url.isNullOrBlank() && url.startsWith("http", ignoreCase = true)) {
                    loadFailedMainFrame = false
                    retryScheduled = false
                    updateUrl(url)
                }
                // Fallback for WebViews where DOCUMENT_START_SCRIPT is unavailable or too late.
                injectVisibilityShield(view, "onPageStarted", url)
                Log.i(TAG, "Page started: $url")
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                injectVisibilityShield(view, "onPageCommitVisible", url)
            }

            /**
             * The first page load can race emulator / mobile network bring-up. Retry main-frame
             * failures a few times with a short delay instead of stranding the user on an error page.
             */
            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame != true || view == null) return
                loadFailedMainFrame = true
                val failedUrl = request.url?.toString() ?: return
                Log.w(TAG, "Main frame error ${error?.errorCode}: ${error?.description} ($failedUrl)")
                if (retryScheduled || mainFrameRetryCount >= MAX_MAIN_FRAME_RETRIES) return
                retryScheduled = true
                mainFrameRetryCount++
                val attempt = mainFrameRetryCount
                val targetView = view
                targetView.postDelayed({
                    retryScheduled = false
                    if (!loadFailedMainFrame) return@postDelayed
                    try {
                        Log.i(TAG, "Retrying main frame load ($attempt/$MAX_MAIN_FRAME_RETRIES): $failedUrl")
                        targetView.loadUrl(failedUrl)
                    } catch (t: Throwable) {
                        Log.w(TAG, "Main frame retry failed", t)
                    }
                }, MAIN_FRAME_RETRY_DELAY_MS)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val isHttp = !url.isNullOrBlank() && url.startsWith("http", ignoreCase = true)
                if (isHttp) {
                    if (!loadFailedMainFrame) mainFrameRetryCount = 0
                    updateUrl(url)
                }
                Log.i(TAG, "Page finished: $url")
                // Inject only once the document exists (onPageFinished), wrapped in try/catch.
                injectCleanScript(view)
                val finishedUrl = url
                if (view != null && !finishedUrl.isNullOrBlank() && isYouTubeHomeHost(finishedUrl)) {
                    runCatching { onApplyPlaybackGuards(view) }
                        .onFailure { Log.w(TAG, "Playback guard apply failed (onPageFinished)", it) }
                }
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                updateUrl(url)
            }

            /**
             * A killed WebView renderer would otherwise terminate the whole app. Return true
             * to keep the process alive and let the UI recreate the WebView instance.
             */
            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                // didCrash() is API 26; avoid rendererPriorityAtExit() (API 28) for minSdk 26 safety.
                Log.w(TAG, "WebView renderer gone (crashed=${detail?.didCrash()}); recreating WebView")
                onRendererGone()
                return true
            }
        }

        loadUrl(initialUrl)
    }
}

private fun inferRequestType(url: String, isMainFrame: Boolean): String {
    if (isMainFrame) return "document"
    val path = url.substringBefore('?').lowercase()
    return when {
        path.endsWith(".js") -> "script"
        path.endsWith(".css") -> "stylesheet"
        path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".webp") || path.endsWith(".svg") -> "image"
        path.endsWith(".woff2") || path.endsWith(".ttf") -> "font"
        path.contains("/api/") || path.contains("youtubei/") -> "xmlhttprequest"
        else -> "other"
    }
}
