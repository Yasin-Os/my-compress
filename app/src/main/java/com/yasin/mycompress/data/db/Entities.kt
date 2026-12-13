package com.yasin.mycompress.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "compression_history",
    indices = [Index(value = ["mediaKind"]), Index(value = ["completedAtMillis"])]
)
data class CompressionHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val fileName: String,
    val sourceUri: String,
    val outputUri: String,
    val mimeType: String = "application/octet-stream",
    val mediaKind: String,
    val engineUsed: String,
    val originalBytes: Long,
    val compressedBytes: Long,
    val savedBytes: Long,
    val completedAtMillis: Long
)

@Entity(
    tableName = "trash_entries",
    indices = [Index(value = ["expiresAtMillis"])]
)
data class TrashEntryEntity(
    @PrimaryKey val id: String,
    val originalName: String,
    val mimeType: String,
    val originalUri: String,
    val parentTreeUri: String?,
    val trashFilePath: String,
    val originalSizeBytes: Long,
    val trashedAtMillis: Long,
    val expiresAtMillis: Long
)

@Entity(
    tableName = "watched_folders",
    indices = [Index(value = ["treeUri"], unique = true)]
)
data class WatchedFolderEntity(
    @PrimaryKey val id: String,
    val treeUri: String,
    val displayName: String,
    val enabled: Boolean = true,
    val autoCompressedCount: Int = 0,
    val totalSavedBytes: Long = 0L,
    val lastScanMillis: Long? = null,
    val addedAtMillis: Long
)

/**
 * Tracks files already present or already processed in a watched target folder
 * to strictly enforce the "only-new-files" auto-compress rule across app restarts and reboots.
 */
@Entity(
    tableName = "watched_folder_seen_files",
    indices = [Index(value = ["folderId"])]
)
data class SeenFolderFileEntity(
    @PrimaryKey val compositeKey: String,
    val folderId: String,
    val documentUri: String,
    val fileName: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long
)

data class SavedTotalsProjection(
    val totalSavedBytes: Long?,
    val imageSavedBytes: Long?,
    val videoSavedBytes: Long?,
    val archiveSavedBytes: Long?,
    val totalCompressedFiles: Int,
    val imageCount: Int = 0,
    val videoCount: Int = 0,
    val documentCount: Int = 0
)
