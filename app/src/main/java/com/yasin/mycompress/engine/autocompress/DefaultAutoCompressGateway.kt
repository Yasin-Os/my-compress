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

    /**
     * P1-31: scan queue state, guarded by [scanStateLock]. The running flag
     * and the queued-rescan flag are only ever read/written under the lock,
     * and the decision to stop (no rescan queued + mark not running) is one
     * atomic step — a scan requested at the very last moment, after the
     * final pass but before the runner releases, is therefore either seen
     * by the runner (which loops) or starts a new runner itself, never
     * queued into a flag nobody will consume until the next trigger.
     */
    private val scanStateLock = Any()
    private var scanRunning = false
    private var rescanRequested = false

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

            // Persist read + write SAF permission across app restarts and device reboots.
            // P1-32: if the grant cannot be persisted, the folder would be
            // added but never scan after a restart — fail loudly instead.
            val permFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            val persisted = runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, permFlags)
            }.isSuccess || context.contentResolver.persistedUriPermissions.any { perm ->
                perm.uri == treeUri && perm.isReadPermission && perm.isWritePermission
            }
            if (!persisted) {
                CrashReporter.recordNonFatal(
                    "addTargetFolderPermission",
                    SecurityException("Persistable URI permission not granted for $treeUri")
                )
                return@withContext null
            }

            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            if (rootDoc == null || !rootDoc.exists() || !rootDoc.canRead()) {
                return@withContext null
            }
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

            // Enforce the "only-new-files" rule: snapshot files already
            // inside this folder as seen. P1-36: the snapshot traversal is
            // capped at the same visited bound as a scan (it used to be
            // unbounded, so adding a huge folder could run forever / OOM).
            // Both traversals walk the same BFS order and count visited
            // children the same way, so every file a scan can reach was
            // snapshotted; files beyond the bound are reached by neither.
            // Inserts are chunked so one giant transaction/list is avoided.
            if (!compressExistingNow && existing == null && rootDoc != null) {
                val initialDocs = listCandidateDocuments(
                    rootDoc = rootDoc,
                    maxCandidates = MAX_VISITED_CHILDREN
                ).docs
                initialDocs.chunked(SEEN_INSERT_CHUNK_SIZE).forEach { chunk ->
                    dao.insertSeenFiles(
                        chunk.map { doc -> buildSeenEntity(folderEntity.id, doc) }
                    )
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
            }.onFailure {
                if (it is CancellationException) throw it
                CrashReporter.recordNonFatal("setFolderEnabled", it)
            }
            Unit
        }

    override suspend fun removeTargetFolder(folderId: String): Boolean = withContext(Dispatchers.IO) {
        // P2-83: report the real outcome so the UI only claims success
        // when the folder was actually removed.
        runCatching {
            dao.deleteSeenFilesForFolder(folderId)
            dao.deleteWatchedFolder(folderId)
            val settings = settingsGateway.settings.first()
            syncWorkSchedule(settings.autoChargingOnly, settings.autoIdleOnly)
        }.onFailure {
            if (it is CancellationException) throw it
            CrashReporter.recordNonFatal("removeTargetFolder", it)
        }.isSuccess
    }

    override suspend fun runImmediateScan(onFileDetected: ((String) -> Unit)?): Int =
        scanAllEnabledFolders(onFileDetected)

    /**
     * Scans all enabled target folders for NEW files not yet recorded in `watched_folder_seen_files`,
     * compresses each new file with the user's default settings into `<base>/MyCompress/<Category>/`,
     * backs up originals per the 7-day Trash policy, and posts a quiet summary notification.
     */
    suspend fun scanAllEnabledFolders(
        onFileDetected: ((String) -> Unit)? = null,
        propagateErrors: Boolean = false
    ): Int {
        synchronized(scanStateLock) {
            if (scanRunning) {
                // P1-31: queue one follow-up pass instead of silently
                // dropping the request (e.g. a folder added mid-scan).
                rescanRequested = true
                return 0
            }
            scanRunning = true
            rescanRequested = false
        }
        try {
            var total = 0
            while (true) {
                total += scanOnce(onFileDetected, propagateErrors)
                // Atomic stop decision (P1-31): if a rescan was queued at
                // any point up to here — including the final moment after
                // the pass ended — loop; otherwise mark not-running in the
                // same lock hold, so a request arriving right after starts
                // its own runner instead of queueing into a dead flag.
                val runAgain = synchronized(scanStateLock) {
                    if (rescanRequested) {
                        rescanRequested = false
                        true
                    } else {
                        scanRunning = false
                        false
                    }
                }
                if (!runAgain) return total
            }
        } catch (t: Throwable) {
            // Cancellation/failure: release the runner slot. A queued rescan
            // is dropped here — the periodic/content-trigger work is the
            // backstop, and a cancelled caller must not spin a new pass.
            synchronized(scanStateLock) {
                scanRunning = false
                rescanRequested = false
            }
            throw t
        }
    }

    private suspend fun scanOnce(
        onFileDetected: ((String) -> Unit)?,
        propagateErrors: Boolean
    ): Int = withContext(Dispatchers.IO) {
            try {
                // P1-36: prune seen rows whose watched folder no longer
                // exists (e.g. removed while a scan was in flight).
                try {
                    dao.deleteOrphanedSeenFiles()
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    CrashReporter.recordNonFatal("pruneOrphanedSeenFiles", t)
                }
                val enabledFolders = dao.getEnabledWatchedFolders()
                if (enabledFolders.isEmpty()) return@withContext 0

                val settings = settingsGateway.settings.first()
                val options = settings.toJobOptions().let { it.copy(archiveZstdLevel = it.archiveZstdLevel.coerceAtMost(10)) }

                var totalCompressedInPass = 0
                var totalSavedBytesInPass = 0L
                // P1-23: originals needing delete consent during this scan;
                // surfaced as a notification after the pass (no UI in background).
                val pendingConsentUris = java.util.Collections.synchronizedList(mutableListOf<Uri>())

                for (folder in enabledFolders) {
                    val treeUri = runCatching { Uri.parse(folder.treeUri) }.getOrNull() ?: continue
                    if (!UriSafetyGuard.isSafeUserSelectedUri(context, treeUri)) continue
                    val rootDoc = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
                        ?: continue
                    // A missing/unreadable root (folder deleted, permission
                    // revoked, SD card out) must not look like an empty
                    // folder: skipping keeps seen rows intact instead of
                    // pruning them and later treating every existing file
                    // as new (P1-36).
                    val rootUsable = runCatching {
                        rootDoc.exists() && rootDoc.canRead()
                    }.getOrDefault(false)
                    if (!rootUsable) continue

                    val seenKeys = dao.getSeenKeysForFolder(folder.id).toHashSet()
                    // P1-22: retry state rides in marker rows of the seen
                    // table (no schema change): "<key>#fail=N" counts failed
                    // attempts, "<key>#skip=<settings>" records the settings
                    // a no-gain skip happened under.
                    val failCounts = HashMap<String, Int>()
                    val skipFingerprints = HashMap<String, MutableSet<String>>()
                    for (key in seenKeys) {
                        val failIdx = key.lastIndexOf(FAIL_MARKER)
                        if (failIdx > 0) {
                            val n = key.substring(failIdx + FAIL_MARKER.length).toIntOrNull()
                            if (n != null) {
                                val base = key.substring(0, failIdx)
                                failCounts[base] = maxOf(failCounts[base] ?: 0, n)
                            }
                            continue
                        }
                        val skipIdx = key.lastIndexOf(SKIP_MARKER)
                        if (skipIdx > 0) {
                            val base = key.substring(0, skipIdx)
                            skipFingerprints.getOrPut(base) { HashSet() }
                                .add(key.substring(skipIdx + SKIP_MARKER.length))
                        }
                    }
                    val settingsFingerprint = settingsFingerprint(options)

                    // P1-36: traversal skips seen files and caps candidates,
                    // so a huge folder cannot make one scan run forever.
                    val listing = listCandidateDocuments(
                        rootDoc = rootDoc,
                        folderId = folder.id,
                        seenKeys = seenKeys,
                        skipFingerprints = skipFingerprints,
                        settingsFingerprint = settingsFingerprint,
                        maxCandidates = MAX_CANDIDATES_PER_FOLDER
                    )
                    val currentDocs = listing.docs

                    // P1-21: persist each seen-mark immediately, not at folder
                    // end — a process death mid-folder no longer re-compresses
                    // (and duplicates) everything already done.
                    suspend fun persistSeen(entity: SeenFolderFileEntity) {
                        seenKeys.add(entity.compositeKey)
                        try {
                            dao.insertSeenFiles(listOf(entity))
                        } catch (c: CancellationException) {
                            throw c
                        } catch (t: Throwable) {
                            CrashReporter.recordNonFatal("persistSeen", t)
                        }
                    }

                    // P1-36: delete seen rows by exact key, chunked under
                    // SQLite's variable limit. Best-effort: a failed prune
                    // only leaves stale rows for the next pass.
                    suspend fun deleteSeenKeys(keys: Collection<String>) {
                        if (keys.isEmpty()) return
                        seenKeys.removeAll(keys.toSet())
                        try {
                            keys.chunked(SEEN_DELETE_CHUNK_SIZE).forEach { chunk ->
                                dao.deleteSeenFilesByKeys(chunk)
                            }
                        } catch (c: CancellationException) {
                            throw c
                        } catch (t: Throwable) {
                            CrashReporter.recordNonFatal("pruneSeenFiles", t)
                        }
                    }

                    // P1-36: prune superseded #fail/#skip marker rows for a
                    // file, keeping at most the one current marker. Without
                    // this, every settings change / failed attempt added a
                    // row forever.
                    suspend fun pruneMarkerRows(baseKey: String, keepKey: String?) {
                        val staleMarkers = seenKeys.filter { key ->
                            key != keepKey &&
                                (key.startsWith(baseKey + FAIL_MARKER) ||
                                    key.startsWith(baseKey + SKIP_MARKER))
                        }
                        deleteSeenKeys(staleMarkers)
                    }

                    // P1-36: if the traversal visited the whole folder
                    // (no cap hit, no listing failure), seen rows whose file
                    // is no longer present are provably stale and pruned.
                    // On a capped/failed traversal nothing is pruned, so a
                    // still-existing file can never lose its seen row and be
                    // re-compressed as "new".
                    listing.visitedFileKeys?.let { visitedKeys ->
                        val staleKeys = seenKeys.filter { key ->
                            baseSeenKey(key) !in visitedKeys
                        }
                        deleteSeenKeys(staleKeys)
                    }

                    var folderCompressed = 0
                    var folderSaved = 0L

                    // P1-22: never-failed files first, so a permanently
                    // failing file cannot eat the whole pass quota.
                    val candidates = currentDocs
                        .map { doc -> doc to buildSeenEntity(folder.id, doc) }
                        .sortedBy { (_, entity) -> failCounts[entity.compositeKey] ?: 0 }

                    var processedThisPass = 0
                    for ((doc, seenEntity) in candidates) {
                        if (processedThisPass >= 40) break
                        val baseKey = seenEntity.compositeKey
                        if (baseKey in seenKeys) {
                            // Seen, but skipped under different settings:
                            // retry now that quality/preset changed (P1-22).
                            val skips = skipFingerprints[baseKey]
                            if (skips.isNullOrEmpty() || settingsFingerprint in skips) continue
                        }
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
                            persistSeen(seenEntity)
                            continue
                        }

                        if (item.kind == MediaKind.ALREADY_COMPRESSED) {
                            persistSeen(seenEntity)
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
                            settings = settings,
                            pendingConsentUris = pendingConsentUris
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
                                    settings = settings,
                                    pendingConsentUris = pendingConsentUris
                                )
                                if (outcomeItem.status == FileJobStatus.DONE) break
                            }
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
                                    settings = settings,
                                    pendingConsentUris = pendingConsentUris
                                )
                                if (outcomeItem.status == FileJobStatus.DONE) break
                            }
                        }

                        // Count after both ladders: a video that only shrank
                        // on a retry preset was previously not counted.
                        if (outcomeItem.status == FileJobStatus.DONE) {
                            folderCompressed++
                            folderSaved += outcomeItem.savedBytes
                            totalCompressedInPass++
                            totalSavedBytesInPass += outcomeItem.savedBytes
                        }

                        when (outcomeItem.status) {
                            FileJobStatus.FAILED -> {
                                // P1-22: bounded retries. After
                                // MAX_FAILED_ATTEMPTS the file is marked seen
                                // (original kept) instead of retrying forever.
                                val attempts = (failCounts[baseKey] ?: 0) + 1
                                failCounts[baseKey] = attempts
                                if (attempts >= MAX_FAILED_ATTEMPTS) {
                                    persistSeen(seenEntity)
                                    // Final: marker rows are dead weight (P1-36).
                                    pruneMarkerRows(baseKey, keepKey = null)
                                } else {
                                    val markerKey = baseKey + FAIL_MARKER + attempts
                                    persistSeen(
                                        seenEntity.copy(compositeKey = markerKey)
                                    )
                                    pruneMarkerRows(baseKey, keepKey = markerKey)
                                }
                            }
                            FileJobStatus.SKIPPED -> {
                                // Skipped only because a manual batch is
                                // compressing this file right now (P1-27
                                // guard): leave unseen so a later scan
                                // retries if that batch does not finish it.
                                if (outcomeItem.statusNote?.startsWith("Already being compressed") == true) {
                                    continue
                                }
                                persistSeen(seenEntity)
                                val markerKey =
                                    baseKey + SKIP_MARKER + settingsFingerprint
                                persistSeen(
                                    seenEntity.copy(compositeKey = markerKey)
                                )
                                // Keep only the latest skip fingerprint: older
                                // ones only saved one re-try if settings
                                // revert, at the cost of a row per settings
                                // change forever (P1-36).
                                pruneMarkerRows(baseKey, keepKey = markerKey)
                                skipFingerprints.getOrPut(baseKey) { HashSet() }
                                    .add(settingsFingerprint)
                            }
                            else -> {
                                // DONE / DONE_ORIGINAL_KEPT: final. Pruning
                                // markers also stops a kept original from
                                // being re-compressed after a settings change
                                // via a stale skip marker (P1-36).
                                persistSeen(seenEntity)
                                pruneMarkerRows(baseKey, keepKey = null)
                            }
                        }
                    }

                    dao.recordWatchedFolderScanResult(
                        id = folder.id,
                        addedCount = folderCompressed,
                        addedSavedBytes = folderSaved,
                        scanMillis = System.currentTimeMillis()
                    )
                }

                if (pendingConsentUris.isNotEmpty()) {
                    batchGateway.postDeleteConsentNotification(pendingConsentUris)
                }

                // totalCompressedInPass counts DONE outcomes only (P2-87).
                if (totalCompressedInPass > 0 && settings.notificationsEnabled) {
                    batchGateway.postQuietCompletionNotification(
                        title = "Auto-compress finished",
                        doneCount = totalCompressedInPass,
                        savedBytes = totalSavedBytesInPass,
                        notificationId = DefaultBatchCompressionGateway.NOTIFICATION_ID_AUTO
                    )
                }

                totalCompressedInPass
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                CrashReporter.recordNonFatal("scanAllEnabledFolders", t)
                // P1-34: the background worker needs the failure so it can
                // retry instead of reporting success.
                if (propagateErrors) throw t
                0
            } finally {
                CrashReporter.updateAction("idle")
            }
    }

    override suspend fun syncWorkSchedule(chargingOnly: Boolean, idleOnly: Boolean) =
        withContext(Dispatchers.IO) {
            runCatching {
                val workManager = WorkManager.getInstance(context)
                val hasEnabled = dao.getEnabledWatchedFolders().isNotEmpty()
                val schedulePrefs = context.getSharedPreferences(
                    SCHEDULE_PREFS_NAME, Context.MODE_PRIVATE
                )
                if (!hasEnabled) {
                    workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
                    workManager.cancelUniqueWork(CONTENT_TRIGGER_WORK_NAME)
                    schedulePrefs.edit().remove(SCHEDULE_CONSTRAINTS_KEY).apply()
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

                // P1-33: UPDATE on every launch reset the 15-minute period,
                // so frequent launches could starve the periodic scan. Only
                // UPDATE when the constraints actually changed; otherwise
                // KEEP the existing schedule (KEEP also enqueues if absent).
                val constraintsKey = "$chargingOnly|$idleOnly"
                val constraintsChanged =
                    schedulePrefs.getString(SCHEDULE_CONSTRAINTS_KEY, null) != constraintsKey
                workManager.enqueueUniquePeriodicWork(
                    PERIODIC_WORK_NAME,
                    if (constraintsChanged) {
                        ExistingPeriodicWorkPolicy.UPDATE
                    } else {
                        ExistingPeriodicWorkPolicy.KEEP
                    },
                    periodicRequest
                )
                if (constraintsChanged) {
                    schedulePrefs.edit().putString(SCHEDULE_CONSTRAINTS_KEY, constraintsKey).apply()
                }

                // KEEP, not REPLACE: replacing a pending trigger discards the
                // content change it was about to fire for (P1-33). The worker
                // re-arms with fresh constraints after each run.
                armMediaContentTriggerWork(
                    workManager, chargingOnly, idleOnly, ExistingWorkPolicy.KEEP
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                // WorkManager may not be initialized in plain unit tests unless WorkManagerTestInitHelper is used
                CrashReporter.recordNonFatal("syncWorkSchedule", err)
            }
            Unit
        }

    internal fun armMediaContentTriggerWork(
        workManager: WorkManager,
        chargingOnly: Boolean,
        idleOnly: Boolean,
        policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE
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
                policy,
                triggerWork
            )
        }
    }

    /** Result of [listCandidateDocuments]. [visitedFileKeys] is non-null
     *  only when the traversal provably visited the whole tree (scan path,
     *  no cap hit, no listing failure) — the only case where absent seen
     *  rows may be pruned as stale (P1-36). */
    private data class CandidateListing(
        val docs: List<DocumentFile>,
        val visitedFileKeys: Set<String>?
    )

    /**
     * BFS over a watched tree. P1-36 bounds: at most [MAX_VISITED_CHILDREN]
     * children are examined and at most [maxCandidates] files collected, with
     * cancellation checkpoints, so a huge folder cannot make a scan — or the
     * initial folder-add snapshot, which now shares the same visited bound —
     * run forever. When [folderId]/[seenKeys] are given (scan path),
     * already-seen files are skipped during traversal so later passes reach
     * deeper files instead of re-collecting the same head of the tree; a file
     * skipped under different settings is still collected for retry (P1-22).
     */
    private suspend fun listCandidateDocuments(
        rootDoc: DocumentFile,
        folderId: String? = null,
        seenKeys: Set<String> = emptySet(),
        skipFingerprints: Map<String, Set<String>> = emptyMap(),
        settingsFingerprint: String = "",
        maxCandidates: Int = Int.MAX_VALUE
    ): CandidateListing {
        val docs = ArrayList<DocumentFile>()
        val queue = ArrayDeque<DocumentFile>()
        queue.add(rootDoc)
        var visitedChildren = 0
        var traversalComplete = folderId != null
        val visitedFileKeys = HashSet<String>()

        while (queue.isNotEmpty() && docs.size < maxCandidates) {
            currentCoroutineContext().let { if (!it.isActive) throw CancellationException() }
            val dir = queue.removeFirst()
            val children = runCatching { dir.listFiles() }.getOrNull()
            if (children == null) {
                // A failed listing must not look like an empty directory,
                // or seen rows under it would be pruned as "stale".
                traversalComplete = false
                continue
            }
            for (child in children) {
                if (++visitedChildren > MAX_VISITED_CHILDREN) {
                    return CandidateListing(docs, visitedFileKeys = null)
                }
                if (docs.size >= maxCandidates) {
                    traversalComplete = false
                    break
                }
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
                    if (folderId != null) {
                        val key = "$folderId|$uriStr|${child.length().coerceAtLeast(0L)}"
                        visitedFileKeys.add(key)
                        if (key in seenKeys) {
                            val skips = skipFingerprints[key]
                            if (skips.isNullOrEmpty() || settingsFingerprint in skips) continue
                        }
                    }
                    docs.add(child)
                }
            }
        }
        if (docs.size >= maxCandidates) traversalComplete = false
        return CandidateListing(
            docs = docs,
            visitedFileKeys = if (traversalComplete) visitedFileKeys else null
        )
    }

    /** Base seen key with any #fail=/#skip= marker suffix stripped. */
    private fun baseSeenKey(key: String): String {
        val failIdx = key.lastIndexOf(FAIL_MARKER)
        if (failIdx > 0) return key.substring(0, failIdx)
        val skipIdx = key.lastIndexOf(SKIP_MARKER)
        if (skipIdx > 0) return key.substring(0, skipIdx)
        return key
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
        settings: com.yasin.mycompress.ui.contract.CompressSettings,
        pendingConsentUris: MutableList<Uri>? = null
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
                gateway.compressSingleItemHeadless(
                    item = item,
                    options = options,
                    settings = settings,
                    pendingMediaDeleteUris = pendingConsentUris
                )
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

    /** Compact fingerprint of the options that decide whether a file can
     *  shrink; a no-gain skip is only final for the same fingerprint (P1-22). */
    private fun settingsFingerprint(
        options: com.yasin.mycompress.ui.contract.CompressJobOptions
    ): String = listOf(
        options.quality.toString(),
        options.maxResolution.name,
        options.turboModeEnabled.toString(),
        options.convertPngToWebp.toString(),
        (options.targetPhotoSizeKb ?: 0).toString(),
        options.videoPreset.name,
        (options.customVideoBitrateKbps ?: 0).toString(),
        options.videoMaxResolution.name,
        options.preferHevcHardware.toString(),
        options.archiveZstdLevel.toString(),
        options.archiveFormat.name
    ).joinToString("-")

    companion object {
        // A file modified more recently than this may still be written.
        private const val STILL_WRITING_QUIET_MS = 10_000L
        private const val FAIL_MARKER = "#fail="
        private const val SKIP_MARKER = "#skip="
        private const val MAX_FAILED_ATTEMPTS = 3
        private const val MAX_CANDIDATES_PER_FOLDER = 240
        private const val MAX_VISITED_CHILDREN = 50_000
        private const val SEEN_INSERT_CHUNK_SIZE = 500
        private const val SEEN_DELETE_CHUNK_SIZE = 400
        private const val SCHEDULE_PREFS_NAME = "auto_compress_schedule"
        private const val SCHEDULE_CONSTRAINTS_KEY = "constraints" 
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
