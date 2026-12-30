-optimizationpasses 2
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepattributes *Annotation*

# Kotlinx Serialization DTOs (preserve serializers under R8 full mode)
-keep class com.hisaabkitaab.app.data.** { *; }
-keep class kotlinx.serialization.** { *; }
-keepclassmembers class * {
    static kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class com.hisaabkitaab.app.data.remote.ApiClient$* { *; }

# Android Credential Manager, Play Services Auth & Google Identity (required under R8 full mode)
-keep class androidx.credentials.** { *; }
-keep class androidx.credentials.playservices.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-keep class com.google.android.gms.auth.api.identity.** { *; }
-keep class com.google.android.gms.common.api.** { *; }

# Strip all runtime logs and stack traces in release builds to prevent logcat data leaks
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}
-assumenosideeffects class java.lang.Throwable {
    public void printStackTrace();
    public void printStackTrace(java.io.PrintStream);
    public void printStackTrace(java.io.PrintWriter);
}

-dontwarn okhttp3.**
-dontwarn okio.**
