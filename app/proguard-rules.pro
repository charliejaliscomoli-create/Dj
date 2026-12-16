# Keep rules for Famous DJ release / Google Play builds
-keep class com.example.data.Cloud** { *; }
-keepclassmembers class com.example.data.Cloud** { *; }
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep <fields>;
    @androidx.annotation.Keep <methods>;
}

# Keep Android Service components referenced by system/manifest
-keep class com.example.service.AbrilDjService { *; }
-keep class com.example.music.FamousNotificationListenerService { *; }
