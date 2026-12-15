package com.yasin.mycompress.ui.contract

import android.content.IntentSender
import android.net.Uri
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.Flow
import java.io.File
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * App-wide light / dark / system theme mode persisted in DataStore.
 */
enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

/**
 * Accent color mode persisted in DataStore (retained for seamless migration & backup compatibility;
 * v0.6+ UI exposes a single unified custom accent picker).
 */
enum class AccentPalette(val label: String, val swatchHex: Long) {
    EMERALD("Emerald", 0xFF0D8A7E),
    OCEAN("Ocean", 0xFF0061A4),
    VIOLET("Violet", 0xFF6750A4),
    AMBER("Amber", 0xFF8B5000),
    ROSE("Rose", 0xFF9C4146),
    DYNAMIC("Wallpaper", 0xFF3B6939),
    CUSTOM("Custom", 0xFF0D8A7E)
}

/**
 * Target quality presets for photo compression.
 */
enum class QualityPreset(
    val label: String,
    val defaultQuality: Int,
    val shortHint: String
) {
    ORIGINAL("Original", 95, "95% · Near-original"),
    HIGH("High", 88, "88% · Sharp detail"),
    BALANCED("Balanced", 82, "82% · Recommended"),
    SMALL("Small", 68, "68% · Max space saved"),
    CUSTOM("Custom", 82, "Custom %")
}

/**
 * Target quality & bitrate presets for hardware video compression.
 */
enum class VideoQualityPreset(
    val label: String,
    val base1080pHevcKbps: Int,
    val maxSourceFraction: Float,
    val shortHint: String
) {
    ORIGINAL("Original", 8_500, 0.80f, "Near-original clarity"),
    HIGH("High", 5_600, 0.64f, "Sharp detail"),
    BALANCED("Balanced", 4_000, 0.50f, "Recommended"),
    SMALL("Small", 2_000, 0.36f, "Max space saved"),
    TURBO("Turbo", 1_600, 0.28f, "720p · fastest"),
    CUSTOM("Custom", 4_000, 0.92f, "Custom bitrate")
}

/**
 * Hardware video encoder codec preference.
 */
enum class VideoCodec(
    val label: String,
    val shortHint: String,
    val preferHevc: Boolean
) {
    HEVC_H265("H.265", "≈40% smaller · modern HW", true),
    AVC_H264("H.264", "Universal compatibility", false);

    companion object {
        fun fromPreferHevc(preferHevc: Boolean): VideoCodec =
            if (preferHevc) HEVC_H265 else AVC_H264
    }
}

/**
 * Target maximum long-edge resolution for photo and video downscaling (4K fully supported).
 */
enum class MaxResolution(
    val label: String,
    val shortLabel: String,
    val maxLongEdgePx: Int?
) {
    ORIGINAL("Original", "Orig", null),
    UHD_4K("4K", "4K", 3840),
    FHD_1080P("1080p", "1080p", 1920),
    HD_720P("720p", "720p", 1280),
    SD_480P("480p", "480p", 854)
}

/**
 * The ONE custom video bitrate range (P2-81). This is the slider range the
 * Compress/Settings screens expose; persistence, import and the effective
 * value must clamp to exactly this, never a wider/narrower range.
 */
object CustomVideoBitrate {
    const val MIN_KBPS = 500
    const val MAX_KBPS = 16_000
    fun clamp(kbps: Int): Int = kbps.coerceIn(MIN_KBPS, MAX_KBPS)
}

/**
 * Bidirectional auto-link between Photo Quality % / Video Bitrate (kbps) sliders
 * and the compact 5-choice Resolution row (Orig / 4K / 1080p / 720p / 480p).
 * Every resolution's linked slider target sits strictly inside its own slider band.
 */
object QualityResolutionLink {

    fun qualityForResolution(resolution: MaxResolution): Int = when (resolution) {
        MaxResolution.ORIGINAL -> 92
        MaxResolution.UHD_4K -> 84
        MaxResolution.FHD_1080P -> 76
        MaxResolution.HD_720P -> 66
        MaxResolution.SD_480P -> 52
    }

    fun resolutionForPhotoQuality(quality: Int): MaxResolution {
        val q = quality.coerceIn(10, 100)
        return when {
            q >= 88 -> MaxResolution.ORIGINAL
            q >= 80 -> MaxResolution.UHD_4K
            q >= 71 -> MaxResolution.FHD_1080P
            q >= 60 -> MaxResolution.HD_720P
            else -> MaxResolution.SD_480P
        }
    }

    fun photoTierLabel(quality: Int): String = when {
        quality >= 88 -> "Near-original"
        quality >= 80 -> "High detail"
        quality >= 71 -> "Balanced"
        quality >= 60 -> "Compact"
        else -> "Max savings"
    }

    fun videoBitrateKbpsForResolution(resolution: MaxResolution): Int = when (resolution) {
        MaxResolution.ORIGINAL -> 8_500
        MaxResolution.UHD_4K -> 6_000
        MaxResolution.FHD_1080P -> 4_000
        MaxResolution.HD_720P -> 2_200
        MaxResolution.SD_480P -> 1_200
    }

    fun resolutionForVideoBitrateKbps(bitrateKbps: Int): MaxResolution {
        val kbps = CustomVideoBitrate.clamp(bitrateKbps)
        return when {
            kbps >= 7_200 -> MaxResolution.ORIGINAL
            kbps >= 5_000 -> MaxResolution.UHD_4K
            kbps >= 3_000 -> MaxResolution.FHD_1080P
            kbps >= 1_700 -> MaxResolution.HD_720P
            else -> MaxResolution.SD_480P
        }
    }

    fun videoTierLabel(bitrateKbps: Int): String = when {
        bitrateKbps >= 7_200 -> "Near-original"
        bitrateKbps >= 5_000 -> "High detail"
        bitrateKbps >= 3_000 -> "Balanced"
        bitrateKbps >= 1_700 -> "Compact"
        else -> "Max savings"
    }
}

/**
 * Output container format for lossless general-file compression.
 */
enum class ArchiveFormat(
    val label: String,
    val extension: String
) {
    ZSTD_SINGLE(".zst", ".zst"),
    TAR_ZSTD(".tar.zst", ".tar.zst"),
    ZIP_FALLBACK(".zip", ".zip")
}

/**
 * Auto-created category sub-folders inside the dedicated `Compressed/` destination folder.
 */
enum class OutputCategory(val folderName: String) {
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    ARCHIVES("Archives")
}

/**
 * Safety policy governing original files after temp-file verification and smaller-size check pass.
 */
enum class OriginalsPolicy(
    val title: String,
    val shortLabel: String,
    val shortHint: String
) {
    MOVE_TO_TRASH_7_DAYS(
        title = "7-day Trash (Default)",
        shortLabel = "7-Day Trash",
        shortHint = "Recoverable for 7 days, then auto-cleaned."
    ),
    KEEP_ORIGINAL(
        title = "Keep original",
        shortLabel = "Keep",
        shortHint = "Keeps original and saves smaller copy in Compressed/."
    ),
    DELETE_AFTER_VERIFY(
        title = "Delete after verify",
        shortLabel = "Delete",
        shortHint = "Deletes original after verified smaller output is saved."
    )
}

enum class MediaKind {
    IMAGE,
    VIDEO,
    ARCHIVE_CANDIDATE,
    ALREADY_COMPRESSED
}

enum class FileJobStatus(val label: String) {
    QUEUED("Queued"),
    RUNNING("Compressing"),
    DONE("Saved"),

    /**
     * P1-25: verified smaller output was committed, but the original could
     * not be deleted and no consent flow exists for it, so a duplicate
     * remains and NO space was actually saved yet. Kept distinct from DONE
     * (must not count as saved) and from FAILED/SKIPPED (auto-scan must not
     * retry it and pile up more duplicate outputs).
     */
    DONE_ORIGINAL_KEPT("Saved · Original kept"),
    FAILED("Failed · Kept"),
    SKIPPED("Skipped")
}

enum class BatchRunState {
    IDLE,
    READY,
    RUNNING,
    PAUSED,
    COMPLETED,
    CANCELLED
}

@Immutable
data class CompressJobOptions(
    val preset: QualityPreset = QualityPreset.BALANCED,
    val quality: Int = QualityPreset.BALANCED.defaultQuality,
    val maxResolution: MaxResolution = MaxResolution.ORIGINAL,
    val turboModeEnabled: Boolean = false,
    val convertPngToWebp: Boolean = false,
    val keepExif: Boolean = true,
    /** Optional max target photo size in KB (e.g. 200, 500, 1024, 2048); null = off. */
    val targetPhotoSizeKb: Int? = null,
    val videoPreset: VideoQualityPreset = VideoQualityPreset.BALANCED,
    val customVideoBitrateKbps: Int? = null,
    val videoMaxResolution: MaxResolution = maxResolution,
    val preferHevcHardware: Boolean = true,
    val removeVideoAudio: Boolean = false,
    val archiveZstdLevel: Int = 3,
    val archiveFormat: ArchiveFormat = ArchiveFormat.ZSTD_SINGLE,
    val skipDuplicates: Boolean = true
) {
    val videoCodec: VideoCodec
        get() = VideoCodec.fromPreferHevc(preferHevcHardware)
}

@Immutable
data class CompressSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val accentPalette: AccentPalette = AccentPalette.EMERALD,
    /** Opaque 32-bit ARGB (0xFFRRGGBB) primary/accent color chosen in the Accent Color Picker. */
    val customPrimaryArgb: Int = DEFAULT_CUSTOM_PRIMARY_ARGB,
    /** Legacy surface tint fields retained for v0.5 backup compatibility; disabled in v0.6 UI. */
    val useCustomSurfaceTint: Boolean = false,
    val customSurfaceTintArgb: Int = DEFAULT_CUSTOM_SURFACE_TINT_ARGB,
    val defaultPreset: QualityPreset = QualityPreset.BALANCED,
    val customQuality: Int = 82,
    val defaultMaxResolution: MaxResolution = MaxResolution.ORIGINAL,
    val turboModeEnabled: Boolean = false,
    val convertPngToWebp: Boolean = false,
    val keepExif: Boolean = true,
    val targetPhotoSizeKb: Int? = null,
    val videoPreset: VideoQualityPreset = VideoQualityPreset.BALANCED,
    val videoCustomBitrateKbps: Int = 4_000,
    val customVideoBitrateKbps: Int? = null,
    val videoMaxResolution: MaxResolution = MaxResolution.ORIGINAL,
    val preferHevcHardware: Boolean = true,
    val removeVideoAudio: Boolean = false,
    val archiveLevel: Int = 3,
    val archiveFormat: ArchiveFormat = ArchiveFormat.ZSTD_SINGLE,
    val originalsPolicy: OriginalsPolicy = OriginalsPolicy.MOVE_TO_TRASH_7_DAYS,
    val notificationsEnabled: Boolean = true,
    val skipDuplicatesByDefault: Boolean = true,
    /** User-chosen SAF base tree URI for `Compressed/Photos|Videos|Archives`; null = `Download/Compressed`. */
    val outputBaseTreeUri: String? = null,
    val outputBaseLabel: String = DEFAULT_COMPRESSED_FOLDER_LABEL,
    val calibratedMozJpegSavingRatioQ82: Float = 0.62f,
    val calibratedTurboSavingRatioQ82: Float = 0.50f,
    val autoChargingOnly: Boolean = false,
    val autoIdleOnly: Boolean = false,
    val checkUpdatesEnabled: Boolean = true,
    val lastUpdateCheckEpochMillis: Long = 0L,
    val dismissedUpdateVersionCode: Int = 0,
    val backgroundTheme: String = "LANDING"
) {
    val effectiveQuality: Int
        get() = if (defaultPreset == QualityPreset.CUSTOM) customQuality else defaultPreset.defaultQuality

    val effectiveAccentArgb: Int
        get() = when (accentPalette) {
            AccentPalette.CUSTOM -> customPrimaryArgb
            AccentPalette.DYNAMIC -> customPrimaryArgb
            else -> accentPalette.swatchHex.toInt()
        }

    val effectiveVideoCustomBitrateKbps: Int?
        // A stale legacy custom bitrate must never override a named preset:
        // it only takes effect while the CUSTOM preset is actually selected.
        get() = if (videoPreset == VideoQualityPreset.CUSTOM) {
            CustomVideoBitrate.clamp(videoCustomBitrateKbps)
        } else {
            null
        }

    val videoCodec: VideoCodec
        get() = VideoCodec.fromPreferHevc(preferHevcHardware)

    fun toJobOptions(): CompressJobOptions = CompressJobOptions(
        preset = defaultPreset,
        quality = effectiveQuality,
        maxResolution = defaultMaxResolution,
        turboModeEnabled = turboModeEnabled,
        convertPngToWebp = convertPngToWebp,
        keepExif = keepExif,
        targetPhotoSizeKb = targetPhotoSizeKb,
        videoPreset = videoPreset,
        customVideoBitrateKbps = effectiveVideoCustomBitrateKbps,
        videoMaxResolution = videoMaxResolution,
        preferHevcHardware = preferHevcHardware,
        removeVideoAudio = removeVideoAudio,
        archiveZstdLevel = archiveLevel,
        archiveFormat = archiveFormat,
        skipDuplicates = skipDuplicatesByDefault
    )

    companion object {
        const val DEFAULT_COMPRESSED_FOLDER_LABEL = "Download/Compressed"
        const val DEFAULT_CUSTOM_PRIMARY_ARGB: Int = 0xFF0D8A7E.toInt()
        const val DEFAULT_CUSTOM_SURFACE_TINT_ARGB: Int = 0xFFF3FAF7.toInt()
        val PHOTO_TARGET_SIZE_CHOICES_KB: List<Pair<String, Int?>> = listOf(
            "Off" to null,
            "200 KB" to 200,
            "500 KB" to 500,
            "1 MB" to 1_024,
            "2 MB" to 2_048
        )
    }
}

/**
 * Sampled on-device photo & video averages used to display accurate per-preset and live-slider
 * savings previews in Settings (cascading: MediaStore recent sample -> active batch -> history -> baseline).
 */
@Immutable
data class MediaSampleStats(
    val samplePhotoBytes: Long = DEFAULT_SAMPLE_PHOTO_BYTES,
    val photoSampleCount: Int = 0,
    val photoSourceLabel: String = "typical photo",
    val sampleVideoBytes: Long = DEFAULT_SAMPLE_VIDEO_BYTES,
    val sampleVideoDurationMillis: Long = DEFAULT_SAMPLE_VIDEO_DURATION_MS,
    val sampleVideoWidth: Int = 1920,
    val sampleVideoHeight: Int = 1080,
    val videoSampleCount: Int = 0,
    val videoSourceLabel: String = "typical 20s clip"
) {
    fun resolvedWith(
        activeFiles: List<CompressFileItem>,
        recentHistory: List<HistoryLogItem>
    ): MediaSampleStats {
        var outPhotoBytes = samplePhotoBytes
        var outPhotoCount = photoSampleCount
        var outPhotoLabel = photoSourceLabel

        if (outPhotoCount <= 0) {
            val batchPhotos = activeFiles.filter { it.kind == MediaKind.IMAGE && it.originalSizeBytes >= 30_000L }
            if (batchPhotos.isNotEmpty()) {
                outPhotoBytes = (batchPhotos.sumOf { it.originalSizeBytes } / batchPhotos.size)
                    .coerceAtLeast(50_000L)
                outPhotoCount = batchPhotos.size
                outPhotoLabel = "selected photos (${batchPhotos.size})"
            } else {
                val histPhotos = recentHistory.filter { it.mediaKind == MediaKind.IMAGE && it.originalBytes >= 30_000L }
                if (histPhotos.isNotEmpty()) {
                    outPhotoBytes = (histPhotos.sumOf { it.originalBytes } / histPhotos.size)
                        .coerceAtLeast(50_000L)
                    outPhotoCount = histPhotos.size
                    outPhotoLabel = "recent batches (${histPhotos.size})"
                }
            }
        }

        var outVideoBytes = sampleVideoBytes
        var outVideoDuration = sampleVideoDurationMillis
        var outVideoCount = videoSampleCount
        var outVideoLabel = videoSourceLabel

        if (outVideoCount <= 0) {
            val batchVideos = activeFiles.filter { it.kind == MediaKind.VIDEO && it.originalSizeBytes >= 150_000L }
            if (batchVideos.isNotEmpty()) {
                outVideoBytes = (batchVideos.sumOf { it.originalSizeBytes } / batchVideos.size)
                    .coerceAtLeast(200_000L)
                val validDurations = batchVideos.mapNotNull { it.durationMillis?.takeIf { d -> d >= 1_000L } }
                outVideoDuration = if (validDurations.isNotEmpty()) {
                    validDurations.sum() / validDurations.size
                } else {
                    ((outVideoBytes * 8L) / 16_000L).coerceIn(3_000L, 600_000L)
                }
                outVideoCount = batchVideos.size
                outVideoLabel = "selected videos (${batchVideos.size})"
            } else {
                val histVideos = recentHistory.filter { it.mediaKind == MediaKind.VIDEO && it.originalBytes >= 150_000L }
                if (histVideos.isNotEmpty()) {
                    outVideoBytes = (histVideos.sumOf { it.originalBytes } / histVideos.size)
                        .coerceAtLeast(200_000L)
                    outVideoDuration = ((outVideoBytes * 8L) / 16_000L).coerceIn(3_000L, 600_000L)
                    outVideoCount = histVideos.size
                    outVideoLabel = "recent batches (${histVideos.size})"
                }
            }
        }

        return copy(
            samplePhotoBytes = outPhotoBytes,
            photoSampleCount = outPhotoCount,
            photoSourceLabel = outPhotoLabel,
            sampleVideoBytes = outVideoBytes,
            sampleVideoDurationMillis = outVideoDuration,
            videoSampleCount = outVideoCount,
            videoSourceLabel = outVideoLabel
        )
    }

    companion object {
        const val DEFAULT_SAMPLE_PHOTO_BYTES: Long = 3_145_728L // ~3.0 MB
        const val DEFAULT_SAMPLE_VIDEO_BYTES: Long = 44_040_192L // ~42.0 MB
        const val DEFAULT_SAMPLE_VIDEO_DURATION_MS: Long = 20_000L // 20s (~17.6 Mbps)
    }
}

@Immutable
data class SingleMediaEstimate(
    val beforeBytes: Long,
    val afterBytes: Long,
    val savedBytes: Long,
    val savedPercent: Int
)

@Immutable
data class StorageOverview(
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L
) {
    val usedBytes: Long
        get() = (totalBytes - freeBytes).coerceAtLeast(0L)

    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

@Immutable
data class SavedTotals(
    val totalSavedBytes: Long = 0L,
    val imageSavedBytes: Long = 0L,
    val videoSavedBytes: Long = 0L,
    val archiveSavedBytes: Long = 0L,
    val totalCompressedFiles: Int = 0,
    val imageCount: Int = 0,
    val videoCount: Int = 0,
    val documentCount: Int = 0
)

@Immutable
data class HistoryLogItem(
    val id: Long,
    val fileName: String,
    val outputUriString: String,
    val mimeType: String,
    val mediaKind: MediaKind,
    val engineUsed: String,
    val originalBytes: Long,
    val compressedBytes: Long,
    val savedBytes: Long,
    val timestampMillis: Long
)

@Immutable
data class CompressFileItem(
    val id: String,
    val uriString: String,
    val parentTreeUriString: String? = null,
    val name: String,
    val mimeType: String,
    val kind: MediaKind,
    val originalSizeBytes: Long,
    val status: FileJobStatus,
    val compressedSizeBytes: Long? = null,
    val outputUriString: String? = null,
    val statusNote: String? = null,
    val resolutionLabel: String? = null,
    val contentFingerprint: String? = null,
    val duplicateOfName: String? = null,
    val durationMillis: Long? = null,
    /** Live 0..100 compression percentage emitted smoothly during active encoding & verification. */
    val progressPercent: Int = 0
) {
    val isDuplicate: Boolean
        get() = duplicateOfName != null

    val savedBytes: Long
        get() = if (status == FileJobStatus.DONE && compressedSizeBytes != null && compressedSizeBytes < originalSizeBytes) {
            (originalSizeBytes - compressedSizeBytes).coerceAtLeast(0L)
        } else {
            0L
        }

    val effectiveProgressPercent: Int
        get() = when (status) {
            // DONE_ORIGINAL_KEPT finished encoding/commit (output exists);
            // only the original delete failed, so progress is complete even
            // though savedBytes stays 0 (P1-25).
            FileJobStatus.DONE, FileJobStatus.DONE_ORIGINAL_KEPT -> 100
            FileJobStatus.RUNNING -> progressPercent.coerceIn(1, 99)
            else -> 0
        }
}

@Immutable
data class TrashItem(
    val id: String,
    val originalName: String,
    val originalSizeBytes: Long,
    val daysRemaining: Int
)

@Immutable
data class WatchedFolderItem(
    val id: String,
    val treeUriString: String,
    val displayName: String,
    val enabled: Boolean,
    val autoCompressedCount: Int,
    val totalSavedBytes: Long,
    val lastScanEpochMillis: Long?
)

@Immutable
data class DualBenchmarkResult(
    val mozJpegMbPerSec: Float,
    val mozJpegSavingRatio: Float,
    val mozJpegElapsedMs: Long,
    val turboMbPerSec: Float,
    val turboSavingRatio: Float,
    val turboElapsedMs: Long,
    val sampleImagesCount: Int = 10
)

@Immutable
data class BenchmarkState(
    val isRunning: Boolean = false,
    val lastResult: DualBenchmarkResult? = null,
    val message: String? = null
)

@Immutable
data class BatchProgressSnapshot(
    val runState: BatchRunState = BatchRunState.IDLE,
    val files: List<CompressFileItem> = emptyList(),
    val completedCount: Int = 0,
    val totalActionableCount: Int = 0,
    val batchSavedBytes: Long = 0L
) {
    val progressFraction: Float
        get() {
            if (totalActionableCount <= 0) return 0f
            if (runState == BatchRunState.COMPLETED) return 1f
            var runningFractionSum = 0f
            for (item in files) {
                if (item.status == FileJobStatus.RUNNING) {
                    runningFractionSum += (item.progressPercent.coerceIn(0, 99) / 100f)
                }
            }
            return ((completedCount.toFloat() + runningFractionSum) / totalActionableCount.toFloat())
                .coerceIn(0f, 0.995f)
        }
}

/**
 * Pure O(N) live savings estimator calibrated from on-device Benchmark ratios and MediaStore samples.
 * Accounts for already-low-bitrate videos so estimates stay realistic and never negative.
 */
object SavingsEstimator {

    fun resolutionSavingsBoost(maxResolution: MaxResolution): Float = when (maxResolution) {
        MaxResolution.ORIGINAL -> 0f
        MaxResolution.UHD_4K -> 0.06f
        MaxResolution.FHD_1080P -> 0.22f
        MaxResolution.HD_720P -> 0.42f
        MaxResolution.SD_480P -> 0.60f
    }

    fun computePhotoSavingRatio(
        quality: Int,
        maxResolution: MaxResolution,
        turboModeEnabled: Boolean,
        settings: CompressSettings
    ): Float {
        val q = quality.coerceIn(10, 100)
        val resBoost = resolutionSavingsBoost(maxResolution)
        val basePhotoRatioQ82 = if (turboModeEnabled) {
            settings.calibratedTurboSavingRatioQ82
        } else {
            settings.calibratedMozJpegSavingRatioQ82
        }.coerceIn(0.25f, 0.85f)

        val qualityDelta = (82 - q) / 100f
        return (basePhotoRatioQ82 + qualityDelta * 1.15f)
            .let { base -> base + (1f - base) * resBoost }
            .coerceIn(0.08f, 0.92f)
    }

    /**
     * Estimates per-photo output size & savings percentage from a real sampled photo size.
     */
    fun estimatePhotoSample(
        samplePhotoBytes: Long,
        quality: Int,
        maxResolution: MaxResolution,
        turboModeEnabled: Boolean,
        targetPhotoSizeKb: Int? = null,
        settings: CompressSettings = CompressSettings()
    ): SingleMediaEstimate {
        val safeBefore = samplePhotoBytes.coerceAtLeast(10_240L)
        val ratio = computePhotoSavingRatio(
            quality = quality,
            maxResolution = maxResolution,
            turboModeEnabled = turboModeEnabled,
            settings = settings
        )
        var estAfter = (safeBefore * (1f - ratio)).toLong().coerceIn(8_192L, safeBefore)
        if (targetPhotoSizeKb != null && targetPhotoSizeKb > 0) {
            val capBytes = targetPhotoSizeKb.toLong() * 1024L
            if (capBytes < estAfter && capBytes < safeBefore) {
                estAfter = capBytes
            }
        }
        val saved = (safeBefore - estAfter).coerceAtLeast(0L)
        val pct = ((saved * 100.0) / safeBefore.toDouble()).roundToInt().coerceIn(0, 95)
        return SingleMediaEstimate(
            beforeBytes = safeBefore,
            afterBytes = estAfter,
            savedBytes = saved,
            savedPercent = pct
        )
    }

    /**
     * Estimates per-video output size & savings percentage across preset, custom bitrate,
     * resolution downscale, H.265 vs H.264 codec, and audio removal.
     */
    fun estimateVideoSample(
        sampleVideoBytes: Long,
        durationMillis: Long,
        srcWidth: Int = 1920,
        srcHeight: Int = 1080,
        videoPreset: VideoQualityPreset = VideoQualityPreset.BALANCED,
        customVideoBitrateKbps: Int? = null,
        videoMaxResolution: MaxResolution = MaxResolution.ORIGINAL,
        preferHevcHardware: Boolean = true,
        removeVideoAudio: Boolean = false
    ): SingleMediaEstimate {
        val safeBefore = sampleVideoBytes.coerceAtLeast(65_536L)
        val durationSec = (durationMillis.coerceAtLeast(1_000L)) / 1000.0
        val sourceTotalBps = ((safeBefore * 8.0) / durationSec).coerceIn(100_000.0, 120_000_000.0)
        val sourceAudioReserveBps = minOf(96_000.0, sourceTotalBps * 0.22)
        val sourceVideoBudgetBps = (sourceTotalBps - sourceAudioReserveBps).coerceAtLeast(64_000.0)

        val capEdge = videoMaxResolution.maxLongEdgePx
        val srcLongEdge = max(srcWidth.coerceAtLeast(320), srcHeight.coerceAtLeast(240))
        val (targetW, targetH) = if (capEdge != null && srcLongEdge > capEdge) {
            val s = capEdge.toDouble() / srcLongEdge.toDouble()
            (srcWidth * s) to (srcHeight * s)
        } else {
            srcWidth.toDouble() to srcHeight.toDouble()
        }
        val pixelsRatio = ((targetW * targetH) / (1920.0 * 1080.0)).coerceIn(0.10, 4.2)
        val codecMultiplier = if (preferHevcHardware) 1.0 else 1.25
        val resBoost = resolutionSavingsBoost(videoMaxResolution)

        val effectiveCustomKbps = if (videoPreset == VideoQualityPreset.CUSTOM) {
            customVideoBitrateKbps ?: VideoQualityPreset.CUSTOM.base1080pHevcKbps
        } else {
            null // named presets use their own bitrate, never a stale custom value
        }

        val targetVideoBps = if (effectiveCustomKbps != null && effectiveCustomKbps > 0) {
            val customCodecScale = if (preferHevcHardware) 1.0 else 1.18
            val requested = effectiveCustomKbps.coerceIn(150, 50_000) * 1000.0 * customCodecScale
            minOf(requested, (sourceVideoBudgetBps * 0.92).coerceAtLeast(64_000.0))
        } else {
            val resolutionScaled = videoPreset.base1080pHevcKbps * 1000.0 * pixelsRatio * codecMultiplier
            val codecCapFactor = if (preferHevcHardware) 1.0 else 1.14
            val resCapFactor = (1.0 - resBoost * 0.42).coerceIn(0.45, 1.0)
            val maxFrac = (videoPreset.maxSourceFraction * codecCapFactor * resCapFactor).coerceIn(0.14, 0.90)
            val sourceCapped = (sourceVideoBudgetBps * maxFrac).coerceAtLeast(64_000.0)
            minOf(resolutionScaled, sourceCapped)
        }

        val outAudioBps = if (removeVideoAudio) 0.0 else minOf(96_000.0, sourceAudioReserveBps)
        val estAfterRaw = (((targetVideoBps + outAudioBps) / 8.0) * durationSec).toLong()
        val estAfter = if (estAfterRaw >= safeBefore) {
            safeBefore
        } else {
            estAfterRaw.coerceAtLeast(16_384L)
        }
        val saved = (safeBefore - estAfter).coerceAtLeast(0L)
        val pct = ((saved * 100.0) / safeBefore.toDouble()).roundToInt().coerceIn(0, 94)
        return SingleMediaEstimate(
            beforeBytes = safeBefore,
            afterBytes = estAfter,
            savedBytes = saved,
            savedPercent = pct
        )
    }

    fun estimateSavedBytes(
        files: List<CompressFileItem>,
        options: CompressJobOptions,
        settings: CompressSettings,
        overrideQuality: Int = options.quality
    ): Long {
        if (files.isEmpty()) return 0L
        val q = overrideQuality.coerceIn(10, 100)
        val photoResBoost = resolutionSavingsBoost(options.maxResolution)
        val videoResBoost = resolutionSavingsBoost(options.videoMaxResolution)
        val photoSavingRatio = computePhotoSavingRatio(
            quality = q,
            maxResolution = options.maxResolution,
            turboModeEnabled = options.turboModeEnabled,
            settings = settings
        )

        val archiveSavingRatio = when (options.archiveFormat) {
            ArchiveFormat.ZIP_FALLBACK -> 0.48f
            ArchiveFormat.ZSTD_SINGLE, ArchiveFormat.TAR_ZSTD ->
                (0.55f + (options.archiveZstdLevel.coerceIn(1, 19) - 3) * 0.008f).coerceIn(0.48f, 0.72f)
        }

        val targetPhotoCapBytes = options.targetPhotoSizeKb?.takeIf { it > 0 }?.let { it.toLong() * 1024L }

        var totalEstimatedSaved = 0L
        for (item in files) {
            if (item.originalSizeBytes <= 0L) continue
            if (options.skipDuplicates && item.isDuplicate) continue
            when (item.kind) {
                MediaKind.IMAGE -> {
                    val isPng = item.mimeType.equals("image/png", ignoreCase = true) ||
                        item.name.endsWith(".png", ignoreCase = true)
                    // PNG below quality 100 (or with a size target) is
                    // encoded as lossy WebP, same as the convert toggle.
                    val pngAsWebp = isPng && (options.convertPngToWebp || q < 100 ||
                        targetPhotoCapBytes != null)
                    val ratio = if (pngAsWebp) {
                        0.38f + (1f - 0.38f) * photoResBoost
                    } else if (isPng) {
                        0.15f + (1f - 0.15f) * photoResBoost
                    } else {
                        photoSavingRatio
                    }
                    var savedForPhoto = (item.originalSizeBytes * ratio).toLong()
                    if (targetPhotoCapBytes != null && item.originalSizeBytes > targetPhotoCapBytes) {
                        val minSavedToFitTarget = item.originalSizeBytes - targetPhotoCapBytes
                        if (minSavedToFitTarget > savedForPhoto) {
                            savedForPhoto = minSavedToFitTarget
                        }
                    }
                    totalEstimatedSaved += savedForPhoto
                }
                MediaKind.VIDEO -> {
                    val videoRatio = estimateVideoSavingRatio(item, q, options, videoResBoost)
                    totalEstimatedSaved += (item.originalSizeBytes * videoRatio).toLong()
                }
                MediaKind.ARCHIVE_CANDIDATE -> {
                    totalEstimatedSaved += (item.originalSizeBytes * archiveSavingRatio).toLong()
                }
                MediaKind.ALREADY_COMPRESSED -> Unit
            }
        }
        return totalEstimatedSaved.coerceAtLeast(0L)
    }

    private fun estimateVideoSavingRatio(
        item: CompressFileItem,
        quality: Int,
        options: CompressJobOptions,
        resBoost: Float
    ): Float {
        val customKbps = if (options.videoPreset == VideoQualityPreset.CUSTOM) {
            options.customVideoBitrateKbps
        } else {
            null
        }
        val durationMs = item.durationMillis ?: 0L
        val durationSec = durationMs / 1000.0
        val audioKbps = if (options.removeVideoAudio) 0 else 96

        if (customKbps != null && item.originalSizeBytes > 0L) {
            val effectiveDurationSec = if (durationSec > 0.5) {
                durationSec
            } else {
                ((item.originalSizeBytes * 8.0) / 16_000_000.0).coerceIn(1.0, 600.0)
            }
            val codecScale = if (options.preferHevcHardware) 1.0 else 1.18
            val estOutputBytes = ((customKbps * codecScale + audioKbps) * 1000.0 / 8.0) * effectiveDurationSec
            if (estOutputBytes >= item.originalSizeBytes.toDouble()) return 0f
            val savedFrac = 1.0 - (estOutputBytes / item.originalSizeBytes.toDouble())
            return savedFrac.toFloat().coerceIn(0f, 0.92f)
        }

        if (durationMs >= 500L && item.originalSizeBytes > 0L &&
            options.videoPreset != VideoQualityPreset.BALANCED
        ) {
            val sampleEst = estimateVideoSample(
                sampleVideoBytes = item.originalSizeBytes,
                durationMillis = durationMs,
                videoPreset = options.videoPreset,
                customVideoBitrateKbps = customKbps,
                videoMaxResolution = options.videoMaxResolution,
                preferHevcHardware = options.preferHevcHardware,
                removeVideoAudio = options.removeVideoAudio
            )
            return (sampleEst.savedBytes.toFloat() / item.originalSizeBytes.toFloat()).coerceIn(0f, 0.92f)
        }

        val codecFactor = if (options.preferHevcHardware) 1.0f else 0.86f
        val audioBonus = if (options.removeVideoAudio) 0.03f else 0f
        val normalized = ((100 - quality).coerceIn(3, 90) / 18f).pow(0.72f) * 0.60f * codecFactor + audioBonus
        val combined = normalized + (1f - normalized) * (resBoost * 0.85f)
        return combined.coerceIn(0.12f, 0.90f)
    }
}

@Immutable
data class UpdateReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val notes: String
)

@Immutable
data class UpdateDownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val fraction: Float
)

sealed interface UpdateCheckOutcome {
    data object Disabled : UpdateCheckOutcome
    data object UpToDate : UpdateCheckOutcome
    data class UpdateAvailable(val release: UpdateReleaseInfo) : UpdateCheckOutcome
    data class Failed(val reason: String) : UpdateCheckOutcome
}

sealed interface VerifiedApkOutcome {
    data class Verified(val apkFile: File) : VerifiedApkOutcome
    data class Sha256Mismatch(val expected: String, val actual: String) : VerifiedApkOutcome
    data class Failed(val reason: String) : VerifiedApkOutcome
}

@Immutable
sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data class Downloading(
        val progressFraction: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateDownloadState

    data class ReadyToInstall(
        val apkFilePath: String,
        val versionName: String
    ) : UpdateDownloadState

    data class Error(val message: String) : UpdateDownloadState
}

@Immutable
data class UpdateUiState(
    val installedVersionName: String = "0.7.0",
    val installedVersionCode: Int = 7,
    val isChecking: Boolean = false,
    val availableUpdate: UpdateReleaseInfo? = null,
    val downloadState: UpdateDownloadState = UpdateDownloadState.Idle
)

@Immutable
internal data class BatchFilesSummary(
    val imageCount: Int = 0,
    val videoCount: Int = 0,
    val archiveCandidateCount: Int = 0,
    val duplicateCount: Int = 0,
    val savedDoneCount: Int = 0,
    val skippedAlreadySmallCount: Int = 0,
    val totalSelectedBytes: Long = 0L,
    val hasDoneImages: Boolean = false,
    val hasDoneVideos: Boolean = false,
    val hasDoneArchives: Boolean = false,
    val lastDoneOutputUri: String? = null,
    val doneOutputs: List<Pair<String, String>> = emptyList(),
    val runningCount: Int = 0,
    val runningProgressFractionSum: Float = 0f,
    val leadRunningFileName: String? = null,
    val leadRunningFilePercent: Int = 0
) {
    companion object {
        val EMPTY = BatchFilesSummary()

        @Volatile
        private var lastCachedPair: Pair<List<CompressFileItem>, BatchFilesSummary>? = null

        fun of(files: List<CompressFileItem>): BatchFilesSummary {
            if (files.isEmpty()) return EMPTY
            val cached = lastCachedPair
            if (cached != null && cached.first === files) return cached.second

            var images = 0
            var videos = 0
            var archives = 0
            var duplicates = 0
            var savedDone = 0
            var skippedSmall = 0
            var totalBytes = 0L
            var doneImg = false
            var doneVid = false
            var doneArch = false
            var lastOutUri: String? = null
            val outputs = ArrayList<Pair<String, String>>()
            var runningCnt = 0
            var runningFracSum = 0f
            var leadName: String? = null
            var leadPct = -1

            for (item in files) {
                totalBytes += item.originalSizeBytes
                if (item.isDuplicate) duplicates++
                when (item.kind) {
                    MediaKind.IMAGE -> images++
                    MediaKind.VIDEO -> videos++
                    MediaKind.ARCHIVE_CANDIDATE -> archives++
                    MediaKind.ALREADY_COMPRESSED -> Unit
                }
                when (item.status) {
                    FileJobStatus.RUNNING -> {
                        runningCnt++
                        val pct = item.progressPercent.coerceIn(0, 99)
                        runningFracSum += (pct / 100f)
                        if (pct > leadPct) {
                            leadPct = pct
                            leadName = item.name
                        }
                    }
                    FileJobStatus.DONE -> {
                        savedDone++
                        when (item.kind) {
                            MediaKind.IMAGE -> doneImg = true
                            MediaKind.VIDEO -> doneVid = true
                            MediaKind.ARCHIVE_CANDIDATE -> doneArch = true
                            MediaKind.ALREADY_COMPRESSED -> Unit
                        }
                        if (!item.outputUriString.isNullOrBlank()) {
                            lastOutUri = item.outputUriString
                            outputs.add(item.outputUriString to item.mimeType)
                        }
                    }
                    FileJobStatus.SKIPPED -> {
                        if (item.statusNote?.contains("Already small", ignoreCase = true) == true) {
                            skippedSmall++
                        }
                    }
                    else -> Unit
                }
            }

            return BatchFilesSummary(
                imageCount = images,
                videoCount = videos,
                archiveCandidateCount = archives,
                duplicateCount = duplicates,
                savedDoneCount = savedDone,
                skippedAlreadySmallCount = skippedSmall,
                totalSelectedBytes = totalBytes,
                hasDoneImages = doneImg,
                hasDoneVideos = doneVid,
                hasDoneArchives = doneArch,
                lastDoneOutputUri = lastOutUri,
                doneOutputs = outputs,
                runningCount = runningCnt,
                runningProgressFractionSum = runningFracSum,
                leadRunningFileName = leadName,
                leadRunningFilePercent = leadPct.coerceAtLeast(0)
            ).also { summary ->
                lastCachedPair = files to summary
            }
        }
    }
}

@Immutable
data class MyCompressUiState(
    val storageOverview: StorageOverview = StorageOverview(),
    val savedTotals: SavedTotals = SavedTotals(),
    val recentHistory: List<HistoryLogItem> = emptyList(),
    val mediaSamples: MediaSampleStats = MediaSampleStats(),
    val settings: CompressSettings = CompressSettings(),
    val jobOptions: CompressJobOptions = CompressJobOptions(),
    val batchState: BatchRunState = BatchRunState.IDLE,
    val files: List<CompressFileItem> = emptyList(),
    val completedCount: Int = 0,
    val totalActionableCount: Int = 0,
    val batchSavedBytes: Long = 0L,
    // Unique id per batch run (P1-67): confetti keys on this, so two identical
    // consecutive batches each celebrate once. 0 = no batch started this session.
    val batchRunId: Long = 0L,
    val trashItems: List<TrashItem> = emptyList(),
    val watchedFolders: List<WatchedFolderItem> = emptyList(),
    val isAutoScanRunning: Boolean = false,
    val autoConfettiCount: Int = 0,
    val isBatteryOptimizationIgnored: Boolean = false,
    val benchmark: BenchmarkState = BenchmarkState(),
    val update: UpdateUiState = UpdateUiState(),
    val isInspectingSelection: Boolean = false
) {
    private val summary: BatchFilesSummary = BatchFilesSummary.of(files)

    val effectiveMediaSamples: MediaSampleStats
        get() = mediaSamples.resolvedWith(files, recentHistory)

    val visibleHomeUpdate: UpdateReleaseInfo?
        get() {
            if (!settings.checkUpdatesEnabled) return null
            val candidate = update.availableUpdate ?: return null
            // "Later" dismisses this version until a newer one appears (P0-18);
            // a manual check resets dismissedUpdateVersionCode to 0, so it can re-show.
            return if (candidate.versionCode > update.installedVersionCode &&
                candidate.versionCode > settings.dismissedUpdateVersionCode
            ) {
                candidate
            } else {
                null
            }
        }

    val progressFraction: Float
        get() = when {
            totalActionableCount <= 0 -> 0f
            batchState == BatchRunState.COMPLETED -> 1f
            else -> ((completedCount.toFloat() + summary.runningProgressFractionSum) / totalActionableCount.toFloat())
                .coerceIn(0f, 0.995f)
        }

    val overallProgressPercent: Int
        get() = (progressFraction * 100f).roundToInt().coerceIn(0, 100)

    val runningFileCount: Int
        get() = summary.runningCount

    val activeRunningFileName: String?
        get() = summary.leadRunningFileName

    val activeRunningFilePercent: Int?
        get() = if (summary.runningCount > 0) summary.leadRunningFilePercent else null

    val doneOutputsForSharing: List<Pair<String, String>>
        get() = summary.doneOutputs

    val imageCount: Int
        get() = summary.imageCount

    val videoCount: Int
        get() = summary.videoCount

    val archiveCandidateCount: Int
        get() = summary.archiveCandidateCount

    val duplicateCount: Int
        get() = summary.duplicateCount

    val savedDoneCount: Int
        get() = summary.savedDoneCount

    val skippedAlreadySmallCount: Int
        get() = summary.skippedAlreadySmallCount

    val lastCommittedOutputUri: String?
        get() = summary.lastDoneOutputUri
            ?: recentHistory.firstOrNull { it.outputUriString.isNotBlank() }?.outputUriString

    val batchDestinationSummary: String
        get() {
            val base = settings.outputBaseLabel
            val cats = buildList(3) {
                if (summary.hasDoneImages) add(OutputCategory.PHOTOS.folderName)
                if (summary.hasDoneVideos) add(OutputCategory.VIDEOS.folderName)
                if (summary.hasDoneArchives) add(OutputCategory.ARCHIVES.folderName)
            }
            return when (cats.size) {
                0 -> base
                1 -> "$base/${cats.first()}"
                else -> "$base/{${cats.joinToString(", ")}}"
            }
        }

    val totalSelectedBytes: Long
        get() = summary.totalSelectedBytes

    val estimatedSavedBytesCurrent: Long
        get() = SavingsEstimator.estimateSavedBytes(files, jobOptions, settings)

    fun estimateSavedBytesForPreset(preset: QualityPreset): Long =
        SavingsEstimator.estimateSavedBytes(
            files = files,
            options = jobOptions.copy(preset = preset, quality = preset.defaultQuality),
            settings = settings,
            overrideQuality = preset.defaultQuality
        )

    fun estimateImagesSavedBytes(
        liveQuality: Int = jobOptions.quality,
        liveResolution: MaxResolution = jobOptions.maxResolution
    ): Long {
        if (imageCount <= 0) return 0L
        val imageOnly = files.filter { it.kind == MediaKind.IMAGE }
        return SavingsEstimator.estimateSavedBytes(
            files = imageOnly,
            options = jobOptions.copy(quality = liveQuality, maxResolution = liveResolution),
            settings = settings,
            overrideQuality = liveQuality
        )
    }

    fun estimateVideosSavedBytes(
        liveVideoKbps: Int = jobOptions.customVideoBitrateKbps ?: jobOptions.videoPreset.base1080pHevcKbps,
        liveResolution: MaxResolution = jobOptions.videoMaxResolution
    ): Long {
        if (videoCount <= 0) return 0L
        val videoOnly = files.filter { it.kind == MediaKind.VIDEO }
        return SavingsEstimator.estimateSavedBytes(
            files = videoOnly,
            options = jobOptions.copy(
                videoPreset = VideoQualityPreset.CUSTOM,
                customVideoBitrateKbps = liveVideoKbps,
                videoMaxResolution = liveResolution
            ),
            settings = settings
        )
    }
}

sealed interface MyCompressUiEvent {
    data class ShowMessage(val message: String) : MyCompressUiEvent
    data object OpenCompressSetup : MyCompressUiEvent
    data class RequestSystemDeleteConsent(val intentSender: IntentSender) : MyCompressUiEvent
    // Carries the manifest SHA-256 so the installer path can re-verify the
    // cached file immediately before installing, even after rotation /
    // process death while waiting for the install permission (P1-58).
    data class InstallVerifiedUpdateApk(
        val apkFilePath: String,
        val expectedSha256: String
    ) : MyCompressUiEvent
}

interface BatchCompressionGateway {
    val batchProgress: Flow<BatchProgressSnapshot>
    val deleteConsentRequests: Flow<IntentSender>

    suspend fun inspectFiles(uris: List<Uri>): List<CompressFileItem>
    suspend fun inspectFolder(treeUri: Uri): List<CompressFileItem>

    suspend fun startBatch(
        items: List<CompressFileItem>,
        options: CompressJobOptions,
        settings: CompressSettings
    )

    suspend fun pauseBatch()
    suspend fun resumeBatch()
    suspend fun cancelBatch()
    suspend fun clearBatch()
    suspend fun onSystemDeleteConsentResult(granted: Boolean)

    /**
     * P1-23: re-surface delete consent that was persisted by an earlier
     * background/manual run but never answered (notifications off, process
     * death, older Android). Called once on app launch; emits on
     * [deleteConsentRequests] only if such originals still exist.
     */
    suspend fun surfacePendingDeleteConsent() = Unit
}

interface StorageStatsGateway {
    val savedTotals: Flow<SavedTotals>
    val recentHistory: Flow<List<HistoryLogItem>>
    suspend fun getDeviceStorageOverview(): StorageOverview
    suspend fun sampleDeviceMediaStats(): MediaSampleStats = MediaSampleStats()
    suspend fun clearCompressionHistory(): Boolean = false
}

interface SettingsGateway {
    val settings: Flow<CompressSettings>
    suspend fun updateSettings(settings: CompressSettings)
    suspend fun exportBackupJson(): String
    suspend fun importBackupJson(jsonText: String): Boolean
}

interface TrashGateway {
    val trashItems: Flow<List<TrashItem>>
    suspend fun restoreFromTrash(trashItemId: String): Boolean
    suspend fun purgeExpiredTrash(): Int
    suspend fun emptyAllTrash(): Int = 0
    suspend fun deleteTrashItem(trashItemId: String): Boolean = false
}

interface AutoCompressGateway {
    val watchedFolders: Flow<List<WatchedFolderItem>>
    suspend fun addTargetFolder(treeUri: Uri, compressExistingNow: Boolean = false): WatchedFolderItem?
    suspend fun setFolderEnabled(folderId: String, enabled: Boolean)
    suspend fun removeTargetFolder(folderId: String): Boolean
    suspend fun runImmediateScan(onFileDetected: ((String) -> Unit)? = null): Int
    suspend fun syncWorkSchedule(chargingOnly: Boolean, idleOnly: Boolean)
}

interface BenchmarkGateway {
    suspend fun runDualEngineBenchmark(quality: Int): DualBenchmarkResult
}

interface AppUpdateGateway {
    val installedVersionCode: Int
    val installedVersionName: String
    suspend fun checkForUpdate(checkUpdatesEnabled: Boolean): UpdateCheckOutcome
    suspend fun downloadAndVerifyUpdate(
        release: UpdateReleaseInfo,
        checkUpdatesEnabled: Boolean,
        onProgress: (UpdateDownloadProgress) -> Unit
    ): VerifiedApkOutcome
}
