package com.yasin.mycompress.engine.video

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.yasin.mycompress.ui.contract.CompressJobOptions
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.contract.VideoQualityPreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.roundToInt

data class ProbedVideoInfo(
    val displayWidth: Int,
    val displayHeight: Int,
    val durationMillis: Long,
    val sourceBitrateBps: Int
)

data class VideoEncodeResult(
    val engineLabel: String,
    val width: Int,
    val height: Int,
    val bytesWritten: Long,
    /** Source duration, so output verification can detect a truncated encode. */
    val durationMillis: Long = 0L
)

/**
 * Hardware-accelerated on-device Video Compression Engine built on AndroidX Media3 Transformer.
 * - Targets hardware H.265/HEVC (`video/hevc`) first for 45–75% space savings.
 * - Automatically falls back to hardware H.264/AVC (`video/avc`) if HEVC hardware encode fails.
 * - Supports any-to-any quality/bitrate and 4K → 1080p / 720p / 480p GPU downscaling while
 *   preserving exact portrait or landscape aspect ratio.
 */
class VideoCompressionEngine(
    private val context: Context
) {

    fun probeVideo(sourceUri: Uri, fallbackSizeBytes: Long): ProbedVideoInfo {
        val retriever = MediaMetadataRetriever()
        return try {
            setRetrieverSource(retriever, sourceUri)
            // Never invent 1920x1080: fabricated dimensions upscale small
            // videos and produce a wrong bitrate budget. Fall back to the
            // extractor's track format, then fail (original kept).
            var rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            var rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            var durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            if (rawW <= 0 || rawH <= 0 || durationMs <= 0L) {
                val track = probeVideoTrackFormat(sourceUri)
                if (rawW <= 0) rawW = track?.first ?: 0
                if (rawH <= 0) rawH = track?.second ?: 0
                if (durationMs <= 0L) durationMs = track?.third ?: 0L
            }
            require(rawW > 0 && rawH > 0) {
                "Could not determine source video dimensions"
            }
            require(durationMs > 0L) {
                "Could not determine source video duration"
            }
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val metaBitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toIntOrNull()
            val fileDerivedBps = if (fallbackSizeBytes > 0L && durationMs > 0L) {
                ((fallbackSizeBytes * 8L * 1000L) / durationMs)
                    .coerceIn(40_000L, 120_000_000L)
                    .toInt()
            } else {
                null
            }

            val computedBitrate = when {
                metaBitrate != null && metaBitrate > 30_000 && fileDerivedBps != null ->
                    minOf(metaBitrate, fileDerivedBps)
                fileDerivedBps != null -> fileDerivedBps
                metaBitrate != null && metaBitrate > 30_000 -> metaBitrate
                else -> throw IllegalStateException(
                    "Could not determine source video bitrate"
                )
            }

            val swapped = rotation == 90 || rotation == 270
            ProbedVideoInfo(
                displayWidth = if (swapped) rawH else rawW,
                displayHeight = if (swapped) rawW else rawH,
                durationMillis = durationMs,
                sourceBitrateBps = computedBitrate
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun normalizeOutputFileName(originalName: String): String {
        val dot = originalName.lastIndexOf('.')
        val stem = if (dot > 0) originalName.substring(0, dot) else originalName
        return "$stem.mp4"
    }

    suspend fun compressToTempFile(
        sourceUri: Uri,
        sourceSizeBytes: Long,
        options: CompressJobOptions,
        tempOutputFile: File,
        onProgressPercent: ((Int) -> Unit)? = null
    ): VideoEncodeResult {
        onProgressPercent?.invoke(4)
        val probed = probeVideo(sourceUri, sourceSizeBytes)
        val (targetW, targetH) = computeTargetDimensions(
            srcW = probed.displayWidth,
            srcH = probed.displayHeight,
            maxResolution = options.videoMaxResolution
        )
        val hevcBitrateBps = computeTargetVideoBitrateBps(
            probed = probed,
            targetW = targetW,
            targetH = targetH,
            options = options,
            isHevc = true
        )

        val audioReserve = audioReserveBps(probed, options.removeVideoAudio)
        if (options.preferHevcHardware) {
            val hevcAttempt = encodeWithBudgetRetry(
                sourceUri = sourceUri,
                tempOutputFile = tempOutputFile,
                videoMimeType = MimeTypes.VIDEO_H265,
                targetHeightPx = if (targetH < probed.displayHeight) targetH else null,
                initialVideoBitrateBps = hevcBitrateBps,
                audioReserveBps = audioReserve,
                removeAudio = options.removeVideoAudio,
                sourceSizeBytes = sourceSizeBytes,
                durationMillis = probed.durationMillis,
                timeoutMs = encodeTimeoutMs(probed.durationMillis),
                onProgressPercent = onProgressPercent
            )
            // P1-29/P1-37: cancellation (batch cancel, watchdog, or a
            // pause-cancel) must propagate immediately — never fall through
            // to the AVC encode or report a cancelled encode as usable.
            if (hevcAttempt.exceptionOrNull() is CancellationException) {
                tempOutputFile.delete()
                throw hevcAttempt.exceptionOrNull()!!
            }
            // A "successful" HEVC export can still be corrupt or larger than
            // the source; only accept it after the same verification the
            // caller runs, otherwise fall through to the AVC encode below
            // instead of reporting success with a useless output.
            val hevcUsable = hevcAttempt.isSuccess &&
                tempOutputFile.exists() && tempOutputFile.length() > 256L &&
                (sourceSizeBytes <= 0L || tempOutputFile.length() < sourceSizeBytes) &&
                verifyEncodedVideo(tempOutputFile, probed.durationMillis)
            if (hevcUsable) {
                val suffix = if (options.removeVideoAudio) " (Muted)" else ""
                return VideoEncodeResult(
                    engineLabel = "Media3 HW H.265$suffix",
                    width = targetW,
                    height = targetH,
                    bytesWritten = tempOutputFile.length(),
                    durationMillis = probed.durationMillis
                )
            }
        }

        // Direct H.264/AVC selection or automatic fallback when HEVC hardware encode is unavailable
        tempOutputFile.delete()
        val avcBitrateBps = computeTargetVideoBitrateBps(
            probed = probed,
            targetW = targetW,
            targetH = targetH,
            options = options,
            isHevc = false
        )
        encodeWithBudgetRetry(
            sourceUri = sourceUri,
            tempOutputFile = tempOutputFile,
            videoMimeType = MimeTypes.VIDEO_H264,
            targetHeightPx = if (targetH < probed.displayHeight) targetH else null,
            initialVideoBitrateBps = avcBitrateBps,
            audioReserveBps = audioReserve,
            removeAudio = options.removeVideoAudio,
            sourceSizeBytes = sourceSizeBytes,
            durationMillis = probed.durationMillis,
            timeoutMs = encodeTimeoutMs(probed.durationMillis),
            onProgressPercent = onProgressPercent
        ).getOrThrow()

        val suffix = if (options.removeVideoAudio) " (Muted)" else ""
        return VideoEncodeResult(
            engineLabel = "Media3 HW H.264$suffix",
            width = targetW,
            height = targetH,
            bytesWritten = tempOutputFile.length(),
            durationMillis = probed.durationMillis
        )
    }

    /**
     * Mandatory video verification before any original is touched: MP4 ftyp
     * header, a real video track (MediaExtractor) with positive dimensions
     * and track duration, container duration matching the source duration
     * (when known — catches a truncated encode), and decodable sync frames
     * at BOTH the start and near the end of the file.
     */
    fun verifyEncodedVideo(encodedFile: File, expectedDurationMs: Long = 0L): Boolean {
        if (!encodedFile.exists() || encodedFile.length() < 256L) return false
        if (!hasValidMp4Header(encodedFile)) return false
        if (!hasValidVideoTrack(encodedFile)) return false

        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(encodedFile.absolutePath)
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L

            if (hasVideo != "yes" || width <= 0 || height <= 0 || durationMs <= 0L) {
                return false
            }
            if (expectedDurationMs > 0L) {
                val toleranceMs = maxOf(2_000L, expectedDurationMs / 6L)
                if (kotlin.math.abs(durationMs - expectedDurationMs) > toleranceMs) {
                    return false
                }
            }

            val firstFrame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return false
            val firstValid = firstFrame.width > 0 && firstFrame.height > 0
            firstFrame.recycle()
            if (!firstValid) return false

            // A head-only check passes truncated files; require a decodable
            // frame near the end too (skipped only for very short clips).
            if (durationMs >= 1_000L) {
                val endUs = (durationMs * 950L).coerceAtLeast(0L) // 95% point, in µs
                val endFrame = retriever.getFrameAtTime(
                    endUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                ) ?: return false
                val endValid = endFrame.width > 0 && endFrame.height > 0
                endFrame.recycle()
                if (!endValid) return false
            }
            true
        } catch (_: Exception) {
            false
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** At least one video track with a sane format and positive track duration. */
    private fun hasValidVideoTrack(encodedFile: File): Boolean {
        val extractor = android.media.MediaExtractor()
        return try {
            extractor.setDataSource(encodedFile.absolutePath)
            var foundVideoTrack = false
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(android.media.MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("video/")) continue
                val trackWidth = runCatching {
                    format.getInteger(android.media.MediaFormat.KEY_WIDTH)
                }.getOrDefault(0)
                val trackHeight = runCatching {
                    format.getInteger(android.media.MediaFormat.KEY_HEIGHT)
                }.getOrDefault(0)
                val trackDurationUs = runCatching {
                    format.getLong(android.media.MediaFormat.KEY_DURATION)
                }.getOrDefault(0L)
                if (trackWidth > 0 && trackHeight > 0 && trackDurationUs > 0L) {
                    foundVideoTrack = true
                }
            }
            foundVideoTrack
        } catch (_: Exception) {
            false
        } finally {
            runCatching { extractor.release() }
        }
    }

    /**
     * Overall encode budget: hardware encode is normally faster than
     * realtime, so 4x the clip duration (min 3 min, max 2 h) only fires on a
     * genuinely hung encoder instead of spinning forever.
     */
    private fun encodeTimeoutMs(durationMillis: Long): Long =
        (durationMillis.coerceAtLeast(0L) * 4L).coerceIn(180_000L, 7_200_000L)

    /**
     * One encode, plus a single lower-bitrate retry when the result busts
     * its size budget. This Media3 version has no audio-encoder-settings
     * API, so the AAC track encodes at the platform default bitrate and
     * can exceed the [audioReserveBps] the video bitrate was budgeted
     * around, pushing the total file over the planned size (or even over
     * the original). The excess is measured from the actual output and
     * taken out of the video bitrate for the retry. The first encode is
     * kept aside and restored unless the retry is valid and smaller (or
     * the first was invalid), so a failed/worse retry never loses a
     * usable result. Cancellation always propagates.
     */
    // budget retry v3
    private suspend fun encodeWithBudgetRetry(
        sourceUri: Uri,
        tempOutputFile: File,
        videoMimeType: String,
        targetHeightPx: Int?,
        initialVideoBitrateBps: Int,
        audioReserveBps: Int,
        removeAudio: Boolean,
        sourceSizeBytes: Long,
        durationMillis: Long,
        timeoutMs: Long,
        onProgressPercent: ((Int) -> Unit)?
    ): Result<androidx.media3.transformer.ExportResult> {
        tempOutputFile.delete()
        val first = runCatching {
            runMedia3Export(
                sourceUri = sourceUri,
                tempOutputFile = tempOutputFile,
                videoMimeType = videoMimeType,
                targetHeightPx = targetHeightPx,
                targetBitrateBps = initialVideoBitrateBps,
                removeAudio = removeAudio,
                timeoutMs = timeoutMs,
                onProgressPercent = onProgressPercent
            )
        }
        if (first.exceptionOrNull() is CancellationException) {
            tempOutputFile.delete()
            throw first.exceptionOrNull()!!
        }
        if (first.isFailure) return first

        val firstBytes = tempOutputFile.length()
        if (firstBytes <= 256L || durationMillis <= 0L) return first
        val plannedBytes = (initialVideoBitrateBps.toLong() + audioReserveBps.toLong()) *
            durationMillis / 8_000L
        // 12% (min 64 KB) of container/encoder variance is not an overrun.
        val budgetBytes = maxOf(plannedBytes * 112L / 100L, plannedBytes + 65_536L)
        val overBudget = firstBytes > budgetBytes ||
            (sourceSizeBytes > 0L && firstBytes >= sourceSizeBytes)
        if (!overBudget) return first

        val excessBps = (firstBytes - plannedBytes) * 8_000L / durationMillis
        val retryBitrateBps = if (excessBps > 0L) {
            // Remove the measured overrun from the video track, with at
            // least a 5% cut so the retry is meaningfully smaller.
            minOf(
                initialVideoBitrateBps.toLong() - excessBps,
                initialVideoBitrateBps.toLong() * 95L / 100L
            )
        } else {
            // Planned size itself was at/over the original: cut 15%.
            initialVideoBitrateBps.toLong() * 85L / 100L
        }.coerceAtLeast(64_000L)
        if (retryBitrateBps >= initialVideoBitrateBps.toLong()) return first

        val backupFile = File(tempOutputFile.parentFile, tempOutputFile.name + ".pre-retry")
        backupFile.delete()
        if (!tempOutputFile.renameTo(backupFile)) return first

        val retry = runCatching {
            runMedia3Export(
                sourceUri = sourceUri,
                tempOutputFile = tempOutputFile,
                videoMimeType = videoMimeType,
                targetHeightPx = targetHeightPx,
                targetBitrateBps = retryBitrateBps.toInt(),
                removeAudio = removeAudio,
                timeoutMs = timeoutMs,
                onProgressPercent = onProgressPercent
            )
        }
        if (retry.exceptionOrNull() is CancellationException) {
            backupFile.delete()
            tempOutputFile.delete()
            throw retry.exceptionOrNull()!!
        }
        val retryBytes = if (retry.isSuccess) tempOutputFile.length() else 0L
        val retryValid = retry.isSuccess && retryBytes > 256L &&
            verifyEncodedVideo(tempOutputFile, durationMillis)
        val keepRetry = retryValid &&
            (retryBytes < firstBytes || !verifyEncodedVideo(backupFile, durationMillis))
        if (keepRetry) {
            backupFile.delete()
        } else {
            tempOutputFile.delete()
            if (!backupFile.renameTo(tempOutputFile)) {
                runCatching { backupFile.copyTo(tempOutputFile, overwrite = true) }
                backupFile.delete()
            }
        }
        // Success either way: the temp file now holds the better encode.
        return first
    }

    private suspend fun runMedia3Export(
        sourceUri: Uri,
        tempOutputFile: File,
        videoMimeType: String,
        targetHeightPx: Int?,
        targetBitrateBps: Int,
        removeAudio: Boolean,
        timeoutMs: Long,
        onProgressPercent: ((Int) -> Unit)?
    ) = withContext(Dispatchers.Main) {
        val videoSettings = VideoEncoderSettings.Builder()
            .setBitrate(targetBitrateBps)
            .build()

        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(videoSettings)
            .setEnableFallback(true)
            .build()

        val videoEffects = buildList<Effect> {
            if (targetHeightPx != null && targetHeightPx > 0) {
                add(Presentation.createForHeight(targetHeightPx))
            }
        }

        val editedItem = EditedMediaItem.Builder(MediaItem.fromUri(sourceUri))
            .setRemoveAudio(removeAudio)
            .setEffects(Effects(emptyList(), videoEffects))
            .build()

        // Media3 Transformer needs a Looper thread; auto-scan runs on IO
        // and would hang forever without callbacks. Always run on Main.
        // withTimeout bounds a hung encoder: on expiry the coroutine is
        // cancelled, invokeOnCancellation cancels the Transformer and
        // deletes the partial temp file, and the job fails (original kept)
        // instead of spinning forever.
        try {
            kotlinx.coroutines.withTimeout(timeoutMs) {
        suspendCancellableCoroutine<ExportResult> { cont ->
            var progressJob: kotlinx.coroutines.Job? = null
            // Resume exactly once, whichever callback (or cancellation) wins.
            val resumed = java.util.concurrent.atomic.AtomicBoolean(false)
            fun resumeOnce(result: Result<ExportResult>) {
                if (!resumed.compareAndSet(false, true)) return
                if (!cont.isActive) return
                result.fold(
                    onSuccess = { cont.resume(it) },
                    onFailure = { cont.resumeWithException(it) }
                )
            }
            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    progressJob?.cancel()
                    // A throwing progress callback must never block the resume.
                    runCatching { onProgressPercent?.invoke(94) }
                    resumeOnce(Result.success(exportResult))
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    progressJob?.cancel()
                    resumeOnce(Result.failure(exportException))
                }
            }

            val transformerBuilder = Transformer.Builder(context)
                .setVideoMimeType(videoMimeType)
                .setEncoderFactory(encoderFactory)
                .addListener(listener)
            if (!removeAudio) {
                transformerBuilder.setAudioMimeType(MimeTypes.AUDIO_AAC)
            }
            val transformer = transformerBuilder.build()

            transformer.start(editedItem, tempOutputFile.absolutePath)

            if (onProgressPercent != null) {
                progressJob = launch {
                    val holder = ProgressHolder()
                    var lastReported = 4
                    while (isActive && cont.isActive) {
                        val state = transformer.getProgress(holder)
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            val mapped = (4 + (holder.progress.coerceIn(0, 99) * 89) / 99)
                                .coerceIn(lastReported, 93)
                            if (mapped > lastReported) {
                                lastReported = mapped
                                // A throwing progress callback must not kill
                                // this loop or the encode awaiting resume.
                                try {
                                    onProgressPercent(mapped)
                                } catch (c: CancellationException) {
                                    throw c
                                } catch (_: Exception) {
                                    // Progress reporting is best-effort only.
                                }
                            }
                        }
                        delay(100L)
                    }
                }
            }

            cont.invokeOnCancellation {
                progressJob?.cancel()
                // invokeOnCancellation runs on the cancelling thread, but
                // Transformer.cancel() must be called on the looper thread
                // that started it (Main) or it throws and the encode keeps
                // running. Post the cancel (and final delete) to Main.
                Handler(Looper.getMainLooper()).post {
                    runCatching { transformer.cancel() }
                    runCatching { tempOutputFile.delete() }
                }
                runCatching { tempOutputFile.delete() }
            }
        }
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            // Hung encoder: partial output already deleted via
            // invokeOnCancellation. Fail the job (original kept); do not
            // surface as a user cancellation.
            runCatching { tempOutputFile.delete() }
            throw IllegalStateException(
                "Video encode timed out after ${timeoutMs / 1000}s",
                e
            )
        }
    }

    internal fun computeTargetDimensions(
        srcW: Int,
        srcH: Int,
        maxResolution: MaxResolution
    ): Pair<Int, Int> {
        val cap = maxResolution.maxLongEdgePx ?: return makeEven(srcW) to makeEven(srcH)
        val longEdge = max(srcW, srcH)
        if (longEdge <= cap) return makeEven(srcW) to makeEven(srcH)
        val scale = cap.toFloat() / longEdge.toFloat()
        val outW = makeEven((srcW * scale).roundToInt())
        val outH = makeEven((srcH * scale).roundToInt())
        return outW to outH
    }

    internal fun computeTargetVideoBitrateBps(
        probed: ProbedVideoInfo,
        targetW: Int,
        targetH: Int,
        options: CompressJobOptions,
        isHevc: Boolean
    ): Int {
        // Reserve audio stream budget unless audio is stripped so the
        // planned total MP4 stays under the source bitrate. This Media3
        // version cannot cap the AAC encoder itself, so
        // encodeWithBudgetRetry measures the actual output and retries
        // with a lower video bitrate if the audio overran the reserve.
        val audioReserve = audioReserveBps(probed, options.removeVideoAudio)
        val sourceVideoBudgetBps = (probed.sourceBitrateBps - audioReserve).coerceAtLeast(64_000)

        val effectiveCustomKbps = options.customVideoBitrateKbps
            ?: if (options.videoPreset == VideoQualityPreset.CUSTOM) {
                VideoQualityPreset.CUSTOM.base1080pHevcKbps
            } else {
                null
            }
        if (effectiveCustomKbps != null && effectiveCustomKbps > 0) {
            val codecScale = if (isHevc) 1.0 else 1.18
            val requested = (effectiveCustomKbps.coerceIn(150, 50_000) * 1000.0 * codecScale).toInt()
            // Even with a custom bitrate slider, never exceed source video budget
            return minOf(requested, (sourceVideoBudgetBps * 0.92).toInt().coerceAtLeast(64_000))
        }

        val activePreset = if (options.videoPreset == VideoQualityPreset.BALANCED &&
            options.preset != QualityPreset.BALANCED &&
            options.preset != QualityPreset.CUSTOM
        ) {
            // Respect photo-preset-only callers when videoPreset was left at its default
            when (options.preset) {
                QualityPreset.ORIGINAL -> VideoQualityPreset.ORIGINAL
                QualityPreset.HIGH -> VideoQualityPreset.HIGH
                QualityPreset.SMALL -> VideoQualityPreset.SMALL
                else -> VideoQualityPreset.BALANCED
            }
        } else {
            options.videoPreset
        }

        val pixelsRatio = (targetW.toDouble() * targetH.toDouble()) / (1920.0 * 1080.0)
        val base1080pHevcBps = activePreset.base1080pHevcKbps * 1000
        val codecMultiplier = if (isHevc) 1.0 else 1.25
        val resolutionScaled = (base1080pHevcBps * pixelsRatio.coerceIn(0.10, 4.2) * codecMultiplier).toInt()

        // Strictly cap Auto bitrate below source video budget so small already-compressed videos never bloat
        val maxFractionOfSource = activePreset.maxSourceFraction.toDouble()
        val sourceCapped = (sourceVideoBudgetBps * maxFractionOfSource).toInt().coerceAtLeast(64_000)
        return minOf(resolutionScaled, sourceCapped).coerceIn(64_000, 45_000_000)
    }

    /** Audio budget reserved for the AAC track in the planned total size. */
    private fun audioReserveBps(probed: ProbedVideoInfo, removeAudio: Boolean): Int =
        if (removeAudio) 0 else minOf(96_000, probed.sourceBitrateBps / 4)
            .coerceAtLeast(16_000)

    private fun makeEven(px: Int): Int {
        // Round DOWN to even: the old 144px floor upscaled (and distorted)
        // small videos, e.g. 128x96 became 144x144.
        val clamped = px.coerceAtLeast(2)
        return if (clamped % 2 == 0) clamped else clamped - 1
    }

    private fun hasValidMp4Header(file: File): Boolean {
        val header = ByteArray(12)
        val read = runCatching {
            FileInputStream(file).use { it.read(header) }
        }.getOrDefault(-1)
        if (read < 8) return false
        // ISO Base Media File Format: bytes 4..7 == "ftyp" (or "moov"/"mdat"/"free")
        val boxType = String(header, 4, 4, Charsets.US_ASCII)
        return boxType == "ftyp" || boxType == "moov" || boxType == "free"
    }

    /** (width, height, durationMs) from the first video track, or null. */
    private fun probeVideoTrackFormat(uri: Uri): Triple<Int, Int, Long>? {
        val extractor = android.media.MediaExtractor()
        return try {
            if (uri.scheme == "file") {
                extractor.setDataSource(requireNotNull(uri.path))
            } else {
                extractor.setDataSource(context, uri, null)
            }
            var result: Triple<Int, Int, Long>? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(android.media.MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("video/")) continue
                val w = runCatching {
                    format.getInteger(android.media.MediaFormat.KEY_WIDTH)
                }.getOrDefault(0)
                val h = runCatching {
                    format.getInteger(android.media.MediaFormat.KEY_HEIGHT)
                }.getOrDefault(0)
                val durationMs = runCatching {
                    format.getLong(android.media.MediaFormat.KEY_DURATION) / 1000L
                }.getOrDefault(0L)
                if (w > 0 && h > 0) {
                    result = Triple(w, h, durationMs)
                    break
                }
            }
            result
        } catch (_: Exception) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun setRetrieverSource(retriever: MediaMetadataRetriever, uri: Uri) {
        if (uri.scheme == "file") {
            retriever.setDataSource(requireNotNull(uri.path))
        } else {
            retriever.setDataSource(context, uri)
        }
    }
}
