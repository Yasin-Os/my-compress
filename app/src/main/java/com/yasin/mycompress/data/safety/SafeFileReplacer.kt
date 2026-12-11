package com.yasin.mycompress.data.safety

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.yasin.mycompress.ui.contract.OriginalsPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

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

    /**
     * Ensures we never touch system folders, other apps' private folders, or own internal DB/prefs.
     */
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
                // Allow test files inside cacheDir/unit-test staging, block internal DB/Trash and system dirs
                if (canonical.startsWith(appFiles)) return false
                if (canonical.startsWith("/data/") && !canonical.startsWith(appCache)) return false
                FORBIDDEN_PATH_PREFIXES.none { canonical.startsWith(it, ignoreCase = true) }
            }
            else -> false
        }
    }
}

sealed interface CommitOutcome {
    data class Committed(
        val outputUri: Uri,
        val outputSizeBytes: Long,
        val pendingDeleteConsentUri: Uri? = null,
        val recoveryIntentSender: IntentSender? = null
    ) : CommitOutcome

    data class SkippedNoGain(val reason: String) : CommitOutcome
    data class FailedVerification(val reason: String) : CommitOutcome
}

/**
 * Mandatory two-phase safety coordinator:
 * 1. Allocates isolated temp files in cacheDir/compress_staging.
 * 2. Runs caller's post-compression verification (Bitmap decode or Zstd XXH64 / Zip CRC32 check) + size sanity check.
 * 3. Only after verification passes, applies [OriginalsPolicy] (7-day Trash backup, Keep Original, or Delete After Verify).
 *    If verification fails at any point, deletes temp output and leaves the original 100% untouched.
 */
class SafeFileReplacer(
    private val context: Context,
    private val trashManager: TrashManagerGateway
) {
    private val stagingDir: File
        get() = File(context.cacheDir, "compress_staging").apply { mkdirs() }

    fun createStagingTempFile(suffix: String): File {
        val cleanSuffix = if (suffix.startsWith(".")) suffix else ".$suffix"
        return File(stagingDir, "stage_${UUID.randomUUID()}$cleanSuffix")
    }

    fun cleanupAllStagingFiles() {
        stagingDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    suspend fun verifyAndCommit(
        sourceUri: Uri,
        parentTreeUri: Uri?,
        originalName: String,
        sourceMimeType: String,
        originalSizeBytes: Long,
        targetDisplayName: String,
        targetMimeType: String,
        tempFile: File,
        requireSmallerThanOriginal: Boolean,
        originalsPolicy: OriginalsPolicy,
        verifyTempOutput: suspend (File) -> Boolean
    ): CommitOutcome = withContext(Dispatchers.IO) {
        try {
            if (!UriSafetyGuard.isSafeUserSelectedUri(context, sourceUri)) {
                return@withContext CommitOutcome.FailedVerification("Blocked unsafe or restricted path")
            }

            if (!tempFile.exists()) {
                return@withContext CommitOutcome.FailedVerification("Temp output missing")
            }

            val outputBytes = tempFile.length()
            // Size sanity check: never accept empty/truncated output or runaway corruption
            if (outputBytes < MIN_SANE_OUTPUT_BYTES ||
                (originalSizeBytes > 0L && outputBytes > originalSizeBytes * 4L + 1_048_576L)
            ) {
                return@withContext CommitOutcome.FailedVerification("Output failed size sanity check ($outputBytes B)")
            }

            if (requireSmallerThanOriginal && originalSizeBytes > 0L && outputBytes >= originalSizeBytes) {
                return@withContext CommitOutcome.SkippedNoGain("Already compact — original kept")
            }

            val verified = runCatching { verifyTempOutput(tempFile) }.getOrDefault(false)
            if (!verified) {
                return@withContext CommitOutcome.FailedVerification("Output failed decode/checksum verification")
            }

            val sameFormatInPlace = targetDisplayName.equals(originalName, ignoreCase = true) &&
                targetMimeType.equals(sourceMimeType, ignoreCase = true) &&
                originalsPolicy != OriginalsPolicy.KEEP_ORIGINAL

            // Step 1 of commit: If policy is MOVE_TO_TRASH_7_DAYS, back up untouched original FIRST!
            var trashEntryId: String? = null
            if (originalsPolicy == OriginalsPolicy.MOVE_TO_TRASH_7_DAYS) {
                val trashEntry = trashManager.moveOriginalToTrash(
                    sourceUri = sourceUri,
                    parentTreeUri = parentTreeUri,
                    originalName = originalName,
                    mimeType = sourceMimeType,
                    expectedSizeBytes = originalSizeBytes
                )
                trashEntryId = trashEntry.id
            }

            // Step 2 of commit: Write verified bytes to destination
            if (sameFormatInPlace) {
                val overwriteResult = tryOverwriteUri(sourceUri, tempFile, outputBytes)
                if (overwriteResult.written) {
                    return@withContext CommitOutcome.Committed(
                        outputUri = sourceUri,
                        outputSizeBytes = outputBytes
                    )
                }
                if (overwriteResult.recoverableSender != null) {
                    // Android 10/11+ MediaStore write consent needed; fall back to sibling creation + delete consent
                }
            }

            val finalName = if (originalsPolicy == OriginalsPolicy.KEEP_ORIGINAL &&
                targetDisplayName.equals(originalName, ignoreCase = true)
            ) {
                appendCompressedSuffix(targetDisplayName)
            } else {
                targetDisplayName
            }

            val siblingUri = writeVerifiedSiblingFile(
                sourceUri = sourceUri,
                parentTreeUri = parentTreeUri,
                displayName = finalName,
                mimeType = targetMimeType,
                tempFile = tempFile,
                expectedBytes = outputBytes
            ) ?: return@withContext CommitOutcome.FailedVerification(
                "Could not write verified output file (original untouched; backup=${trashEntryId != null})"
            )

            // Step 3 of commit: Remove original ONLY if policy is Trash or Delete-after-verify
            var pendingMediaDeleteUri: Uri? = null
            var recoverySender: IntentSender? = null
            if (originalsPolicy != OriginalsPolicy.KEEP_ORIGINAL && siblingUri != sourceUri) {
                val deleteAttempt = tryDeleteOriginal(sourceUri)
                if (!deleteAttempt.deleted) {
                    pendingMediaDeleteUri = deleteAttempt.requiresMediaStoreDeleteRequestUri
                    recoverySender = deleteAttempt.recoverableSender
                }
            }

            CommitOutcome.Committed(
                outputUri = siblingUri,
                outputSizeBytes = outputBytes,
                pendingDeleteConsentUri = pendingMediaDeleteUri,
                recoveryIntentSender = recoverySender
            )
        } finally {
            // Ensure no half-written or temporary staging file ever remains on disk
            runCatching { tempFile.delete() }
        }
    }

    /**
     * Builds an Android 11+ (API 30+) system delete-consent IntentSender via MediaStore.createDeleteRequest.
     */
    fun buildMediaStoreDeleteConsentSender(uris: Collection<Uri>): IntentSender? {
        if (uris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val mediaUris = uris.filter { it.authority == MediaStore.AUTHORITY }
        if (mediaUris.isEmpty()) return null
        return runCatching {
            MediaStore.createDeleteRequest(context.contentResolver, mediaUris).intentSender
        }.getOrNull()
    }

    private data class OverwriteAttempt(
        val written: Boolean,
        val recoverableSender: IntentSender? = null
    )

    private fun tryOverwriteUri(targetUri: Uri, tempFile: File, expectedBytes: Long): OverwriteAttempt {
        return try {
            if (targetUri.scheme == "file") {
                val dest = File(requireNotNull(targetUri.path))
                val siblingTmp = File(dest.parentFile, ".${dest.name}.swap_${UUID.randomUUID()}")
                FileInputStream(tempFile).use { input ->
                    FileOutputStream(siblingTmp).use { output ->
                        val copied = input.copyTo(output, STREAM_BUFFER_BYTES)
                        output.fd.sync()
                        if (copied != expectedBytes) {
                            siblingTmp.delete()
                            return OverwriteAttempt(false)
                        }
                    }
                }
                val renamed = siblingTmp.renameTo(dest)
                if (!renamed) siblingTmp.delete()
                OverwriteAttempt(renamed)
            } else {
                val out = context.contentResolver.openOutputStream(targetUri, "wt")
                    ?: return OverwriteAttempt(false)
                val written = out.use { output ->
                    FileInputStream(tempFile).use { input ->
                        input.copyTo(output, STREAM_BUFFER_BYTES)
                    }
                }
                OverwriteAttempt(written == expectedBytes)
            }
        } catch (recoverable: SecurityException) {
            val sender = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                recoverable is RecoverableSecurityException
            ) {
                recoverable.userAction.actionIntent.intentSender
            } else {
                null
            }
            OverwriteAttempt(written = false, recoverableSender = sender)
        } catch (_: Exception) {
            OverwriteAttempt(false)
        }
    }

    private fun writeVerifiedSiblingFile(
        sourceUri: Uri,
        parentTreeUri: Uri?,
        displayName: String,
        mimeType: String,
        tempFile: File,
        expectedBytes: Long
    ): Uri? {
        // 1. Direct file:// sibling (used in JVM/Robolectric unit tests)
        if (sourceUri.scheme == "file") {
            val srcFile = File(requireNotNull(sourceUri.path))
            val destFile = File(srcFile.parentFile, displayName)
            return runCatching {
                FileInputStream(tempFile).use { input ->
                    FileOutputStream(destFile).use { output ->
                        val copied = input.copyTo(output, STREAM_BUFFER_BYTES)
                        output.fd.sync()
                        if (copied == expectedBytes) Uri.fromFile(destFile) else null
                    }
                }
            }.getOrNull()
        }

        // 2. SAF Parent Folder Tree when picked via "Pick a Folder"
        if (parentTreeUri != null) {
            val createdInTree = runCatching {
                val tree = DocumentFile.fromTreeUri(context, parentTreeUri) ?: return@runCatching null
                val doc = tree.findFile(displayName) ?: tree.createFile(mimeType, displayName)
                    ?: return@runCatching null
                val written = context.contentResolver.openOutputStream(doc.uri, "wt")?.use { out ->
                    FileInputStream(tempFile).use { input -> input.copyTo(out, STREAM_BUFFER_BYTES) }
                } ?: -1L
                if (written == expectedBytes) doc.uri else {
                    doc.delete()
                    null
                }
            }.getOrNull()
            if (createdInTree != null) return createdInTree
        }

        // 3. MediaStore Pictures / Downloads scoped storage output (Android 10+ / Android 15)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return runCatching {
                val isImage = mimeType.startsWith("image/")
                val collection = if (isImage) {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
                val relativeDir = if (isImage) {
                    "${Environment.DIRECTORY_PICTURES}/MyCompress"
                } else {
                    "${Environment.DIRECTORY_DOWNLOADS}/MyCompress"
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val inserted = context.contentResolver.insert(collection, values) ?: return@runCatching null
                val written = context.contentResolver.openOutputStream(inserted, "wt")?.use { out ->
                    FileInputStream(tempFile).use { input -> input.copyTo(out, STREAM_BUFFER_BYTES) }
                } ?: -1L
                if (written != expectedBytes) {
                    context.contentResolver.delete(inserted, null, null)
                    return@runCatching null
                }
                val publish = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                context.contentResolver.update(inserted, publish, null, null)
                inserted
            }.getOrNull()
        }

        return null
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
                val deleted = DocumentsContract.deleteDocument(context.contentResolver, uri)
                if (deleted) return DeleteAttempt(true)
            }
            val rows = context.contentResolver.delete(uri, null, null)
            if (rows > 0) {
                DeleteAttempt(true)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && uri.authority == MediaStore.AUTHORITY) {
                DeleteAttempt(deleted = false, requiresMediaStoreDeleteRequestUri = uri)
            } else {
                DeleteAttempt(false)
            }
        } catch (sec: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && uri.authority == MediaStore.AUTHORITY) {
                DeleteAttempt(deleted = false, requiresMediaStoreDeleteRequestUri = uri)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                DeleteAttempt(
                    deleted = false,
                    recoverableSender = sec.userAction.actionIntent.intentSender
                )
            } else {
                DeleteAttempt(false)
            }
        } catch (_: Exception) {
            DeleteAttempt(false)
        }
    }

    private fun appendCompressedSuffix(fileName: String): String {
        val dotIndex = fileName.lastIndexOf('.')
        return if (dotIndex > 0) {
            "${fileName.substring(0, dotIndex)}_compressed${fileName.substring(dotIndex)}"
        } else {
            "${fileName}_compressed"
        }
    }

    private companion object {
        const val MIN_SANE_OUTPUT_BYTES = 12L
        const val STREAM_BUFFER_BYTES = 64 * 1024
    }
}
