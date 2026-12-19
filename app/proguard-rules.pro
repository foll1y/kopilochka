# Keep kotlinx.serialization classes
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.kopilochka.app.**$$serializer { *; }
-keepclassmembers class com.kopilochka.app.** { *** Companion; }
-keepclasseswithmembers class com.kopilochka.app.** { kotlinx.serialization.KSerializer serializer(...); }
