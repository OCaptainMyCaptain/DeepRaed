# DeepRead ProGuard Rules

# Keep Room entities
-keep class com.deepread.data.db.entity.** { *; }

# Keep Readium
-keep class org.readium.** { *; }

# Kotlin serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
