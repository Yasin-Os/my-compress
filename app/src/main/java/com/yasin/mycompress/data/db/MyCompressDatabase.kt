package com.yasin.mycompress.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface MyCompressDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: CompressionHistoryEntity): Long

    @Query(
        """
        SELECT
            COALESCE(SUM(savedBytes), 0) AS totalSavedBytes,
            COALESCE(SUM(CASE WHEN mediaKind = 'IMAGE' THEN savedBytes ELSE 0 END), 0) AS imageSavedBytes,
            COALESCE(SUM(CASE WHEN mediaKind = 'VIDEO' THEN savedBytes ELSE 0 END), 0) AS videoSavedBytes,
            COALESCE(SUM(CASE WHEN mediaKind = 'ARCHIVE_CANDIDATE' THEN savedBytes ELSE 0 END), 0) AS archiveSavedBytes,
            COUNT(*) AS totalCompressedFiles,
            COALESCE(SUM(CASE WHEN mediaKind = 'IMAGE' THEN 1 ELSE 0 END), 0) AS imageCount,
            COALESCE(SUM(CASE WHEN mediaKind = 'VIDEO' THEN 1 ELSE 0 END), 0) AS videoCount,
            COALESCE(SUM(CASE WHEN mediaKind = 'ARCHIVE_CANDIDATE' THEN 1 ELSE 0 END), 0) AS documentCount
        FROM compression_history
        """
    )
    fun observeSavedTotals(): Flow<SavedTotalsProjection>

    @Query("SELECT * FROM compression_history ORDER BY completedAtMillis DESC LIMIT 100")
    fun observeRecentHistory(): Flow<List<CompressionHistoryEntity>>

    @Query("DELETE FROM compression_history")
    suspend fun clearAllHistory()

    // 7-Day Trash
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrashEntry(entry: TrashEntryEntity)

    @Query("SELECT * FROM trash_entries ORDER BY trashedAtMillis DESC")
    fun observeTrashEntries(): Flow<List<TrashEntryEntity>>

    @Query("SELECT * FROM trash_entries")
    suspend fun getAllTrashEntries(): List<TrashEntryEntity>

    @Query("SELECT * FROM trash_entries WHERE id = :id LIMIT 1")
    suspend fun getTrashEntryById(id: String): TrashEntryEntity?

    @Query("SELECT * FROM trash_entries WHERE expiresAtMillis <= :nowMillis")
    suspend fun getExpiredTrashEntries(nowMillis: Long): List<TrashEntryEntity>

    @Query("DELETE FROM trash_entries WHERE id = :id")
    suspend fun deleteTrashEntryById(id: String)

    @Query("DELETE FROM trash_entries")
    suspend fun deleteAllTrashEntries()

    // Target-Folder Auto-Compress
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchedFolder(folder: WatchedFolderEntity)

    @Query("SELECT * FROM watched_folders ORDER BY addedAtMillis DESC")
    fun observeWatchedFolders(): Flow<List<WatchedFolderEntity>>

    @Query("SELECT * FROM watched_folders")
    suspend fun getAllWatchedFolders(): List<WatchedFolderEntity>

    @Query("SELECT * FROM watched_folders WHERE enabled = 1")
    suspend fun getEnabledWatchedFolders(): List<WatchedFolderEntity>

    @Query("SELECT * FROM watched_folders WHERE treeUri = :treeUri LIMIT 1")
    suspend fun getWatchedFolderByUri(treeUri: String): WatchedFolderEntity?

    @Query("UPDATE watched_folders SET enabled = :enabled WHERE id = :id")
    suspend fun setWatchedFolderEnabled(id: String, enabled: Boolean)

    @Query(
        """
        UPDATE watched_folders
        SET autoCompressedCount = autoCompressedCount + :addedCount,
            totalSavedBytes = totalSavedBytes + :addedSavedBytes,
            lastScanMillis = :scanMillis
        WHERE id = :id
        """
    )
    suspend fun recordWatchedFolderScanResult(
        id: String,
        addedCount: Int,
        addedSavedBytes: Long,
        scanMillis: Long
    )

    @Query("DELETE FROM watched_folders WHERE id = :id")
    suspend fun deleteWatchedFolder(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSeenFiles(files: List<SeenFolderFileEntity>)

    @Query("SELECT compositeKey FROM watched_folder_seen_files WHERE folderId = :folderId")
    suspend fun getSeenKeysForFolder(folderId: String): List<String>

    @Query("DELETE FROM watched_folder_seen_files WHERE folderId = :folderId")
    suspend fun deleteSeenFilesForFolder(folderId: String)

    // P1-36: seen-table pruning. There is deliberately no age/count-based
    // delete: the table has no seen-at timestamp, and deleting the row of a
    // file that still exists would make auto-compress treat it as new and
    // re-compress it. Rows are pruned only when provably stale — their
    // folder is gone, their file was absent from a complete traversal, or
    // they are superseded retry/skip marker rows (exact keys, chunked by
    // the caller to stay under SQLite's variable limit).
    @Query(
        """
        DELETE FROM watched_folder_seen_files
        WHERE folderId NOT IN (SELECT id FROM watched_folders)
        """
    )
    suspend fun deleteOrphanedSeenFiles()

    @Query("DELETE FROM watched_folder_seen_files WHERE compositeKey IN (:keys)")
    suspend fun deleteSeenFilesByKeys(keys: List<String>)
}

@Database(
    entities = [
        CompressionHistoryEntity::class,
        TrashEntryEntity::class,
        WatchedFolderEntity::class,
        SeenFolderFileEntity::class
    ],
    version = 2,
    // Schema export is ON so the next version bump can ship a real Migration
    // (generated schema JSON lands in app/schemas via room.schemaLocation).
    exportSchema = true
)
abstract class MyCompressDatabase : RoomDatabase() {
    abstract fun dao(): MyCompressDao

    companion object {
        @Volatile
        private var INSTANCE: MyCompressDatabase? = null

        fun getInstance(context: Context): MyCompressDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MyCompressDatabase::class.java,
                    "my_compress.db"
                )
                    // NO blanket destructive fallback: a future version bump
                    // without an explicit Migration must fail loudly in
                    // testing instead of silently wiping Trash entries,
                    // watched folders and seen-file records on user devices.
                    // Add a Migration(2, 3) + addMigrations(...) when bumping.
                    // Destructive fallback remains only for downgrades, where
                    // Room cannot open a newer schema at all.
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build().also { INSTANCE = it }
            }
        }
    }
}
