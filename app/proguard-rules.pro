# Preserve WebView @JavascriptInterface methods (BlobDownloadBridge, BuilderJsBridge)
-keepattributes JavascriptInterface
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.webdeck.launcher.ui.webapp.WebAppActivity$BlobDownloadBridge { *; }
-keep class com.webdeck.launcher.local.OnDeviceBundler$BuilderJsBridge { *; }

# Keep kotlinx.serialization models & enums
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.webdeck.launcher.data.**$$serializer { *; }
-keepclassmembers class com.webdeck.launcher.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.webdeck.launcher.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep enum com.webdeck.launcher.data.** { *; }
