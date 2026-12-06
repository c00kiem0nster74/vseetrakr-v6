# vSeeTrakr Release ProGuard / R8 Rules
# Preserves cross-app Parcelable IPC beans, Accessibility/Autopilot reflection targets,
# Moshi / Kotlinx Serialization adapters, Firestore data classes, and readable stack traces.

-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod

# ── AndroidX @Keep annotations ───────────────────────────────────────────────
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# ── Heat VOD / vSeeBox Cross-App Parcelable IPC Bean (CRITICAL) ──────────────
-keep class com.chuangkevideo.bean.** { *; }
-keepclassmembers class com.chuangkevideo.bean.Movie {
    public static final android.os.Parcelable$Creator CREATOR;
    <fields>;
    <methods>;
}
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

# ── vSeeBox Autopilot, UltraAutopilot, LiveTuner & Native Launch Internals ───
-keep class com.example.autopilot.UltraAutopilot { *; }
-keep class com.example.autopilot.VSeeBoxIntentDispatcher { *; }
-keep class com.example.autopilot.VSeeBoxNativeApp { *; }
-keep class com.example.autopilot.LiveTuner { *; }
-keep class com.example.autopilot.LiveTuner$** { *; }
-keep class com.example.autopilot.HeatVodLauncher { *; }
-keep class com.example.autopilot.HeatVodLaunchActivity { *; }
-keep class com.example.autopilot.VSeeAutopilotService { *; }
-keep class com.example.autopilot.AutopilotStateHolder { *; }
-keep class com.example.autopilot.PendingHeatVodLaunch { *; }
-keep class com.example.autopilot.WatchSessionTracker { *; }
-keep class com.example.data.local.UpdateBackupManager { *; }
-keep class com.example.updater.AppUpdateInstallStatusReceiver { *; }
-keep class com.example.auth.EntitlementManager { *; }
-keep class com.example.auth.UserEntitlements { *; }
-keep class com.example.auth.GlobalAppConfig { *; }

# ── Firestore & Cloud Sync Data Models (reflection-deserialized) ─────────────
-keep class com.example.model.** { *; }
-keep class com.example.data.repository.CloudWatchlistDoc { *; }
-keep class com.example.data.repository.CloudProgressDoc { *; }

# ── Moshi & Kotlinx Serialization Models ─────────────────────────────────────
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
    @com.squareup.moshi.Json <methods>;
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-keepclassmembers class * {
    public static ** Companion;
}
-keepclasseswithmembers class * {
    public <init>(...);
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class **$serializer {
    static **$serializer INSTANCE;
}
