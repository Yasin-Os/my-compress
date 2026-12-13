# My Compressor (v0.7.0)

**100% On-Device Compression · ~3 MB 60fps Release Build · Auto-Linked Quality & Resolution · MyCloud-Style Self-Update**

`My Compressor` (`com.yasin.mycompress`) is a super-fast, ~3 MB privacy-first Android storage saver built with **Kotlin**, **Jetpack Compose (Material 3)**, **Mozilla MozJPEG JNI** (+ **libjpeg-turbo** Turbo Mode), **AndroidX Media3 Transformer (Hardware H.265/HEVC & H.264)**, **WorkManager**, and **Zstandard (`zstd-jni`)**.

## What's New in v0.7.0

- **Simplified Controls with Auto-Linked Quality & Resolution:**
  - Removed separate 4-tile preset grids from **Photos** and **Videos** across Settings and Compress screens.
  - **Photos:** One clean quality slider (`10–100%`) with live real-photo MB-saved preview, bidirectionally auto-linked to one compact resolution row (`Orig` / `4K` / `1080p` / `720p` / `480p`).
  - **Videos:** One clean bitrate slider (`0.5–16.0 Mbps`) with live video savings preview, bidirectionally auto-linked to one compact resolution row (`Orig` / `4K` / `1080p` / `720p` / `480p`), plus compact **H.265 / H.264** and **Mute** controls.
- **MyCloud-Style App Update Card at the Top of Settings:**
  - Dedicated top **App Update** card with dynamic status badge (`Check Now` / `Update Now` / `Install Now`), inline download progress, SHA-256 verification, 6-hour throttled launch check, Home update card, and zero-network toggle switch.
- **Cleaner Settings + Copyright Footer:**
  - Unified compact `20.dp` section cards with consistent `12.dp` spacing, zero clutter, locked-60fps GPU (`graphicsLayer`) per-section entrance animations, and a centered bottom footer (`© Yasin Adnan` · `Powered by: Yasin Adnan`).
- **More Organized, Zero-Waste Home Screen:**
  - Clean visual hierarchy from top update banner and balanced category storage hero card to active batch status, quick compress actions (with active profile summary & 1-tap output folder access), and compact single-row Auto-Compress & Engine Speed Test cards.

## Build & Verify

```bash
./gradlew testDebugUnitTest assembleRelease
```

Primary 64-bit ARM release APK (`~3 MB`, signed with `app/keystore/my-compress-debug.jks` for seamless self-update):

```text
app/build/outputs/apk/release/app-arm64-v8a-release.apk
```
