-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepattributes *Annotation*

# Kotlinx Serialization DTOs
-keep class com.hisaabkitaab.app.data.** { *; }
-keep class kotlinx.serialization.** { *; }
-keepclassmembers class * {
    static kotlinx.serialization.KSerializer serializer(...);
}

# Android Credential Manager & Google Identity
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
