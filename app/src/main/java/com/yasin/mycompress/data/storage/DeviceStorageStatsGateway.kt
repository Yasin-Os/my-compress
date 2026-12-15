package com.yasin.mycompress.data.storage

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.core.content.ContextCompat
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

        // P2-85: without media permission MediaStore silently returns only
        // this app's own rows, so the sample would be biased yet labelled
        // "your photos". Gate the query on the real permission and say so
        // in the label when it is missing (defaults stay clearly typical).
        if (!hasMediaPermission(appContext, images = true)) {
            photoLabel = "typical photo (no media permission)"
        } else runCatching {
            val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                arrayOf(
                    MediaStore.Images.Media.SIZE,
                    MediaStore.MediaColumns.RELATIVE_PATH
                )
            } else {
                arrayOf(MediaStore.Images.Media.SIZE)
            }
            // P2-85: LIMIT in the query itself — the provider must not
            // materialize a cursor over the whole library just so the loop
            // below can stop after MAX_PHOTO_SCAN_ROWS rows.
            resolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                recentFirstQueryArgs(
                    MediaStore.Images.Media.DATE_ADDED, MAX_PHOTO_SCAN_ROWS
                ),
                null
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
                while (cursor.moveToNext() && count < MAX_PHOTO_SAMPLES &&
                    scanned < MAX_PHOTO_SCAN_ROWS
                ) {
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
        }.onFailure { err ->
            if (err is CancellationException) throw err
            if (err is SecurityException) {
                photoLabel = "typical photo (no media permission)"
            }
        }

        var videoBytes = MediaSampleStats.DEFAULT_SAMPLE_VIDEO_BYTES
        var videoDurationMs = MediaSampleStats.DEFAULT_SAMPLE_VIDEO_DURATION_MS
        var videoW = 1920
        var videoH = 1080
        var videoCount = 0
        var videoLabel = "typical 20s clip"

        if (!hasMediaPermission(appContext, images = false)) {
            videoLabel = "typical 20s clip (no media permission)"
        } else runCatching {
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
                recentFirstQueryArgs(
                    MediaStore.Video.Media.DATE_ADDED, MAX_VIDEO_SCAN_ROWS
                ),
                null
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
                while (cursor.moveToNext() && count < MAX_VIDEO_SAMPLES &&
                    scanned < MAX_VIDEO_SCAN_ROWS
                ) {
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
        }.onFailure { err ->
            if (err is CancellationException) throw err
            if (err is SecurityException) {
                videoLabel = "typical 20s clip (no media permission)"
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

    override suspend fun clearCompressionHistory(): Boolean = withContext(Dispatchers.IO) {
        // P2-83: report the real outcome so the UI only claims success
        // when the history was actually cleared. Never swallow cancellation.
        runCatching { dao.clearAllHistory() }
            .onFailure { err -> if (err is CancellationException) throw err }
            .isSuccess
    }

    /** P2-85: newest-first query args with a provider-side LIMIT. */
    private fun recentFirstQueryArgs(sortColumn: String, limit: Int): Bundle =
        Bundle().apply {
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(sortColumn))
            putInt(
                ContentResolver.QUERY_ARG_SORT_DIRECTION,
                ContentResolver.QUERY_SORT_DIRECTION_DESCENDING
            )
            putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
        }

    /**
     * P2-85: true only when the user actually granted media read access
     * (full or selected-photos partial access on API 34+). Without it the
     * MediaStore sample is not the user's library and must not be labelled
     * as such.
     */
    private fun hasMediaPermission(context: Context, images: Boolean): Boolean {
        fun granted(permission: String): Boolean =
            ContextCompat.checkSelfPermission(context, permission) ==
                PackageManager.PERMISSION_GRANTED
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                granted(
                    if (images) Manifest.permission.READ_MEDIA_IMAGES
                    else Manifest.permission.READ_MEDIA_VIDEO
                ) || granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                granted(
                    if (images) Manifest.permission.READ_MEDIA_IMAGES
                    else Manifest.permission.READ_MEDIA_VIDEO
                )
            else -> granted(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    private companion object {
        const val MAX_PHOTO_SAMPLES = 24
        const val MAX_VIDEO_SAMPLES = 10
        // Rows examined at most (query LIMIT + loop cap share these).
        const val MAX_PHOTO_SCAN_ROWS = 120
        const val MAX_VIDEO_SCAN_ROWS = 60
    }
}
