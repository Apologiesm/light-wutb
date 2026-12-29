-keep class com.lightwutb.app.AdBlockBridge {
    native <methods>;
}

# JS bridges exposed to WebView via addJavascriptInterface
-keepattributes JavascriptInterface
-keep class com.lightwutb.app.web.TrackerJsBridge {
    <methods>;
}
-keep class com.lightwutb.app.web.MediaJsBridge {
    <methods>;
}

# Rules for NewPipeExtractor (from upstream README)
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**
-dontwarn javax.annotation.**
