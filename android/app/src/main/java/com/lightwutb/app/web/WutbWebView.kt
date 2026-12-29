package com.lightwutb.app.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.lightwutb.app.AdBlockBridge
import com.lightwutb.app.data.UsageStatsStore
import java.io.ByteArrayInputStream

private val EMPTY_RESPONSE = WebResourceResponse(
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
        statsStore.recordVideo(videoId)
    }

    @JavascriptInterface
    fun onShortOpened(shortId: String) {
        statsStore.recordShort(shortId)
    }
}

@SuppressLint("SetJavaScriptEnabled")
fun createWutbWebView(
    context: Context,
    statsStore: UsageStatsStore,
    onProgressChanged: (Int) -> Unit,
    onPageTitleChanged: (String) -> Unit
): WebView {
    val cleanScript = runCatching {
        context.assets.open("youtube_clean.js").bufferedReader().use { it.readText() }
    }.getOrDefault("")

    return WebView(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        setBackgroundColor(android.graphics.Color.parseColor("#06080D"))

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

        addJavascriptInterface(TrackerJsBridge(statsStore), "LightWutbTracker")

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
            userAgentString = settings.userAgentString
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
        }

        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val req = request ?: return null
                val url = req.url?.toString() ?: return null
                val sourceUrl = view?.url ?: "https://m.youtube.com/"
                val reqType = inferRequestType(url, req.isForMainFrame)

                if (AdBlockBridge.shouldBlock(url, sourceUrl, reqType)) {
                    statsStore.recordAdBlocked()
                    return EMPTY_RESPONSE
                }
                return super.shouldInterceptRequest(view, req)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (cleanScript.isNotEmpty()) {
                    view?.evaluateJavascript(cleanScript, null)
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (cleanScript.isNotEmpty()) {
                    view?.evaluateJavascript(cleanScript, null)
                }
            }
        }

        loadUrl("https://m.youtube.com/")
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
