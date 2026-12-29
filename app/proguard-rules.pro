# Keep kotlinx.serialization models
-keepattributes *Annotation*, InnerClasses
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
