# Nothing Island ProGuard / R8 Rules

# Strip verbose/debug/info logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Preserve manifest entry points and annotated reflection targets
-keep class * extends android.app.Activity
-keep class * extends android.app.Service
-keep class * extends android.content.BroadcastReceiver
-keep class * extends android.content.ContentProvider
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Preserve enums used with .valueOf(...) / DataStore string mapping
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Preserve reflection targets used for WindowManager touch-region passthrough and Bluetooth metadata
-keepclassmembers class android.view.ViewTreeObserver$InternalInsetsInfo { *; }
-keep interface android.view.ViewTreeObserver$OnComputeInternalInsetsListener { *; }
-keepclassmembers class android.bluetooth.BluetoothDevice {
    public int getBatteryLevel();
    public byte[] getMetadata(int);
}

# Preserve DataStore preferences and coroutines
-keepclassmembers class * extends androidx.datastore.preferences.core.Preferences { *; }
-keep class androidx.datastore.** { *; }
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler

# Compose Runtime and animations
-keep class androidx.compose.animation.core.** { *; }
-keepclassmembers class androidx.compose.animation.core.** { *; }
-keep class androidx.compose.runtime.** { *; }
-keepclassmembers class androidx.compose.runtime.** { *; }
