package com.yasin.mycompress.data.storage

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import com.yasin.mycompress.data.db.MyCompressDao
import com.yasin.mycompress.ui.contract.HistoryLogItem
import com.yasin.mycompress.ui.contract.MediaKind
import com.yasin.mycompress.ui.contract.MediaSampleStats
import com.yasin.mycompress.ui.contract.SavedTotals
import com.yasin.mycompress.ui.contract.StorageOverview
import com.yasin.mycompress.ui.contract.StorageStatsGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class DeviceStorageStatsGateway(
    private val dao: MyCompressDao,
    private val context: Context? = null
) : StorageStatsGateway {

    override val savedTotals: Flow<SavedTotals> = dao.observeSavedTotals()
        .map { proj ->
            SavedTotals(
                totalSavedBytes = proj.totalSavedBytes ?: 0L,
                imageSavedBytes = proj.imageSavedBytes ?: 0L,
                videoSavedBytes = proj.videoSavedBytes ?: 0L,
                archiveSavedBytes = proj.archiveSavedBytes ?: 0L,
                totalCompressedFiles = proj.totalCompressedFiles,
                imageCount = proj.imageCount,
                videoCount = proj.videoCount,
                documentCount = proj.documentCount
            )
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    override val recentHistory: Flow<List<HistoryLogItem>> = dao.observeRecentHistory()
        .map { list ->
            list.map { entity ->
                HistoryLogItem(
                    id = entity.id,
                    fileName = entity.fileName,
                    outputUriString = entity.outputUri,
                    mimeType = entity.mimeType,
                    mediaKind = runCatching { MediaKind.valueOf(entity.mediaKind) }
                        .getOrDefault(MediaKind.IMAGE),
                    engineUsed = entity.engineUsed,
                    originalBytes = entity.originalBytes,
                    compressedBytes = entity.compressedBytes,
                    savedBytes = entity.savedBytes,
                    timestampMillis = entity.completedAtMillis
                )
            }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    override suspend fun getDeviceStorageOverview(): StorageOverview = withContext(Dispatchers.IO) {
        runCatching {
            val statFs = StatFs(Environment.getDataDirectory().absolutePath)
            StorageOverview(
                totalBytes = statFs.totalBytes,
                freeBytes = statFs.availableBytes
            )
        }.getOrDefault(StorageOverview())
    }

    override suspend fun sampleDeviceMediaStats(): MediaSampleStats = withContext(Dispatchers.IO) {
        val appContext = context ?: return@withContext MediaSampleStats()
        val resolver = appContext.contentResolver

        var photoBytes = MediaSampleStats.DEFAULT_SAMPLE_PHOTO_BYTES
        var photoCount = 0
        var photoLabel = "typical photo"

        runCatching {
            val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                arrayOf(
                    MediaStore.Images.Media.SIZE,
                    MediaStore.MediaColumns.RELATIVE_PATH
                )
            } else {
                arrayOf(MediaStore.Images.Media.SIZE)
            }
            resolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val sizeCol = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
                val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else {
                    -1
                }
                var sum = 0L
                var count = 0
                var scanned = 0
                while (cursor.moveToNext() && count < MAX_PHOTO_SAMPLES && scanned < 120) {
                    scanned++
                    val relPath = if (pathCol >= 0 && !cursor.isNull(pathCol)) {
                        cursor.getString(pathCol) ?: ""
                    } else {
                        ""
                    }
                    if (relPath.contains("Compressed", ignoreCase = true)) continue
                    val sz = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                    if (sz in 80_000L..80_000_000L) {
                        sum += sz
                        count++
                    }
                }
                if (count > 0) {
                    photoBytes = (sum / count).coerceAtLeast(80_000L)
                    photoCount = count
                    photoLabel = "your photos ($count recent)"
                }
            }
        }

        var videoBytes = MediaSampleStats.DEFAULT_SAMPLE_VIDEO_BYTES
        var videoDurationMs = MediaSampleStats.DEFAULT_SAMPLE_VIDEO_DURATION_MS
        var videoW = 1920
        var videoH = 1080
        var videoCount = 0
        var videoLabel = "typical 20s clip"

        runCatching {
            val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                arrayOf(
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.WIDTH,
                    MediaStore.Video.Media.HEIGHT,
                    MediaStore.MediaColumns.RELATIVE_PATH
                )
            } else {
                arrayOf(
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.WIDTH,
                    MediaStore.Video.Media.HEIGHT
                )
            }
            resolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val durCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val wCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val hCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else {
                    -1
                }
                var sumBytes = 0L
                var sumDur = 0L
                var count = 0
                var capturedDims = false
                var scanned = 0
                while (cursor.moveToNext() && count < MAX_VIDEO_SAMPLES && scanned < 60) {
                    scanned++
                    val relPath = if (pathCol >= 0 && !cursor.isNull(pathCol)) {
                        cursor.getString(pathCol) ?: ""
                    } else {
                        ""
                    }
                    if (relPath.contains("Compressed", ignoreCase = true)) continue
                    val sz = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                    val dur = if (durCol >= 0 && !cursor.isNull(durCol)) cursor.getLong(durCol) else 0L
                    if (sz >= 250_000L && dur >= 1_000L) {
                        sumBytes += sz
                        sumDur += dur
                        count++
                        if (!capturedDims && wCol >= 0 && hCol >= 0) {
                            val w = cursor.getInt(wCol)
                            val h = cursor.getInt(hCol)
                            if (w >= 240 && h >= 240) {
                                videoW = w
                                videoH = h
                                capturedDims = true
                            }
                        }
                    }
                }
                if (count > 0) {
                    videoBytes = (sumBytes / count).coerceAtLeast(250_000L)
                    videoDurationMs = (sumDur / count).coerceAtLeast(1_000L)
                    videoCount = count
                    videoLabel = "your videos ($count recent)"
                }
            }
        }

        MediaSampleStats(
            samplePhotoBytes = photoBytes,
            photoSampleCount = photoCount,
            photoSourceLabel = photoLabel,
            sampleVideoBytes = videoBytes,
            sampleVideoDurationMillis = videoDurationMs,
            sampleVideoWidth = videoW,
            sampleVideoHeight = videoH,
            videoSampleCount = videoCount,
            videoSourceLabel = videoLabel
        )
    }

    override suspend fun clearCompressionHistory() = withContext(Dispatchers.IO) {
        // P1-29: tolerate failure, never swallow cancellation.
        runCatching { dao.clearAllHistory() }
            .onFailure { err -> if (err is CancellationException) throw err }
        Unit
    }

    private companion object {
        const val MAX_PHOTO_SAMPLES = 24
        const val MAX_VIDEO_SAMPLES = 10
    }
}
