package com.yasin.mycompress.data.safety

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.yasin.mycompress.data.db.MyCompressDao
import com.yasin.mycompress.data.db.TrashEntryEntity
import com.yasin.mycompress.ui.contract.TrashGateway
import com.yasin.mycompress.ui.contract.TrashItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.ceil

class TrashManagerGateway(
    private val context: Context,
    private val dao: MyCompressDao,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) : TrashGateway {

    private val trashDir: File
        get() = File(context.filesDir, TRASH_FOLDER_NAME).apply { mkdirs() }


    /** Creates Download/Compressed/Trash visibly even before first trash. */
    fun ensurePublicTrashFolder() {
        runCatching {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, ".keep")
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                    android.os.Environment.DIRECTORY_DOWNLOADS + "/Compressed/Trash")
            }
            context.contentResolver.insert(
                android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        }
    }

    override val trashItems: Flow<List<TrashItem>> = dao.observeTrashEntries().map { entries ->
        val now = clockMillis()
        entries
            .filter { it.expiresAtMillis > now }
            .map { entry ->
                val remainingMillis = (entry.expiresAtMillis - now).coerceAtLeast(0L)
                val days = ceil(remainingMillis.toDouble() / MILLIS_PER_DAY.toDouble())
                    .toInt()
                    .coerceIn(1, RETENTION_DAYS)
                TrashItem(
                    id = entry.id,
                    originalName = entry.originalName,
                    originalSizeBytes = entry.originalSizeBytes,
                    daysRemaining = days
                )
            }
    }

    /**
     * Stages an exact byte-identical backup of [sourceUri] into app-private 7-day Trash
     * BEFORE any original file is overwritten or deleted.
     */
    suspend fun moveOriginalToTrash(
        sourceUri: Uri,
        parentTreeUri: Uri?,
        originalName: String,
        mimeType: String,
        expectedSizeBytes: Long
    ): TrashEntryEntity = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val safeName = originalName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val destFile = File(trashDir, "${id}_$safeName")

        val copiedBytes = copyUriToFile(sourceUri, destFile)
        if (copiedBytes <= 0L) {
            destFile.delete()
            throw IllegalStateException("Trash backup read 0 bytes from source")
        }

        val now = clockMillis()
        val entity = TrashEntryEntity(
            id = id,
            originalName = originalName,
            mimeType = mimeType,
            originalUri = sourceUri.toString(),
            parentTreeUri = parentTreeUri?.toString(),
            trashFilePath = destFile.absolutePath,
            originalSizeBytes = copiedBytes,
            trashedAtMillis = now,
            expiresAtMillis = now + RETENTION_MILLIS
        )
        dao.insertTrashEntry(entity)
        // Visible copy in Download/Compressed/Trash (his separate trash folder)
        runCatching { copyToPublicTrashFolder(destFile, originalName, mimeType) }
        entity
    }


    private fun copyToPublicTrashFolder(src: File, displayName: String, mimeType: String) {
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                android.os.Environment.DIRECTORY_DOWNLOADS + "/Compressed/Trash")
        }
        val uri = context.contentResolver.insert(
            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        context.contentResolver.openOutputStream(uri)?.use { out ->
            src.inputStream().use { it.copyTo(out) }
        }
    }

    override suspend fun restoreFromTrash(trashItemId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val entry = dao.getTrashEntryById(trashItemId) ?: return@withContext false
            val trashFile = File(entry.trashFilePath)
            if (!trashFile.exists() || trashFile.length() <= 0L || trashFile.length() != entry.originalSizeBytes) {
                return@withContext false
            }

            val restored = tryRestoreToOriginalUri(trashFile, Uri.parse(entry.originalUri), entry.originalSizeBytes) ||
                tryRestoreToParentTree(trashFile, entry) ||
                tryRestoreToMediaStore(trashFile, entry)

            if (restored) {
                runCatching { trashFile.delete() }
                dao.deleteTrashEntryById(entry.id)
            }
            restored
        } catch (t: Throwable) {
            com.yasin.mycompress.diagnostics.CrashReporter.recordNonFatal("TrashRestore", t)
            false
        }
    }

    override suspend fun purgeExpiredTrash(): Int = withContext(Dispatchers.IO) {
        try {
            val expired = dao.getExpiredTrashEntries(clockMillis())
            for (entry in expired) {
                runCatching { File(entry.trashFilePath).delete() }
                runCatching { dao.deleteTrashEntryById(entry.id) }
            }
            expired.size
        } catch (t: Throwable) {
            com.yasin.mycompress.diagnostics.CrashReporter.recordNonFatal("TrashPurge", t)
            0
        }
    }

    override suspend fun deleteTrashItem(trashItemId: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val entry = dao.getTrashEntryById(trashItemId) ?: return@withContext false
                runCatching { File(entry.trashFilePath).delete() }
                dao.deleteTrashEntryById(trashItemId)
                true
            } catch (t: Throwable) {
                com.yasin.mycompress.diagnostics.CrashReporter
                    .recordNonFatal("TrashDeleteItem", t)
                false
            }
        }

    override suspend fun emptyAllTrash(): Int = withContext(Dispatchers.IO) {
        try {
            val allEntries = dao.getAllTrashEntries()
            for (entry in allEntries) {
                runCatching { File(entry.trashFilePath).delete() }
            }
            runCatching {
                trashDir.listFiles()?.forEach { it.delete() }
            }
            dao.deleteAllTrashEntries()
            allEntries.size
        } catch (t: Throwable) {
            com.yasin.mycompress.diagnostics.CrashReporter.recordNonFatal("TrashEmptyAll", t)
            0
        }
    }

    private fun copyUriToFile(sourceUri: Uri, targetFile: File): Long {
        val input = if (sourceUri.scheme == "file") {
            FileInputStream(File(requireNotNull(sourceUri.path)))
        } else {
            requireNotNull(context.contentResolver.openInputStream(sourceUri)) {
                "Unable to open original stream for Trash backup: $sourceUri"
            }
        }
        input.use { inStream ->
            FileOutputStream(targetFile).use { outStream ->
                val buffer = ByteArray(STREAM_BUFFER_BYTES)
                var total = 0L
                while (true) {
                    val read = inStream.read(buffer)
                    if (read < 0) break
                    outStream.write(buffer, 0, read)
                    total += read
                }
                runCatching { outStream.fd.sync() }
                return total
            }
        }
    }

    private fun tryRestoreToOriginalUri(trashFile: File, targetUri: Uri, expectedBytes: Long): Boolean {
        return runCatching {
            val out = if (targetUri.scheme == "file") {
                FileOutputStream(File(requireNotNull(targetUri.path)), false)
            } else {
                context.contentResolver.openOutputStream(targetUri, "wt")
            } ?: return false

            val written = out.use { outStream ->
                FileInputStream(trashFile).use { inStream ->
                    inStream.copyTo(outStream, STREAM_BUFFER_BYTES)
                }
            }
            written == expectedBytes
        }.getOrDefault(false)
    }

    private fun tryRestoreToParentTree(trashFile: File, entry: TrashEntryEntity): Boolean {
        val parentUriStr = entry.parentTreeUri ?: return false
        return runCatching {
            val treeDoc = DocumentFile.fromTreeUri(context, Uri.parse(parentUriStr)) ?: return false
            val existing = treeDoc.findFile(entry.originalName)
            val targetDoc = existing ?: treeDoc.createFile(entry.mimeType, entry.originalName) ?: return false
            context.contentResolver.openOutputStream(targetDoc.uri, "wt")?.use { outStream ->
                FileInputStream(trashFile).use { inStream ->
                    inStream.copyTo(outStream, STREAM_BUFFER_BYTES) == entry.originalSizeBytes
                }
            } ?: false
        }.getOrDefault(false)
    }

    private fun tryRestoreToMediaStore(trashFile: File, entry: TrashEntryEntity): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return runCatching {
            val isImage = entry.mimeType.startsWith("image/")
            val isVideo = entry.mimeType.startsWith("video/")
            val collection = when {
                isImage -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                isVideo -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                else -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val relPath = when {
                isImage -> "${Environment.DIRECTORY_PICTURES}/MyCompressRestored"
                isVideo -> "${Environment.DIRECTORY_MOVIES}/MyCompressRestored"
                else -> "${Environment.DIRECTORY_DOWNLOADS}/MyCompressRestored"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, entry.originalName)
                put(MediaStore.MediaColumns.MIME_TYPE, entry.mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val inserted = context.contentResolver.insert(collection, values) ?: return false
            val ok = context.contentResolver.openOutputStream(inserted, "wt")?.use { outStream ->
                FileInputStream(trashFile).use { inStream ->
                    inStream.copyTo(outStream, STREAM_BUFFER_BYTES) == entry.originalSizeBytes
                }
            } ?: false
            if (!ok) {
                context.contentResolver.delete(inserted, null, null)
                return false
            }
            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            context.contentResolver.update(inserted, publishValues, null, null)
            true
        }.getOrDefault(false)
    }

    companion object {
        const val TRASH_FOLDER_NAME = "trash_7day"
        const val RETENTION_DAYS = 7
        const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L
        const val RETENTION_MILLIS = RETENTION_DAYS * MILLIS_PER_DAY
        private const val STREAM_BUFFER_BYTES = 64 * 1024
    }
}
