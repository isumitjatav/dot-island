# Dot Island

**Floating capsule, live call controls, and pixel companions for Android. 100% offline, zero internet permissions.**

[![Live Website](https://img.shields.io/badge/Live_Site-GitHub_Pages-d71921?style=for-the-badge)](https://isumitjatav.github.io/dot-island/)
[![Download Latest APK](https://img.shields.io/badge/Download-v1.4.3_APK-111111?style=for-the-badge&logo=android)](https://github.com/isumitjatav/dot-island/releases/download/v1.4.3/DotIsland-v1.4.3.apk)
[![Obtainium](https://img.shields.io/badge/Track_Updates-Obtainium-111111?style=for-the-badge)](https://obtainium.imranr.dev/)
[![Privacy](https://img.shields.io/badge/Privacy-100%25_Offline_%2F_No_INTERNET-00c853?style=for-the-badge)](https://isumitjatav.github.io/dot-island/privacy.html)
[![License: MIT](https://img.shields.io/badge/License-MIT-262629?style=for-the-badge)](LICENSE)

Dot Island turns the camera cutout on Android 10+ devices into a compact overlay pill for active calls, media playback, turn-by-turn navigation, timers, charging status, Bluetooth peripherals, and pixel companions. Everything runs locally on-device with no network permissions (`android.permission.INTERNET` is absent from the release manifest).

→ **[Explore the Interactive Live Site](https://isumitjatav.github.io/dot-island/)** · **[Download DotIsland-v1.4.3.apk](https://github.com/isumitjatav/dot-island/releases/download/v1.4.3/DotIsland-v1.4.3.apk)** · **Auto-Update via [Obtainium](https://obtainium.imranr.dev/)** (`https://github.com/isumitjatav/dot-island`)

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

- **Independent App & Pill Themes (`Style`) + Expanded Shape & Motion**  
  Customize the companion app and floating pill separately across 5 App Themes (**Nothing Dark**, **Nothing Light**, **Glass Slate**, **Midnight Cyber**, **Warm Titanium**) and Pill Themes (**Pitch Black**, **Nothing Glyph**, **Frosted Glass**, **Dot Matrix**, **Matte Ceramic**, plus seasonal **Winter Frost**). Optionally enable the **Curved Drop** expanded U-arc silhouette (with its top-left corner-hinge sweep) and the **500ms Dot-Matrix Expand Ripple**, plus **Pill accent sync**, **Snowfall Overlay**, or the **Christmas Santa Hat** for companions.

- **Offline Live Activities (Navigation, Timers & Active Torch)**  
  Ongoing Google Maps turn-by-turn directions, Clock timers, and stopwatches surface right in the compact pill with vector direction arrows, distance/ETA readouts, or a live `MM:SS` chronometer without opening extra popup cards. An active **TORCH** badge stays visible while the flashlight is on for a one-tap shutoff, and **Charge Limit Alert** (`Off`, `80%`, `90%`, `100%`) pulses once when charging reaches your target.

- **Unified Phone Tab (`Recents`, `Contacts`, `Keypad`)**  
  Full dialer tab built directly into the app:
  - **Recents:** `All` / `Missed` filters, a one-tap **Favorites** strip for starred contacts, consecutive duplicate call grouping (`Name (2)`), relative timestamps, tap-to-call, and quick Contact Details access.
  - **Contacts:** Searchable A–Z list with caller photos, star/favorite toggle, and full in-app contact creation, editing, photo updates, and deletion.
  - **Keypad:** Circular dial pad with T9 / prefix matching against saved contacts and recent calls, plus long-press `0` for `+`.

- **Live In-Call Controls & Telephony Guard**  
  Separates outgoing `CALLING...` from answered calls via `Notification.EXTRA_SHOW_CHRONOMETER` and `notification.when` so the timer stays at `00:00` until pickup. Expanded call cards support Speaker / Bluetooth / Earpiece routing, Mute, Hold, Add Call / Merge, Swap, DTMF Keypad, caller photo lookup via `ContactsContract.PhoneLookup`, proximity ear-touch locking (`PROXIMITY_SCREEN_OFF_WAKE_LOCK` + `Sensor.TYPE_PROXIMITY`), and missed-call history with quick **Call Back**.

- **Silent Opt-In Call Recording**  
  Disabled by default under **Settings → Calling**. When enabled, active calls show a **Record** button that saves local `.m4a` clips without any announcement beep or TTS prompt, with in-app playback, sharing, and deletion. Because Android 10–15+ restricts third-party access to internal voice streams, Dot Island falls back across `VOICE_COMMUNICATION`, `VOICE_RECOGNITION`, and `MIC`; on phones where OEM firmware blocks call downlink capture, recordings may only pick up your microphone clearly when speakerphone is active.

- **Nothing OS Game Mode Integration & Priority Breakthrough**  
  Observes Nothing OS `nt_game_mode_gaming` directly and filters transient Game Dashboard (`com.nothing.ntgamedashboard`) and App Locker (`com.nothing.applocker`) windows alongside `CATEGORY_GAME` and landscape fullscreen detection. Ambient states (music, battery, companions, and low-priority alerts) stay hidden while gaming, incoming/active calls and priority messages or OTPs break through according to your settings, and the pill hides again as soon as the call or alert finishes.

- **Punch-Hole & Waterdrop / U-Notch Calibration**  
  Reads hardware `DisplayCutout` insets with one-tap **Punch-Hole** (`124dp × 36dp`) and **Waterdrop / Teardrop** (`156dp × 40dp`, flush `y = 0dp` top anchor) presets, plus X/Y offset, size, corner radius, and independent expanded U-notch sliders in **Studios → Geometry Calibration**.

- **Music Visualizer, Charging Telemetry & Pixel Companions**  
  Syncs with Android `MediaSession` for live audio bars, scrubbing, Repeat-One loop progress resets, output device badges, and swipe-to-resume, plus charging wattage/voltage/temperature cards. Choose **Matrix Dot Cat** (default) or 11 Chibi Anime companions (**Kitsune Shrine Spirit**, **Neko Café Chibi**, **Cyber Netrunner Chibi**, **Mecha Pilot Chibi**, **Magical Star Girl**, **Samurai Ronin Chibi**, **Shinobi Shadow Chibi**, **Alchemist Witch Chibi**, **Oni Horned Chibi**, **Space Astronaut Chibi**, **Lo-Fi Study Chibi**) drawn in Compose `Canvas`. On the Home screen they patrol along the bottom rim of the pill (or stay perched via toggle); inside foreground apps they stay quietly asleep.

- **Local Backup & Strictly Offline Privacy**  
  Notifications, media metadata, call states, encrypted call-recording metadata, Bluetooth readouts, and preferences stay on-device in memory, Jetpack DataStore, and private app storage, with `Log.v` / `Log.d` / `Log.i` stripped in release builds. Export or import your calibration, themes, companion setup, and toggles anytime via local JSON backup under **Settings → Backup & Restore**. There are no analytics SDKs, no cloud sync, and **no `android.permission.INTERNET`**.

---

## 3-Step Installation & Setup

1. **Download Signed APK (or Track in Obtainium):** Grab **[DotIsland-v1.4.3.apk](https://github.com/isumitjatav/dot-island/releases/download/v1.4.3/DotIsland-v1.4.3.apk)** from the **[v1.4.3 GitHub Release](https://github.com/isumitjatav/dot-island/releases/tag/v1.4.3)**, or paste `https://github.com/isumitjatav/dot-island` into **[Obtainium](https://obtainium.imranr.dev/)** for automatic release tracking.
2. **Grant Core Permissions:** Allow installation from your browser, open **Dot Island**, and enable **Display over other apps** and **Notification access** *(on Android 13+, if restricted, open **App info → ⋮ → Allow restricted settings**; optional: Accessibility, Phone/Call Log, Contacts, or Microphone permissions for caller lookup, dialing, and call recording)*.
3. **Calibrate & Start:** Use Home, **Settings**, or **Studios → Geometry Calibration** to pick **Punch-Hole** or **Waterdrop**, toggle **Expanded Card U-Notch** if needed, and tap **Start Dot Island**.

### Optional: Auto-Silence System Heads-Up Pop-Ups (ADB or Shizuku)

To prevent duplicate Android heads-up banners while Dot Island displays notifications, open **Settings → Auto-Silence Pop-Ups** to authorize via **Shizuku**, or grant `WRITE_SECURE_SETTINGS` once from a PC over ADB:

```bash
adb shell pm grant com.nothing.island.ai android.permission.WRITE_SECURE_SETTINGS
```

*(Note: If Android 13–15 blocks sideloaded Notification/Accessibility access before granting via Settings, run `adb shell appops set com.nothing.island.ai ACCESS_RESTRICTED_SETTINGS allow` or tap **App info → ⋮ → Allow restricted settings**.)*

---

## Tech Stack & Verification

- **Stack:** Kotlin, Jetpack Compose (`BOM 2024.12.01`), Material 3, AMOLED dot-matrix design tokens (`#000000` / `#111111` / `#FFFFFF` / `#D71921`), `minSdk 29` (Android 10+), `targetSdk 36`.
- **Tests:** **492/492** JVM unit tests passing across **52** suites (`.\gradlew.bat testDebugUnitTest` / `./gradlew testDebugUnitTest`) + signed release build (`.\gradlew.bat assembleRelease`).
- **Verify Zero-Internet Manifest:**
  ```powershell
  apkanalyzer manifest permissions app\build\outputs\apk\release\app-release.apk
  # Confirm android.permission.INTERNET is absent
  ```
  *(Or upload the signed APK directly to [Exodus Privacy](https://reports.exodus-privacy.eu.org/) to verify zero trackers and zero network permissions.)*

---

## Privacy & Open Source

Built by [Sumit Jatav](https://github.com/isumitjatav). Dot Island collects and transmits **zero user data**. Read the full [Privacy Policy](https://isumitjatav.github.io/dot-island/privacy.html) or browse the [Live Showcase Site](https://isumitjatav.github.io/dot-island/).
