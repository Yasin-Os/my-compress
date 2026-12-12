# My Compressor (v0.5.0)

**100% On-Device Compression · 60fps Release Build · Custom Theme Builder · Opt-Out Self-Update**

`My Compressor` (`com.yasin.mycompress`) is a super-fast, ~5 MB privacy-first Android storage saver built with **Kotlin**, **Jetpack Compose (Material 3)**, **Mozilla MozJPEG JNI** (+ **libjpeg-turbo** Turbo Mode), **AndroidX Media3 Transformer (Hardware H.265/HEVC & H.264)**, **WorkManager**, and **Zstandard (`zstd-jni`)**.

## What's New in v0.5.0

- **Renamed to `My Compressor`:**
  - Updated launcher label, splash branding, home header, notifications, and diagnostics to **My Compressor** while keeping `com.yasin.mycompress` and the pinned signing key intact for seamless 1-tap in-app upgrades from `v0.4.0`.
- **Locked 60fps Performance Overhaul:**
  - **Non-Debuggable Release Build + Compiled Baseline Profiles (`assets/dexopt/baseline.prof`):** Eliminates `android:debuggable="true"` ART/Compose overhead, enables R8 full mode + app lambda inlining + resource shrinking, and bundles `androidx.profileinstaller` + app/Compose Baseline Profiles for AOT precompilation on install.
  - **Recomposition & I/O Elimination:** Isolated root `ThemeUiSlice` state, eliminated duplicate `StateFlow` collection, memoized single-pass `BatchFilesSummary`, moved `CrashReporter` / `PowerManager` / file checks off the Main thread, deferred cold-start WorkManager/Trash/update chores past the 1s splash, and added lazy size-collision file fingerprinting (zero disk reads when picking unique-sized files).
- **Full Custom Theme Color Builder:**
  - Create any custom accent/primary color via live HSV gradient sliders + `#RRGGBB` hex input with instant 60fps live preview, 1-tap starter presets, optional custom background & card surface tinting, WCAG-verified auto-derived `on*` contrast colors in Light/Dark/System modes, and full persistence across restarts & JSON backups.
- **Distinct Card Layout & Upgraded ~1s Launch Splash:**
  - Every section across **Home**, **Activity**, **Compress**, and **Settings' 7 sections** sits in its own crisp 20dp `AppSectionCard`.
  - Upgraded ~1.02s skippable GPU/Canvas launch animation with custom-theme radial aura, dual press chevrons, concentric shockwaves, freed-byte sparkles, bouncy spring rebound, and specular shimmer while Home mounts behind it on Frame 1.

## Build & Verify

```bash
./gradlew testDebugUnitTest assembleRelease
```

Primary 64-bit ARM release APK (`~5 MB`, signed with `app/keystore/my-compress-debug.jks` for seamless self-update):

```text
app/build/outputs/apk/release/app-arm64-v8a-release.apk
```
