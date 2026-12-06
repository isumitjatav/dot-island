# Dot Island

**Dynamic Capsule, Live Activities & Reactive Pixel Companions for Android — 100% Offline, Zero Internet Permissions**

[![Live Website](https://img.shields.io/badge/Live_Site-GitHub_Pages-d71921?style=for-the-badge)](https://isumitjatav.github.io/dot-island/)
[![Download Latest APK](https://img.shields.io/badge/Download-v1.3.2_APK-111111?style=for-the-badge&logo=android)](https://github.com/isumitjatav/dot-island/releases/latest)
[![Obtainium](https://img.shields.io/badge/Track_Updates-Obtainium-111111?style=for-the-badge)](https://obtainium.imranr.dev/)
[![Privacy](https://img.shields.io/badge/Privacy-100%25_Offline_%2F_No_INTERNET-00c853?style=for-the-badge)](https://isumitjatav.github.io/dot-island/privacy.html)
[![License: MIT](https://img.shields.io/badge/License-MIT-262629?style=for-the-badge)](LICENSE)

Dot Island turns the camera punch-hole on Android 10+ devices into a responsive, AMOLED-black Dynamic Capsule for active calls, media visualizers, charging telemetry, Bluetooth peripherals, and pixel companions — running strictly on-device with zero network permissions (`android.permission.INTERNET` is absent from the release manifest).

→ **[Explore the Interactive Live Site](https://isumitjatav.github.io/dot-island/)** · **[Download DotIsland-v1.3.2.apk](https://github.com/isumitjatav/dot-island/releases/latest)** · **Auto-Update via [Obtainium](https://obtainium.imranr.dev/)** (`https://github.com/isumitjatav/dot-island`)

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
      <sub>Articulated Compose <code>Canvas</code> companion perched cleanly below status bar icons</sub>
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

- **Universal Punch-Hole & Waterdrop / U-Notch Calibration**  
  Reads hardware `DisplayCutout` insets automatically with one-tap **Punch-Hole** (`124dp × 36dp`) and **Waterdrop / Teardrop** (`156dp × 40dp`, flush `y = 0dp` top-bezel anchor) presets, plus fine X/Y offset, size, corner-radius, and independent expanded U-notch sliders in **Studios → Geometry Calibration**.
- **Live In-Call Controls, Contact Lookup & Telephony Protection**  
  Distinguishes outgoing `CALLING...` from answered calls via `Notification.EXTRA_SHOW_CHRONOMETER` and `notification.when`, keeping the timer at `00:00` until pickup, with live controls (Speaker, Mute, Hold/Swap/Merge Call Waiting, DTMF Keypad, Answer/Decline), saved `ContactsContract.PhoneLookup` caller name & photo resolution, proximity ear-touch guard (`PROXIMITY_SCREEN_OFF_WAKE_LOCK` + `Sensor.TYPE_PROXIMITY`), default-dialer ringtone/vibration handling, and missed-call capsules with quick **Call Back** & Notification History persistence.
- **Compact & Expanded Music Visualizer**  
  Syncs with Android `MediaSession` playback for animated audio visualizers, seek/transport controls, output device badges, and idle compact pill swipe-to-resume.
- **Matrix Dot Cat + 11 Chibi Anime Companions**  
  Keep the signature **Matrix Dot Cat** (default) or equip 11 minimalist Chibi Anime characters (**Kitsune Shrine Spirit**, **Neko Café Chibi**, **Cyber Netrunner Chibi**, **Mecha Pilot Chibi**, **Magical Star Girl**, **Samurai Ronin Chibi**, **Shinobi Shadow Chibi**, **Alchemist Witch Chibi**, **Oni Horned Chibi**, **Space Astronaut Chibi**, **Lo-Fi Study Chibi**) rendered in crisp AMOLED Compose `Canvas` with `- -` blink, `^ ^` music, `> <` charging, and `!` call reactions without blocking status icons or touch targets.
- **100% Offline, Zero-Internet Privacy**  
  Notifications, media metadata, call states, Bluetooth battery readouts, and preferences stay strictly in memory and local Jetpack DataStore. No analytics SDKs, no cloud sync, and **no `android.permission.INTERNET`**.
- **Smart Game-Mode Auto-Hide with Priority Breakthrough & Charging Telemetry**  
  Hides ambient music, battery, mascot, and low-priority/promotional alerts during `CATEGORY_GAME` or fullscreen landscape apps while breaking through for incoming/ongoing calls (telephony & VoIP) and priority messages, alarms, or OTPs (configurable in Settings), then re-hides automatically once dismissed. Includes live charging wattage/voltage/temperature telemetry cards.

---

## 3-Step Installation & Setup

1. **Download Signed APK (or Track in Obtainium):** Grab `DotIsland-v1.3.2.apk` from the **[Latest GitHub Release](https://github.com/isumitjatav/dot-island/releases/latest)**, or paste `https://github.com/isumitjatav/dot-island` into **[Obtainium](https://obtainium.imranr.dev/)** for automatic release tracking.
2. **Grant Core Permissions:** Allow installation from your browser, open **Dot Island**, and enable **Display over other apps** and **Notification access** *(on Android 13+, if restricted, open **App info → ⋮ → Allow restricted settings**; optional: Accessibility or Contacts/Phone permissions for caller lookup & in-capsule calling)*.
3. **Calibrate & Start:** Use Home, **Settings**, or **Studios → Geometry Calibration** to pick **Punch-Hole** or **Waterdrop**, toggle **Expanded Card U-Notch** if desired, and tap **Start Dot Island**.

### Optional: Auto-Silence System Heads-Up Pop-Ups (ADB or Shizuku)

To prevent duplicate Android heads-up banners while Dot Island shows notifications, open **Settings → Auto-Silence Pop-Ups** to authorize via **Shizuku**, or grant `WRITE_SECURE_SETTINGS` once from a PC over ADB:

```bash
adb shell pm grant com.nothing.island.ai android.permission.WRITE_SECURE_SETTINGS
```

*(Note: If Android 13–15 blocks sideloaded Notification/Accessibility access before granting via Settings, run `adb shell appops set com.nothing.island.ai ACCESS_RESTRICTED_SETTINGS allow` or tap **App info → ⋮ → Allow restricted settings**.)*

---

## Tech Stack & Verification

- **Stack:** Kotlin, Jetpack Compose (`BOM 2024.12.01`), Material 3, AMOLED dot-matrix design tokens (`#000000` / `#111111` / `#FFFFFF` / `#D71921`), `minSdk 29` (Android 10+), `targetSdk 36`.
- **Tests:** **442** JVM unit tests passed (`.\gradlew.bat testDebugUnitTest` / `./gradlew testDebugUnitTest`) + signed release build verification (`.\gradlew.bat assembleRelease`).
- **Verify Zero-Internet Manifest:**
  ```powershell
  apkanalyzer manifest permissions app\build\outputs\apk\release\app-release.apk
  # Confirm android.permission.INTERNET is absent
  ```
  *(Or upload the signed APK directly to [Exodus Privacy](https://reports.exodus-privacy.eu.org/) to verify zero trackers and zero network permissions.)*

---

## Privacy & Open Source

Dot Island collects and transmits **zero user data**. Read the full [Privacy Policy](https://isumitjatav.github.io/dot-island/privacy.html) or browse the [Live Showcase Site](https://isumitjatav.github.io/dot-island/).
