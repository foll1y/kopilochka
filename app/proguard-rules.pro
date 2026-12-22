# Keep kotlinx.serialization classes & serializers
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.kopilochka.app.**$$serializer { *; }
-keep @kotlinx.serialization.Serializable class com.kopilochka.app.** { *; }
-keepclassmembers class com.kopilochka.app.** { *** Companion; }
-keepclasseswithmembers class com.kopilochka.app.** { kotlinx.serialization.KSerializer serializer(...); }

# Keep enum valueOf/values used across preferences, Room, and UI
-keepclassmembers enum com.kopilochka.app.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Room database implementation
-keep class com.kopilochka.app.data.local.KopilochkaDatabase_Impl { *; }

# Optional OkHttp TLS providers not bundled on Android
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
