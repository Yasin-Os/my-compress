package com.yasin.mycompress.engine.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.yasin.mycompress.ui.contract.CompressJobOptions
import com.yasin.mycompress.ui.contract.MaxResolution
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class ImageEncodePlan(
    val targetDisplayName: String,
    val targetMimeType: String,
    val tempSuffix: String,
    val format: TargetImageFormat,
    /** Non-null when re-encoding would destroy content (e.g. GIF animation): fail, keep original. */
    val unsupportedReason: String? = null
)

enum class TargetImageFormat {
    JPEG,
    PNG,
    WEBP_LOSSLESS,
    WEBP_LOSSY,
    UNSUPPORTED
}

data class ImageEncodeResult(
    val engineLabel: String,
    val width: Int,
    val height: Int,
    val bytesWritten: Long
)

class ImageCompressionEngine(
    private val context: Context
) {

    fun buildEncodePlan(
        originalName: String,
        sourceMimeType: String,
        options: CompressJobOptions
    ): ImageEncodePlan {
        val lowerName = originalName.lowercase()
        val lowerMime = sourceMimeType.lowercase()
        // P2-89: a specific image MIME type (provider/magic-derived at
        // inspect time) is authoritative over the file-name extension —
        // JPEG bytes named ".png" must not get the PNG plan and vice
        // versa. Extension checks only apply when the MIME type does not
        // already identify the image format.
        val mimeIdentifiesFormat = lowerMime in KNOWN_IMAGE_MIMES
        val isPng = lowerMime == "image/png" ||
            (!mimeIdentifiesFormat && lowerName.endsWith(".png"))
        val isWebp = lowerMime == "image/webp" ||
            (!mimeIdentifiesFormat && lowerName.endsWith(".webp"))
        val isGif = lowerMime == "image/gif" ||
            (!mimeIdentifiesFormat && lowerName.endsWith(".gif"))
        // Formats that can carry transparency (or depth/aux data) must not be
        // flattened to JPEG, which silently drops the alpha channel.
        val isAlphaCapableOther = lowerMime in ALPHA_CAPABLE_MIMES ||
            (!mimeIdentifiesFormat &&
                ALPHA_CAPABLE_EXTENSIONS.any { lowerName.endsWith(it) })
        val hasTargetSize = (options.targetPhotoSizeKb ?: 0) > 0
        // Lossless WebP ignores both the quality slider and the target-KB cap,
        // so it is only chosen at near-max quality with no size target.
        val webpFormat = if (options.quality >= 98 && !hasTargetSize) {
            TargetImageFormat.WEBP_LOSSLESS
        } else {
            TargetImageFormat.WEBP_LOSSY
        }

        return when {
            // BitmapFactory decodes only the first GIF frame and there is no
            // GIF encoder: re-encoding would silently destroy the animation.
            // Refuse (job fails, original kept) instead of flattening it.
            isGif -> ImageEncodePlan(
                targetDisplayName = originalName,
                targetMimeType = "image/gif",
                tempSuffix = ".gif",
                format = TargetImageFormat.UNSUPPORTED,
                unsupportedReason = "Animated GIF cannot be re-encoded without losing animation"
            )
            // Lossless PNG ignores the quality slider entirely, so any
            // quality below 100 (like an explicit target-KB cap, which
            // lossless PNG can never meet) converts PNG to
            // (alpha-preserving) lossy WebP at that quality, even when the
            // PNG-to-WebP toggle is off. Only quality 100 with no target
            // keeps true lossless PNG below.
            isPng && (options.convertPngToWebp || hasTargetSize ||
                options.quality < 100) -> ImageEncodePlan(
                targetDisplayName = replaceExtension(originalName, ".webp"),
                targetMimeType = "image/webp",
                tempSuffix = ".webp",
                // webpFormat is LOSSLESS at quality >= 98 with no target,
                // which would again ignore the slider at 98-99; a sub-100
                // quality must stay lossy so the slider always has effect.
                format = if (options.quality < 100) {
                    TargetImageFormat.WEBP_LOSSY
                } else {
                    webpFormat
                }
            )
            isPng -> ImageEncodePlan(
                // Normalize a lying extension (PNG bytes named ".jpg").
                targetDisplayName = replaceExtension(originalName, ".png"),
                targetMimeType = "image/png",
                tempSuffix = ".png",
                format = TargetImageFormat.PNG
            )
            isWebp -> ImageEncodePlan(
                targetDisplayName = replaceExtension(originalName, ".webp"),
                targetMimeType = "image/webp",
                tempSuffix = ".webp",
                format = webpFormat
            )
            isAlphaCapableOther -> ImageEncodePlan(
                targetDisplayName = replaceExtension(originalName, ".webp"),
                targetMimeType = "image/webp",
                tempSuffix = ".webp",
                format = TargetImageFormat.WEBP_LOSSY
            )
            else -> {
                val normalizedName = if (lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg")) {
                    originalName
                } else {
                    replaceExtension(originalName, ".jpg")
                }
                ImageEncodePlan(
                    targetDisplayName = normalizedName,
                    targetMimeType = "image/jpeg",
                    tempSuffix = ".jpg",
                    format = TargetImageFormat.JPEG
                )
            }
        }
    }

    /**
     * Compresses [sourceUri] into [tempOutputFile] according to [options] (any quality → any quality).
     * Never modifies [sourceUri]. Recycles all intermediate Bitmaps deterministically to keep RAM low.
     */
    fun compressToTempFile(
        sourceUri: Uri,
        plan: ImageEncodePlan,
        options: CompressJobOptions,
        tempOutputFile: File,
        onProgressPercent: ((Int) -> Unit)? = null
    ): ImageEncodeResult {
        plan.unsupportedReason?.let { throw IllegalStateException(it) }
        onProgressPercent?.invoke(10)
        val scratchBuf = obtainDecodeScratchBuffer()
        // Pass 1: Read image bounds without allocating pixel memory
        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            inTempStorage = scratchBuf
        }
        decodeBoundsFast(sourceUri, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) {
            "Invalid or unreadable source image dimensions"
        }

        // Pass 2: Read EXIF orientation & metadata snapshot (skip 23-tag map allocation when keepExif is false)
        val exifSnapshot = readExifSnapshot(sourceUri, copyAllAttributes = options.keepExif)
        onProgressPercent?.invoke(24)

        // Pass 3: Subsampled decode into ARGB_8888 to bound peak RAM on 50MP–200MP camera photos
        val sampleSize = computePowerOfTwoSampleSize(
            srcWidth = bounds.outWidth,
            srcHeight = bounds.outHeight,
            maxResolution = options.maxResolution
        )
        val decoded = decodeBitmapSafely(sourceUri, sampleSize, scratchBuf)
            ?: throw IllegalStateException("Failed to decode source bitmap")
        onProgressPercent?.invoke(50)

        var working: Bitmap = decoded
        try {
            // Always bake EXIF rotation/flip into the pixels. PNG output gets
            // no EXIF written back, and a failed EXIF write on JPEG/WebP would
            // otherwise leave the image sideways; when EXIF is kept, the
            // written orientation is reset to NORMAL (see writeExifSnapshot)
            // so viewers never rotate it a second time.
            if (exifSnapshot.orientation != ExifInterface.ORIENTATION_NORMAL &&
                exifSnapshot.orientation != ExifInterface.ORIENTATION_UNDEFINED
            ) {
                val upright = applyExifOrientationToBitmap(working, exifSnapshot.orientation)
                if (upright !== working) {
                    working.recycle()
                    working = upright
                }
            }

            // Exact target long-edge downscale (4K / 1080p / 720p / 480p)
            val maxEdge = options.maxResolution.maxLongEdgePx
            if (maxEdge != null) {
                val currentLongEdge = max(working.width, working.height)
                if (currentLongEdge > maxEdge) {
                    val scale = maxEdge.toFloat() / currentLongEdge.toFloat()
                    val targetW = (working.width * scale).roundToInt().coerceAtLeast(1)
                    val targetH = (working.height * scale).roundToInt().coerceAtLeast(1)
                    val scaled = Bitmap.createScaledBitmap(working, targetW, targetH, true)
                    if (scaled !== working) {
                        working.recycle()
                        working = scaled
                    }
                }
            }
            onProgressPercent?.invoke(64)

            val finalWidth = working.width
            val finalHeight = working.height
            var activeQuality = options.quality.coerceIn(1, 100)
            var engineUsed = encodeBitmapToTemp(
                working,
                plan.format,
                options.copy(quality = activeQuality),
                tempOutputFile
            )

            // Optional target max photo size (KB) adaptive quality step-down for JPEG / WebP lossy
            val targetKb = options.targetPhotoSizeKb?.takeIf { it > 0 }
            if (targetKb != null &&
                (plan.format == TargetImageFormat.JPEG || plan.format == TargetImageFormat.WEBP_LOSSY)
            ) {
                val exifReserve = if (options.keepExif && exifSnapshot.attributes.isNotEmpty()) 2_048L else 0L
                val maxAllowedBytes = (targetKb.toLong() * 1024L - exifReserve).coerceAtLeast(12_288L)
                var attempt = 0
                while (tempOutputFile.length() > maxAllowedBytes && activeQuality > 32 && attempt < 4) {
                    attempt++
                    val ratio = maxAllowedBytes.toDouble() / tempOutputFile.length().coerceAtLeast(1L).toDouble()
                    // maxOf(32, …): at quality 33–37 the old upper bound
                    // (activeQuality - 6) fell below the 32 floor and
                    // coerceIn threw IllegalArgumentException.
                    val stepped = (activeQuality * ratio.coerceIn(0.45, 0.85)).roundToInt()
                        .coerceIn(32, maxOf(32, activeQuality - 6))
                    activeQuality = stepped
                    onProgressPercent?.invoke((68 + attempt * 5).coerceAtMost(86))
                    engineUsed = encodeBitmapToTemp(
                        working,
                        plan.format,
                        options.copy(quality = activeQuality),
                        tempOutputFile
                    )
                }
            }
            onProgressPercent?.invoke(88)

            // Copy EXIF metadata if requested and supported by target container (JPEG / WebP)
            if (options.keepExif && exifSnapshot.attributes.isNotEmpty() &&
                (plan.format == TargetImageFormat.JPEG ||
                    plan.format == TargetImageFormat.WEBP_LOSSLESS ||
                    plan.format == TargetImageFormat.WEBP_LOSSY)
            ) {
                writeExifSnapshot(tempOutputFile, exifSnapshot, finalWidth, finalHeight)
            }
            onProgressPercent?.invoke(92)

            return ImageEncodeResult(
                engineLabel = engineUsed,
                width = finalWidth,
                height = finalHeight,
                bytesWritten = tempOutputFile.length()
            )
        } finally {
            if (!working.isRecycled) {
                working.recycle()
            }
        }
    }

    /**
     * Mandatory verification step before any original is touched: confirms
     * [encodedFile] has sane size, authentic JPEG/PNG/WebP magic, a complete
     * container trailer (JPEG EOI / PNG IEND / WebP RIFF size == file size,
     * which catches truncation that decoders silently tolerate as a partial
     * image), valid header bounds, and actually decodes pixels — at full
     * resolution when the image is within the safe pixel cap, otherwise
     * subsampled so the whole scan stream is still read end-to-end.
     */
    fun verifyEncodedImage(encodedFile: File): Boolean {
        if (!encodedFile.exists() || encodedFile.length() < 32L) return false
        val format = detectImageFormat(encodedFile) ?: return false
        if (!hasCompleteImageTrailer(encodedFile, format)) return false

        val scratchBuf = obtainDecodeScratchBuffer()
        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            inTempStorage = scratchBuf
        }
        BitmapFactory.decodeFile(encodedFile.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return false
        }

        val sampleSize = computeVerificationSampleSize(bounds.outWidth, bounds.outHeight)
        val pixelCheckOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
            inTempStorage = scratchBuf
        }
        val decoded = try {
            BitmapFactory.decodeFile(encodedFile.absolutePath, pixelCheckOpts)
        } catch (_: OutOfMemoryError) {
            null
        } ?: return false
        // Decoded dimensions must match the header bounds (within sampling
        // rounding); a short/partial decode fails here.
        val expectedW = (bounds.outWidth + sampleSize - 1) / sampleSize
        val expectedH = (bounds.outHeight + sampleSize - 1) / sampleSize
        val valid = decoded.width in (expectedW - 1)..(expectedW + 1) &&
            decoded.height in (expectedH - 1)..(expectedH + 1) &&
            decoded.width > 0 && decoded.height > 0
        decoded.recycle()
        return valid
    }

    private fun detectImageFormat(file: File): TargetImageFormat? {
        val header = ByteArray(12)
        val read = runCatching {
            FileInputStream(file).use { input ->
                var filled = 0
                while (filled < header.size) {
                    val r = input.read(header, filled, header.size - filled)
                    if (r < 0) break
                    filled += r
                }
                filled
            }
        }.getOrDefault(-1)
        if (read < 12) return null

        // JPEG: FF D8 FF
        if ((header[0].toInt() and 0xFF) == 0xFF &&
            (header[1].toInt() and 0xFF) == 0xD8 &&
            (header[2].toInt() and 0xFF) == 0xFF
        ) return TargetImageFormat.JPEG

        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((header[0].toInt() and 0xFF) == 0x89 &&
            header[1] == 'P'.code.toByte() &&
            header[2] == 'N'.code.toByte() &&
            header[3] == 'G'.code.toByte()
        ) return TargetImageFormat.PNG

        // WebP: "RIFF" [4-byte size] "WEBP"
        if (header[0] == 'R'.code.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() &&
            header[9] == 'E'.code.toByte() &&
            header[10] == 'B'.code.toByte() &&
            header[11] == 'P'.code.toByte()
        ) return TargetImageFormat.WEBP_LOSSY

        return null
    }

    /**
     * A truncated file still starts with valid magic and may even decode to a
     * partial bitmap, so completeness is proven from the END of the file:
     * JPEG must end with the EOI marker (FF D9), PNG with the IEND chunk, and
     * WebP's RIFF chunk size must cover the whole file exactly.
     */
    private fun hasCompleteImageTrailer(file: File, format: TargetImageFormat): Boolean {
        return runCatching {
            java.io.RandomAccessFile(file, "r").use { raf ->
                val length = raf.length()
                when (format) {
                    TargetImageFormat.JPEG -> {
                        if (length < 4L) return@use false
                        raf.seek(length - 2L)
                        raf.read() == 0xFF && raf.read() == 0xD9
                    }
                    TargetImageFormat.PNG -> {
                        // Final chunk: length(4)=0, "IEND", CRC(4) = 12 bytes.
                        if (length < 12L) return@use false
                        val tail = ByteArray(12)
                        raf.seek(length - 12L)
                        raf.readFully(tail)
                        tail[4] == 'I'.code.toByte() && tail[5] == 'E'.code.toByte() &&
                            tail[6] == 'N'.code.toByte() && tail[7] == 'D'.code.toByte()
                    }
                    TargetImageFormat.WEBP_LOSSY, TargetImageFormat.WEBP_LOSSLESS -> {
                        if (length < 12L) return@use false
                        raf.seek(4L)
                        val riffSize = raf.read().toLong() or
                            (raf.read().toLong() shl 8) or
                            (raf.read().toLong() shl 16) or
                            (raf.read().toLong() shl 24)
                        // RIFF size counts everything after its own 8-byte header.
                        riffSize == length - 8L
                    }
                    TargetImageFormat.UNSUPPORTED -> false
                }
            }
        }.getOrDefault(false)
    }

    private fun encodeBitmapToTemp(
        bitmap: Bitmap,
        format: TargetImageFormat,
        options: CompressJobOptions,
        tempOutputFile: File
    ): String {
        val quality = options.quality.coerceIn(1, 100)
        return when (format) {
            TargetImageFormat.JPEG -> {
                var mozAttempted = false
                if (!options.turboModeEnabled && MozJpegNative.isNativeLoaded) {
                    mozAttempted = true
                    // A MozJPEG failure (or partial file) must not fail the
                    // whole job: fall through to the Turbo encoder below,
                    // which truncates and rewrites the temp file.
                    val ok = try {
                        MozJpegNative.encodeToFile(bitmap, quality, tempOutputFile)
                    } catch (_: Exception) {
                        false
                    }
                    if (ok && tempOutputFile.length() > 0L) {
                        return "MozJPEG JNI"
                    }
                }
                BufferedOutputStream(FileOutputStream(tempOutputFile), 64 * 1024).use { out ->
                    val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    if (!ok) throw IllegalStateException("Turbo JPEG encode failed")
                    out.flush()
                }
                if (mozAttempted) "Turbo (MozJPEG fallback)" else "Turbo (libjpeg-turbo)"
            }
            TargetImageFormat.WEBP_LOSSLESS -> {
                BufferedOutputStream(FileOutputStream(tempOutputFile), 64 * 1024).use { out ->
                    @Suppress("DEPRECATION")
                    val compressFormat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Bitmap.CompressFormat.WEBP_LOSSLESS
                    } else {
                        Bitmap.CompressFormat.WEBP
                    }
                    // For WEBP_LOSSLESS on API 30+, quality controls effort (75 = fast strong lossless)
                    val effortOrQuality = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) 80 else 100
                    val ok = bitmap.compress(compressFormat, effortOrQuality, out)
                    if (!ok) throw IllegalStateException("WEBP_LOSSLESS encode failed")
                    out.flush()
                }
                "WebP Lossless"
            }
            TargetImageFormat.WEBP_LOSSY -> {
                BufferedOutputStream(FileOutputStream(tempOutputFile), 64 * 1024).use { out ->
                    @Suppress("DEPRECATION")
                    val compressFormat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Bitmap.CompressFormat.WEBP_LOSSY
                    } else {
                        Bitmap.CompressFormat.WEBP
                    }
                    val ok = bitmap.compress(compressFormat, quality, out)
                    if (!ok) throw IllegalStateException("WEBP_LOSSY encode failed")
                    out.flush()
                }
                "WebP Lossy"
            }
            TargetImageFormat.PNG -> {
                BufferedOutputStream(FileOutputStream(tempOutputFile), 64 * 1024).use { out ->
                    val ok = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    if (!ok) throw IllegalStateException("PNG encode failed")
                    out.flush()
                }
                "PNG Lossless"
            }
            TargetImageFormat.UNSUPPORTED ->
                throw IllegalStateException("Unsupported image format for re-encoding")
        }
    }

    private fun openUriStream(uri: Uri): InputStream {
        return if (uri.scheme == "file") {
            FileInputStream(File(requireNotNull(uri.path)))
        } else {
            requireNotNull(context.contentResolver.openInputStream(uri)) {
                "Cannot open image input stream for $uri"
            }
        }
    }

    private fun decodeBoundsFast(sourceUri: Uri, bounds: BitmapFactory.Options) {
        if (sourceUri.scheme == "file") {
            val path = sourceUri.path
            if (path != null) {
                BitmapFactory.decodeFile(path, bounds)
                if (bounds.outWidth > 0 && bounds.outHeight > 0) return
            }
        } else {
            val decodedViaFd = runCatching {
                context.contentResolver.openFileDescriptor(sourceUri, "r")?.use { pfd ->
                    BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, bounds)
                    bounds.outWidth > 0 && bounds.outHeight > 0
                } ?: false
            }.getOrDefault(false)
            if (decodedViaFd) return
        }
        openUriStream(sourceUri).use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
    }

    private fun decodeBitmapSafely(
        sourceUri: Uri,
        initialSampleSize: Int,
        scratchBuf: ByteArray
    ): Bitmap? {
        var sample = initialSampleSize.coerceAtLeast(1)
        repeat(3) {
            try {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inMutable = false
                    inTempStorage = scratchBuf
                }
                if (sourceUri.scheme == "file") {
                    val path = sourceUri.path
                    if (path != null) {
                        BitmapFactory.decodeFile(path, opts)?.let { return it }
                    }
                } else {
                    val viaFd = runCatching {
                        context.contentResolver.openFileDescriptor(sourceUri, "r")?.use { pfd ->
                            BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, opts)
                        }
                    }.getOrNull()
                    if (viaFd != null) return viaFd
                }
                return openUriStream(sourceUri).use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
            } catch (_: OutOfMemoryError) {
                System.gc()
                sample *= 2
            }
        }
        return null
    }

    private fun computePowerOfTwoSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        maxResolution: MaxResolution
    ): Int {
        val targetMax = maxResolution.maxLongEdgePx ?: MAX_SAFE_DECODE_LONG_EDGE_PX
        val longEdge = max(srcWidth, srcHeight)
        var sample = 1
        while (longEdge / (sample * 2) >= targetMax) {
            sample *= 2
        }
        // Hard memory caps regardless of the user's resolution choice: a
        // 12000x9000 photo decoded at sample=1 is ~432 MB of ARGB_8888 and
        // OOM-crashes (rotation/scale would double it). Never decode more
        // than ~24 MP or an 8192px long edge into RAM.
        while ((srcWidth / sample).toLong() * (srcHeight / sample).toLong() > MAX_DECODE_PIXELS ||
            longEdge / sample > MAX_SAFE_DECODE_LONG_EDGE_PX
        ) {
            sample *= 2
        }
        return sample
    }

    private fun computeVerificationSampleSize(width: Int, height: Int): Int {
        // Full decode when within the safe cap; otherwise subsample to at
        // most ~6 MP so verification still reads the entire scan stream
        // without risking OOM on huge images.
        var sample = 1
        while ((width / sample).toLong() * (height / sample).toLong() > MAX_VERIFY_PIXELS ||
            max(width, height) / sample > MAX_SAFE_DECODE_LONG_EDGE_PX
        ) {
            sample *= 2
        }
        return sample
    }

    private data class ExifSnapshot(
        val orientation: Int = ExifInterface.ORIENTATION_NORMAL,
        val attributes: Map<String, String> = emptyMap()
    )

    private fun readExifSnapshot(uri: Uri, copyAllAttributes: Boolean): ExifSnapshot {
        return runCatching {
            val exif = if (uri.scheme == "file" && uri.path != null) {
                ExifInterface(requireNotNull(uri.path))
            } else {
                openUriStream(uri).use { stream -> ExifInterface(stream) }
            }
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            val copied = if (copyAllAttributes) {
                buildMap {
                    for (tag in PRESERVED_EXIF_TAGS) {
                        val value = exif.getAttribute(tag)
                        if (!value.isNullOrEmpty()) {
                            put(tag, value)
                        }
                    }
                }
            } else {
                emptyMap()
            }
            ExifSnapshot(orientation = orientation, attributes = copied)
        }.getOrDefault(ExifSnapshot())
    }

    private fun writeExifSnapshot(
        targetFile: File,
        snapshot: ExifSnapshot,
        width: Int,
        height: Int
    ) {
        runCatching {
            val outExif = ExifInterface(targetFile)
            for ((tag, value) in snapshot.attributes) {
                outExif.setAttribute(tag, value)
            }
            // Orientation is already baked into the pixels; writing the old
            // value back would make viewers rotate the image a second time.
            outExif.setAttribute(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL.toString()
            )
            outExif.setAttribute(ExifInterface.TAG_IMAGE_WIDTH, width.toString())
            outExif.setAttribute(ExifInterface.TAG_IMAGE_LENGTH, height.toString())
            outExif.saveAttributes()
        }
    }

    private fun applyExifOrientationToBitmap(source: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            // 5 (TRANSPOSE) and 7 (TRANSVERSE) were swapped: with
            // preScale(-1,1) applied first, transpose (x,y)->(y,x) needs a
            // 270° rotation and transverse (x,y)->(-y,-x) needs 90°.
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            else -> return source
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun replaceExtension(name: String, newExt: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) + newExt else name + newExt
    }

    private fun obtainDecodeScratchBuffer(): ByteArray {
        return decodeScratchPool.get() ?: ByteArray(DECODE_SCRATCH_BYTES).also {
            decodeScratchPool.set(it)
        }
    }

    private companion object {
        const val MAX_SAFE_DECODE_LONG_EDGE_PX = 8192
        const val MAX_DECODE_PIXELS = 24_000_000L // ~24 MP ≈ 96 MB ARGB_8888 worst case
        const val MAX_VERIFY_PIXELS = 6_000_000L // RGB_565 verify decode ≈ 12 MB
        const val DECODE_SCRATCH_BYTES = 64 * 1024
        val decodeScratchPool = ThreadLocal<ByteArray>()
        val ALPHA_CAPABLE_MIMES = setOf(
            "image/heic", "image/heif", "image/avif",
            "image/bmp", "image/x-ms-bmp", "image/tiff"
        )
        // P2-89: MIME types that already identify the image format, making
        // the file-name extension irrelevant for plan selection.
        val KNOWN_IMAGE_MIMES = setOf(
            "image/jpeg", "image/jpg", "image/png", "image/webp", "image/gif"
        ) + ALPHA_CAPABLE_MIMES
        val ALPHA_CAPABLE_EXTENSIONS = listOf(
            ".heic", ".heif", ".avif", ".bmp", ".tif", ".tiff"
        )
        val PRESERVED_EXIF_TAGS = listOf(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_OFFSET_TIME,
            ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            ExifInterface.TAG_WHITE_BALANCE,
            ExifInterface.TAG_FLASH,
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE,
            ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_TIMESTAMP,
            ExifInterface.TAG_GPS_DATESTAMP,
            ExifInterface.TAG_COLOR_SPACE
        )
    }
}
