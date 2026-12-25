# GlassCam release rules.
# Room generates implementations of the DAO interfaces; keep them from being
# stripped/renamed by R8 (Room ships its own default rules, these are belt & braces).
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class com.example.data.** { *; }

# CameraX is largely reflection-free, but keep its entry points for safety.
-dontwarn androidx.camera.**
-keep class androidx.camera.core.** { *; }
-keep class androidx.camera.lifecycle.** { *; }
-keep class androidx.camera.view.** { *; }

# Kotlin coroutines debugging aid; harmless in release.
-keepattributes LineNumberTable,SourceFile
-renamesourcefileattribute SourceFile
