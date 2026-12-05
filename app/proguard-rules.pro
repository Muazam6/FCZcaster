# ---- FCZCaster ProGuard / R8 rules (release) ----

# Keep Hilt entry points and injection targets
-keep class dagger.hilt.** { *; }
-keepclassmembers class * {
    @dagger.hilt.android.AndroidEntryPoint *;
    @javax.inject.Inject *;
}

# Keep AndroidEntryPoint annotated classes (Activities, Services, etc.)
-keep @dagger.hilt.android.AndroidEntryPoint class * { *; }

# Keep ViewModel constructors injected via Hilt
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}

# Kotlin coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembernames class kotlinx.** {
    volatile <fields>;
}

# DataStore / Preferences
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}

# Lame MP3 encoder (native JNI)
-keep class com.naman14.androidlame.** { *; }

# Model classes used with DataStore / Gson
-keep class com.fczcaster.core.model.** { *; }
# Server-profile JSON mirror in DataStore
-keep class com.fczcaster.core.data.preferences.** { *; }

# Guest-call API JSON models (Gson reflective field names — release invite broke without this)
-keep class com.fczcaster.guestcall.** { *; }
-keepclassmembers class com.fczcaster.guestcall.** { *; }

# Keep enums (name-based DataStore serialization)
-keepclassmembers enum com.fczcaster.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Agora Voice SDK (native + JNI)
-keep class io.agora.** { *; }
-dontwarn io.agora.**

# Gson
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes EnclosingMethod
-keepattributes InnerClasses
-keep class com.google.gson.** { *; }
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# OkHttp / platform
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# Compose
-dontwarn androidx.compose.**

# Suppress noisy warnings from optional deps
-dontwarn org.slf4j.**
-dontwarn javax.annotation.**
