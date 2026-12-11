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

data class SavedTotalsProjection(
    val totalSavedBytes: Long?,
    val imageSavedBytes: Long?,
    val archiveSavedBytes: Long?,
    val totalCompressedFiles: Int
)
