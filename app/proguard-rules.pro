# Keep kotlinx.serialization serializers & @Serializable models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.lyricnotify.app.lyrics.**$$serializer { *; }
-keepclassmembers class com.lyricnotify.app.lyrics.** {
    *** Companion;
}
-keepclasseswithmembers class com.lyricnotify.app.lyrics.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.lyricnotify.app.genius.**$$serializer { *; }
-keepclassmembers class com.lyricnotify.app.genius.** {
    *** Companion;
}
-keepclasseswithmembers class com.lyricnotify.app.genius.** {
    kotlinx.serialization.KSerializer serializer(...);
}
