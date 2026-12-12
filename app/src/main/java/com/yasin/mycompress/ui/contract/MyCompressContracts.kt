package com.yasin.mycompress.ui.contract

import android.content.IntentSender
import android.net.Uri
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.Flow
import java.io.File
import kotlin.math.pow

/**
 * App-wide light / dark / system theme mode persisted in DataStore.
 */
enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

/**
 * Curated Material 3 accent color presets + full user-created CUSTOM color mode persisted in DataStore.
 */
enum class AccentPalette(val label: String, val swatchHex: Long) {
    EMERALD("Emerald", 0xFF006B5A),
    OCEAN("Ocean", 0xFF0061A4),
    VIOLET("Violet", 0xFF6750A4),
    AMBER("Amber", 0xFF8B5000),
    ROSE("Rose", 0xFF9C4146),
    DYNAMIC("Wallpaper", 0xFF3B6939),
    CUSTOM("Custom", 0xFF006B5A)
}

/**
 * Target quality presets for photo and video compression.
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
 * Target maximum long-edge resolution for photo and video downscaling (4K fully supported).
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
    val shortHint: String
) {
    MOVE_TO_TRASH_7_DAYS(
        title = "7-day Trash (Default)",
        shortHint = "Recoverable for 7 days, then auto-cleaned."
    ),
    KEEP_ORIGINAL(
        title = "Keep original",
        shortHint = "Keeps original and saves smaller copy in Compressed/."
    ),
    DELETE_AFTER_VERIFY(
        title = "Delete after verify",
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
    val customVideoBitrateKbps: Int? = null,
    val preferHevcHardware: Boolean = true,
    val archiveZstdLevel: Int = 3,
    val archiveFormat: ArchiveFormat = ArchiveFormat.ZSTD_SINGLE,
    val skipDuplicates: Boolean = true
)

@Immutable
data class CompressSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val accentPalette: AccentPalette = AccentPalette.EMERALD,
    /** Opaque 32-bit ARGB (0xFFRRGGBB) primary/accent color chosen in the Custom Theme Builder. */
    val customPrimaryArgb: Int = DEFAULT_CUSTOM_PRIMARY_ARGB,
    /** When true, derives background & card surface tints from [customSurfaceTintArgb]. */
    val useCustomSurfaceTint: Boolean = false,
    /** Opaque 32-bit ARGB (0xFFRRGGBB) seed for custom background & card surface tint. */
    val customSurfaceTintArgb: Int = DEFAULT_CUSTOM_SURFACE_TINT_ARGB,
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
    /** User-chosen SAF base tree URI for `Compressed/Photos|Videos|Archives`; null = `Download/Compressed`. */
    val outputBaseTreeUri: String? = null,
    val outputBaseLabel: String = DEFAULT_COMPRESSED_FOLDER_LABEL,
    val calibratedMozJpegSavingRatioQ82: Float = 0.62f,
    val calibratedTurboSavingRatioQ82: Float = 0.50f,
    val autoChargingOnly: Boolean = false,
    val autoIdleOnly: Boolean = false,
    val checkUpdatesEnabled: Boolean = true,
    val lastUpdateCheckEpochMillis: Long = 0L,
    val dismissedUpdateVersionCode: Int = 0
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

    companion object {
        const val DEFAULT_COMPRESSED_FOLDER_LABEL = "Download/Compressed"
        const val DEFAULT_CUSTOM_PRIMARY_ARGB: Int = 0xFF006B5A.toInt()
        const val DEFAULT_CUSTOM_SURFACE_TINT_ARGB: Int = 0xFFF3FAF7.toInt()
    }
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
        get() = if (status == FileJobStatus.DONE && compressedSizeBytes != null && compressedSizeBytes < originalSizeBytes) {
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
 * Pure O(N) live savings estimator calibrated from on-device Benchmark ratios.
 * Accounts for already-low-bitrate videos so estimates stay realistic and never negative.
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
            val estOutputBytes = ((customKbps + 96) * 1000.0 / 8.0) * durationSec
            if (estOutputBytes >= item.originalSizeBytes.toDouble()) return 0f
            val savedFrac = 1.0 - (estOutputBytes / item.originalSizeBytes.toDouble())
            return savedFrac.toFloat().coerceIn(0f, 0.90f)
        }
        val normalized = ((100 - quality).coerceIn(3, 90) / 18f).pow(0.72f) * 0.60f
        val combined = normalized + (1f - normalized) * (resBoost * 0.85f)
        return combined.coerceIn(0.15f, 0.88f)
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
    val installedVersionName: String = "0.5.0",
    val installedVersionCode: Int = 5,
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
    val lastDoneOutputUri: String? = null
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

            for (item in files) {
                totalBytes += item.originalSizeBytes
                if (item.isDuplicate) duplicates++
                when (item.kind) {
                    MediaKind.IMAGE -> images++
                    MediaKind.VIDEO -> videos++
                    MediaKind.ARCHIVE_CANDIDATE -> archives++
                    MediaKind.ALREADY_COMPRESSED -> Unit
                }
                if (item.status == FileJobStatus.DONE) {
                    savedDone++
                    when (item.kind) {
                        MediaKind.IMAGE -> doneImg = true
                        MediaKind.VIDEO -> doneVid = true
                        MediaKind.ARCHIVE_CANDIDATE -> doneArch = true
                        MediaKind.ALREADY_COMPRESSED -> Unit
                    }
                    if (!item.outputUriString.isNullOrBlank()) {
                        lastOutUri = item.outputUriString
                    }
                } else if (item.status == FileJobStatus.SKIPPED &&
                    item.statusNote?.contains("Already small", ignoreCase = true) == true
                ) {
                    skippedSmall++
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
                lastDoneOutputUri = lastOutUri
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
    val update: UpdateUiState = UpdateUiState(),
    val isInspectingSelection: Boolean = false
) {
    private val summary: BatchFilesSummary = BatchFilesSummary.of(files)

    val visibleHomeUpdate: UpdateReleaseInfo?
        get() {
            if (!settings.checkUpdatesEnabled) return null
            val candidate = update.availableUpdate ?: return null
            return if (candidate.versionCode > update.installedVersionCode &&
                candidate.versionCode > settings.dismissedUpdateVersionCode
            ) {
                candidate
            } else {
                null
            }
        }

    val progressFraction: Float
        get() = if (totalActionableCount > 0) {
            (completedCount.toFloat() / totalActionableCount.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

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
}

sealed interface MyCompressUiEvent {
    data class ShowMessage(val message: String) : MyCompressUiEvent
    data object OpenCompressSetup : MyCompressUiEvent
    data class RequestSystemDeleteConsent(val intentSender: IntentSender) : MyCompressUiEvent
    data class InstallVerifiedUpdateApk(val apkFilePath: String) : MyCompressUiEvent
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
