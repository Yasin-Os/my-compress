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
        val probed = probeVideo(sourceUri, sourceSizeBytes)
        val (targetW, targetH) = computeTargetDimensions(
            srcW = probed.displayWidth,
            srcH = probed.displayHeight,
            maxResolution = options.maxResolution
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
                    onProgressPercent = onProgressPercent
                )
            }
            if (hevcAttempt.isSuccess && tempOutputFile.exists() && tempOutputFile.length() > 256L) {
                return VideoEncodeResult(
                    engineLabel = "Media3 HW H.265",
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

        // Automatic hardware H.264/AVC fallback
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
            onProgressPercent = onProgressPercent
        )

        return VideoEncodeResult(
            engineLabel = "Media3 HW H.264",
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
            .setEffects(Effects(emptyList(), videoEffects))
            .build()

        suspendCancellableCoroutine<ExportResult> { cont ->
            var progressJob: kotlinx.coroutines.Job? = null
            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    progressJob?.cancel()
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

            val transformer = Transformer.Builder(context)
                .setVideoMimeType(videoMimeType)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(encoderFactory)
                .addListener(listener)
                .build()

            transformer.start(editedItem, tempOutputFile.absolutePath)

            if (onProgressPercent != null) {
                progressJob = launch {
                    val holder = ProgressHolder()
                    while (isActive && cont.isActive) {
                        val state = transformer.getProgress(holder)
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            onProgressPercent(holder.progress.coerceIn(0, 99))
                        }
                        delay(250L)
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
        // Reserve audio stream budget (~64–96 kbps) so total MP4 (video + AAC audio) stays under source bitrate
        val audioReserveBps = minOf(96_000, probed.sourceBitrateBps / 4)
        val sourceVideoBudgetBps = (probed.sourceBitrateBps - audioReserveBps).coerceAtLeast(64_000)

        options.customVideoBitrateKbps?.let { kbps ->
            val requested = kbps.coerceIn(150, 50_000) * 1000
            // Even with a custom preset chip, never exceed source video budget
            return minOf(requested, (sourceVideoBudgetBps * 0.92).toInt().coerceAtLeast(64_000))
        }

        val q = options.quality.coerceIn(10, 100)
        val pixelsRatio = (targetW.toDouble() * targetH.toDouble()) / (1920.0 * 1080.0)
        val base1080pHevcBps = when {
            q >= 93 -> 8_500_000
            q >= 86 -> 5_600_000
            q >= 78 -> 4_000_000
            q >= 65 -> 2_200_000
            else -> (1_000_000 + (q * 18_000))
        }
        val codecMultiplier = if (isHevc) 1.0 else 1.25
        val resolutionScaled = (base1080pHevcBps * pixelsRatio.coerceIn(0.10, 4.2) * codecMultiplier).toInt()

        // Strictly cap Auto bitrate below source video budget so small already-compressed videos never bloat
        val maxFractionOfSource = when {
            q >= 93 -> 0.80
            q >= 86 -> 0.64
            q >= 78 -> 0.50
            else -> 0.36
        }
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
