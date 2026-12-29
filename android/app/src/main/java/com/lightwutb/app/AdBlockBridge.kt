package com.lightwutb.app

import android.content.Context
import android.net.Uri
import android.util.Log

/**
 * Bridge to the native Rust `adblock-rust` library (`liblight_wutb_adblock.so`).
 * Falls back cleanly to a tiny built-in host blocklist if the .so hasn't been compiled yet.
 */
object AdBlockBridge {
    private const val TAG = "LightWutbAdBlock"

    @Volatile
    private var nativeLoaded = false

    @Volatile
    private var loadAttempted = false

    @Volatile
    private var engineReady = false

    private val fallbackBlockedHosts = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "static.doubleclick.net",
        "tpc.googlesyndication.com",
        "ad.youtube.com",
        "ads.youtube.com",
        "googletagmanager.com",
        "google-analytics.com",
        "analytics.google.com"
    )

    private val fallbackBlockedSubstrings = listOf(
        "/api/stats/ads",
        "/pagead/",
        "/ptracking",
        "/get_midroll_info",
        "/pcs/activeview",
        "/youtubei/v1/log_event"
    )

    val isUsingRustEngine: Boolean
        get() = nativeLoaded && engineReady

    /**
     * Loads the native library and builds the engine. Must be called from a background
     * thread (MainActivity runs it on Dispatchers.IO) so the UI thread never blocks on
     * System.loadLibrary or filter parsing.
     */
    @Synchronized
    fun initialize(context: Context) {
        if (engineReady) return
        if (!loadAttempted) {
            loadAttempted = true
            nativeLoaded = try {
                System.loadLibrary("light_wutb_adblock")
                true
            } catch (e: UnsatisfiedLinkError) {
                Log.w(TAG, "Rust library not found yet; using fallback blocker. Build rust-adblock with cargo-ndk.")
                false
            }
        }
        if (!nativeLoaded) {
            Log.w(TAG, "Rust library not loaded; using fallback blocker")
            return
        }
        runCatching {
            val rules = context.assets.open("filters.txt").bufferedReader().use { it.readText() }
            val ready = nativeInit(rules)
            engineReady = ready
            Log.i(TAG, "Rust adblock engine ready=$ready (nativeLoaded=$nativeLoaded, rulesChars=${rules.length})")
            if (ready) {
                // Exercise the full JNI + Rust path once so init failures are visible in logs.
                val selfTest = runCatching {
                    nativeShouldBlock(
                        "https://doubleclick.net/light-wutb-selftest.js",
                        "https://m.youtube.com/",
                        "script"
                    )
                }.getOrDefault(false)
                Log.i(TAG, "Rust adblock self-test block=$selfTest")
            }
        }.onFailure {
            Log.e(TAG, "Failed to initialize Rust adblock engine", it)
        }
    }

    fun shouldBlock(url: String, sourceUrl: String, requestType: String = "other"): Boolean {
        if (nativeLoaded && engineReady) {
            return runCatching { nativeShouldBlock(url, sourceUrl, requestType) }
                .getOrDefault(false)
        }

        val host = Uri.parse(url).host?.lowercase().orEmpty()
        if (fallbackBlockedHosts.any { host == it || host.endsWith(".$it") }) {
            return true
        }
        return fallbackBlockedSubstrings.any { url.contains(it, ignoreCase = true) }
    }

    private external fun nativeInit(rules: String): Boolean
    private external fun nativeShouldBlock(url: String, sourceUrl: String, requestType: String): Boolean
}
