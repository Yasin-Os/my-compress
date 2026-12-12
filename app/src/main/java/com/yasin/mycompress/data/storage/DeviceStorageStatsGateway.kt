package com.yasin.mycompress.data.storage

import android.os.Environment
import android.os.StatFs
import com.yasin.mycompress.data.db.MyCompressDao
import com.yasin.mycompress.ui.contract.HistoryLogItem
import com.yasin.mycompress.ui.contract.MediaKind
import com.yasin.mycompress.ui.contract.SavedTotals
import com.yasin.mycompress.ui.contract.StorageOverview
import com.yasin.mycompress.ui.contract.StorageStatsGateway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class DeviceStorageStatsGateway(
    private val dao: MyCompressDao
) : StorageStatsGateway {

    override val savedTotals: Flow<SavedTotals> = dao.observeSavedTotals()
        .map { proj ->
            SavedTotals(
                totalSavedBytes = proj.totalSavedBytes ?: 0L,
                imageSavedBytes = proj.imageSavedBytes ?: 0L,
                videoSavedBytes = proj.videoSavedBytes ?: 0L,
                archiveSavedBytes = proj.archiveSavedBytes ?: 0L,
                totalCompressedFiles = proj.totalCompressedFiles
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
}
