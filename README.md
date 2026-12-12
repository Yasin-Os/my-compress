# My Compressor (v0.6.0)

**100% On-Device Compression · ~3 MB 60fps Release Build · Live Real-Media Savings Previews · Opt-Out Self-Update**

`My Compressor` (`com.yasin.mycompress`) is a super-fast, ~3 MB privacy-first Android storage saver built with **Kotlin**, **Jetpack Compose (Material 3)**, **Mozilla MozJPEG JNI** (+ **libjpeg-turbo** Turbo Mode), **AndroidX Media3 Transformer (Hardware H.265/HEVC & H.264)**, **WorkManager**, and **Zstandard (`zstd-jni`)**.

## What's New in v0.6.0

- **Drastically Compact Appearance Card:**
  - Streamlined to a single 3-segment Theme Mode bar (`System` / `Light` / `Dark`) + ONE unified Custom Accent Color Picker (1-drag rainbow Hue bar with collapsible `Fine-tune` Hex/Saturation/Brightness controls). Removed palette grid clutter and custom surface-tint complexity.
- **Compact Photos Card + Live Real-Photo Savings Previews:**
  - Samples recent photos via `MediaStore` (cascading cleanly to active batch or recent history) to display exact per-preset estimates for **Original 95%**, **High 88%**, **Balanced 82%**, and **Small 68%** (e.g. `~3.0 MB → ~900 KB per photo · saves ~70%`), updating live at 60fps as the custom slider moves. Added optional **Max Photo Size Limit** (`200 KB` / `500 KB` / `1 MB` / `2 MB`).
- **Full Video Customization + Per-Option Savings Previews:**
  - Added Video Quality Presets (`Original` / `High` / `Balanced` / `Small`), live Custom Bitrate Slider (`0.5–16 Mbps`), independent Video Resolution downscaling (`Original` / `4K` / `1080p` / `720p` / `480p`), hardware **H.265 vs H.264** codec choice with live savings delta, and optional **Mute Audio** toggle.
- **Tidy Compact Settings + Distinct 60fps Section Animations:**
  - Every Settings section uses compact segmented controls, chip rows, and GPU-only (`graphicsLayer`) staggered entrance and spring expand animations tailored per section.
- **Prominent Live Compression Percentage Everywhere:**
  - Smooth 60fps tabular count-up percentage badge and inline progress bar directly on every running file card (`FileJobRow`) AND on the batch progress cards (both overall `%` and active per-file `%`, with zero jumps), plus 1-tap **Share** for completed batches, **Empty Trash**, and **Clear History**.
- **Redesigned Squeeze App Icon & ~1s Skippable Launch Animation:**
  - Smooth cubic-Bezier elastic hourglass adaptive icon (with emerald-teal depth gradient, vice-press jaws, and dedicated Android 13+ monochrome layer) paired with a ~1s 60fps hydraulic-squeeze launch animation (`© Powered by: Yasin Adnan`) that loads the app behind it and skips on first tap.

## Build & Verify

```bash
./gradlew testDebugUnitTest assembleRelease
```

Primary 64-bit ARM release APK (`~3 MB`, signed with `app/keystore/my-compress-debug.jks` for seamless self-update):

```text
app/build/outputs/apk/release/app-arm64-v8a-release.apk
```
