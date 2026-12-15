package com.yasin.mycompress.data.safety

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.app.PendingIntent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.ui.contract.OriginalsPolicy
import com.yasin.mycompress.ui.contract.OutputCategory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object UriSafetyGuard {
    private val FORBIDDEN_PATH_PREFIXES = listOf(
        "/system",
        "/vendor",
        "/apex",
        "/proc",
        "/dev",
        "/sys",
        "/data/system",
        "/storage/emulated/0/Android/data",
        "/storage/emulated/0/Android/obb",
        "/sdcard/Android/data",
        "/sdcard/Android/obb"
    )

    private val FORBIDDEN_AUTHORITIES = setOf(
        "com.android.externalstorage.documents/tree/primary%3AAndroid%2Fdata",
        "com.android.externalstorage.documents/tree/primary%3AAndroid%2Fobb"
    )

    fun isSafeUserSelectedUri(context: Context, uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return false
        val uriText = uri.toString()
        if (FORBIDDEN_AUTHORITIES.any { uriText.contains(it, ignoreCase = true) }) {
            return false
        }

        return when (scheme) {
            "content" -> {
                val path = uri.path ?: ""
                FORBIDDEN_PATH_PREFIXES.none { path.startsWith(it, ignoreCase = true) }
            }
            "file" -> {
                val canonical = runCatching { File(requireNotNull(uri.path)).canonicalPath }
                    .getOrNull() ?: return false
                val appFiles = context.filesDir.canonicalPath
                val appCache = context.cacheDir.canonicalPath
                if (canonical.startsWith(appFiles)) return false
                if (canonical.startsWith("/data/") && !canonical.startsWith(appCache)) return false
                FORBIDDEN_PATH_PREFIXES.none { canonical.startsWith(it, ignoreCase = true) }
            }
            else -> false
        }
    }

    /**
     * Skips files that already live inside the dedicated `Compressed/Photos|Videos|Archives`
     * output folders (or legacy v0.2 `MyCompress/Photos|Videos|Archives`) so folder picks and
     * auto-compress never re-compress already-transferred outputs.
     */
    fun isInsideCompressedOutputFolder(uriOrPath: String): Boolean {
        val decoded = runCatching { Uri.decode(uriOrPath) }.getOrDefault(uriOrPath)
        for (root in listOf("Compressed", "MyCompress")) {
            for (cat in OutputCategory.entries) {
                if (decoded.contains("/$root/${cat.folderName}", ignoreCase = true) ||
                    decoded.contains(":$root/${cat.folderName}", ignoreCase = true)
                ) {
                    return true
                }
            }
        }
        return false
    }
}

sealed interface CommitOutcome {
    data class Committed(
        val outputUri: Uri,
        val outputSizeBytes: Long,
        val pendingDeleteConsentUri: Uri? = null,
        val recoveryIntentSender: IntentSender? = null,
        /** Output committed, but the original could not be deleted and no
         *  consent flow exists for it: a duplicate remains (P1-25). */
        val originalDeleteFailed: Boolean = false
    ) : CommitOutcome

    data class SkippedNoGain(val reason: String) : CommitOutcome
    data class FailedVerification(val reason: String) : CommitOutcome
}

/**
 * Mandatory two-phase safety & self-creating destination transfer coordinator (v0.3):
 * 1. Stages temporary output in `cacheDir/compress_staging`.
 * 2. Enforces STRICT smaller-than-original guarantee across ALL media types (Photos, Videos, Archives):
 *    if `outputBytes >= effectiveOriginalBytes`, deletes temp output immediately, does NOT touch Trash,
 *    does NOT touch the original file, and returns [CommitOutcome.SkippedNoGain] ("Already small · Original kept").
 * 3. Runs post-compression decode / checksum verification.
 * 4. Automatically creates and transfers verified output into `<base>/Compressed/{Photos|Videos|Archives}/`
 *    (defaulting to public `Download/Compressed/<Category>/`).
 * 5. Only after verified transfer succeeds, applies [OriginalsPolicy] (7-day Trash backup staged first).
 */
class SafeFileReplacer(
    private val context: Context,
    private val trashManager: TrashManagerGateway
) {
    private val stagingDir: File
        get() = File(context.cacheDir, "compress_staging").apply { mkdirs() }

    /**
     * P0-5: staging files currently handed out to in-flight work (manual batch
     * or auto-scan sharing this instance). Cleanup must never delete these
     * while they are fresh; a registered file untouched for over an hour is
     * treated as abandoned.
     */
    private val activeStagingPaths: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    fun createStagingTempFile(suffix: String): File {
        val cleanSuffix = if (suffix.startsWith(".")) suffix else ".$suffix"
        val file = File(stagingDir, "stage_${UUID.randomUUID()}$cleanSuffix")
        activeStagingPaths += file.absolutePath
        return file
    }

    fun cleanupAllStagingFiles() {
        val now = System.currentTimeMillis()
        stagingDir.listFiles()?.forEach { file ->
            val ageMillis = now - file.lastModified()
            val inUse = file.absolutePath in activeStagingPaths &&
                ageMillis <= STAGING_ACTIVE_MAX_AGE_MILLIS
            if (!inUse && runCatching { file.delete() }.getOrDefault(false)) {
                activeStagingPaths -= file.absolutePath
            }
        }
        // Prune registrations whose files are already gone (normal completion).
        activeStagingPaths.removeAll { !File(it).exists() }
    }

    suspend fun verifyAndCommit(
        sourceUri: Uri,
        parentTreeUri: Uri?,
        originalName: String,
        sourceMimeType: String,
        originalSizeBytes: Long,
        targetDisplayName: String,
        targetMimeType: String,
        outputCategory: OutputCategory,
        outputBaseTreeUri: Uri? = null,
        tempFile: File,
        requireSmallerThanOriginal: Boolean = true,
        originalsPolicy: OriginalsPolicy,
        verifyTempOutput: suspend (File) -> Boolean
    ): CommitOutcome = withContext(Dispatchers.IO) {
        // P1-24: if the output transfer fails after the Trash backup was made,
        // the backup is an orphan (original still exists untouched) and must
        // be rolled back. Once the output is committed the backup is the
        // safety copy and is never rolled back.
        var backupEntryId: String? = null
        var outputCommitted = false
        suspend fun rollbackOrphanBackup() {
            val id = backupEntryId ?: return
            // P1-29: do not swallow CancellationException. The id is only
            // cleared after the delete completes, so if this rollback is
            // cancelled the outer NonCancellable rollback retries it instead
            // of leaving an orphan Trash backup behind.
            try {
                trashManager.deleteTrashItem(id)
                backupEntryId = null
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                backupEntryId = null
                CrashReporter.recordNonFatal("rollbackOrphanBackup", t)
            }
        }
        try {
            if (!UriSafetyGuard.isSafeUserSelectedUri(context, sourceUri)) {
                return@withContext CommitOutcome.FailedVerification("Blocked restricted path")
            }

            if (!tempFile.exists()) {
                return@withContext CommitOutcome.FailedVerification("Temp output missing")
            }

            val outputBytes = tempFile.length()
            val effectiveOriginalBytes = if (originalSizeBytes > 0L) {
                originalSizeBytes
            } else {
                probeSourceByteLength(sourceUri)
            }

            if (outputBytes < MIN_SANE_OUTPUT_BYTES) {
                return@withContext CommitOutcome.FailedVerification("Output failed size sanity ($outputBytes B)")
            }

            // P0-6: unknown original size must never skip the smaller-check.
            // probeSourceByteLength already tried stat/query/stream-count; if the
            // size is still unknown, refuse to commit (and therefore never delete
            // the original) whenever smaller-than-original or original removal
            // is in play.
            if (effectiveOriginalBytes <= 0L &&
                (requireSmallerThanOriginal || originalsPolicy != OriginalsPolicy.KEEP_ORIGINAL)
            ) {
                return@withContext CommitOutcome.FailedVerification(
                    "Original size unknown · Original kept"
                )
            }

            // HARD v0.3 RULE: Never commit an output that is equal to or larger than the original!
            // Applies unconditionally when requireSmallerThanOriginal = true (default for all media types).
            if (requireSmallerThanOriginal && effectiveOriginalBytes > 0L && outputBytes >= effectiveOriginalBytes) {
                return@withContext CommitOutcome.SkippedNoGain("Already small · Original kept")
            }

            val verified = try {
                verifyTempOutput(tempFile)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                CrashReporter.recordNonFatal("verifyTempOutput", t)
                false
            }
            if (!verified) {
                return@withContext CommitOutcome.FailedVerification("Failed decode/checksum verification")
            }

            // Step 1: If 7-day Trash policy is selected, back up untouched original FIRST.
            if (originalsPolicy == OriginalsPolicy.MOVE_TO_TRASH_7_DAYS) {
                try {
                    backupEntryId = trashManager.moveOriginalToTrash(
                        sourceUri = sourceUri,
                        parentTreeUri = parentTreeUri,
                        originalName = originalName,
                        mimeType = sourceMimeType,
                        expectedSizeBytes = effectiveOriginalBytes
                    ).id
                } catch (c: CancellationException) {
                    throw c
                } catch (err: Throwable) {
                    CrashReporter.recordNonFatal("TrashBackup", err)
                    return@withContext CommitOutcome.FailedVerification("Could not back up original to Trash")
                }
            }

            // Step 2: Auto-create `Compressed/<Category>/` destination folder and transfer verified file.
            val committedUri = writeVerifiedToCompressedFolder(
                sourceUri = sourceUri,
                parentTreeUri = parentTreeUri,
                outputBaseTreeUri = outputBaseTreeUri,
                outputCategory = outputCategory,
                displayName = targetDisplayName,
                mimeType = targetMimeType,
                tempFile = tempFile,
                expectedBytes = outputBytes
            )
            if (committedUri == null) {
                rollbackOrphanBackup()
                return@withContext CommitOutcome.FailedVerification(
                    "Could not transfer to $ROOT_FOLDER_NAME/${outputCategory.folderName}"
                )
            }
            outputCommitted = true

            // Step 3: Remove original ONLY if policy is Trash or Delete-after-verify.
            var pendingMediaDeleteUri: Uri? = null
            var recoverySender: IntentSender? = null
            var originalDeleteFailed = false
            if (originalsPolicy != OriginalsPolicy.KEEP_ORIGINAL && committedUri != sourceUri) {
                val deleteAttempt = tryDeleteOriginal(sourceUri)
                if (!deleteAttempt.deleted) {
                    pendingMediaDeleteUri = deleteAttempt.requiresMediaStoreDeleteRequestUri
                    recoverySender = deleteAttempt.recoverableSender
                    // No consent route either: the duplicate stays. Say so
                    // instead of reporting a clean DONE (P1-25).
                    originalDeleteFailed =
                        pendingMediaDeleteUri == null && recoverySender == null
                }
            }

            CommitOutcome.Committed(
                outputUri = committedUri,
                outputSizeBytes = outputBytes,
                pendingDeleteConsentUri = pendingMediaDeleteUri,
                recoveryIntentSender = recoverySender,
                originalDeleteFailed = originalDeleteFailed
            )
        } catch (cancelled: CancellationException) {
            if (!outputCommitted) {
                withContext(NonCancellable) { rollbackOrphanBackup() }
            }
            throw cancelled
        } catch (t: Throwable) {
            if (!outputCommitted) rollbackOrphanBackup()
            CrashReporter.recordNonFatal("SafeFileReplacer.verifyAndCommit", t)
            CommitOutcome.FailedVerification("Commit error (${t.javaClass.simpleName})")
        } finally {
            runCatching { tempFile.delete() }
            activeStagingPaths -= tempFile.absolutePath
        }
    }

    /**
     * Measures the original size when the caller did not know it: file stat,
     * then OpenableColumns.SIZE, then asset-fd length, and finally an exact
     * stream byte count. Returns 0 only when every route fails.
     */
    private fun probeSourceByteLength(sourceUri: Uri): Long {
        if (sourceUri.scheme == "file") {
            return runCatching { File(requireNotNull(sourceUri.path)).length() }.getOrDefault(0L)
        }
        val queried = runCatching {
            context.contentResolver.query(
                sourceUri, arrayOf(OpenableColumns.SIZE), null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else 0L
            } ?: 0L
        }.getOrDefault(0L)
        if (queried > 0L) return queried

        val fromFd = runCatching {
            context.contentResolver.openAssetFileDescriptor(sourceUri, "r")?.use { afd ->
                afd.length.coerceAtLeast(0L)
            } ?: 0L
        }.getOrDefault(0L)
        if (fromFd > 0L) return fromFd

        // Last resort: count the stream exactly (slow for huge files, but this
        // only runs when no size metadata exists, and guessing is not an option).
        return runCatching {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                val buffer = ByteArray(STREAM_BUFFER_BYTES)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                }
                total
            } ?: 0L
        }.getOrDefault(0L)
    }

    fun buildMediaStoreDeleteConsentSender(uris: Collection<Uri>): IntentSender? =
        buildMediaStoreDeleteConsentPendingIntent(uris)?.intentSender

    /**
     * Same consent request as [buildMediaStoreDeleteConsentSender], as a
     * PendingIntent so it can be a notification's content intent: auto-scan
     * runs in the background where no UI collector exists to show the dialog,
     * and the request used to be silently dropped (P1-23).
     */
    fun buildMediaStoreDeleteConsentPendingIntent(uris: Collection<Uri>): PendingIntent? {
        if (uris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val resolvedMediaUris = uris.mapNotNull { rawUri ->
            resolveMediaStoreUriForDelete(rawUri)
        }.distinct()
        if (resolvedMediaUris.isEmpty()) return null
        return runCatching {
            MediaStore.createDeleteRequest(context.contentResolver, resolvedMediaUris)
        }.onFailure { err ->
            CrashReporter.recordNonFatal("createDeleteRequest", err)
        }.getOrNull()
    }

    private fun resolveMediaStoreUriForDelete(uri: Uri): Uri? {
        if (uri.authority != MediaStore.AUTHORITY) return null
        val path = uri.path ?: return null
        if (path.contains("/picker/")) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                return runCatching { MediaStore.getMediaUri(context, uri) }.getOrNull()
            }
            return null
        }
        return uri
    }

    private fun writeVerifiedToCompressedFolder(
        sourceUri: Uri,
        parentTreeUri: Uri?,
        outputBaseTreeUri: Uri?,
        outputCategory: OutputCategory,
        displayName: String,
        mimeType: String,
        tempFile: File,
        expectedBytes: Long
    ): Uri? {
        // 1. Direct file:// path (unit tests) -> auto-creates <parent>/Compressed/<Category>/
        if (sourceUri.scheme == "file") {
            val srcFile = File(requireNotNull(sourceUri.path))
            val categoryDir = File(File(srcFile.parentFile, ROOT_FOLDER_NAME), outputCategory.folderName).apply {
                mkdirs()
            }
            return writeToLocalCategoryDir(categoryDir, displayName, tempFile, expectedBytes)
        }

        // 2. User-chosen custom SAF Base Folder -> auto-creates <base>/Compressed/<Category>/
        if (outputBaseTreeUri != null) {
            val writtenInCustomBase = writeIntoSafCompressedTree(
                baseTreeUri = outputBaseTreeUri,
                outputCategory = outputCategory,
                displayName = displayName,
                mimeType = mimeType,
                tempFile = tempFile,
                expectedBytes = expectedBytes
            )
            if (writtenInCustomBase != null) return writtenInCustomBase
        }

        // 3. Default self-created destination: Internal Storage > Download > Compressed > <Category> (Android 10–15+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mediaStoreUri = writeToMediaStoreDownloads(
                outputCategory, displayName, mimeType, tempFile, expectedBytes
            )
            if (mediaStoreUri != null) return mediaStoreUri
        }

        // 4. Fallback to SAF parent folder tree -> auto-creates <parent>/Compressed/<Category>/
        if (parentTreeUri != null) {
            val writtenInParent = writeIntoSafCompressedTree(
                baseTreeUri = parentTreeUri,
                outputCategory = outputCategory,
                displayName = displayName,
                mimeType = mimeType,
                tempFile = tempFile,
                expectedBytes = expectedBytes
            )
            if (writtenInParent != null) return writtenInParent
        }

        // 5. Legacy Android 8.0–9 (API 26–28) public Download/Compressed/<Category>/ fallback
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val categoryDir = File(File(downloads, ROOT_FOLDER_NAME), outputCategory.folderName).apply {
                mkdirs()
            }
            return writeToLocalCategoryDir(categoryDir, displayName, tempFile, expectedBytes)
        }

        return null
    }

    private fun writeIntoSafCompressedTree(
        baseTreeUri: Uri,
        outputCategory: OutputCategory,
        displayName: String,
        mimeType: String,
        tempFile: File,
        expectedBytes: Long
    ): Uri? {
        var createdDoc: DocumentFile? = null
        return try {
            val baseTree = DocumentFile.fromTreeUri(context, baseTreeUri) ?: return null
            val rootDir = if (baseTree.name.equals(ROOT_FOLDER_NAME, ignoreCase = true)) {
                baseTree
            } else {
                baseTree.findFile(ROOT_FOLDER_NAME)?.takeIf { it.isDirectory }
                    ?: baseTree.createDirectory(ROOT_FOLDER_NAME)
                    ?: return null
            }
            val categoryDir = rootDir.findFile(outputCategory.folderName)?.takeIf { it.isDirectory }
                ?: rootDir.createDirectory(outputCategory.folderName)
                ?: return null

            val uniqueName = resolveUniqueSafName(categoryDir, displayName)
            val doc = categoryDir.createFile(mimeType, uniqueName) ?: return null
            createdDoc = doc
            val written = context.contentResolver.openOutputStream(doc.uri, "wt")?.use { out ->
                FileInputStream(tempFile).use { input -> input.copyTo(out, STREAM_BUFFER_BYTES) }
            } ?: -1L
            if (written == expectedBytes) {
                doc.uri
            } else {
                doc.delete()
                null
            }
        } catch (c: CancellationException) {
            // P1-29 remainder: never swallow cancellation; still remove the
            // partial copy first so no fallback can duplicate it (P1-26).
            runCatching { createdDoc?.delete() }
            throw c
        } catch (t: Throwable) {
            // A mid-copy failure must not leave a partial copy behind for the
            // next fallback location to duplicate (P1-26).
            runCatching { createdDoc?.delete() }
            null
        }
    }

    private fun writeToMediaStoreDownloads(
        outputCategory: OutputCategory,
        displayName: String,
        mimeType: String,
        tempFile: File,
        expectedBytes: Long
    ): Uri? {
        var inserted: Uri? = null
        return try {
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val relativeDir = "${Environment.DIRECTORY_DOWNLOADS}/$ROOT_FOLDER_NAME/${outputCategory.folderName}"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            inserted = context.contentResolver.insert(collection, values) ?: return null
            val written = context.contentResolver.openOutputStream(inserted, "wt")?.use { out ->
                FileInputStream(tempFile).use { input -> input.copyTo(out, STREAM_BUFFER_BYTES) }
            } ?: -1L
            if (written != expectedBytes) {
                context.contentResolver.delete(inserted, null, null)
                return null
            }
            // P1-25: an unchecked publish update could leave the output
            // IS_PENDING forever — invisible, looking "lost" after the
            // original is deleted. Verify; on failure remove the row and let
            // the SAF fallback write a visible copy instead (original is
            // still untouched at this point).
            val publish = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            var published = context.contentResolver.update(inserted, publish, null, null)
            if (published <= 0) {
                published = context.contentResolver.update(inserted, publish, null, null)
            }
            if (published <= 0) {
                context.contentResolver.delete(inserted, null, null)
                return null
            }
            inserted
        } catch (c: CancellationException) {
            inserted?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            throw c
        } catch (t: Throwable) {
            inserted?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            null
        }
    }

    private fun writeToLocalCategoryDir(
        categoryDir: File,
        displayName: String,
        tempFile: File,
        expectedBytes: Long
    ): Uri? {
        var destFile: File? = null
        return try {
            val dest = resolveUniqueLocalFile(categoryDir, displayName)
            destFile = dest
            FileInputStream(tempFile).use { input ->
                FileOutputStream(dest).use { output ->
                    val copied = input.copyTo(output, STREAM_BUFFER_BYTES)
                    runCatching { output.fd.sync() }
                    if (copied == expectedBytes) Uri.fromFile(dest) else {
                        dest.delete()
                        null
                    }
                }
            }
        } catch (c: CancellationException) {
            runCatching { destFile?.delete() }
            throw c
        } catch (t: Throwable) {
            runCatching { destFile?.delete() }
            null
        }
    }

    /**
     * Claims a unique destination by creating it atomically: two concurrent
     * commits with the same display name can no longer pick the same path
     * and truncate each other's output (P1-27). The caller overwrites the
     * empty claimed file and deletes it on any failure.
     */
    private fun resolveUniqueLocalFile(dir: File, desiredName: String): File {
        val first = File(dir, desiredName)
        if (first.createNewFile()) return first
        val (stem, ext) = splitNameAndExt(desiredName)
        var counter = 1
        while (counter < 10_000) {
            val candidate = File(dir, "${stem}_$counter$ext")
            if (candidate.createNewFile()) return candidate
            counter++
        }
        val fallback = File(dir, "${stem}_${System.currentTimeMillis()}$ext")
        fallback.createNewFile()
        return fallback
    }

    private fun resolveUniqueSafName(dir: DocumentFile, desiredName: String): String {
        if (dir.findFile(desiredName) == null) return desiredName
        val (stem, ext) = splitNameAndExt(desiredName)
        var counter = 1
        while (counter < 10_000) {
            val candidate = "${stem}_$counter$ext"
            if (dir.findFile(candidate) == null) return candidate
            counter++
        }
        return "${stem}_${System.currentTimeMillis()}$ext"
    }

    private fun splitNameAndExt(fileName: String): Pair<String, String> {
        val lower = fileName.lowercase()
        if (lower.endsWith(".tar.zst") && fileName.length > 8) {
            return fileName.dropLast(8) to fileName.takeLast(8)
        }
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) {
            fileName.substring(0, dot) to fileName.substring(dot)
        } else {
            fileName to ""
        }
    }

    private data class DeleteAttempt(
        val deleted: Boolean,
        val requiresMediaStoreDeleteRequestUri: Uri? = null,
        val recoverableSender: IntentSender? = null
    )

    private fun tryDeleteOriginal(uri: Uri): DeleteAttempt {
        return try {
            if (uri.scheme == "file") {
                return DeleteAttempt(File(requireNotNull(uri.path)).delete())
            }
            if (DocumentsContract.isDocumentUri(context, uri)) {
                val deleted = runCatching {
                    DocumentsContract.deleteDocument(context.contentResolver, uri)
                }.getOrDefault(false)
                if (deleted) return DeleteAttempt(true)
            }
            val resolvedMedia = resolveMediaStoreUriForDelete(uri)
            if (uri.path?.contains("/picker/") == true && resolvedMedia == null) {
                return DeleteAttempt(false)
            }
            val targetDeleteUri = resolvedMedia ?: uri
            val rows = context.contentResolver.delete(targetDeleteUri, null, null)
            if (rows > 0) {
                DeleteAttempt(true)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && resolvedMedia != null) {
                DeleteAttempt(deleted = false, requiresMediaStoreDeleteRequestUri = resolvedMedia)
            } else {
                DeleteAttempt(false)
            }
        } catch (sec: SecurityException) {
            val resolvedMedia = resolveMediaStoreUriForDelete(uri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && resolvedMedia != null) {
                DeleteAttempt(deleted = false, requiresMediaStoreDeleteRequestUri = resolvedMedia)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                DeleteAttempt(
                    deleted = false,
                    recoverableSender = sec.userAction.actionIntent.intentSender
                )
            } else {
                DeleteAttempt(false)
            }
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
            DeleteAttempt(false)
        }
    }

    companion object {
        const val ROOT_FOLDER_NAME = "Compressed"
        const val LEGACY_ROOT_FOLDER_NAME = "MyCompress"
        private const val MIN_SANE_OUTPUT_BYTES = 12L
        private const val STREAM_BUFFER_BYTES = 64 * 1024
        private const val STAGING_ACTIVE_MAX_AGE_MILLIS = 60L * 60L * 1000L
    }
}
