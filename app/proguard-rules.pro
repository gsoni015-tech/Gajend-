# R8 / ProGuard optimization rules for Narayani PDF Reader

# Keep stacktrace metadata cleanly readable while shrinking and obfuscating release builds
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions,Deprecated
-renamesourcefileattribute SourceFile

# Strip verbose, debug, info, and warning Log calls in release builds to shrink DEX and avoid string allocations
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
}

# Preserve BuildConfig flags (e.g. ENABLE_DIRECT_APK_UPDATE, VERSION_CODE, VERSION_NAME)
-keep class com.example.BuildConfig { *; }

# Keep Kotlin enums intact
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.android.AndroidExceptionPreHandler { *; }
-dontwarn kotlinx.coroutines.**

# @Keep annotations (covers AppReleaseConfig and any reflection-preserved types)
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Room Database & Entities/DAOs (targeted instead of keeping entire data package)
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep @androidx.room.Dao class *
-dontwarn androidx.room.paging.**

# Manifest-registered Firebase Messaging service
-keep class com.example.notifications.NarayaniFirebaseMessagingService { *; }

# Google Play Services / Ads / ML Kit / OkHttp benign warnings
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn okhttp3.**
-dontwarn okio.**
