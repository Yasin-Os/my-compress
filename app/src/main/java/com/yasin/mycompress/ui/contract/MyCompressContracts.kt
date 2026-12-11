package com.yasin.mycompress.ui.contract

import android.content.IntentSender
import android.net.Uri
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.Flow
import kotlin.math.pow

/**
 * Target quality presets for any-to-any photo and video compression.
 */
enum class QualityPreset(
    val label: String,
    val defaultQuality: Int,
    val shortHint: String
) {
    ORIGINAL("Original", 95, "95% · Near-original detail"),
    HIGH("High", 88, "88% · Sharp quality"),
    BALANCED("Balanced", 82, "82% · Best space/quality balance"),
    SMALL("Small", 68, "68% · Maximum space saved"),
    CUSTOM("Custom", 82, "Custom quality %")
}

/**
 * Target maximum long-edge resolution for both photo and video downscaling (4K fully supported).
 */
enum class MaxResolution(
    val label: String,
    val maxLongEdgePx: Int?
) {
    ORIGINAL("Original", null),
    UHD_4K("4K", 3840),
    FHD_1080P("1080p", 1920),
    HD_720P("720p", 1280),
    SD_480P("480p", 854)
}

/**
 * Output container format for lossless general-file compression.
 */
enum class ArchiveFormat(
    val label: String,
    val extension: String
) {
    ZSTD_SINGLE("Zstd (.zst)", ".zst"),
    TAR_ZSTD("Tar+Zstd (.tar.zst)", ".tar.zst"),
    ZIP_FALLBACK("ZIP (.zip)", ".zip")
}

/**
 * Visible file-manager output sub-folder categories under the chosen base folder (default: Download/MyCompress/).
 */
enum class OutputCategory(val folderName: String) {
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    ARCHIVES("Archives")
}

/**
 * Safety policy governing original files after temp-file verification passes.
 */
enum class OriginalsPolicy(
    val title: String,
    val shortHint: String
) {
    MOVE_TO_TRASH_7_DAYS(
        title = "Move to 7-day Trash (Default)",
        shortHint = "Keeps originals recoverable for 7 days, then auto-cleans."
    ),
    KEEP_ORIGINAL(
        title = "Keep original",
        shortHint = "Leaves original untouched and saves compressed copy in MyCompress/."
    ),
    DELETE_AFTER_VERIFY(
        title = "Delete after verify",
        shortHint = "Deletes original only after output passes decode/checksum check."
    )
}

/**
 * Classification of user-picked files. Videos (including 4K) are now compressed via Media3 HW H.265/H.264!
 */
enum class MediaKind {
    IMAGE,
    VIDEO,
    ARCHIVE_CANDIDATE,
    ALREADY_COMPRESSED
}

enum class FileJobStatus(val label: String) {
    QUEUED("Queued"),
    RUNNING("Compressing"),
    DONE("Done"),
    FAILED("Failed · Kept original"),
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
    /** Optional explicit video bitrate override in kbps; null = automatic from quality & resolution. */
    val customVideoBitrateKbps: Int? = null,
    val preferHevcHardware: Boolean = true,
    val archiveZstdLevel: Int = 3,
    val archiveFormat: ArchiveFormat = ArchiveFormat.ZSTD_SINGLE,
    val skipDuplicates: Boolean = true
)

@Immutable
data class CompressSettings(
    val defaultPreset: QualityPreset = QualityPreset.BALANCED,
    val customQuality: Int = 82,
    val defaultMaxResolution: MaxResolution = MaxResolution.ORIGINAL,
    val turboModeEnabled: Boolean = false,
    val convertPngToWebp: Boolean = false,
    val keepExif: Boolean = true,
    val customVideoBitrateKbps: Int? = null,
    val archiveLevel: Int = 3,
    val archiveFormat: ArchiveFormat = ArchiveFormat.ZSTD_SINGLE,
    val originalsPolicy: OriginalsPolicy = OriginalsPolicy.MOVE_TO_TRASH_7_DAYS,
    val notificationsEnabled: Boolean = true,
    val skipDuplicatesByDefault: Boolean = true,
    /** User-chosen SAF tree URI for MyCompress/Photos|Videos|Archives; null = public Download/MyCompress/. */
    val outputBaseTreeUri: String? = null,
    val outputBaseLabel: String = "Download/MyCompress",
    /** Calibrated MozJPEG saving ratio at Q82 (default 0.62 from TECNO Spark 40 Pro+ benchmark). */
    val calibratedMozJpegSavingRatioQ82: Float = 0.62f,
    val calibratedTurboSavingRatioQ82: Float = 0.50f,
    /** Auto-compress conditions */
    val autoChargingOnly: Boolean = false,
    val autoIdleOnly: Boolean = false
) {
    val effectiveQuality: Int
        get() = if (defaultPreset == QualityPreset.CUSTOM) customQuality else defaultPreset.defaultQuality

    fun toJobOptions(): CompressJobOptions = CompressJobOptions(
        preset = defaultPreset,
        quality = effectiveQuality,
        maxResolution = defaultMaxResolution,
        turboModeEnabled = turboModeEnabled,
        convertPngToWebp = convertPngToWebp,
        keepExif = keepExif,
        customVideoBitrateKbps = customVideoBitrateKbps,
        archiveZstdLevel = archiveLevel,
        archiveFormat = archiveFormat,
        skipDuplicates = skipDuplicatesByDefault
    )
}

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
    val totalCompressedFiles: Int = 0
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
    val durationMillis: Long? = null
) {
    val isDuplicate: Boolean
        get() = duplicateOfName != null

    val savedBytes: Long
        get() = if (status == FileJobStatus.DONE && compressedSizeBytes != null) {
            (originalSizeBytes - compressedSizeBytes).coerceAtLeast(0L)
        } else {
            0L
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
        get() = if (totalActionableCount > 0) {
            (completedCount.toFloat() / totalActionableCount.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

/**
 * Pure, instant O(N) live savings estimator calibrated from on-device Benchmark ratios.
 * Updates live as selection, preset, quality slider, resolution, or video bitrate changes.
 */
object SavingsEstimator {

    fun estimateSavedBytes(
        files: List<CompressFileItem>,
        options: CompressJobOptions,
        settings: CompressSettings,
        overrideQuality: Int = options.quality
    ): Long {
        if (files.isEmpty()) return 0L
        val q = overrideQuality.coerceIn(10, 100)
        val resScaleSavingsBoost = when (options.maxResolution) {
            MaxResolution.ORIGINAL -> 0f
            MaxResolution.UHD_4K -> 0.06f
            MaxResolution.FHD_1080P -> 0.22f
            MaxResolution.HD_720P -> 0.42f
            MaxResolution.SD_480P -> 0.60f
        }

        val basePhotoRatioQ82 = if (options.turboModeEnabled) {
            settings.calibratedTurboSavingRatioQ82
        } else {
            settings.calibratedMozJpegSavingRatioQ82
        }.coerceIn(0.25f, 0.85f)

        // Quality curve anchored at Q82 = basePhotoRatioQ82 (e.g. 0.62 saved at Q82, ~0.28 at Q95, ~0.76 at Q68)
        val qualityDelta = (82 - q) / 100f
        val photoSavingRatio = (basePhotoRatioQ82 + qualityDelta * 1.15f)
            .let { base -> base + (1f - base) * resScaleSavingsBoost }
            .coerceIn(0.08f, 0.90f)

        val archiveSavingRatio = when (options.archiveFormat) {
            ArchiveFormat.ZIP_FALLBACK -> 0.48f
            ArchiveFormat.ZSTD_SINGLE, ArchiveFormat.TAR_ZSTD ->
                (0.55f + (options.archiveZstdLevel.coerceIn(1, 19) - 3) * 0.008f).coerceIn(0.48f, 0.72f)
        }

        var totalEstimatedSaved = 0L
        for (item in files) {
            if (item.originalSizeBytes <= 0L) continue
            if (options.skipDuplicates && item.isDuplicate) continue
            when (item.kind) {
                MediaKind.IMAGE -> {
                    val isPng = item.mimeType.equals("image/png", ignoreCase = true) ||
                        item.name.endsWith(".png", ignoreCase = true)
                    val ratio = if (isPng && options.convertPngToWebp) {
                        0.38f + (1f - 0.38f) * resScaleSavingsBoost
                    } else if (isPng) {
                        0.15f + (1f - 0.15f) * resScaleSavingsBoost
                    } else {
                        photoSavingRatio
                    }
                    totalEstimatedSaved += (item.originalSizeBytes * ratio).toLong()
                }
                MediaKind.VIDEO -> {
                    val videoRatio = estimateVideoSavingRatio(item, q, options, resScaleSavingsBoost)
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
        val customKbps = options.customVideoBitrateKbps
        val durationSec = (item.durationMillis ?: 0L) / 1000.0
        if (customKbps != null && durationSec > 0.5 && item.originalSizeBytes > 0L) {
            val estOutputBytes = ((customKbps + 128) * 1000.0 / 8.0) * durationSec
            val savedFrac = 1.0 - (estOutputBytes / item.originalSizeBytes.toDouble())
            return savedFrac.toFloat().coerceIn(0.05f, 0.90f)
        }
        // Hardware H.265/HEVC saving curve: Q95 ~30%, Q88 ~48%, Q82 ~60%, Q68 ~75% + resolution downscale gain
        val normalized = ((100 - quality).coerceIn(3, 90) / 18f).pow(0.72f) * 0.60f
        val combined = normalized + (1f - normalized) * (resBoost * 0.85f)
        return combined.coerceIn(0.18f, 0.88f)
    }
}

@Immutable
data class MyCompressUiState(
    val storageOverview: StorageOverview = StorageOverview(),
    val savedTotals: SavedTotals = SavedTotals(),
    val recentHistory: List<HistoryLogItem> = emptyList(),
    val settings: CompressSettings = CompressSettings(),
    val jobOptions: CompressJobOptions = CompressJobOptions(),
    val batchState: BatchRunState = BatchRunState.IDLE,
    val files: List<CompressFileItem> = emptyList(),
    val completedCount: Int = 0,
    val totalActionableCount: Int = 0,
    val batchSavedBytes: Long = 0L,
    val trashItems: List<TrashItem> = emptyList(),
    val watchedFolders: List<WatchedFolderItem> = emptyList(),
    val isAutoScanRunning: Boolean = false,
    val isBatteryOptimizationIgnored: Boolean = false,
    val benchmark: BenchmarkState = BenchmarkState(),
    val isInspectingSelection: Boolean = false
) {
    val progressFraction: Float
        get() = if (totalActionableCount > 0) {
            (completedCount.toFloat() / totalActionableCount.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val imageCount: Int
        get() = files.count { it.kind == MediaKind.IMAGE }

    val videoCount: Int
        get() = files.count { it.kind == MediaKind.VIDEO }

    val archiveCandidateCount: Int
        get() = files.count { it.kind == MediaKind.ARCHIVE_CANDIDATE }

    val duplicateCount: Int
        get() = files.count { it.isDuplicate }

    val alreadyCompressedSkippedCount: Int
        get() = files.count { it.kind == MediaKind.ALREADY_COMPRESSED }

    val totalSelectedBytes: Long
        get() = files.sumOf { it.originalSizeBytes }

    val estimatedSavedBytesCurrent: Long
        get() = SavingsEstimator.estimateSavedBytes(files, jobOptions, settings)

    fun estimateSavedBytesForPreset(preset: QualityPreset): Long =
        SavingsEstimator.estimateSavedBytes(
            files = files,
            options = jobOptions.copy(preset = preset, quality = preset.defaultQuality),
            settings = settings,
            overrideQuality = preset.defaultQuality
        )
}

sealed interface MyCompressUiEvent {
    data class ShowMessage(val message: String) : MyCompressUiEvent
    data object OpenCompressSetup : MyCompressUiEvent
    data class RequestSystemDeleteConsent(val intentSender: IntentSender) : MyCompressUiEvent
}

// ============================================================================
// Engine, Storage, Settings, Auto-Compress, Trash, and Benchmark Interfaces
// ============================================================================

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
}

interface StorageStatsGateway {
    val savedTotals: Flow<SavedTotals>
    val recentHistory: Flow<List<HistoryLogItem>>
    suspend fun getDeviceStorageOverview(): StorageOverview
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
}

interface AutoCompressGateway {
    val watchedFolders: Flow<List<WatchedFolderItem>>
    suspend fun addTargetFolder(treeUri: Uri, compressExistingNow: Boolean = false): WatchedFolderItem?
    suspend fun setFolderEnabled(folderId: String, enabled: Boolean)
    suspend fun removeTargetFolder(folderId: String)
    suspend fun runImmediateScan(): Int
    suspend fun syncWorkSchedule(chargingOnly: Boolean, idleOnly: Boolean)
}

interface BenchmarkGateway {
    suspend fun runDualEngineBenchmark(quality: Int): DualBenchmarkResult
}
