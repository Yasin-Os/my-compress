package com.yasin.mycompress.ui.contract

import android.content.IntentSender
import android.net.Uri
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.Flow

/**
 * Target quality presets for any-to-any image re-encoding.
 */
enum class QualityPreset(
    val label: String,
    val defaultQuality: Int,
    val summary: String
) {
    ORIGINAL("Original", 95, "Near-lossless re-encode (95%)"),
    HIGH("High", 88, "Sharp details, ~40–50% smaller (88%)"),
    BALANCED("Balanced", 82, "Best everyday savings, ~50–60% smaller (82%)"),
    SMALL("Small", 68, "Maximum space savings for sharing (68%)"),
    CUSTOM("Custom", 82, "Pick exact JPEG/WebP quality percentage")
}

/**
 * Target maximum long-edge resolution for image downscaling.
 */
enum class MaxResolution(
    val label: String,
    val maxLongEdgePx: Int?,
    val description: String
) {
    ORIGINAL("Original", null, "Keep original pixel dimensions"),
    UHD_4K("4K", 3840, "Cap long edge at 3840 px"),
    FHD_1080P("1080p", 1920, "Cap long edge at 1920 px"),
    HD_720P("720p", 1280, "Cap long edge at 1280 px"),
    SD_480P("480p", 854, "Cap long edge at 854 px")
}

/**
 * Output container format for lossless general-file compression.
 */
enum class ArchiveFormat(
    val label: String,
    val extension: String,
    val description: String
) {
    ZSTD_SINGLE("Zstd (.zst)", ".zst", "Compress each general file to a verified .zst file"),
    TAR_ZSTD("Tar + Zstd (.tar.zst)", ".tar.zst", "Stream general files into a verified .tar.zst archive"),
    ZIP_FALLBACK("ZIP Fallback (.zip)", ".zip", "Universal .zip compatibility fallback (CRC32 verified)")
}

/**
 * Safety policy governing what happens to original files after temp-file verification passes.
 */
enum class OriginalsPolicy(
    val title: String,
    val explanation: String
) {
    MOVE_TO_TRASH_7_DAYS(
        title = "Move to Trash for 7 days (Default)",
        explanation = "Keeps originals in in-app Trash for 7 days so you can restore anytime, then auto-cleans."
    ),
    KEEP_ORIGINAL(
        title = "Keep original",
        explanation = "Saves compressed copy alongside your original file without removing the original."
    ),
    DELETE_AFTER_VERIFY(
        title = "Delete after verify",
        explanation = "Deletes original only after the compressed output decodes cleanly and passes verification."
    )
}

/**
 * Classification of user-picked files.
 * Note: VIDEO (including 4K video) is always allowed in selection; v0.1 lists and skips it with a v0.3 note.
 */
enum class MediaKind {
    IMAGE,
    ARCHIVE_CANDIDATE,
    ALREADY_COMPRESSED,
    VIDEO
}

/**
 * Per-file execution status shown in Home and Compress screens.
 */
enum class FileJobStatus(val label: String) {
    QUEUED("Queued"),
    RUNNING("Compressing"),
    DONE("Done"),
    FAILED("Failed · Original kept"),
    SKIPPED("Skipped")
}

/**
 * Overall lifecycle state of the active compression batch.
 */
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
    val archiveZstdLevel: Int = 3,
    val archiveFormat: ArchiveFormat = ArchiveFormat.ZSTD_SINGLE
)

@Immutable
data class CompressSettings(
    val defaultPreset: QualityPreset = QualityPreset.BALANCED,
    val customQuality: Int = 82,
    val defaultMaxResolution: MaxResolution = MaxResolution.ORIGINAL,
    val turboModeEnabled: Boolean = false,
    val convertPngToWebp: Boolean = false,
    val keepExif: Boolean = true,
    val archiveLevel: Int = 3,
    val archiveFormat: ArchiveFormat = ArchiveFormat.ZSTD_SINGLE,
    val originalsPolicy: OriginalsPolicy = OriginalsPolicy.MOVE_TO_TRASH_7_DAYS,
    val notificationsEnabled: Boolean = true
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
        archiveZstdLevel = archiveLevel,
        archiveFormat = archiveFormat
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
    val archiveSavedBytes: Long = 0L,
    val totalCompressedFiles: Int = 0
)

@Immutable
data class HistoryLogItem(
    val id: Long,
    val fileName: String,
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
    val statusNote: String? = null,
    val resolutionLabel: String? = null
) {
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
data class BenchmarkState(
    val isRunning: Boolean = false,
    val throughputMbPerSec: Float? = null,
    val engineLabel: String? = null,
    val sampleImagesCount: Int = 10,
    val message: String? = null
)

/**
 * Architecture hook reserved for v0.2 Auto-Schedule (days, time, charging-only)
 * and v0.3 Media3 Transformer video any-to-any (including 4K downscaling).
 */
@Immutable
data class AutoSchedulePreviewUi(
    val enabled: Boolean,
    val daysSummary: String,
    val timeSummary: String,
    val chargingOnly: Boolean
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
    val benchmark: BenchmarkState = BenchmarkState(),
    val autoSchedulePreview: AutoSchedulePreviewUi? = null,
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

    val archiveCandidateCount: Int
        get() = files.count { it.kind == MediaKind.ARCHIVE_CANDIDATE }

    val videoSkippedCount: Int
        get() = files.count { it.kind == MediaKind.VIDEO }

    val alreadyCompressedSkippedCount: Int
        get() = files.count { it.kind == MediaKind.ALREADY_COMPRESSED }
}

sealed interface MyCompressUiEvent {
    data class ShowMessage(val message: String) : MyCompressUiEvent
    data object OpenCompressSetup : MyCompressUiEvent
    /**
     * Triggered on Android 11+ (API 30+) when MediaStore.createDeleteRequest consent is needed.
     */
    data class RequestSystemDeleteConsent(val intentSender: IntentSender) : MyCompressUiEvent
}

// ============================================================================
// Engine, Storage, Settings, Trash, and Benchmark Interfaces
// ============================================================================

interface BatchCompressionGateway {
    val batchProgress: Flow<BatchProgressSnapshot>
    val deleteConsentRequests: Flow<IntentSender>

    suspend fun inspectFiles(uris: List<Uri>): List<CompressFileItem>
    suspend fun inspectFolder(treeUri: Uri): List<CompressFileItem>

    suspend fun startBatch(
        items: List<CompressFileItem>,
        options: CompressJobOptions,
        originalsPolicy: OriginalsPolicy,
        notificationsEnabled: Boolean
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
}

interface TrashGateway {
    val trashItems: Flow<List<TrashItem>>
    suspend fun restoreFromTrash(trashItemId: String): Boolean
    suspend fun purgeExpiredTrash(): Int
}

data class BenchmarkResult(
    val throughputMbPerSec: Float,
    val engineLabel: String,
    val totalInputBytes: Long,
    val totalOutputBytes: Long,
    val elapsedMillis: Long
)

interface BenchmarkGateway {
    suspend fun runTenImageBenchmark(turboMode: Boolean, quality: Int): BenchmarkResult
}
