# PHASMA ProGuard Rules

# Keep Room entities
-keep class com.phasma.launcher.**.entity.** { *; }

# Keep Hilt generated classes
-keep class dagger.hilt.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }

# TFLite
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**

# Retrofit
-keepattributes Signature
-keepattributes *Annotation*
-keep class retrofit2.** { *; }
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# JSON widgets (schema v1) are filled by Gson through reflection: keep field names.
-keep class com.phasma.launcher.widgets.JsonWidgetParser$Raw$* { <init>(...); <fields>; }
-keep class com.phasma.launcher.widgets.FieldStyle { <init>(...); <fields>; }
-keep class com.phasma.launcher.widgets.LayoutConfig { <init>(...); <fields>; }

# Tink (pulled by androidx.security:security-crypto, kept only for the legacy token migration)
# references compile-time-only Error Prone annotations: they are not needed at runtime.
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.CheckReturnValue
-dontwarn com.google.errorprone.annotations.Immutable
-dontwarn com.google.errorprone.annotations.RestrictedApi
