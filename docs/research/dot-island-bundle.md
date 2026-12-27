# Dot Island Architecture & Manifest Bundle


## FILE: README.md
```
# Dot Island

**Floating capsule, live call controls, and pixel companions for Android. 100% offline, zero internet permissions.**

[![Live Website](https://img.shields.io/badge/Live_Site-GitHub_Pages-d71921?style=for-the-badge)](https://isumitjatav.github.io/dot-island/)
[![Download Latest APK](https://img.shields.io/badge/Download-v1.4.2_APK-111111?style=for-the-badge&logo=android)](https://github.com/isumitjatav/dot-island/releases/latest)
[![Obtainium](https://img.shields.io/badge/Track_Updates-Obtainium-111111?style=for-the-badge)](https://obtainium.imranr.dev/)
[![Privacy](https://img.shields.io/badge/Privacy-100%25_Offline_%2F_No_INTERNET-00c853?style=for-the-badge)](https://isumitjatav.github.io/dot-island/privacy.html)
[![License: MIT](https://img.shields.io/badge/License-MIT-262629?style=for-the-badge)](LICENSE)

Dot Island turns the camera cutout on Android 10+ devices into a compact overlay pill for active calls, media playback, turn-by-turn navigation, timers, charging status, Bluetooth peripherals, and pixel companions. Everything runs locally on-device with no network permissions (`android.permission.INTERNET` is absent from the release manifest).

â†’ **[Explore the Interactive Live Site](https://isumitjatav.github.io/dot-island/)** Â· **[Download DotIsland-v1.4.2.apk](https://github.com/isumitjatav/dot-island/releases/latest)** Â· **Auto-Update via [Obtainium](https://obtainium.imranr.dev/)** (`https://github.com/isumitjatav/dot-island`)

---

## Captured on Device

<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/assets/call-active.png" width="240" alt="Active Call Capsule with live timer and in-call controls" /><br />
      <strong>Live In-Call Capsule</strong><br />
      <sub>Outgoing <code>CALLING...</code> hold, live <code>MM:SS</code> timer, Speaker, Mute, Hold, DTMF Keypad &amp; End Call</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/assets/music-pill.png" width="240" alt="Compact music visualizer pill displaying track AURA" /><br />
      <strong>Compact Music Visualizer</strong><br />
      <sub>Real-time waveform bars, track info, scrubber &amp; swipe-to-resume media pill</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="docs/assets/companion-idle.png" width="240" alt="Pixel chibi companion perched on the idle capsule curve" /><br />
      <strong>Pixel Chibi Companion</strong><br />
      <sub>Compose <code>Canvas</code> companion perched below status bar icons</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/assets/calibration-ui.png" width="240" alt="Geometry Calibration screen with X, Y, width, height, and radius sliders" /><br />
      <strong>Universal Punch-Hole Calibration</strong><br />
      <sub>Per-dp X/Y offset, width, height, corner radius &amp; expanded U-notch alignment</sub>
    </td>
  </tr>
</table>

---

## Key Features

- **Independent App & Pill Themes (`Style`) + Optional Christmas Mode**  
  Customize the companion app and floating pill separately across 5 App Themes (**Nothing Dark**, **Nothing Light**, **Glass Slate**, **Midnight Cyber**, **Warm Titanium**) and Pill Themes (**Pitch Black**, **Nothing Glyph**, **Frosted Glass**, **Dot Matrix**, **Matte Ceramic**, plus seasonal **Winter Frost**). Toggle **Pill accent sync**, **Snowfall Overlay**, or the **Christmas Santa Hat** for companions whenever you want.

- **Offline Live Activities (Navigation, Timers & Active Torch)**  
  Ongoing Google Maps turn-by-turn directions, Clock timers, and stopwatches surface right in the compact pill with vector direction arrows, distance/ETA readouts, or a live `MM:SS` chronometer without opening extra popup cards. An active **TORCH** badge stays visible while the flashlight is on for a one-tap shutoff, and **Charge Limit Alert** (`Off`, `80%`, `90%`, `100%`) pulses once when charging reaches your target.

- **Unified Phone Tab (`Recents`, `Contacts`, `Keypad`)**  
  Full dialer tab built directly into the app:
  - **Recents:** `All` / `Missed` filters, a one-tap **Favorites** strip for starred contacts, consecutive duplicate call grouping (`Name (2)`), relative timestamps, tap-to-call, and quick Contact Details access.
  - **Contacts:** Searchable Aâ€“Z list with caller photos, star/favorite toggle, and full in-app contact creation, editing, photo updates, and deletion.
  - **Keypad:** Circular dial pad with T9 / prefix matching against saved contacts and recent calls, plus long-press `0` for `+`.

- **Live In-Call Controls & Telephony Guard**  
  Separates outgoing `CALLING...` from answered calls via `Notification.EXTRA_SHOW_CHRONOMETER` and `notification.when` so the timer stays at `00:00` until pickup. Expanded call cards support Speaker / Bluetooth / Earpiece routing, Mute, Hold, Add Call / Merge, Swap, DTMF Keypad, caller photo lookup via `ContactsContract.PhoneLookup`, proximity ear-touch locking (`PROXIMITY_SCREEN_OFF_WAKE_LOCK` + `Sensor.TYPE_PROXIMITY`), and missed-call history with quick **Call Back**.

- **Silent Opt-In Call Recording**  
  Disabled by default under **Settings â†’ Calling**. When enabled, active calls show a **Record** button that saves local `.m4a` clips without any announcement beep or TTS prompt, with in-app playback, sharing, and deletion. Because Android 10â€“15+ restricts third-party access to internal voice streams, Dot Island falls back across `VOICE_COMMUNICATION`, `VOICE_RECOGNITION`, and `MIC`; on phones where OEM firmware blocks call downlink capture, recordings may only pick up your microphone clearly when speakerphone is active.

- **Nothing OS Game Mode Integration & Priority Breakthrough**  
  Observes Nothing OS `nt_game_mode_gaming` directly and filters transient Game Dashboard (`com.nothing.ntgamedashboard`) and App Locker (`com.nothing.applocker`) windows alongside `CATEGORY_GAME` and landscape fullscreen detection. Ambient states (music, battery, companions, and low-priority alerts) stay hidden while gaming, incoming/active calls and priority messages or OTPs break through according to your settings, and the pill hides again as soon as the call or alert finishes.

- **Punch-Hole & Waterdrop / U-Notch Calibration**  
  Reads hardware `DisplayCutout` insets with one-tap **Punch-Hole** (`124dp Ã— 36dp`) and **Waterdrop / Teardrop** (`156dp Ã— 40dp`, flush `y = 0dp` top anchor) presets, plus X/Y offset, size, corner radius, and independent expanded U-notch sliders in **Studios â†’ Geometry Calibration**.

- **Music Visualizer, Charging Telemetry & Pixel Companions**  
  Syncs with Android `MediaSession` for live audio bars, scrubbing, Repeat-One loop progress resets, output device badges, and swipe-to-resume, plus charging wattage/voltage/temperature cards. Choose **Matrix Dot Cat** (default) or 11 Chibi Anime companions (**Kitsune Shrine Spirit**, **Neko CafÃ© Chibi**, **Cyber Netrunner Chibi**, **Mecha Pilot Chibi**, **Magical Star Girl**, **Samurai Ronin Chibi**, **Shinobi Shadow Chibi**, **Alchemist Witch Chibi**, **Oni Horned Chibi**, **Space Astronaut Chibi**, **Lo-Fi Study Chibi**) drawn in Compose `Canvas`. On the Home screen they patrol along the bottom rim of the pill (or stay perched via toggle); inside foreground apps they stay quietly asleep.

- **Local Backup & Strictly Offline Privacy**  
  Notifications, media metadata, call states, recordings, Bluetooth readouts, and preferences stay on-device in memory, Jetpack DataStore, and local app storage. Export or import your calibration, themes, companion setup, and toggles anytime via local JSON backup under **Settings â†’ Backup & Restore**. There are no analytics SDKs, no cloud sync, and **no `android.permission.INTERNET`**.

---

## 3-Step Installation & Setup

1. **Download Signed APK (or Track in Obtainium):** Grab `DotIsland-v1.4.2.apk` from the **[Latest GitHub Release](https://github.com/isumitjatav/dot-island/releases/latest)**, or paste `https://github.com/isumitjatav/dot-island` into **[Obtainium](https://obtainium.imranr.dev/)** for automatic release tracking.
2. **Grant Core Permissions:** Allow installation from your browser, open **Dot Island**, and enable **Display over other apps** and **Notification access** *(on Android 13+, if restricted, open **App info â†’ â‹® â†’ Allow restricted settings**; optional: Accessibility, Phone/Call Log, Contacts, or Microphone permissions for caller lookup, dialing, and call recording)*.
3. **Calibrate & Start:** Use Home, **Settings**, or **Studios â†’ Geometry Calibration** to pick **Punch-Hole** or **Waterdrop**, toggle **Expanded Card U-Notch** if needed, and tap **Start Dot Island**.

### Optional: Auto-Silence System Heads-Up Pop-Ups (ADB or Shizuku)

To prevent duplicate Android heads-up banners while Dot Island displays notifications, open **Settings â†’ Auto-Silence Pop-Ups** to authorize via **Shizuku**, or grant `WRITE_SECURE_SETTINGS` once from a PC over ADB:

```bash
adb shell pm grant com.nothing.island.ai android.permission.WRITE_SECURE_SETTINGS
```

*(Note: If Android 13â€“15 blocks sideloaded Notification/Accessibility access before granting via Settings, run `adb shell appops set com.nothing.island.ai ACCESS_RESTRICTED_SETTINGS allow` or tap **App info â†’ â‹® â†’ Allow restricted settings**.)*

---

## Tech Stack & Verification

- **Stack:** Kotlin, Jetpack Compose (`BOM 2024.12.01`), Material 3, AMOLED dot-matrix design tokens (`#000000` / `#111111` / `#FFFFFF` / `#D71921`), `minSdk 29` (Android 10+), `targetSdk 36`.
- **Tests:** **480/480** JVM unit tests passing across **52** suites (`.\gradlew.bat testDebugUnitTest` / `./gradlew testDebugUnitTest`) + signed release build (`.\gradlew.bat assembleRelease`).
- **Verify Zero-Internet Manifest:**
  ```powershell
  apkanalyzer manifest permissions app\build\outputs\apk\release\app-release.apk
  # Confirm android.permission.INTERNET is absent
  ```
  *(Or upload the signed APK directly to [Exodus Privacy](https://reports.exodus-privacy.eu.org/) to verify zero trackers and zero network permissions.)*

---

## Privacy & Open Source

Built by [Sumit Jatav](https://github.com/isumitjatav). Dot Island collects and transmits **zero user data**. Read the full [Privacy Policy](https://isumitjatav.github.io/dot-island/privacy.html) or browse the [Live Showcase Site](https://isumitjatav.github.io/dot-island/).
```


## FILE: app\src\main\AndroidManifest.xml
```
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">

    <!-- Permissions required for floating overlay above all apps and camera hole -->
    <uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
    <uses-permission android:name="android.permission.ACCESS_WIFI_STATE" />
    <uses-permission android:name="android.permission.BLUETOOTH" android:maxSdkVersion="30" />
    <uses-permission android:name="android.permission.BLUETOOTH_CONNECT" />
    <uses-permission android:name="android.permission.WAKE_LOCK" />
    <uses-permission android:name="android.permission.VIBRATE" />

    <!-- R9: optional, user-granted permissions for in-island call controls, caller photos & call-end state -->
    <uses-permission android:name="android.permission.ANSWER_PHONE_CALLS" />
    <uses-permission android:name="android.permission.READ_PHONE_STATE" />
    <uses-permission android:name="android.permission.READ_CONTACTS" />
    <uses-permission android:name="android.permission.WRITE_CONTACTS" />
    <uses-permission android:name="android.permission.CALL_PHONE" />
    <uses-permission android:name="android.permission.READ_CALL_LOG" />
    <uses-permission android:name="android.permission.RECORD_AUDIO" />
    <uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />
    <uses-permission android:name="android.permission.WRITE_SETTINGS" tools:ignore="ProtectedPermissions" />
    <uses-permission android:name="android.permission.WRITE_SECURE_SETTINGS" tools:ignore="ProtectedPermissions" />

    <!-- Android 11+ package visibility for resolving active media, notification & dialer launcher intents -->
    <queries>
        <intent>
            <action android:name="android.intent.action.MAIN" />
            <category android:name="android.intent.category.LAUNCHER" />
        </intent>
        <intent>
            <action android:name="android.intent.action.DIAL" />
        </intent>
        <intent>
            <action android:name="android.intent.action.DIAL" />
            <data android:scheme="tel" />
        </intent>
    </queries>

    <application
        android:allowBackup="false"
        android:dataExtractionRules="@xml/data_extraction_rules"
        android:fullBackupContent="@xml/backup_rules"
        android:icon="@mipmap/ic_launcher"
        android:label="@string/app_name"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:supportsRtl="true"
        android:theme="@android:style/Theme.Material.NoActionBar">

        <activity
            android:name=".MainActivity"
            android:launchMode="singleTop"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>

        <!-- Dialer Bridge Activity for RoleManager.ROLE_DIALER eligibility -->
        <activity
            android:name=".telephony.DialerBridgeActivity"
            android:exported="true"
            android:excludeFromRecents="true"
            android:noHistory="true"
            android:theme="@android:style/Theme.Translucent.NoTitleBar">
            <intent-filter>
                <action android:name="android.intent.action.DIAL" />
                <category android:name="android.intent.category.DEFAULT" />
            </intent-filter>
            <intent-filter>
                <action android:name="android.intent.action.DIAL" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.BROWSABLE" />
                <data android:scheme="tel" />
            </intent-filter>
        </activity>

        <!-- Full-Screen In-Call Activity -->
        <activity
            android:name=".telephony.ActiveCallActivity"
            android:exported="false"
            android:showWhenLocked="true"
            android:turnScreenOn="true"
            android:launchMode="singleTop"
            android:theme="@android:style/Theme.Material.NoActionBar" />

        <!-- Nothing Island Core Overlay Engine Service -->
        <service
            android:name=".IslandOverlayService"
            android:enabled="true"
            android:exported="false"
            android:foregroundServiceType="specialUse">
            <property
                android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
                android:value="Floating camera cutout UI overlay" />
        </service>

        <!-- Nothing Island Accessibility Overlay Anchor Service -->
        <service
            android:name=".IslandAccessibilityService"
            android:enabled="true"
            android:exported="true"
            android:label="@string/accessibility_service_label"
            android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">
            <intent-filter>
                <action android:name="android.accessibilityservice.AccessibilityService" />
            </intent-filter>
            <meta-data
                android:name="android.accessibilityservice"
                android:resource="@xml/accessibility_service_config" />
        </service>

        <!-- Nothing Island Headless Notification Listener Service (Milestone R6) -->
        <service
            android:name=".notifications.IslandNotificationListenerService"
            android:enabled="true"
            android:exported="true"
            android:label="@string/notification_listener_service_label"
            android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE">
            <intent-filter>
                <action android:name="android.service.notification.NotificationListenerService" />
            </intent-filter>
        </service>

        <!-- Nothing Island InCallService for native call handling (Dialer Role) -->
        <service
            android:name=".telephony.IslandInCallService"
            android:enabled="true"
            android:exported="true"
            android:label="@string/incall_service_label"
            android:permission="android.permission.BIND_INCALL_SERVICE">
            <intent-filter>
                <action android:name="android.telecom.InCallService" />
            </intent-filter>
            <meta-data
                android:name="android.telecom.IN_CALL_SERVICE_UI"
                android:value="true" />
            <meta-data
                android:name="android.telecom.IN_CALL_SERVICE_RINGING"
                android:value="true" />
        </service>

        <provider
            android:name="androidx.core.content.FileProvider"
            android:authorities="${applicationId}.fileprovider"
            android:exported="false"
            android:grantUriPermissions="true">
            <meta-data
                android:name="android.support.FILE_PROVIDER_PATHS"
                android:resource="@xml/file_paths" />
        </provider>

    </application>

</manifest>
```


## FILE: app\src\main\res\xml\file_paths.xml
```
<?xml version="1.0" encoding="utf-8"?>
<paths xmlns:android="http://schemas.android.com/apk/res/android">
    <files-path
        name="call_recordings"
        path="call_recordings/" />
    <cache-path
        name="shared_temp"
        path="shared_temp/" />
</paths>
```


## FILE: app\src\main\res\xml\data_extraction_rules.xml
```
<?xml version="1.0" encoding="utf-8"?>
<data-extraction-rules>
    <cloud-backup>
        <exclude domain="root" path="." />
        <exclude domain="file" path="datastore/" />
        <exclude domain="file" path="call_recordings/" />
    </cloud-backup>
    <device-transfer>
        <exclude domain="root" path="." />
        <exclude domain="file" path="datastore/" />
        <exclude domain="file" path="call_recordings/" />
    </device-transfer>
</data-extraction-rules>
```


## FILE: app\src\main\res\xml\backup_rules.xml
```
<?xml version="1.0" encoding="utf-8"?>
<full-backup-content>
    <exclude domain="root" path="." />
    <exclude domain="file" path="datastore/" />
    <exclude domain="file" path="call_recordings/" />
</full-backup-content>
```


## FILE: app\proguard-rules.pro
```
# Nothing Island ProGuard / R8 Rules

# Strip verbose/debug logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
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
```


## FILE: docs\privacy.html
```
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Privacy Policy â€” Dot Island</title>
  <meta name="description" content="Dot Island Privacy Policy: 100% on-device processing with zero user data collection, storage, or external transmission." />
  <meta name="author" content="Sumit Jatav" />
  <meta name="robots" content="index, follow" />
  <meta name="theme-color" content="#000000" />
  <link rel="canonical" href="https://isumitjatav.github.io/dot-island/privacy.html" />
  <style>
    :root {
      --bg: #000000;
      --surface: #111111;
      --border: #242428;
      --text: #ffffff;
      --text-muted: #a1a1aa;
      --accent: #d71921;
      --mono: "JetBrains Mono", "SFMono-Regular", ui-monospace, Menlo, Consolas, monospace;
      --sans: "Inter", -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    }

    * { box-sizing: border-box; }

    html {
      background: var(--bg);
      color: var(--text);
      font-family: var(--sans);
      -webkit-font-smoothing: antialiased;
    }

    body {
      margin: 0;
      min-height: 100vh;
      background: var(--bg);
      line-height: 1.7;
    }

    a { color: #ffffff; text-decoration: underline; text-underline-offset: 3px; }
    a:hover { color: var(--accent); }

    .container {
      max-width: 780px;
      margin: 0 auto;
      padding: 40px 24px 64px;
    }

    .topbar {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-bottom: 36px;
      padding-bottom: 18px;
      border-bottom: 1px solid var(--border);
      font-family: var(--mono);
      font-size: 0.85rem;
    }

    .brand {
      display: inline-flex;
      align-items: center;
      gap: 10px;
      text-decoration: none;
      letter-spacing: 0.12em;
      font-weight: 700;
    }

    .brand-dot {
      width: 9px;
      height: 9px;
      border-radius: 50%;
      background: var(--accent);
    }

    h1 {
      margin: 0 0 8px;
      font-family: var(--mono);
      font-size: 1.9rem;
      letter-spacing: 0.05em;
      text-transform: uppercase;
    }

    .effective {
      font-family: var(--mono);
      font-size: 0.78rem;
      color: var(--text-muted);
      margin-bottom: 28px;
    }

    .card {
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: 16px;
      padding: 24px;
      margin-bottom: 16px;
    }

    h2 {
      margin: 0 0 10px;
      font-family: var(--mono);
      font-size: 1rem;
      color: var(--accent);
      letter-spacing: 0.06em;
      text-transform: uppercase;
    }

    p, li {
      color: var(--text-muted);
      font-size: 0.94rem;
      margin: 0 0 10px;
    }

    ul {
      margin: 0;
      padding-left: 20px;
    }

    li:last-child, p:last-child {
      margin-bottom: 0;
    }
  </style>
</head>
<body>
  <div class="container">
    <div class="topbar">
      <a class="brand" href="index.html">
        <span class="brand-dot" aria-hidden="true"></span>
        <span>DOT ISLAND</span>
      </a>
      <a href="index.html">Back to Home</a>
    </div>

    <h1>Privacy Policy</h1>
    <div class="effective">EFFECTIVE DATE: NOVEMBER 25, 2026 â€¢ PACKAGE: com.nothing.island.ai</div>

    <div class="card">
      <h2>1. Zero-Data On-Device Processing</h2>
      <p>
        <strong>Dot Island</strong> runs 100% locally on your Android device and does not declare
        <code>android.permission.INTERNET</code> in its release manifest. All notification summaries,
        media playback metadata, active call state indicators, Bluetooth peripheral status, and battery
        charging telemetry are processed strictly in memory in real time.
      </p>
      <p>
        Dot Island collects, stores, sells, shares, or transmits <strong>zero user data</strong> to external servers,
        third-party analytics providers, or advertising networks.
      </p>
    </div>

    <div class="card">
      <h2>2. Permissions We Request &amp; Why</h2>
      <ul>
        <li><strong>Display Over Other Apps (SYSTEM_ALERT_WINDOW):</strong> Renders the floating Dynamic Capsule around your camera cutout over active apps.</li>
        <li><strong>Notification Access (NotificationListenerService):</strong> Reads active notifications and media session state locally to render compact and expanded pills. Nothing is logged to disk or sent off-device.</li>
        <li><strong>Accessibility Service (Optional â€” AccessibilityService):</strong> Used strictly as a display anchor above the status bar and to execute user-configured global actions (such as taking a screenshot). Dot Island never reads screen passwords, never logs keystrokes, and collects zero accessibility data.</li>
        <li><strong>Bluetooth Connect (Optional):</strong> Reads connected audio device name and battery percentage locally for peripheral connection capsules.</li>
        <li><strong>Telephony, Contacts &amp; Call Controls (Optional):</strong> Allows answering/declining calls, toggling speakerphone, resolving saved contact names/photos via <code>READ_CONTACTS</code>, showing missed calls and call waiting via <code>READ_PHONE_STATE</code> / <code>READ_CALL_LOG</code>, dialing back via <code>CALL_PHONE</code>, and activating the proximity wake lock (<code>WAKE_LOCK</code>) to prevent ear mistouches.</li>
      </ul>
    </div>

    <div class="card">
      <h2>3. Local Preferences &amp; Retention</h2>
      <p>
        Your theme choice, capsule geometry calibration, mascot selection, notification filters, and game-mode settings
        are saved locally on your device via Android Jetpack DataStore. Uninstalling Dot Island permanently removes
        all app preferences from your device.
      </p>
    </div>

    <div class="card">
      <h2>4. Open Source Transparency &amp; Contact</h2>
      <p>
        You can inspect the complete source code or report privacy questions via our GitHub repository at
        <a href="https://github.com/isumitjatav/dot-island">github.com/isumitjatav/dot-island</a>.
      </p>
    </div>
  </div>
</body>
</html>
```

