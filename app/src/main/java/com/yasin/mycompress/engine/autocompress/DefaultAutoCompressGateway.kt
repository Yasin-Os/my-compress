package com.yasin.mycompress.engine.autocompress

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.Settings
import androidx.documentfile.provider.DocumentFile
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.yasin.mycompress.data.db.MyCompressDao
import com.yasin.mycompress.data.db.SeenFolderFileEntity
import com.yasin.mycompress.data.db.WatchedFolderEntity
import com.yasin.mycompress.data.safety.SafeFileReplacer
import com.yasin.mycompress.data.safety.UriSafetyGuard
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.engine.batch.DefaultBatchCompressionGateway
import com.yasin.mycompress.ui.contract.AutoCompressGateway
import com.yasin.mycompress.ui.contract.FileJobStatus
import com.yasin.mycompress.ui.contract.MediaKind
import com.yasin.mycompress.ui.contract.OutputCategory
import com.yasin.mycompress.ui.contract.SettingsGateway
import com.yasin.mycompress.ui.contract.WatchedFolderItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.ArrayDeque
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

object BatteryOptimizationHelper {
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        return runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        }.getOrDefault(false)
    }

    fun buildBatteryExemptionIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        )
    }

    fun buildFallbackBatterySettingsIntent(): Intent {
        return Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    }
}

class DefaultAutoCompressGateway(
    private val context: Context,
    private val dao: MyCompressDao,
    private val settingsGateway: SettingsGateway,
    private val batchGateway: DefaultBatchCompressionGateway
) : AutoCompressGateway {

    private val scanMutex = Mutex()

    override val watchedFolders: Flow<List<WatchedFolderItem>> =
        dao.observeWatchedFolders().map { entities ->
            entities.map { entity -> entity.toUiItem() }
        }

    override suspend fun addTargetFolder(
        treeUri: Uri,
        compressExistingNow: Boolean
    ): WatchedFolderItem? = withContext(Dispatchers.IO) {
        try {
            if (!UriSafetyGuard.isSafeUserSelectedUri(context, treeUri)) return@withContext null

            // Persist read + write SAF permission across app restarts and device reboots
            val permFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, permFlags)
            }

            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            val label = resolveReadableFolderName(treeUri, rootDoc?.name)
            val uriStr = treeUri.toString()

            val existing = dao.getWatchedFolderByUri(uriStr)
            val folderEntity = existing?.copy(displayName = label, enabled = true)
                ?: WatchedFolderEntity(
                    id = UUID.randomUUID().toString(),
                    treeUri = uriStr,
                    displayName = label,
                    enabled = true,
                    addedAtMillis = System.currentTimeMillis()
                )
            dao.upsertWatchedFolder(folderEntity)
            // Re-adding a folder = rescan it from scratch
            if (existing != null && compressExistingNow) {
                dao.deleteSeenFilesForFolder(folderEntity.id)
            }

            // Enforce the "only-new-files" rule: snapshot all files already inside this folder as seen
            if (!compressExistingNow && existing == null && rootDoc != null) {
                val initialDocs = listCandidateDocuments(rootDoc)
                if (initialDocs.isNotEmpty()) {
                    val snapshotEntities = initialDocs.map { doc ->
                        buildSeenEntity(folderEntity.id, doc)
                    }
                    dao.insertSeenFiles(snapshotEntities)
                }
            }

            val settings = settingsGateway.settings.first()
            syncWorkSchedule(settings.autoChargingOnly, settings.autoIdleOnly)

            if (compressExistingNow) {
                scanAllEnabledFolders()
            }

            folderEntity.toUiItem()
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            CrashReporter.recordNonFatal("addTargetFolder", t)
            null
        }
    }

    override suspend fun setFolderEnabled(folderId: String, enabled: Boolean) =
        withContext(Dispatchers.IO) {
            runCatching {
                dao.setWatchedFolderEnabled(folderId, enabled)
                val settings = settingsGateway.settings.first()
                syncWorkSchedule(settings.autoChargingOnly, settings.autoIdleOnly)
            }.onFailure { CrashReporter.recordNonFatal("setFolderEnabled", it) }
            Unit
        }

    override suspend fun removeTargetFolder(folderId: String) = withContext(Dispatchers.IO) {
        runCatching {
            dao.deleteSeenFilesForFolder(folderId)
            dao.deleteWatchedFolder(folderId)
            val settings = settingsGateway.settings.first()
            syncWorkSchedule(settings.autoChargingOnly, settings.autoIdleOnly)
        }.onFailure { CrashReporter.recordNonFatal("removeTargetFolder", it) }
        Unit
    }

    override suspend fun runImmediateScan(onFileDetected: ((String) -> Unit)?): Int =
        scanAllEnabledFolders(onFileDetected)

    /**
     * Scans all enabled target folders for NEW files not yet recorded in `watched_folder_seen_files`,
     * compresses each new file with the user's default settings into `<base>/MyCompress/<Category>/`,
     * backs up originals per the 7-day Trash policy, and posts a quiet summary notification.
     */
    suspend fun scanAllEnabledFolders(
        onFileDetected: ((String) -> Unit)? = null
    ): Int = withContext(Dispatchers.IO) {
        if (!scanMutex.tryLock()) return@withContext 0
        try {
            try {
                val enabledFolders = dao.getEnabledWatchedFolders()
                if (enabledFolders.isEmpty()) return@withContext 0

                val settings = settingsGateway.settings.first()
                val options = settings.toJobOptions().let { it.copy(archiveZstdLevel = it.archiveZstdLevel.coerceAtMost(10)) }

                var totalCompressedInPass = 0
                var totalSavedBytesInPass = 0L

                for (folder in enabledFolders) {
                    val treeUri = runCatching { Uri.parse(folder.treeUri) }.getOrNull() ?: continue
                    if (!UriSafetyGuard.isSafeUserSelectedUri(context, treeUri)) continue
                    val rootDoc = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
                        ?: continue

                    val seenKeys = dao.getSeenKeysForFolder(folder.id).toHashSet()
                    val currentDocs = listCandidateDocuments(rootDoc)
                    val newlySeenToPersist = ArrayList<SeenFolderFileEntity>()

                    var folderCompressed = 0
                    var folderSaved = 0L

                    var processedThisPass = 0
                    for (doc in currentDocs) {
                        if (processedThisPass >= 40) break
                        val seenEntity = buildSeenEntity(folder.id, doc)
                        if (seenEntity.compositeKey in seenKeys) continue
                        if (isTransientInFlightFile(seenEntity.fileName, seenEntity.sizeBytes)) continue
                        // Still being written (camera/download/copy): compressing
                        // now would capture a truncated file and then delete the
                        // original. Skip WITHOUT marking seen, so a later scan
                        // picks it up once it has settled.
                        if (isStillBeingWritten(doc, seenEntity.lastModifiedMillis)) continue

                        val item = batchGateway.inspectDocumentForAutoCompress(
                            fileDoc = doc,
                            parentTreeUri = treeUri
                        )
                        if (item == null) {
                            newlySeenToPersist.add(seenEntity)
                            seenKeys.add(seenEntity.compositeKey)
                            continue
                        }

                        if (item.kind == MediaKind.ALREADY_COMPRESSED) {
                            newlySeenToPersist.add(seenEntity)
                            seenKeys.add(seenEntity.compositeKey)
                            continue
                        }

                        // Size changed since listing => a writer is still
                        // appending (mtime can be preserved by copies, so this
                        // catches what the recency check cannot). Not seen.
                        if (runCatching { doc.length() }.getOrDefault(seenEntity.sizeBytes) !=
                            seenEntity.sizeBytes
                        ) continue

                        processedThisPass++
                        // Animation starts only now: a new file was actually detected
                        onFileDetected?.invoke(item.name)
                        var outcomeItem = compressWithWatchdog(batchGateway, 
                            item = item,
                            options = options,
                            settings = settings
                        )
                        // High quality (e.g. Q95) often cannot shrink a photo.
                        // Retry lower until it actually gets smaller.
                        if (outcomeItem.status == FileJobStatus.SKIPPED &&
                            item.kind == MediaKind.IMAGE
                        ) {
                            for (retryQuality in listOf(82, 70, 58)) {
                                if (retryQuality >= options.quality) continue
                                outcomeItem = compressWithWatchdog(batchGateway, 
                                    item = item,
                                    options = options.copy(quality = retryQuality),
                                    settings = settings
                                )
                                if (outcomeItem.status == FileJobStatus.DONE) break
                            }
                        }

                        if (outcomeItem.status == FileJobStatus.DONE) {
                            folderCompressed++
                            folderSaved += outcomeItem.savedBytes
                            totalCompressedInPass++
                            totalSavedBytesInPass += outcomeItem.savedBytes
                        }

                        // Video that did not shrink: step the preset down and retry,
                        // same idea as the photo quality ladder above
                        if (outcomeItem.status == FileJobStatus.SKIPPED &&
                            item.kind == MediaKind.VIDEO
                        ) {
                            val ladder = listOf(
                                com.yasin.mycompress.ui.contract.VideoQualityPreset.BALANCED,
                                com.yasin.mycompress.ui.contract.VideoQualityPreset.SMALL
                            ).filter { it.maxSourceFraction < options.videoPreset.maxSourceFraction }
                            for (retryPreset in ladder) {
                                outcomeItem = compressWithWatchdog(batchGateway, 
                                    item = item,
                                    options = options.copy(
                                        videoPreset = retryPreset,
                                        customVideoBitrateKbps = null
                                    ),
                                    settings = settings
                                )
                                if (outcomeItem.status == FileJobStatus.DONE) break
                            }
                        }

                        // Failed files stay unseen so the next scan retries them
                        if (outcomeItem.status != FileJobStatus.FAILED) {
                            newlySeenToPersist.add(seenEntity)
                            seenKeys.add(seenEntity.compositeKey)
                        }
                    }

                    if (newlySeenToPersist.isNotEmpty()) {
                        dao.insertSeenFiles(newlySeenToPersist)
                    }
                    dao.recordWatchedFolderScanResult(
                        id = folder.id,
                        addedCount = folderCompressed,
                        addedSavedBytes = folderSaved,
                        scanMillis = System.currentTimeMillis()
                    )
                }

                if (totalCompressedInPass > 0 && settings.notificationsEnabled) {
                    batchGateway.postQuietCompletionNotification(
                        title = "Auto-compress finished",
                        completedCount = totalCompressedInPass,
                        savedBytes = totalSavedBytesInPass,
                        notificationId = DefaultBatchCompressionGateway.NOTIFICATION_ID_AUTO
                    )
                }

                totalCompressedInPass
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                CrashReporter.recordNonFatal("scanAllEnabledFolders", t)
                0
            } finally {
                CrashReporter.updateAction("idle")
            }
        } finally {
            scanMutex.unlock()
        }
    }

    override suspend fun syncWorkSchedule(chargingOnly: Boolean, idleOnly: Boolean) =
        withContext(Dispatchers.IO) {
            runCatching {
                val workManager = WorkManager.getInstance(context)
                val hasEnabled = dao.getEnabledWatchedFolders().isNotEmpty()
                if (!hasEnabled) {
                    workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
                    workManager.cancelUniqueWork(CONTENT_TRIGGER_WORK_NAME)
                    return@runCatching
                }

                val periodicConstraints = Constraints.Builder()
                    .setRequiresCharging(chargingOnly)
                    .setRequiresDeviceIdle(idleOnly)
                    .build()

                val periodicRequest = PeriodicWorkRequestBuilder<AutoCompressWorker>(
                    15L,
                    TimeUnit.MINUTES
                )
                    .setConstraints(periodicConstraints)
                    .build()

                workManager.enqueueUniquePeriodicWork(
                    PERIODIC_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    periodicRequest
                )

                armMediaContentTriggerWork(workManager, chargingOnly, idleOnly)
            }.onFailure { err ->
                // WorkManager may not be initialized in plain unit tests unless WorkManagerTestInitHelper is used
                CrashReporter.recordNonFatal("syncWorkSchedule", err)
            }
            Unit
        }

    internal fun armMediaContentTriggerWork(
        workManager: WorkManager,
        chargingOnly: Boolean,
        idleOnly: Boolean
    ) {
        runCatching {
            val triggerConstraints = Constraints.Builder()
                .setRequiresCharging(chargingOnly)
                .setRequiresDeviceIdle(idleOnly)
                .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
                .addContentUriTrigger(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
                .addContentUriTrigger(MediaStore.Files.getContentUri("external"), true)
                .setTriggerContentUpdateDelay(3L, TimeUnit.SECONDS)
                .setTriggerContentMaxDelay(15L, TimeUnit.SECONDS)
                .build()

            val triggerWork = OneTimeWorkRequestBuilder<AutoCompressWorker>()
                .setConstraints(triggerConstraints)
                .build()

            workManager.enqueueUniqueWork(
                CONTENT_TRIGGER_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                triggerWork
            )
        }
    }

    private fun listCandidateDocuments(rootDoc: DocumentFile): List<DocumentFile> {
        val docs = ArrayList<DocumentFile>()
        val queue = ArrayDeque<DocumentFile>()
        queue.add(rootDoc)

        while (queue.isNotEmpty()) {
            val dir = queue.removeFirst()
            val children = runCatching { dir.listFiles() }.getOrDefault(emptyArray())
            for (child in children) {
                val name = child.name ?: continue
                if (name.startsWith(".")) continue
                val uriStr = child.uri.toString()
                if (UriSafetyGuard.isInsideCompressedOutputFolder(uriStr)) continue

                if (child.isDirectory) {
                    if ((name.equals(SafeFileReplacer.ROOT_FOLDER_NAME, ignoreCase = true) ||
                            name.equals(SafeFileReplacer.LEGACY_ROOT_FOLDER_NAME, ignoreCase = true)) &&
                        isOutputContainerDir(child)
                    ) {
                        continue
                    }
                    queue.addLast(child)
                } else if (child.isFile) {
                    docs.add(child)
                }
            }
        }
        return docs
    }

    private fun isOutputContainerDir(dir: DocumentFile): Boolean {
        val sub = runCatching { dir.listFiles() }.getOrDefault(emptyArray())
        return sub.any { child ->
            child.isDirectory && (
                child.name.equals(OutputCategory.PHOTOS.folderName, ignoreCase = true) ||
                    child.name.equals(OutputCategory.VIDEOS.folderName, ignoreCase = true) ||
                    child.name.equals(OutputCategory.ARCHIVES.folderName, ignoreCase = true)
                )
        }
    }

    private fun isTransientInFlightFile(fileName: String, sizeBytes: Long): Boolean {
        if (sizeBytes <= 0L) return true
        val lower = fileName.lowercase(Locale.US)
        return lower.startsWith(".pending") ||
            lower.startsWith(".trashed") ||
            lower.endsWith(".part") ||
            lower.endsWith(".tmp") ||
            lower.endsWith(".crdownload") ||
            lower.endsWith(".download")
    }

    /**
     * True while a file is probably still being written: modified within the
     * last [STILL_WRITING_QUIET_MS], or flagged IS_PENDING by MediaStore
     * (best-effort — SAF tree URIs may not expose the column, hence
     * runCatching). A future mtime (camera clock skew) is not treated as
     * in-flight, otherwise such files would be skipped forever.
     */
    private fun isStillBeingWritten(doc: DocumentFile, lastModifiedMillis: Long): Boolean {
        if (lastModifiedMillis > 0L) {
            val ageMs = System.currentTimeMillis() - lastModifiedMillis
            if (ageMs in 0 until STILL_WRITING_QUIET_MS) return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pending = runCatching {
                context.contentResolver.query(
                    doc.uri,
                    arrayOf(MediaStore.MediaColumns.IS_PENDING),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getInt(0) else 0
                } ?: 0
            }.getOrDefault(0)
            if (pending == 1) return true
        }
        return false
    }

    private fun buildSeenEntity(folderId: String, doc: DocumentFile): SeenFolderFileEntity {
        val name = doc.name ?: "file"
        val size = doc.length().coerceAtLeast(0L)
        val lastMod = doc.lastModified().coerceAtLeast(0L)
        val docUriStr = doc.uri.toString()
        val key = "$folderId|$docUriStr|$size"
        return SeenFolderFileEntity(
            compositeKey = key,
            folderId = folderId,
            documentUri = docUriStr,
            fileName = name,
            sizeBytes = size,
            lastModifiedMillis = lastMod
        )
    }

    private fun WatchedFolderEntity.toUiItem(): WatchedFolderItem = WatchedFolderItem(
        id = id,
        treeUriString = treeUri,
        displayName = displayName,
        enabled = enabled,
        autoCompressedCount = autoCompressedCount,
        totalSavedBytes = totalSavedBytes,
        lastScanEpochMillis = lastScanMillis
    )


    private suspend fun compressWithWatchdog(
        gateway: DefaultBatchCompressionGateway,
        item: com.yasin.mycompress.ui.contract.CompressFileItem,
        options: com.yasin.mycompress.ui.contract.CompressJobOptions,
        settings: com.yasin.mycompress.ui.contract.CompressSettings
    ): com.yasin.mycompress.ui.contract.CompressFileItem {
        val limit = when (item.kind) {
            MediaKind.VIDEO -> 480_000L
            MediaKind.ARCHIVE_CANDIDATE -> 60_000L
            else -> 90_000L
        }
        // withTimeout cancels the item's job on expiry and (structured
        // concurrency) does not return until that job has unwound, so FAILED
        // is never reported while compression is still running behind our
        // back. Cancellation reaches the work via the job-scoped chunk check
        // in compressArchiveItem, the video transformer's cancellation
        // handler, and ensureActive() before every commit — a timed-out item
        // therefore cannot commit/delete afterwards or race its own retry.
        return try {
            withTimeout(limit) {
                gateway.compressSingleItemHeadless(item, options, settings)
            }
        } catch (timeout: TimeoutCancellationException) {
            // If the caller itself was cancelled, propagate instead of
            // disguising it as a per-file failure.
            if (!currentCoroutineContext().isActive) throw timeout
            item.copy(
                status = FileJobStatus.FAILED,
                statusNote = "Timed out · Original kept",
                progressPercent = 0
            )
        }
    }

    companion object {
        // A file modified more recently than this may still be written.
        private const val STILL_WRITING_QUIET_MS = 10_000L
        const val PERIODIC_WORK_NAME = "my_compress_target_folder_periodic"
        const val CONTENT_TRIGGER_WORK_NAME = "my_compress_target_folder_trigger"

        fun resolveReadableFolderName(treeUri: Uri, rawDocName: String?): String {
            val decoded = runCatching { Uri.decode(treeUri.toString()) }.getOrDefault("")
            val afterColon = decoded.substringAfterLast(':', "")
            if (afterColon.isNotBlank() && !afterColon.startsWith("//")) {
                return afterColon.trim('/')
            }
            if (!rawDocName.isNullOrBlank()) return rawDocName
            return treeUri.lastPathSegment?.substringAfterLast('/') ?: "Selected folder"
        }
    }
}
