package com.yasin.mycompress.data.safety

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.yasin.mycompress.data.db.MyCompressDao
import com.yasin.mycompress.data.db.TrashEntryEntity
import com.yasin.mycompress.ui.contract.TrashGateway
import com.yasin.mycompress.ui.contract.TrashItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.ceil

class TrashManagerGateway(
    private val context: Context,
    private val dao: MyCompressDao,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) : TrashGateway {

    private val trashDir: File
        get() = File(context.filesDir, TRASH_FOLDER_NAME).apply { mkdirs() }

    /**
     * P1-35: serializes every trash mutation. Without it, Empty/Delete racing
     * a backup or restore could delete the only copy of an original (e.g.
     * emptyAllTrash wiping a backup created moments earlier, after which the
     * commit still deletes the original). Public entry points take the lock;
     * the *Locked bodies assume it is held and never call each other.
     */
    private val trashMutex = Mutex()
    private val ensureFolderLock = Any()


    /**
     * Creates Download/Compressed/Trash visibly even before first trash.
     * P0-10: query first so repeated launches do not pile up ".keep (1)", ".keep (2)", ...
     * duplicates; any pre-existing duplicate placeholders are removed, keeping one.
     */
    fun ensurePublicTrashFolder() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        synchronized(ensureFolderLock) { ensurePublicTrashFolderLocked() }
    }

    private fun ensurePublicTrashFolderLocked() {
        runCatching {
            val keepPattern = Regex("""\.keep( \(\d+\))?""")
            val existing = queryPublicTrashFiles()
                .filter { keepPattern.matches(it.displayName) }
            if (existing.isNotEmpty()) {
                val keep = existing.firstOrNull { it.displayName == ".keep" } ?: existing.first()
                existing.filter { it.uri != keep.uri }.forEach { dup ->
                    runCatching { context.contentResolver.delete(dup.uri, null, null) }
                }
                return
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, ".keep")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, PUBLIC_TRASH_RELATIVE_PATH)
            }
            context.contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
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
    ): TrashEntryEntity = trashMutex.withLock {
        moveOriginalToTrashLocked(sourceUri, parentTreeUri, originalName, mimeType, expectedSizeBytes)
    }

    private suspend fun moveOriginalToTrashLocked(
        sourceUri: Uri,
        parentTreeUri: Uri?,
        originalName: String,
        mimeType: String,
        expectedSizeBytes: Long
    ): TrashEntryEntity = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val safeName = originalName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val destFile = File(trashDir, "${id}_$safeName")

        // P0-1: a backup is only trusted after size AND SHA-256 of the copied
        // file match the bytes read from the original (and the expected size,
        // when known). Any mismatch fails here, before the original is touched.
        // A failed/cancelled copy must not leave a partial orphan backup file
        // behind (it has no DB entry, so nothing would ever clean it up).
        val (copiedBytes, sourceHash) = try {
            copyUriToFile(sourceUri, destFile)
        } catch (t: Throwable) {
            runCatching { destFile.delete() }
            throw t
        }
        val backupVerified = copiedBytes > 0L &&
            (expectedSizeBytes <= 0L || copiedBytes == expectedSizeBytes) &&
            destFile.length() == copiedBytes &&
            sha256(destFile).contentEquals(sourceHash)
        if (!backupVerified) {
            destFile.delete()
            throw IllegalStateException(
                "Trash backup verification failed (copied=$copiedBytes, expected=$expectedSizeBytes)"
            )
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
        try {
            dao.insertTrashEntry(entity)
        } catch (t: Throwable) {
            runCatching { destFile.delete() }
            throw t
        }
        // Visible copy in Download/Compressed/Trash (his separate trash folder)
        runCatching { copyToPublicTrashFolder(destFile, originalName, mimeType) }
        entity
    }


    private fun copyToPublicTrashFolder(src: File, displayName: String, mimeType: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, PUBLIC_TRASH_RELATIVE_PATH)
        }
        val uri = context.contentResolver.insert(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        val written = context.contentResolver.openOutputStream(uri)?.use { out ->
            src.inputStream().use { it.copyTo(out) }
        } ?: -1L
        if (written != src.length()) {
            // Never leave a partial public copy behind.
            runCatching { context.contentResolver.delete(uri, null, null) }
        }
    }

    private data class PublicTrashFile(val uri: Uri, val displayName: String, val sizeBytes: Long)

    /** All files MediaStore knows in Download/Compressed/Trash (empty pre-Q / on error). */
    private fun queryPublicTrashFiles(): List<PublicTrashFile> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        return runCatching {
            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE
            )
            // MediaStore stores RELATIVE_PATH with a trailing slash; match both forms.
            val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} = ? OR " +
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ?"
            val args = arrayOf(PUBLIC_TRASH_RELATIVE_PATH, "$PUBLIC_TRASH_RELATIVE_PATH/")
            val result = mutableListOf<PublicTrashFile>()
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection, selection, args, null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                while (cursor.moveToNext()) {
                    result += PublicTrashFile(
                        uri = Uri.withAppendedPath(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI, cursor.getLong(idCol).toString()
                        ),
                        displayName = cursor.getString(nameCol) ?: "",
                        sizeBytes = if (cursor.isNull(sizeCol)) -1L else cursor.getLong(sizeCol)
                    )
                }
            }
            result
        }.getOrDefault(emptyList())
    }

    /**
     * P0-10: delete the visible Download/Compressed/Trash copy for [entry].
     * The public URI is not stored (no schema change), so match by name inside
     * the dedicated trash folder, preferring an exact name+size match and
     * tolerating MediaStore's "name (1).ext" renaming on duplicate inserts.
     * Deletes at most one file: one public copy per trash entry.
     */
    private fun deletePublicTrashCopy(entry: TrashEntryEntity) {
        runCatching {
            val dot = entry.originalName.lastIndexOf('.')
            val stem = if (dot > 0) entry.originalName.substring(0, dot) else entry.originalName
            val ext = if (dot > 0) entry.originalName.substring(dot) else ""
            val renamedPattern = Regex(
                Regex.escape(stem) + """ \(\d+\)""" + Regex.escape(ext)
            )
            val candidates = queryPublicTrashFiles().filter {
                it.displayName == entry.originalName || renamedPattern.matches(it.displayName)
            }
            val target = candidates.firstOrNull {
                it.displayName == entry.originalName && it.sizeBytes == entry.originalSizeBytes
            } ?: candidates.firstOrNull { it.sizeBytes == entry.originalSizeBytes }
                ?: candidates.firstOrNull { it.displayName == entry.originalName }
                ?: candidates.firstOrNull()
                ?: return
            context.contentResolver.delete(target.uri, null, null)
        }
    }

    override suspend fun restoreFromTrash(trashItemId: String): Boolean =
        trashMutex.withLock { restoreFromTrashLocked(trashItemId) }

    private suspend fun restoreFromTrashLocked(trashItemId: String): Boolean = withContext(Dispatchers.IO) {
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
                deletePublicTrashCopy(entry)
                dao.deleteTrashEntryById(entry.id)
            }
            restored
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            com.yasin.mycompress.diagnostics.CrashReporter.recordNonFatal("TrashRestore", t)
            false
        }
    }

    override suspend fun purgeExpiredTrash(): Int =
        trashMutex.withLock { purgeExpiredTrashLocked() }

    private suspend fun purgeExpiredTrashLocked(): Int = withContext(Dispatchers.IO) {
        try {
            val expired = dao.getExpiredTrashEntries(clockMillis())
            for (entry in expired) {
                runCatching { File(entry.trashFilePath).delete() }
                deletePublicTrashCopy(entry)
                // P1-29: per-entry failure is tolerated, cancellation is not.
                runCatching { dao.deleteTrashEntryById(entry.id) }
                    .onFailure { err -> if (err is CancellationException) throw err }
            }
            expired.size
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            com.yasin.mycompress.diagnostics.CrashReporter.recordNonFatal("TrashPurge", t)
            0
        }
    }

    override suspend fun deleteTrashItem(trashItemId: String): Boolean =
        trashMutex.withLock { deleteTrashItemLocked(trashItemId) }

    private suspend fun deleteTrashItemLocked(trashItemId: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val entry = dao.getTrashEntryById(trashItemId) ?: return@withContext false
                runCatching { File(entry.trashFilePath).delete() }
                deletePublicTrashCopy(entry)
                dao.deleteTrashEntryById(trashItemId)
                true
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                com.yasin.mycompress.diagnostics.CrashReporter
                    .recordNonFatal("TrashDeleteItem", t)
                false
            }
        }

    override suspend fun emptyAllTrash(): Int =
        trashMutex.withLock { emptyAllTrashLocked() }

    private suspend fun emptyAllTrashLocked(): Int = withContext(Dispatchers.IO) {
        try {
            val allEntries = dao.getAllTrashEntries()
            for (entry in allEntries) {
                runCatching { File(entry.trashFilePath).delete() }
                deletePublicTrashCopy(entry)
            }
            runCatching {
                trashDir.listFiles()?.forEach { it.delete() }
            }
            dao.deleteAllTrashEntries()
            allEntries.size
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            com.yasin.mycompress.diagnostics.CrashReporter.recordNonFatal("TrashEmptyAll", t)
            0
        }
    }

    /** Copies [sourceUri] to [targetFile]; returns bytes copied to SHA-256 of the source bytes. */
    private fun copyUriToFile(sourceUri: Uri, targetFile: File): Pair<Long, ByteArray> {
        val input = if (sourceUri.scheme == "file") {
            FileInputStream(File(requireNotNull(sourceUri.path)))
        } else {
            requireNotNull(context.contentResolver.openInputStream(sourceUri)) {
                "Unable to open original stream for Trash backup: $sourceUri"
            }
        }
        input.use { inStream ->
            FileOutputStream(targetFile).use { outStream ->
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(STREAM_BUFFER_BYTES)
                var total = 0L
                while (true) {
                    val read = inStream.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                    outStream.write(buffer, 0, read)
                    total += read
                }
                runCatching { outStream.fd.sync() }
                return total to digest.digest()
            }
        }
    }

    private fun sha256(file: File): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { inStream ->
            val buffer = ByteArray(STREAM_BUFFER_BYTES)
            while (true) {
                val read = inStream.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest()
    }

    /**
     * P0-2: never truncate an existing file to restore over it.
     * - file:// : write to a temp sibling, verify size+SHA-256, then rename into
     *   place. If the original path is occupied again, restore beside it under
     *   a unique "<stem>_restored<ext>" name and leave the occupant untouched.
     * - content:// : "wt" would truncate whatever still lives at the URI, and
     *   there is no atomic replace, so only write when the URI is definitively
     *   gone; otherwise return false and let the parent-tree / MediaStore
     *   fallbacks create a brand-new file instead.
     */
    private fun tryRestoreToOriginalUri(trashFile: File, targetUri: Uri, expectedBytes: Long): Boolean {
        return runCatching {
            if (targetUri.scheme == "file") {
                val target = File(requireNotNull(targetUri.path))
                val parent = target.parentFile ?: return false
                if (!parent.exists()) parent.mkdirs()
                val destination = if (target.exists()) {
                    uniqueRestoredFile(parent, target.name)
                } else {
                    target
                }
                val temp = File(parent, ".restore_${UUID.randomUUID()}.tmp")
                try {
                    val written = FileOutputStream(temp).use { outStream ->
                        FileInputStream(trashFile).use { inStream ->
                            inStream.copyTo(outStream, STREAM_BUFFER_BYTES)
                        }.also { runCatching { outStream.fd.sync() } }
                    }
                    val verified = written == expectedBytes &&
                        temp.length() == expectedBytes &&
                        sha256(temp).contentEquals(sha256(trashFile))
                    if (!verified) return false
                    if (destination.exists()) return false // appeared meanwhile; never overwrite
                    temp.renameTo(destination)
                } finally {
                    runCatching { if (temp.exists()) temp.delete() }
                }
            } else {
                if (!isContentUriDefinitivelyAbsent(targetUri)) return false
                val out = context.contentResolver.openOutputStream(targetUri, "wt")
                    ?: return false
                val written = out.use { outStream ->
                    FileInputStream(trashFile).use { inStream ->
                        inStream.copyTo(outStream, STREAM_BUFFER_BYTES)
                    }
                }
                if (written != expectedBytes) {
                    // This URI was absent before we wrote; remove our partial file.
                    runCatching { context.contentResolver.delete(targetUri, null, null) }
                    return false
                }
                true
            }
        }.getOrDefault(false)
    }

    /** True only when the provider confirms nothing lives at [uri]; doubt means false. */
    private fun isContentUriDefinitivelyAbsent(uri: Uri): Boolean {
        return try {
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { cursor -> !cursor.moveToFirst() } ?: false
        } catch (_: java.io.FileNotFoundException) {
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun uniqueRestoredFile(dir: File, originalName: String): File {
        val dot = originalName.lastIndexOf('.')
        val stem = if (dot > 0) originalName.substring(0, dot) else originalName
        val ext = if (dot > 0) originalName.substring(dot) else ""
        var candidate = File(dir, "${stem}_restored$ext")
        var counter = 1
        while (candidate.exists() && counter < 10_000) {
            candidate = File(dir, "${stem}_restored_$counter$ext")
            counter++
        }
        return candidate
    }

    private fun tryRestoreToParentTree(trashFile: File, entry: TrashEntryEntity): Boolean {
        val parentUriStr = entry.parentTreeUri ?: return false
        return runCatching {
            val treeDoc = DocumentFile.fromTreeUri(context, Uri.parse(parentUriStr)) ?: return false
            // P0-2: if a file with the original name exists again, restore beside
            // it under a new name; never open the existing file with "wt".
            val restoreName = if (treeDoc.findFile(entry.originalName) == null) {
                entry.originalName
            } else {
                uniqueRestoredSafName(treeDoc, entry.originalName)
            }
            val targetDoc = treeDoc.createFile(entry.mimeType, restoreName) ?: return false
            val written = context.contentResolver.openOutputStream(targetDoc.uri, "wt")?.use { outStream ->
                FileInputStream(trashFile).use { inStream ->
                    inStream.copyTo(outStream, STREAM_BUFFER_BYTES)
                }
            } ?: -1L
            if (written != entry.originalSizeBytes) {
                runCatching { targetDoc.delete() }
                return false
            }
            true
        }.getOrDefault(false)
    }

    private fun uniqueRestoredSafName(dir: DocumentFile, originalName: String): String {
        val dot = originalName.lastIndexOf('.')
        val stem = if (dot > 0) originalName.substring(0, dot) else originalName
        val ext = if (dot > 0) originalName.substring(dot) else ""
        var candidate = "${stem}_restored$ext"
        var counter = 1
        while (dir.findFile(candidate) != null && counter < 10_000) {
            candidate = "${stem}_restored_$counter$ext"
            counter++
        }
        return candidate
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
            // If publishing fails the row stays IS_PENDING (invisible): the
            // restore would look lost and the trash copy would be deleted.
            // Treat it as failure so the trash entry is kept.
            var published = context.contentResolver.update(inserted, publishValues, null, null)
            if (published <= 0) {
                published = context.contentResolver.update(inserted, publishValues, null, null)
            }
            if (published <= 0) {
                context.contentResolver.delete(inserted, null, null)
                return false
            }
            true
        }.getOrDefault(false)
    }

    companion object {
        const val TRASH_FOLDER_NAME = "trash_7day"
        const val RETENTION_DAYS = 7
        const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L
        const val RETENTION_MILLIS = RETENTION_DAYS * MILLIS_PER_DAY
        private const val STREAM_BUFFER_BYTES = 64 * 1024
        private const val PUBLIC_TRASH_RELATIVE_PATH = "Download/Compressed/Trash"
    }
}
