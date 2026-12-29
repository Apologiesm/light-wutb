-keep class com.lightwutb.app.AdBlockBridge {
    native <methods>;
}

# JS bridge exposed to WebView via addJavascriptInterface("LightWutbTracker")
-keepattributes JavascriptInterface
-keep class com.lightwutb.app.web.TrackerJsBridge {
    <methods>;
}
