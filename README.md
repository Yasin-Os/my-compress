# My Compress (v0.1)

**100% On-Device · Unlimited & Free Forever · Zero Internet Permission**

`My Compress` (`com.yasin.mycompress`) is a fast, privacy-first Android storage saver built with **Kotlin**, **Jetpack Compose (Material 3)**, **Mozilla MozJPEG JNI** (+ **libjpeg-turbo** Turbo Mode), and **Zstandard (`zstd-jni`)**.

## v0.1 Highlights

- **Photos (Any Quality → Any Quality):**
  - **Primary JPEG Encoder:** Bundled BSD-3 **MozJPEG (`libmozjpeg.so`)** with trellis quantization and progressive scan optimization (~10–12% smaller `.jpg` files than standard encoders, universal gallery compatibility, Android 15 16 KB page-aligned).
  - **Turbo Mode Toggle:** Switches JPEG encoding to Android's hardware-SIMD **`libjpeg-turbo`** (`Bitmap.compress`) for 4–5× faster batch throughput.
  - **Presets & Custom Controls:** `Original (95%)`, `High (88%)`, `Balanced (82%)`, `Small (68%)`, custom `1–100%` slider, and max resolution caps (`Original`, `4K`, `1080p`, `720p`, `480p`).
  - **PNG → Lossless WebP & EXIF Control:** Optional lossless `WEBP_LOSSLESS` conversion (~25–45% smaller screenshots) and Keep/Strip EXIF metadata (auto-baking upright orientation when stripping EXIF).
- **Archives & General Files:**
  - Lossless compression via **`com.github.luben:zstd-jni`** (default Level 3, adjustable 1–19) supporting `.zst`, streaming POSIX `ustar` `.tar.zst`, and `.zip` compatibility fallback.
  - Handles **unlimited file counts and unlimited multi-GB file sizes** using constant 64 KB streaming buffers. Automatically skips already-compressed formats (`.zip`, `.zst`, `.mp3`, `.apk`, etc.).
- **Videos (v0.3 Roadmap Seam):**
  - Videos—**including 4K videos**—are freely selectable, never blocked, and cleanly skipped in v0.1 with a *"Coming in v0.3"* note (ready for `Media3 Transformer` hardware H.265/H.264).
- **Mandatory Two-Phase Safety & 7-Day Trash:**
  - Every file is compressed to a temporary staging file first and **verified** (full image decode check or Zstd 64-bit XXH64 frame checksum / ZIP CRC32 verification + size sanity check) *before* replacing any original.
  - If verification fails, the staging file is deleted and the original remains **100% byte-identical**.
  - **Originals Policy:** `Move to Trash for 7 days` (default, with 1-tap restore & auto-purge), `Keep original`, or `Delete after verify` (wired to Android 11–15 `MediaStore.createDeleteRequest`).
- **Room Stats + On-Device Speed Benchmark:**
  - Tracks total space saved, per-type saved (Photos vs Files), and job history in Room.
  - Includes a 1-tap **10-Photo Speed Benchmark** reporting real `MB/s` on your phone.

## Build & Install (Android Studio / TECNO Spark 40 Pro+)

1. **Open in Android Studio (Ladybug / Meerkat or newer) or Antigravity:**
   - Open the `my-compress` root directory.
   - Ensure **Android SDK 35**, **CMake 3.22.1**, and **NDK 27+** are installed via *SDK Manager → SDK Tools*.
2. **Build the Debug APK from Terminal:**
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```
   Output APK path:
   ```text
   app/build/outputs/apk/debug/app-debug.apk
   ```
3. **Install on TECNO Spark 40 Pro+ (Android 15):**
   - Enable *Settings → My Phone → tap Build Number 7 times*, then *Settings → System → Developer options → USB debugging*.
   - Connect via USB and run:
     ```bash
     adb install -r app/build/outputs/apk/debug/app-debug.apk
     ```
   - Or download the `my-compress-v0.1-debug-apk` artifact from the **GitHub Actions** run on branch `v0.1` directly onto the phone and tap to install.
