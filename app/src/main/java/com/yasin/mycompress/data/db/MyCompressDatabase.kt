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
            COALESCE(SUM(CASE WHEN mediaKind = 'ARCHIVE_CANDIDATE' THEN savedBytes ELSE 0 END), 0) AS archiveSavedBytes,
            COUNT(*) AS totalCompressedFiles
        FROM compression_history
        """
    )
    fun observeSavedTotals(): Flow<SavedTotalsProjection>

    @Query("SELECT * FROM compression_history ORDER BY completedAtMillis DESC LIMIT 100")
    fun observeRecentHistory(): Flow<List<CompressionHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrashEntry(entry: TrashEntryEntity)

    @Query("SELECT * FROM trash_entries ORDER BY trashedAtMillis DESC")
    fun observeTrashEntries(): Flow<List<TrashEntryEntity>>

    @Query("SELECT * FROM trash_entries WHERE id = :id LIMIT 1")
    suspend fun getTrashEntryById(id: String): TrashEntryEntity?

    @Query("SELECT * FROM trash_entries WHERE expiresAtMillis <= :nowMillis")
    suspend fun getExpiredTrashEntries(nowMillis: Long): List<TrashEntryEntity>

    @Query("DELETE FROM trash_entries WHERE id = :id")
    suspend fun deleteTrashEntryById(id: String)
}

@Database(
    entities = [CompressionHistoryEntity::class, TrashEntryEntity::class],
    version = 1,
    exportSchema = false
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
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
