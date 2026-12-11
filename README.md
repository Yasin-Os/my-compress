# My Compress (v0.4.0)

**100% On-Device Compression · Unlimited & Free Forever · Opt-Out Self-Update Only**

`My Compress` (`com.yasin.mycompress`) is a fast, ~5 MB privacy-first Android storage saver built with **Kotlin**, **Jetpack Compose (Material 3)**, **Mozilla MozJPEG JNI** (+ **libjpeg-turbo** Turbo Mode), **AndroidX Media3 Transformer (Hardware H.265/HEVC & H.264)**, **WorkManager**, and **Zstandard (`zstd-jni`)**.

## What's New in v0.4.0

- **In-App Self-Update System (`Yasin-Os/my-compress-releases`):**
  - Checks `https://raw.githubusercontent.com/Yasin-Os/my-compress-releases/main/latest.json` on launch (throttled to at most once every 6 hours, completely silent on offline/errors) or manually via *Settings → Backup & Diagnostics → Check now*.
  - Displays a clean update card on **Home** when `remote.versionCode > installedVersionCode` with release notes, live download progress, SHA-256 verification, 1-tap **Update / Install**, and **Dismiss** (hidden until a newer version ships).
  - Verifies the downloaded APK's **SHA-256** digest against `latest.json` before launching Android's system package installer via `FileProvider` (deletes the file and aborts on any mismatch). Guides the user through Android's *Install unknown apps* screen if not yet granted.
- **Strict Network Isolation & Zero-Network Toggle:**
  - `INTERNET` and `ACCESS_NETWORK_STATE` are used **solely** for update checks and APK downloads from `raw.githubusercontent.com` — zero analytics, zero telemetry, zero other endpoints (enforced by unit tests and CI source scanning).
  - Turning **Check for updates** OFF in *Settings → Backup & Diagnostics* guarantees **zero network calls** anywhere in the app.
- **Deterministic Signing & Versioning Policy:**
  - Pinned signing keystore (`app/keystore/my-compress-debug.jks`) so future builds install cleanly in place without uninstalling. See [`VERSIONING.md`](VERSIONING.md) for the mandatory `versionCode` increment rule (`v0.4.0` = `versionCode 4`).
- **All v0.3 Capabilities Preserved:**
  - Strict smaller-output gate + video bitrate cap, automatic transfer to self-created `Compressed/{Photos,Videos,Archives}/` folders with **Open Folder**, 3-tab bottom navigation, 7-section Settings, Light/Dark/System themes + 6 accent palettes, and ~1.06 s skippable Compose launch animation.

## Build & Install (Android Studio / TECNO Spark 40 Pro+)

1. **Build & Run Unit Tests from Terminal:**
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```
   Primary 64-bit ARM APK (`~5.0 MB`, for TECNO Spark 40 Pro+ / Helio G200):
   ```text
   app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
   ```
   (CI publishes a verified copy at `dist/my-compress-v0.4.0-arm64-v8a.apk` on branch `v0.4`, and releases publish to `Yasin-Os/my-compress-releases`.)
2. **One-Time Upgrade Note from v0.3 → v0.4.0:**
   - Because `v0.4.0` introduces a pinned keystore for seamless future in-app updates, uninstall `v0.3` once before installing `v0.4.0`. All future updates (`v0.5+`) will install directly inside the app.
