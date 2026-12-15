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

/**
 * P2-84: marker [CompressionHistoryEntity.engineUsed] value for lifetime
 * rollup rows. When old history rows are pruned to bound table growth, their
 * per-kind savedBytes sum and file count are folded into one rollup row per
 * mediaKind (count encoded in [CompressionHistoryEntity.originalBytes],
 * completedAtMillis = 0) so the lifetime totals the UI shows never shrink.
 * Rollup rows are excluded from recent-history and from further pruning.
 * The literal must stay in sync with the SQL below.
 */
const val HISTORY_ROLLUP_ENGINE = "__lifetime_rollup__"

/** Per-kind aggregate of history rows about to be pruned (P2-84). */
data class HistoryRollupProjection(
    val mediaKind: String,
    val savedBytes: Long?,
    val fileCount: Long
)

@Dao
interface MyCompressDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: CompressionHistoryEntity): Long

    // P2-84: totals scan is bounded because pruneHistoryKeepingRecent()
    // caps the table at ~MAX_HISTORY_ROWS + one rollup row per mediaKind.
    // A rollup row contributes its encoded file count instead of 1.
    @Query(
        """
        SELECT
            COALESCE(SUM(savedBytes), 0) AS totalSavedBytes,
            COALESCE(SUM(CASE WHEN mediaKind = 'IMAGE' THEN savedBytes ELSE 0 END), 0) AS imageSavedBytes,
            COALESCE(SUM(CASE WHEN mediaKind = 'VIDEO' THEN savedBytes ELSE 0 END), 0) AS videoSavedBytes,
            COALESCE(SUM(CASE WHEN mediaKind = 'ARCHIVE_CANDIDATE' THEN savedBytes ELSE 0 END), 0) AS archiveSavedBytes,
            COALESCE(SUM(CASE WHEN engineUsed = '__lifetime_rollup__' THEN originalBytes ELSE 1 END), 0) AS totalCompressedFiles,
            COALESCE(SUM(CASE WHEN mediaKind = 'IMAGE' THEN (CASE WHEN engineUsed = '__lifetime_rollup__' THEN originalBytes ELSE 1 END) ELSE 0 END), 0) AS imageCount,
            COALESCE(SUM(CASE WHEN mediaKind = 'VIDEO' THEN (CASE WHEN engineUsed = '__lifetime_rollup__' THEN originalBytes ELSE 1 END) ELSE 0 END), 0) AS videoCount,
            COALESCE(SUM(CASE WHEN mediaKind = 'ARCHIVE_CANDIDATE' THEN (CASE WHEN engineUsed = '__lifetime_rollup__' THEN originalBytes ELSE 1 END) ELSE 0 END), 0) AS documentCount
        FROM compression_history
        """
    )
    fun observeSavedTotals(): Flow<SavedTotalsProjection>

    @Query(
        """
        SELECT * FROM compression_history
        WHERE engineUsed != '__lifetime_rollup__'
        ORDER BY completedAtMillis DESC LIMIT 100
        """
    )
    fun observeRecentHistory(): Flow<List<CompressionHistoryEntity>>

    @Query("DELETE FROM compression_history")
    suspend fun clearAllHistory()

    @Query("SELECT COUNT(*) FROM compression_history")
    suspend fun countHistoryRows(): Int

    /** Aggregate (per mediaKind) of non-rollup rows older than the newest [keep]. */
    @Query(
        """
        SELECT mediaKind,
               COALESCE(SUM(savedBytes), 0) AS savedBytes,
               COUNT(*) AS fileCount
        FROM compression_history
        WHERE engineUsed != '__lifetime_rollup__'
          AND id NOT IN (
              SELECT id FROM compression_history
              WHERE engineUsed != '__lifetime_rollup__'
              ORDER BY completedAtMillis DESC, id DESC
              LIMIT :keep
          )
        GROUP BY mediaKind
        """
    )
    suspend fun historyRollupCandidates(keep: Int): List<HistoryRollupProjection>

    /** Delete non-rollup rows older than the newest [keep]. */
    @Query(
        """
        DELETE FROM compression_history
        WHERE engineUsed != '__lifetime_rollup__'
          AND id NOT IN (
              SELECT id FROM compression_history
              WHERE engineUsed != '__lifetime_rollup__'
              ORDER BY completedAtMillis DESC, id DESC
              LIMIT :keep
          )
        """
    )
    suspend fun deleteHistoryOlderThanRecent(keep: Int): Int

    @Query(
        """
        SELECT * FROM compression_history
        WHERE engineUsed = '__lifetime_rollup__' AND mediaKind = :mediaKind
        LIMIT 1
        """
    )
    suspend fun getHistoryRollup(mediaKind: String): CompressionHistoryEntity?

    @Query(
        """
        UPDATE compression_history
        SET savedBytes = savedBytes + :addedSavedBytes,
            originalBytes = originalBytes + :addedFileCount
        WHERE id = :id
        """
    )
    suspend fun addToHistoryRollup(id: Long, addedSavedBytes: Long, addedFileCount: Long)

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

/** Newest history rows kept verbatim; older rows fold into rollups (P2-84). */
const val MAX_HISTORY_ROWS_KEPT = 1_000

/** Prune only once the table exceeds the cap by this margin (amortized). */
const val HISTORY_PRUNE_SLACK_ROWS = 200

/**
 * P2-84: bound compression_history growth without losing lifetime totals.
 * No-op until the table passes [MAX_HISTORY_ROWS_KEPT] + slack; then the
 * rows beyond the newest [MAX_HISTORY_ROWS_KEPT] are aggregated per
 * mediaKind into rollup rows and deleted, so observeSavedTotals() scans at
 * most ~cap + slack + #kinds rows instead of the whole lifetime history.
 *
 * Rollup-insert runs before the delete: a process death in between can only
 * double-count the pruned slice in totals (never lose it, never touch user
 * files), and the next prune deletes the originals. Best-effort by design —
 * callers wrap in runCatching and a failure just retries on the next insert.
 * Seen-table growth is handled separately (P1-36 pruning in the auto
 * gateway); seen rows of still-existing files are deliberately never
 * capped here, deleting one would re-compress that file as "new".
 */
suspend fun MyCompressDao.pruneHistoryKeepingRecent() {
    if (countHistoryRows() <= MAX_HISTORY_ROWS_KEPT + HISTORY_PRUNE_SLACK_ROWS) return
    val candidates = historyRollupCandidates(MAX_HISTORY_ROWS_KEPT)
    if (candidates.isEmpty()) return
    for (candidate in candidates) {
        if (candidate.fileCount <= 0L) continue
        // Fold into the existing rollup row for this kind when there is
        // one, so rollup rows stay at one per mediaKind forever instead
        // of growing by one per prune.
        val existingRollup = getHistoryRollup(candidate.mediaKind)
        if (existingRollup != null) {
            addToHistoryRollup(
                id = existingRollup.id,
                addedSavedBytes = candidate.savedBytes ?: 0L,
                addedFileCount = candidate.fileCount
            )
        } else {
            insertHistory(
                CompressionHistoryEntity(
                    fileName = "",
                    sourceUri = "",
                    outputUri = "",
                    mimeType = "application/octet-stream",
                    mediaKind = candidate.mediaKind,
                    engineUsed = HISTORY_ROLLUP_ENGINE,
                    // Encoded pruned-file count, read back by observeSavedTotals().
                    originalBytes = candidate.fileCount,
                    compressedBytes = 0L,
                    savedBytes = candidate.savedBytes ?: 0L,
                    completedAtMillis = 0L
                )
            )
        }
    }
    deleteHistoryOlderThanRecent(MAX_HISTORY_ROWS_KEPT)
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
