# My Compress (v0.3)

**100% On-Device · Unlimited & Free Forever · Zero Internet Permission**

`My Compress` (`com.yasin.mycompress`) is a fast, ~5 MB privacy-first Android storage saver built with **Kotlin**, **Jetpack Compose (Material 3)**, **Mozilla MozJPEG JNI** (+ **libjpeg-turbo** Turbo Mode), **AndroidX Media3 Transformer (Hardware H.265/HEVC & H.264)**, **WorkManager**, and **Zstandard (`zstd-jni`)**.

## What's New in v0.3

- **Never Commit a Bigger Output (Strict Smaller-Size Gate + Video Bitrate Cap):**
  - Across **Photos, Videos, and Archives**, if a compressed output is not strictly smaller than the original, it is immediately discarded — the original stays 100% untouched, `0 B` saved is recorded, nothing is sent to Trash, and the item is marked `Skipped · Already small · Original kept`.
  - Auto video bitrate now reserves audio headroom and caps strictly below the source clip's actual bitrate so small clips (such as `823 KB` `406×720` videos) never bloat.
- **Self-Created `Compressed/` Destination Folder + "Open Folder" Confirmation:**
  - Verified outputs automatically transfer into `<base>/Compressed/Photos/`, `Compressed/Videos/`, and `Compressed/Archives/` (default `Download/Compressed/`, changeable in *Settings → Safety & Trash*) without the user creating any folders manually.
  - Post-batch confirmation clearly shows where files were saved alongside a 1-tap **Open Folder** action.
- **Decluttered Home + 3-Tab Bottom Navigation (`Home` · `Activity` · `Settings`):**
  - **Home** fits cleanly at a glance: compact Space Saved header, one primary **Photos & Videos** action (+ `Files` / `Folder` pills), active batch strip, and a tidy 2-row Auto-Compress & Speed Test card.
  - **Activity** tab cleanly houses **History**, **Batch Queue**, and **7-Day Trash** with 1-tap **Open Folder**, **Open**, **Share**, and **Restore**.
  - **Settings** is organized into 7 clear sections: **Appearance**, **Photos**, **Videos**, **Archives**, **Auto-Compress**, **Safety & Trash**, and **Backup & Diagnostics**.
- **Persisted Theme & Accent Color Customization:**
  - **System / Light / Dark** modes + 6 Material 3 accent palettes (**Emerald**, **Ocean**, **Violet**, **Amber**, **Rose**, **Wallpaper**).
- **Expressive ~1.06 s Launch Animation & Fast Lazy Startup:**
  - Choreographed 4-stage Compose vector & Canvas press-chevron squeeze, radial pulse ring, and physics spring rebound (~1.06 s, skippable anytime on tap) with lazy engine initialization for instant cold start.

## Build & Install (Android Studio / TECNO Spark 40 Pro+)

1. **Open in Android Studio (Ladybug / Meerkat+) or Antigravity:**
   - Open the `my-compress` root folder with **Android SDK 35**, **CMake 3.22.1**, and **NDK 27.0.12077973**.
2. **Build & Run Unit Tests from Terminal:**
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```
   Primary 64-bit ARM APK (`~5.0 MB`, for TECNO Spark 40 Pro+ / Helio G200):
   ```text
   app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
   ```
   (CI publishes a verified copy at `dist/my-compress-v0.3-arm64-v8a-debug.apk` on branch `v0.3`.)
3. **Install on TECNO Spark 40 Pro+ (Android 15):**
   ```bash
   adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
   ```
   Or download `dist/my-compress-v0.3-arm64-v8a-debug.apk` directly from branch `v0.3` on GitHub and tap to install.
