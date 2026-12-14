package com.yasin.mycompress.engine.video

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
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
    val bytesWritten: Long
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
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 1920
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 1080
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(1L) ?: 10_000L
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
                else -> 8_000_000
            }

            val swapped = rotation == 90 || rotation == 270
            ProbedVideoInfo(
                displayWidth = if (swapped) rawH else rawW,
                displayHeight = if (swapped) rawW else rawH,
                durationMillis = durationMs,
                sourceBitrateBps = computedBitrate
            )
        } catch (_: Exception) {
            ProbedVideoInfo(1920, 1080, 10_000L, 12_000_000)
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

        if (options.preferHevcHardware) {
            val hevcAttempt = runCatching {
                runMedia3Export(
                    sourceUri = sourceUri,
                    tempOutputFile = tempOutputFile,
                    videoMimeType = MimeTypes.VIDEO_H265,
                    targetHeightPx = if (targetH < probed.displayHeight) targetH else null,
                    targetBitrateBps = hevcBitrateBps,
                    removeAudio = options.removeVideoAudio,
                    onProgressPercent = onProgressPercent
                )
            }
            if (hevcAttempt.isSuccess && tempOutputFile.exists() && tempOutputFile.length() > 256L) {
                val suffix = if (options.removeVideoAudio) " (Muted)" else ""
                return VideoEncodeResult(
                    engineLabel = "Media3 HW H.265$suffix",
                    width = targetW,
                    height = targetH,
                    bytesWritten = tempOutputFile.length()
                )
            }
            if (hevcAttempt.exceptionOrNull() is CancellationException) {
                tempOutputFile.delete()
                throw hevcAttempt.exceptionOrNull()!!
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
        runMedia3Export(
            sourceUri = sourceUri,
            tempOutputFile = tempOutputFile,
            videoMimeType = MimeTypes.VIDEO_H264,
            targetHeightPx = if (targetH < probed.displayHeight) targetH else null,
            targetBitrateBps = avcBitrateBps,
            removeAudio = options.removeVideoAudio,
            onProgressPercent = onProgressPercent
        )

        val suffix = if (options.removeVideoAudio) " (Muted)" else ""
        return VideoEncodeResult(
            engineLabel = "Media3 HW H.264$suffix",
            width = targetW,
            height = targetH,
            bytesWritten = tempOutputFile.length()
        )
    }

    /**
     * Mandatory video verification: checks MP4 ftyp box header, positive duration & dimensions,
     * and decodes an actual sync frame via MediaMetadataRetriever before any original is touched.
     */
    fun verifyEncodedVideo(encodedFile: File): Boolean {
        if (!encodedFile.exists() || encodedFile.length() < 256L) return false
        if (!hasValidMp4Header(encodedFile)) return false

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

            val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return false
            val validFrame = frame.width > 0 && frame.height > 0
            frame.recycle()
            validFrame
        } catch (_: Exception) {
            false
        } finally {
            runCatching { retriever.release() }
        }
    }

    private suspend fun runMedia3Export(
        sourceUri: Uri,
        tempOutputFile: File,
        videoMimeType: String,
        targetHeightPx: Int?,
        targetBitrateBps: Int,
        removeAudio: Boolean,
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
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
        suspendCancellableCoroutine<ExportResult> { cont ->
            var progressJob: kotlinx.coroutines.Job? = null
            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    progressJob?.cancel()
                    onProgressPercent?.invoke(94)
                    if (cont.isActive) cont.resume(exportResult)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    progressJob?.cancel()
                    if (cont.isActive) cont.resumeWithException(exportException)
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
                                onProgressPercent(mapped)
                            }
                        }
                        delay(100L)
                    }
                }
            }

            cont.invokeOnCancellation {
                progressJob?.cancel()
                runCatching { transformer.cancel() }
                runCatching { tempOutputFile.delete() }
            }
        }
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
        // Reserve audio stream budget (~64–96 kbps) unless audio is stripped so total MP4 stays under source bitrate
        val audioReserveBps = if (options.removeVideoAudio) {
            0
        } else {
            minOf(96_000, probed.sourceBitrateBps / 4)
        }
        val sourceVideoBudgetBps = (probed.sourceBitrateBps - audioReserveBps).coerceAtLeast(64_000)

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

    private fun makeEven(px: Int): Int {
        val clamped = px.coerceAtLeast(144)
        return if (clamped % 2 == 0) clamped else clamped + 1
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

    private fun setRetrieverSource(retriever: MediaMetadataRetriever, uri: Uri) {
        if (uri.scheme == "file") {
            retriever.setDataSource(requireNotNull(uri.path))
        } else {
            retriever.setDataSource(context, uri)
        }
    }
}
