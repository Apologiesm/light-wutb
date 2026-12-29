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

# NewPipeExtractor / Rhino: keep extractor + Rhino classes used for YouTube parsing/deobfuscation.
# Rhino references desktop JDK APIs (java.beans/javax.script/jdk.dynalink) that are absent on
# Android and unused by NewPipeExtractor's extraction path; don'twarn prevents R8 failures.
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.**
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn javax.annotation.**
