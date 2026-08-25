# Keep Room entities and DAOs
-keep class com.davoyans.expenser.data.entity.** { *; }
-keep class com.davoyans.expenser.data.dao.** { *; }
-keep class com.davoyans.expenser.domain.model.** { *; }

# Keep Kotlin serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class **$$serializer { *; }

# Keep Room generated classes
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Database class *

# Kotlin
-keep class kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }

# Compose
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**

# Google Play Services / ML Kit (text recognition uses reflection-based dynamic
# module loading internally; neither AAR ships consumer rules, so without this
# R8 strips/renames things those internals need, causing NPEs at runtime).
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
