package com.lightwutb.app

import android.app.Application

class LightWutbApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Installed before any Activity/WebView/coroutine starts so every crash is caught.
        CrashCatcher.install(this)
    }
}
