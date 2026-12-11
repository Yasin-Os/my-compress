# My Compress (v0.2)

**100% On-Device · Unlimited & Free Forever · Zero Internet Permission**

`My Compress` (`com.yasin.mycompress`) is a fast, lightweight, privacy-first Android storage saver built with **Kotlin**, **Jetpack Compose (Material 3)**, **Mozilla MozJPEG JNI** (+ **libjpeg-turbo** Turbo Mode), **AndroidX Media3 Transformer (Hardware H.265/HEVC & H.264)**, **WorkManager**, and **Zstandard (`zstd-jni`)**.

## What's New in v0.2

- **Hardware Video Compression (4K & Any-to-Any):**
  - Powered by **Media3 Transformer** targeting hardware **H.265/HEVC** first with automatic hardware **H.264/AVC** fallback.
  - Supports quality presets, custom bitrates (`Auto`, `2 / 4 / 6 / 8 Mbps`), and 4K → `1080p` / `720p` / `480p` downscaling while preserving portrait/landscape aspect ratios.
  - Same mandatory two-phase safety: encodes to staging temp file → verifies MP4 header, dimensions, duration & sync-frame decode → outputs to `MyCompress/Videos/` → backs up original to 7-day Trash.
- **Target-Folder Auto-Compress (WorkManager + Reboot Survival):**
  - Watch one or more SAF folders with persistable permissions, per-folder On/Off switches, strict **only-new-files** tracking, optional *Charging Only* / *Phone Idle* rules, quiet notifications, and TECNO HiOS background/autostart guidance.
- **Live MB-Saved Preview:**
  - Every preset chip (`Original 95%`, `High 88%`, `Balanced 82%`, `Small 68%`) and the custom slider display live estimated space saved (`−XX MB`) calibrated from on-device Benchmark results.
- **Visible Category Output Folders:**
  - Compressed files appear directly in your phone's file manager under `<base>/MyCompress/Photos/`, `MyCompress/Videos/`, and `MyCompress/Archives/` (default `Download/MyCompress/`, customizable in Settings).
- **Honest Dual-Engine Speed Benchmark:**
  - Measures and reports **MozJPEG JNI** and **Turbo Mode (`libjpeg-turbo`)** `MB/s` and `% saved` side-by-side across 10 photographic sample images.
- **Smaller Split APK + 60fps UI + Launch Squash Animation:**
  - Per-ABI APK splits (`arm64-v8a` primary for TECNO Spark 40 Pro+) + R8 dead-code shrinking + resource shrinking + stripped 16 KB page-aligned native libraries.
  - Lightweight <550 ms skippable launcher-icon squash splash animation.
- **Crash Flight-Recorder & Feature Completeness:**
  - On-device `CrashReporter` saving stack traces + screen/action/file breadcrumbs to private app storage, viewable and shareable from *Settings → Crash Logs*.
  - Fast SHA-256 duplicate detection, Open/Share compressed outputs, 3-way storage breakdown (`Photos` / `Videos` / `Archives`), and offline JSON settings backup/restore.

## Build & Install (Android Studio / TECNO Spark 40 Pro+)

1. **Open in Android Studio (Ladybug / Meerkat+) or Antigravity:**
   - Open the `my-compress` root folder.
   - Install **Android SDK 35**, **CMake 3.22.1**, and **NDK 27.0.12077973** via *SDK Manager → SDK Tools*.
2. **Build & Run Unit Tests from Terminal:**
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```
   Primary 64-bit ARM APK path (for TECNO Spark 40 Pro+ / Helio G200):
   ```text
   app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
   ```
   (CI also publishes a verified copy at `dist/my-compress-v0.2-arm64-v8a-debug.apk` on branch `v0.2`.)
3. **Install on TECNO Spark 40 Pro+ (Android 15):**
   - Via ADB:
     ```bash
     adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
     ```
   - Or download `dist/my-compress-v0.2-arm64-v8a-debug.apk` from branch `v0.2` (or the `my-compress-v0.2-debug-apks` GitHub Actions artifact) onto the phone and tap to install.
   - For reliable background Target-Folder Auto-Compress on TECNO HiOS: tap *Settings → Allow* under Background Battery, and enable *My Compress* in *Phone Master → Auto-start*.
