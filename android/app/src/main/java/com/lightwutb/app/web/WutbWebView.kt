package com.lightwutb.app.web

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.lightwutb.app.AdBlockBridge
import com.lightwutb.app.data.UsageStatsStore
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "LightWutbWebView"
private const val HOME_URL = "https://m.youtube.com/"

/** Fresh response per blocked request: a shared stream must never be reused across calls. */
private fun emptyResponse(): WebResourceResponse = WebResourceResponse(
    "text/plain",
    "utf-8",
    204,
    "No Content",
    mapOf("Access-Control-Allow-Origin" to "*"),
    ByteArrayInputStream(ByteArray(0))
)

private class TrackerJsBridge(private val statsStore: UsageStatsStore) {
    @JavascriptInterface
    fun onVideoOpened(videoId: String) {
        Log.i(TAG, "Tracked video: $videoId")
        statsStore.recordVideo(videoId)
    }

    @JavascriptInterface
    fun onShortOpened(shortId: String) {
        Log.i(TAG, "Tracked short: $shortId")
        statsStore.recordShort(shortId)
    }
}

@SuppressLint("SetJavaScriptEnabled")
fun createWutbWebView(
    context: Context,
    statsStore: UsageStatsStore,
    onProgressChanged: (Int) -> Unit,
    onPageTitleChanged: (String) -> Unit,
    onRendererGone: () -> Unit,
    onFullscreenViewChanged: (View?, WebChromeClient.CustomViewCallback?) -> Unit = { _, _ -> }
): WebView {
    val cleanScript = runCatching {
        context.assets.open("youtube_clean.js").bufferedReader().use { it.readText() }
    }.getOrDefault("")

    if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
        runCatching { WebView.setWebContentsDebuggingEnabled(true) }
    }

    return WebView(context).apply {
        val webView = this
        val firstBlockLogged = AtomicBoolean(false)

        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        setBackgroundColor(android.graphics.Color.parseColor("#04060A"))

        // CookieManager must only be touched on the UI thread (WebView is created on main).
        runCatching {
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
        }.onFailure { Log.w(TAG, "CookieManager setup failed", it) }

        addJavascriptInterface(TrackerJsBridge(statsStore), "LightWutbTracker")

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

        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                onProgressChanged(newProgress)
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                    onPageTitleChanged(title.replace(" - YouTube", ""))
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
        }

        webViewClient = object : WebViewClient() {
            /**
             * Cached page URL. Written only on the UI thread from WebView callbacks and read
             * from the background thread in shouldInterceptRequest — never call `view.url`
             * there, because WebView getters throw on non-UI threads.
             */
            @Volatile
            private var currentPageUrl: String = HOME_URL

            private fun updateUrl(url: String?) {
                if (!url.isNullOrBlank()) currentPageUrl = url
            }

            private fun injectCleanScript(view: WebView?) {
                if (view == null || cleanScript.isEmpty()) return
                try {
                    view.evaluateJavascript(cleanScript, null)
                } catch (t: Throwable) {
                    Log.w(TAG, "Clean script injection failed", t)
                }
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                return try {
                    val req = request ?: return null
                    val url = req.url?.toString() ?: return null
                    val reqType = inferRequestType(url, req.isForMainFrame)
                    val sourceUrl = currentPageUrl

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
                updateUrl(url)
                Log.i(TAG, "Page started: $url")
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                updateUrl(url)
                Log.i(TAG, "Page finished: $url")
                // Inject only once the document exists (onPageFinished), wrapped in try/catch.
                injectCleanScript(view)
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

        loadUrl(HOME_URL)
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
