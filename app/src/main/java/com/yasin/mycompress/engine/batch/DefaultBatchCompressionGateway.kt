package com.yasin.mycompress.engine.batch

import android.Manifest
import android.app.NotificationChannel
import android.app.RecoverableSecurityException
import android.app.NotificationManager
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.yasin.mycompress.data.db.CompressionHistoryEntity
import com.yasin.mycompress.data.db.MyCompressDao
import com.yasin.mycompress.data.safety.CommitOutcome
import com.yasin.mycompress.data.safety.SafeFileReplacer
import com.yasin.mycompress.data.safety.UriSafetyGuard
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.engine.archive.ArchiveCompressionEngine
import com.yasin.mycompress.engine.archive.PdfCompressResult
import com.yasin.mycompress.engine.archive.PdfCompressor
import com.yasin.mycompress.engine.image.ImageCompressionEngine
import com.yasin.mycompress.engine.video.VideoCompressionEngine
import com.yasin.mycompress.engine.video.VideoEncodeResult
import com.yasin.mycompress.ui.contract.BatchCompressionGateway
import com.yasin.mycompress.ui.contract.BatchProgressSnapshot
import com.yasin.mycompress.ui.contract.BatchRunState
import com.yasin.mycompress.ui.contract.CompressFileItem
import com.yasin.mycompress.ui.contract.CompressJobOptions
import com.yasin.mycompress.ui.contract.CompressSettings
import com.yasin.mycompress.ui.contract.FileJobStatus
import com.yasin.mycompress.ui.contract.MediaKind
import com.yasin.mycompress.ui.contract.OutputCategory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.Collections
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class DefaultBatchCompressionGateway(
    private val context: Context,
    private val imageEngine: ImageCompressionEngine,
    private val videoEngine: VideoCompressionEngine,
    private val archiveEngine: ArchiveCompressionEngine,
    private val safeFileReplacer: SafeFileReplacer,
    private val dao: MyCompressDao
) : BatchCompressionGateway {

    private val engineScope = CoroutineScope(
        SupervisorJob() +
            Dispatchers.Default +
            CrashReporter.coroutineExceptionHandler("BatchEngineScope")
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private val imageWorkerDispatcher = Dispatchers.Default.limitedParallelism(4)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val videoWorkerDispatcher = Dispatchers.Default.limitedParallelism(1)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val archiveWorkerDispatcher = Dispatchers.IO.limitedParallelism(2)

    private val _batchProgress = MutableStateFlow(BatchProgressSnapshot())
    override val batchProgress: Flow<BatchProgressSnapshot> = _batchProgress.asStateFlow()

    // P1-23: replay=1 so a consent surfaced on launch (before the UI
    // collector subscribes) is still delivered to the first collector
    // instead of being dropped. The replay cache is reset when the system
    // consent result comes back, so an answered request is not re-shown.
    private val _deleteConsentRequests = MutableSharedFlow<IntentSender>(
        replay = 1,
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    override val deleteConsentRequests: Flow<IntentSender> = _deleteConsentRequests.asSharedFlow()

    private val isPaused = MutableStateFlow(false)
    private val stateMutex = Mutex()
    // Serializes startBatch so a double-tap cannot launch two batches, and so
    // cancelAndJoin of the previous batch finishes before the next one starts.
    private val startMutex = Mutex()
    @Volatile
    private var activeBatchJob: Job? = null

    /**
     * P1-27: source URIs currently being compressed by any entry point
     * (manual batch or auto-scan). A second attempt on the same file is
     * skipped instead of racing the first one's commit/delete.
     */
    private val inFlightSourceUris: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    /**
     * P1-23: originals whose deletion still needs user consent, retained
     * across batches AND persisted to SharedPreferences, so consent is not
     * lost when notifications are off, the process dies, or the device is on
     * an older Android version. A URI is only ever added here after its
     * verified smaller output has been committed (and the Trash backup made
     * first under that policy), so re-asking later never weakens
     * delete-safety. Entries are removed when the system consent result for
     * them comes back, or when the original no longer exists.
     */
    private val retainedDeleteConsentUris: MutableSet<Uri> =
        Collections.newSetFromMap(ConcurrentHashMap<Uri, Boolean>())

    /** Guards [retainedDeleteConsentUris] persistence + [shownDeleteConsentSets]. */
    private val deleteConsentLock = Any()
    private var deleteConsentLoaded = false

    /**
     * URI sets of consent dialogs already emitted, in emission order. The
     * result callback carries no identity, so results are matched FIFO and
     * only the answered set is cleared — originals that needed consent
     * while a dialog was up are not silently forgotten.
     */
    private val shownDeleteConsentSets = ArrayDeque<Set<Uri>>()

    /** P1-23: every consent notification gets its own ID (see below). */
    private val nextDeleteConsentNotificationId =
        AtomicInteger(NOTIFICATION_ID_DELETE_CONSENT + 1000)

    init {
        // Load persisted consent off the constructing thread; every other
        // entry point also ensures the load under the same lock, so a scan
        // racing this load cannot overwrite the persisted set.
        engineScope.launch(Dispatchers.IO) {
            synchronized(deleteConsentLock) { ensureDeleteConsentLoadedLocked() }
        }
    }

    private fun ensureDeleteConsentLoadedLocked() {
        if (deleteConsentLoaded) return
        deleteConsentLoaded = true
        val persisted = runCatching {
            context.getSharedPreferences(DELETE_CONSENT_PREFS_NAME, Context.MODE_PRIVATE)
                .getStringSet(DELETE_CONSENT_PREFS_KEY, emptySet())
        }.getOrNull().orEmpty()
        for (uriString in persisted) {
            runCatching { Uri.parse(uriString) }.getOrNull()
                ?.let { retainedDeleteConsentUris.add(it) }
        }
    }

    /** Caller must hold [deleteConsentLock]. commit(): consent must survive
     *  an immediate process death, apply() might not. */
    private fun writePersistedDeleteConsentLocked() {
        val written = runCatching {
            context.getSharedPreferences(DELETE_CONSENT_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putStringSet(
                    DELETE_CONSENT_PREFS_KEY,
                    retainedDeleteConsentUris.map { it.toString() }.toSet()
                )
                .commit()
        }.getOrDefault(false)
        if (!written) {
            CrashReporter.recordNonFatal(
                "persistDeleteConsent",
                IllegalStateException("SharedPreferences commit failed")
            )
        }
    }

    private fun persistDeleteConsentUris(uris: Collection<Uri>) {
        if (uris.isEmpty()) return
        synchronized(deleteConsentLock) {
            ensureDeleteConsentLoadedLocked()
            retainedDeleteConsentUris.addAll(uris)
            // Bound the persisted set; consent for the oldest originals is
            // dropped rather than growing preferences without limit.
            while (retainedDeleteConsentUris.size > MAX_PERSISTED_DELETE_CONSENT_URIS) {
                val iterator = retainedDeleteConsentUris.iterator()
                if (!iterator.hasNext()) break
                iterator.next()
                iterator.remove()
            }
            writePersistedDeleteConsentLocked()
        }
    }

    private fun removeDeleteConsentUris(uris: Collection<Uri>) {
        if (uris.isEmpty()) return
        synchronized(deleteConsentLock) {
            ensureDeleteConsentLoadedLocked()
            if (retainedDeleteConsentUris.removeAll(uris.toSet())) {
                writePersistedDeleteConsentLocked()
            }
        }
    }

    private fun retainedDeleteConsentSnapshot(): List<Uri> =
        synchronized(deleteConsentLock) {
            ensureDeleteConsentLoadedLocked()
            retainedDeleteConsentUris.toList()
        }

    /**
     * Drops persisted consent for originals that no longer exist (deleted
     * via the notification's dialog, by the user, or by another app), so a
     * later launch does not ask to delete files that are already gone.
     * Returns the still-existing retained URIs. Any query failure counts as
     * "still exists" — keeping consent is the safe side.
     */
    private fun pruneGoneDeleteConsentUris(): List<Uri> {
        val snapshot = retainedDeleteConsentSnapshot()
        if (snapshot.isEmpty()) return snapshot
        val gone = snapshot.filter { uri ->
            val cursor = runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )
            }.getOrNull() ?: return@filter false
            cursor.use { !it.moveToFirst() }
        }
        if (gone.isNotEmpty()) removeDeleteConsentUris(gone)
        return snapshot - gone.toSet()
    }

    private fun emitDeleteConsentRequest(sender: IntentSender, uris: Collection<Uri>) {
        synchronized(deleteConsentLock) {
            shownDeleteConsentSets.addLast(uris.toSet())
        }
        _deleteConsentRequests.tryEmit(sender)
    }

    // NOTE: there is deliberately no global "batch cancelled" flag. A flag set
    // by cancelBatch() was only reset at manual-batch start, so every later
    // auto-compress document/PDF threw CancellationException forever.
    // Cancellation is scoped to the coroutine Job instead (see
    // compressArchiveItem): cancelling a batch cancels only that batch's job,
    // and headless/auto single-item work starts with a fresh, active job.

    @OptIn(ExperimentalCoroutinesApi::class)
    private val inspectWorkerDispatcher = Dispatchers.IO.limitedParallelism(6)

    override suspend fun inspectFiles(uris: List<Uri>): List<CompressFileItem> =
        withContext(Dispatchers.IO) {
            CrashReporter.updateAction("inspect_files", "count=${uris.size}", 0L)
            try {
                if (uris.isEmpty()) return@withContext emptyList()
                val rawEntries: List<RawInspectedEntry> = if (uris.size >= 6) {
                    coroutineScope {
                        uris.map { uri ->
                            async(inspectWorkerDispatcher) {
                                runCatching {
                                    if (!UriSafetyGuard.isSafeUserSelectedUri(context, uri)) {
                                        null
                                    } else {
                                        queryRawUriMetadata(uri, parentTreeUri = null)
                                    }
                                }.onFailure { err ->
                                    if (err is CancellationException) throw err
                                    CrashReporter.recordNonFatal("inspectSingleUri", err)
                                }.getOrNull()
                            }
                        }.awaitAll().filterNotNull()
                    }
                } else {
                    val list = ArrayList<RawInspectedEntry>(uris.size)
                    for (uri in uris) {
                        runCatching {
                            if (!UriSafetyGuard.isSafeUserSelectedUri(context, uri)) return@runCatching
                            val entry = queryRawUriMetadata(uri, parentTreeUri = null)
                            if (entry != null) list.add(entry)
                        }.onFailure { err ->
                            if (err is CancellationException) throw err
                            CrashReporter.recordNonFatal("inspectSingleUri", err)
                        }
                    }
                    list
                }
                materializeInspectedItemsWithLazyCollisionFingerprints(rawEntries)
            } finally {
                CrashReporter.updateAction("idle")
            }
        }

    /**
     * Iterative BFS traversal of a user-picked SAF directory tree.
     * Supports unlimited file counts, detects duplicates via lazy size-collision fingerprinting,
     * allows 4K+ videos, and skips Compressed output folders.
     */
    override suspend fun inspectFolder(treeUri: Uri): List<CompressFileItem> =
        withContext(Dispatchers.IO) {
            CrashReporter.updateAction("inspect_folder", treeUri.authority ?: "saf", 0L)
            try {
                if (!UriSafetyGuard.isSafeUserSelectedUri(context, treeUri)) {
                    return@withContext emptyList()
                }
                val rootDoc = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
                    ?: return@withContext emptyList()
                val rawEntries = ArrayList<RawInspectedEntry>()
                val queue = ArrayDeque<Pair<DocumentFile, Uri>>()
                queue.add(rootDoc to rootDoc.uri)

                while (queue.isNotEmpty()) {
                    currentCoroutineContext().ensureActive()
                    val (dir, dirUri) = queue.removeFirst()
                    val children = runCatching { dir.listFiles() }.getOrDefault(emptyArray())
                    for (child in children) {
                        val childName = child.name ?: continue
                        if (childName.startsWith(".")) continue
                        val childUriStr = child.uri.toString()
                        if (UriSafetyGuard.isInsideCompressedOutputFolder(childUriStr)) continue

                        if (child.isDirectory) {
                            if ((childName.equals(SafeFileReplacer.ROOT_FOLDER_NAME, ignoreCase = true) ||
                                    childName.equals(SafeFileReplacer.LEGACY_ROOT_FOLDER_NAME, ignoreCase = true)) &&
                                hasMyCompressCategorySubdir(child)
                            ) {
                                continue
                            }
                            queue.addLast(child to child.uri)
                        } else if (child.isFile) {
                            runCatching {
                                val mime = child.type ?: guessMimeFromName(childName)
                                val size = child.length().coerceAtLeast(0L)
                                rawEntries.add(
                                    RawInspectedEntry(
                                        uri = child.uri,
                                        parentTreeUri = dirUri,
                                        displayName = childName,
                                        mimeType = mime,
                                        sizeBytes = size
                                    )
                                )
                            }.onFailure { err ->
                                if (err is CancellationException) throw err
                                CrashReporter.recordNonFatal("inspectFolderChild", err)
                            }
                        }
                    }
                }
                materializeInspectedItemsWithLazyCollisionFingerprints(rawEntries)
            } finally {
                CrashReporter.updateAction("idle")
            }
        }

    override suspend fun startBatch(
        items: List<CompressFileItem>,
        options: CompressJobOptions,
        settings: CompressSettings
    ) = startMutex.withLock {
        startBatchLocked(items, options, settings)
    }

    private suspend fun startBatchLocked(
        items: List<CompressFileItem>,
        options: CompressJobOptions,
        settings: CompressSettings
    ) {
        // P1-30: a second Start while a batch is running (double-tap) is
        // ignored instead of cancelling and restarting the same work.
        val existing = activeBatchJob
        if (existing != null && existing.isActive && !existing.isCancelled) return
        // Join the previous batch before starting a new one: cancel() alone
        // let the old job keep running (and commit/delete files) alongside
        // the new batch.
        existing?.cancelAndJoin()
        activeBatchJob = null
        com.yasin.mycompress.service.CompressForegroundService.start(context)
        isPaused.value = false

        val workingMap = ConcurrentHashMap<String, CompressFileItem>(items.size)
        val seenSourceUris = HashSet<String>()
        val orderedIds = items.map { item ->
            val sameFileAgain = !seenSourceUris.add(item.uriString)
            val skipAsDuplicate = options.skipDuplicates && item.isDuplicate
            val isCompressibleKind = item.kind == MediaKind.IMAGE ||
                item.kind == MediaKind.VIDEO ||
                item.kind == MediaKind.ARCHIVE_CANDIDATE

            val initial = when {
                sameFileAgain -> item.copy(
                    status = FileJobStatus.SKIPPED,
                    statusNote = "Same file already in this batch — skipped",
                    progressPercent = 0
                )
                skipAsDuplicate -> item.copy(
                    status = FileJobStatus.SKIPPED,
                    statusNote = "Duplicate of ${item.duplicateOfName} — skipped",
                    progressPercent = 0
                )
                isCompressibleKind -> item.copy(
                    status = FileJobStatus.QUEUED,
                    statusNote = item.resolutionLabel,
                    compressedSizeBytes = null,
                    outputUriString = null,
                    progressPercent = 0
                )
                else -> item.copy(progressPercent = 0)
            }
            workingMap[item.id] = initial
            item.id
        }

        val actionableItems = orderedIds.mapNotNull { workingMap[it] }.filter {
            it.status == FileJobStatus.QUEUED
        }
        val totalActionable = actionableItems.size
        val completedCounter = AtomicInteger(0)
        val savedBytesCounter = AtomicLong(0L)
        val lastEmitMillis = AtomicLong(0L)
        val pendingMediaDeleteUris = Collections.synchronizedList(mutableListOf<Uri>())

        suspend fun publishSnapshot(runState: BatchRunState, force: Boolean) {
            val now = System.currentTimeMillis()
            val prev = lastEmitMillis.get()
            if (!force && now - prev < UI_THROTTLE_MS) return
            if (!force && !lastEmitMillis.compareAndSet(prev, now)) return
            if (force) lastEmitMillis.set(now)

            stateMutex.withLock {
                val snapshotList = orderedIds.mapNotNull { workingMap[it] }
                _batchProgress.value = BatchProgressSnapshot(
                    runState = runState,
                    files = snapshotList,
                    completedCount = completedCounter.get(),
                    totalActionableCount = totalActionable,
                    batchSavedBytes = savedBytesCounter.get()
                )
            }
        }

        publishSnapshot(BatchRunState.RUNNING, force = true)

        activeBatchJob = engineScope.launch {
            try {
                coroutineScope {
                    actionableItems.map { item ->
                        val dispatcher = when (item.kind) {
                            MediaKind.IMAGE -> imageWorkerDispatcher
                            MediaKind.VIDEO -> videoWorkerDispatcher
                            else -> archiveWorkerDispatcher
                        }
                        async(dispatcher) {
                            awaitIfPaused()
                            ensureActive()

                            workingMap[item.id] = item.copy(
                                status = FileJobStatus.RUNNING,
                                statusNote = runningLabelFor(item, options),
                                progressPercent = 4
                            )
                            publishSnapshot(currentActiveState(), force = false)

                            val updated = compressSingleItemHeadless(
                                item = item,
                                options = options,
                                settings = settings,
                                pendingMediaDeleteUris = pendingMediaDeleteUris,
                                respectPause = true,
                                onVideoProgress = { pct ->
                                    val clamped = pct.coerceIn(1, 99)
                                    // P1-28: atomic per-key update — a late
                                    // progress tick can no longer read RUNNING,
                                    // then overwrite the DONE written meanwhile.
                                    var changed = false
                                    workingMap.compute(item.id) { _, cur ->
                                        if (cur != null &&
                                            cur.status == FileJobStatus.RUNNING &&
                                            clamped > cur.progressPercent
                                        ) {
                                            changed = true
                                            cur.copy(
                                                progressPercent = clamped,
                                                statusNote = runningLabelFor(item, options)
                                            )
                                        } else {
                                            cur
                                        }
                                    }
                                    if (changed) {
                                        engineScope.launch {
                                            publishSnapshot(currentActiveState(), force = false)
                                        }
                                    }
                                }
                            )
                            workingMap[item.id] = updated
                            if (updated.status == FileJobStatus.DONE) {
                                savedBytesCounter.addAndGet(updated.savedBytes)
                            }
                            completedCounter.incrementAndGet()
                            publishSnapshot(currentActiveState(), force = false)
                        }
                    }.awaitAll()
                }

                CrashReporter.updateAction("idle")
                publishSnapshot(BatchRunState.COMPLETED, force = true)
                com.yasin.mycompress.service.CompressForegroundService.stop(context)

                if (pendingMediaDeleteUris.isNotEmpty()) {
                    // Ask for every retained original (this batch's plus any
                    // persisted from earlier runs) in one dialog. The URIs
                    // stay persisted until the result comes back, so a
                    // dropped dialog/process death no longer loses them
                    // (P1-23); they are re-surfaced on the next launch.
                    val consentUris = pruneGoneDeleteConsentUris()
                    safeFileReplacer.buildMediaStoreDeleteConsentSender(consentUris)
                        ?.let { sender -> emitDeleteConsentRequest(sender, consentUris) }
                }

                if (settings.notificationsEnabled && completedCounter.get() > 0) {
                    postQuietCompletionNotification(
                        title = "Compression complete",
                        completedCount = completedCounter.get(),
                        savedBytes = savedBytesCounter.get(),
                        notificationId = NOTIFICATION_ID_BATCH
                    )
                }
            } catch (cancelled: CancellationException) {
                CrashReporter.updateAction("idle")
                safeFileReplacer.cleanupAllStagingFiles()
                for (id in orderedIds) {
                    val cur = workingMap[id] ?: continue
                    if (cur.status == FileJobStatus.RUNNING || cur.status == FileJobStatus.QUEUED) {
                        workingMap[id] = cur.copy(
                            status = FileJobStatus.SKIPPED,
                            statusNote = "Cancelled · Original kept",
                            progressPercent = 0
                        )
                    }
                }
                publishSnapshot(BatchRunState.CANCELLED, force = true)
                com.yasin.mycompress.service.CompressForegroundService.stop(context)
                throw cancelled
            } catch (unexpected: Throwable) {
                CrashReporter.recordNonFatal("BatchLaunch", unexpected)
                CrashReporter.updateAction("idle")
                safeFileReplacer.cleanupAllStagingFiles()
                for (id in orderedIds) {
                    val cur = workingMap[id] ?: continue
                    if (cur.status == FileJobStatus.RUNNING || cur.status == FileJobStatus.QUEUED) {
                        workingMap[id] = cur.copy(
                            status = FileJobStatus.FAILED,
                            statusNote = "Interrupted · Original kept",
                            progressPercent = 0
                        )
                    }
                }
                publishSnapshot(BatchRunState.COMPLETED, force = true)
                com.yasin.mycompress.service.CompressForegroundService.stop(context)
            }
        }
    }

    /**
     * Shared crash-proof single-file compression pipeline used by both interactive batches
     * and WorkManager Target-Folder Auto-Compress.
     */
    suspend fun compressSingleItemHeadless(
        item: CompressFileItem,
        options: CompressJobOptions,
        settings: CompressSettings,
        pendingMediaDeleteUris: MutableList<Uri>? = null,
        onVideoProgress: ((Int) -> Unit)? = null,
        respectPause: Boolean = false
    ): CompressFileItem {
        // No shared cancel state to reset here: this entry (manual batch item
        // or headless auto-compress) is governed only by its own coroutine
        // job, so a previously cancelled batch cannot poison it.
        currentCoroutineContext().ensureActive()
        // P1-27: never compress the same source from two entry points at once
        // (e.g. manual batch + auto-scan overlapping on one file).
        if (!inFlightSourceUris.add(item.uriString)) {
            return item.copy(
                status = FileJobStatus.SKIPPED,
                statusNote = "Already being compressed · Original kept",
                progressPercent = 0
            )
        }
        try {
            return compressSingleItemGuarded(
                item, options, settings, pendingMediaDeleteUris, onVideoProgress, respectPause
            )
        } finally {
            inFlightSourceUris.remove(item.uriString)
        }
    }

    private suspend fun compressSingleItemGuarded(
        item: CompressFileItem,
        options: CompressJobOptions,
        settings: CompressSettings,
        pendingMediaDeleteUris: MutableList<Uri>?,
        onVideoProgress: ((Int) -> Unit)?,
        respectPause: Boolean
    ): CompressFileItem {
        // P1-37: manual-batch pause gates the item start here too (auto-scan
        // passes respectPause=false and is never blocked by a batch pause).
        if (respectPause) awaitIfPaused()
        currentCoroutineContext().ensureActive()
        CrashReporter.updateAction(
            action = "compress_${item.kind.name.lowercase(Locale.US)}",
            fileType = item.mimeType,
            fileSizeBytes = item.originalSizeBytes
        )
        return try {
            val sourceUri = Uri.parse(item.uriString)
            val parentTreeUri = item.parentTreeUriString?.let { Uri.parse(it) }
            val outputBaseTreeUri = settings.outputBaseTreeUri?.let { Uri.parse(it) }

            when (item.kind) {
                MediaKind.IMAGE -> compressImageItem(
                    item = item,
                    sourceUri = sourceUri,
                    parentTreeUri = parentTreeUri,
                    outputBaseTreeUri = outputBaseTreeUri,
                    options = options,
                    settings = settings,
                    pendingMediaDeleteUris = pendingMediaDeleteUris,
                    onItemProgress = onVideoProgress,
                    respectPause = respectPause
                )
                MediaKind.VIDEO -> compressVideoItem(
                    item = item,
                    sourceUri = sourceUri,
                    parentTreeUri = parentTreeUri,
                    outputBaseTreeUri = outputBaseTreeUri,
                    options = options,
                    settings = settings,
                    pendingMediaDeleteUris = pendingMediaDeleteUris,
                    onVideoProgress = onVideoProgress,
                    respectPause = respectPause
                )
                MediaKind.ARCHIVE_CANDIDATE -> compressArchiveItem(
                    item = item,
                    sourceUri = sourceUri,
                    parentTreeUri = parentTreeUri,
                    outputBaseTreeUri = outputBaseTreeUri,
                    options = options,
                    settings = settings,
                    pendingMediaDeleteUris = pendingMediaDeleteUris,
                    onItemProgress = onVideoProgress,
                    respectPause = respectPause
                )
                MediaKind.ALREADY_COMPRESSED -> item.copy(
                    status = FileJobStatus.SKIPPED,
                    statusNote = "Already compressed",
                    progressPercent = 0
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            CrashReporter.recordNonFatal("compressSingleItem(${item.kind})", t)
            item.copy(
                status = FileJobStatus.FAILED,
                statusNote = "Failed (${t.javaClass.simpleName}) · Original kept",
                progressPercent = 0
            )
        }
    }

    fun inspectDocumentForAutoCompress(
        fileDoc: DocumentFile,
        parentTreeUri: Uri
    ): CompressFileItem? {
        val name = fileDoc.name ?: return null
        if (name.startsWith(".")) return null
        if (!fileDoc.isFile) return null
        val mime = fileDoc.type ?: guessMimeFromName(name)
        val size = fileDoc.length().coerceAtLeast(0L)
        if (size <= 0L) return null
        return buildInspectedItem(
            uri = fileDoc.uri,
            parentTreeUri = parentTreeUri,
            displayName = name,
            mimeType = mime,
            sizeBytes = size,
            seenFingerprints = null
        )
    }

    fun postQuietCompletionNotification(
        title: String,
        completedCount: Int,
        savedBytes: Long,
        notificationId: Int
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "My Compressor Quiet Updates",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
            val savedMb = String.format(Locale.US, "%.1f MB", savedBytes / (1024.0 * 1024.0))
            val notification = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title)
                .setContentText("$completedCount files · Saved $savedMb")
                .setSilent(true)
                .setAutoCancel(true)
                .build()
            nm.notify(notificationId, notification)
        }
    }

    override suspend fun pauseBatch() {
        isPaused.value = true
        stateMutex.withLock {
            if (_batchProgress.value.runState == BatchRunState.RUNNING) {
                _batchProgress.value = _batchProgress.value.copy(runState = BatchRunState.PAUSED)
            }
        }
    }

    override suspend fun resumeBatch() {
        isPaused.value = false
        stateMutex.withLock {
            if (_batchProgress.value.runState == BatchRunState.PAUSED) {
                _batchProgress.value = _batchProgress.value.copy(runState = BatchRunState.RUNNING)
            }
        }
    }

    override suspend fun cancelBatch() {
        isPaused.value = false
        // Join, don't just cancel-and-forget: nulling the job while it was
        // still unwinding let a following startBatch run alongside it, and
        // the foreground service was never stopped on this path.
        val job = activeBatchJob
        job?.cancelAndJoin()
        // Only clear/stop if a newer batch has not already taken over.
        if (activeBatchJob === job) {
            activeBatchJob = null
            com.yasin.mycompress.service.CompressForegroundService.stop(context)
        }
        safeFileReplacer.cleanupAllStagingFiles()
    }

    override suspend fun clearBatch() {
        cancelBatch()
        stateMutex.withLock {
            _batchProgress.value = BatchProgressSnapshot()
        }
    }

    override suspend fun onSystemDeleteConsentResult(granted: Boolean) {
        // Android 11+ MediaStore.createDeleteRequest automatically deletes
        // approved URIs on grant. Either way the answered request is
        // settled: granted = deleted by the system, denied = user chose to
        // keep them. Only the answered set is cleared (P1-23): originals
        // that needed consent while the dialog was up stay persisted and are
        // surfaced next instead of being silently forgotten.
        val (answered, moreDialogsQueued) = synchronized(deleteConsentLock) {
            ensureDeleteConsentLoadedLocked()
            val set = if (shownDeleteConsentSets.isEmpty()) {
                null
            } else {
                shownDeleteConsentSets.removeFirst()
            }
            set to shownDeleteConsentSets.isNotEmpty()
        }
        withContext(Dispatchers.IO) {
            if (answered != null) {
                removeDeleteConsentUris(answered)
            } else {
                // Result with no tracked dialog (legacy path): settle all.
                removeDeleteConsentUris(retainedDeleteConsentSnapshot())
            }
        }
        // An answered request must not replay to the next collector.
        _deleteConsentRequests.resetReplayCache()
        if (!moreDialogsQueued) {
            surfacePendingDeleteConsent()
        }
    }

    /**
     * P1-23: re-surface persisted delete consent on app launch, through the
     * existing [deleteConsentRequests] flow. Covers notifications being
     * off, the notification being dismissed, process death, and Android 10
     * (where the one-shot RecoverableSecurityException sender cannot be
     * persisted, so the delete is re-attempted to obtain a fresh sender —
     * it either succeeds with existing permission or throws the consent
     * exception again; the verified smaller output and any Trash backup
     * were already committed before the URI was persisted).
     */
    override suspend fun surfacePendingDeleteConsent() {
        withContext(Dispatchers.IO) {
            try {
                val consentUris = pruneGoneDeleteConsentUris()
                if (consentUris.isEmpty()) return@withContext
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val sender =
                        safeFileReplacer.buildMediaStoreDeleteConsentSender(consentUris)
                    if (sender != null) {
                        emitDeleteConsentRequest(sender, consentUris)
                    }
                    // No sender (unresolvable URIs): keep them persisted and
                    // retry on a later launch rather than dropping consent.
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    for (uri in consentUris) {
                        try {
                            if (context.contentResolver.delete(uri, null, null) > 0) {
                                removeDeleteConsentUris(listOf(uri))
                            }
                        } catch (recoverable: RecoverableSecurityException) {
                            emitDeleteConsentRequest(
                                recoverable.userAction.actionIntent.intentSender,
                                listOf(uri)
                            )
                            // Remaining URIs surface after this result.
                            return@withContext
                        } catch (err: Exception) {
                            CrashReporter.recordNonFatal("surfaceDeleteConsent", err)
                        }
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (err: Throwable) {
                CrashReporter.recordNonFatal("surfacePendingDeleteConsent", err)
            }
        }
    }

    /**
     * P1-23: delete-consent prompt for background (auto-scan) work, where no
     * UI collector exists for [deleteConsentRequests]. Tapping the
     * notification opens the system delete dialog directly. The URIs are
     * persisted FIRST, so consent survives notifications being off, the
     * notification being dismissed, or process death, and is re-surfaced on
     * the next app launch. Each notification gets a unique ID so a later
     * scan's prompt cannot overwrite an earlier unanswered one.
     */
    fun postDeleteConsentNotification(uris: Collection<Uri>) {
        if (uris.isEmpty()) return
        persistDeleteConsentUris(uris)
        val consentUris = pruneGoneDeleteConsentUris()
        if (consentUris.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val consentIntent =
            safeFileReplacer.buildMediaStoreDeleteConsentPendingIntent(consentUris)
                ?: return
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "My Compressor Quiet Updates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { setShowBadge(false) }
            nm.createNotificationChannel(channel)
            val notification = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("Approval needed to delete originals")
                .setContentText(
                    "Tap to approve deleting ${consentUris.size} original file(s) after auto-compress"
                )
                .setContentIntent(consentIntent)
                .setAutoCancel(true)
                .build()
            nm.notify(nextDeleteConsentNotificationId.incrementAndGet(), notification)
        }.onFailure { err -> CrashReporter.recordNonFatal("postDeleteConsentNotification", err) }
    }

    private suspend fun awaitIfPaused() {
        if (isPaused.value) {
            isPaused.first { !it }
        }
    }

    /** Blocking pause wait for engine chunk/progress callbacks (P1-37). */
    private fun waitWhilePausedBlocking(job: Job?) {
        while (isPaused.value && job?.isActive != false) {
            try {
                Thread.sleep(50L)
            } catch (_: InterruptedException) {
                throw CancellationException("Interrupted while paused")
            }
        }
    }

    private fun currentActiveState(): BatchRunState =
        if (isPaused.value) BatchRunState.PAUSED else BatchRunState.RUNNING

    private fun runningLabelFor(item: CompressFileItem, options: CompressJobOptions): String =
        when (item.kind) {
            MediaKind.IMAGE -> if (options.turboModeEnabled) "Turbo JPEG/WebP" else "MozJPEG / WebP"
            MediaKind.VIDEO -> if (options.preferHevcHardware) "HW H.265" else "HW H.264"
            else -> "Lossless ${options.archiveFormat.extension}"
        }

    private suspend fun compressImageItem(
        item: CompressFileItem,
        sourceUri: Uri,
        parentTreeUri: Uri?,
        outputBaseTreeUri: Uri?,
        options: CompressJobOptions,
        settings: CompressSettings,
        pendingMediaDeleteUris: MutableList<Uri>?,
        onItemProgress: ((Int) -> Unit)?,
        respectPause: Boolean
    ): CompressFileItem {
        val plan = imageEngine.buildEncodePlan(item.name, item.mimeType, options)
        val tempFile = safeFileReplacer.createStagingTempFile(plan.tempSuffix)
        // P1-37: the image engine reports progress inline on its encode
        // thread, so holding the callback while paused holds the encode at
        // its next checkpoint. (Video progress runs on the Transformer's
        // thread and must never be blocked this way.)
        val itemJob = currentCoroutineContext()[Job]
        val engineProgress: ((Int) -> Unit)? = if (respectPause && onItemProgress != null) {
            { pct -> waitWhilePausedBlocking(itemJob); onItemProgress(pct) }
        } else {
            onItemProgress
        }
        return try {
            val encodeResult = try {
                imageEngine.compressToTempFile(
                    sourceUri = sourceUri,
                    plan = plan,
                    options = options,
                    tempOutputFile = tempFile,
                    onProgressPercent = engineProgress
                )
            } catch (c: CancellationException) {
                throw c
            } catch (err: Throwable) {
                CrashReporter.recordNonFatal("ImageEncode", err)
                tempFile.delete()
                return item.copy(
                    status = FileJobStatus.FAILED,
                    statusNote = "Unreadable photo · Original kept",
                    progressPercent = 0
                )
            }

            onItemProgress?.invoke(96)
            // A cancelled/timed-out job must not commit (and delete the
            // original) after its caller has already reported failure.
            currentCoroutineContext().ensureActive()
            if (respectPause) awaitIfPaused()
            val outcome = safeFileReplacer.verifyAndCommit(
                sourceUri = sourceUri,
                parentTreeUri = parentTreeUri,
                originalName = item.name,
                sourceMimeType = item.mimeType,
                originalSizeBytes = item.originalSizeBytes,
                targetDisplayName = plan.targetDisplayName,
                targetMimeType = plan.targetMimeType,
                outputCategory = OutputCategory.PHOTOS,
                outputBaseTreeUri = outputBaseTreeUri,
                tempFile = tempFile,
                requireSmallerThanOriginal = true,
                originalsPolicy = settings.originalsPolicy,
                verifyTempOutput = { candidate -> imageEngine.verifyEncodedImage(candidate) }
            )

            mapOutcomeToItem(
                item = item,
                outcome = outcome,
                targetMimeType = plan.targetMimeType,
                engineLabel = encodeResult.engineLabel,
                resolutionNote = "${encodeResult.width}×${encodeResult.height}",
                pendingMediaDeleteUris = pendingMediaDeleteUris
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private suspend fun compressVideoItem(
        item: CompressFileItem,
        sourceUri: Uri,
        parentTreeUri: Uri?,
        outputBaseTreeUri: Uri?,
        options: CompressJobOptions,
        settings: CompressSettings,
        pendingMediaDeleteUris: MutableList<Uri>?,
        onVideoProgress: ((Int) -> Unit)?,
        respectPause: Boolean
    ): CompressFileItem {
        val targetName = videoEngine.normalizeOutputFileName(item.name)
        val tempFile = safeFileReplacer.createStagingTempFile(".mp4")
        return try {
            val encodeResult = try {
                encodeVideoRespectingPause(
                    item = item,
                    sourceUri = sourceUri,
                    options = options,
                    tempFile = tempFile,
                    onVideoProgress = onVideoProgress,
                    respectPause = respectPause
                )
            } catch (c: CancellationException) {
                throw c
            } catch (err: Throwable) {
                CrashReporter.recordNonFatal("VideoEncode", err)
                tempFile.delete()
                return item.copy(
                    status = FileJobStatus.FAILED,
                    statusNote = "Video transcode failed · Original kept",
                    progressPercent = 0
                )
            }

            onVideoProgress?.invoke(96)
            currentCoroutineContext().ensureActive()
            if (respectPause) awaitIfPaused()
            val outcome = safeFileReplacer.verifyAndCommit(
                sourceUri = sourceUri,
                parentTreeUri = parentTreeUri,
                originalName = item.name,
                sourceMimeType = item.mimeType,
                originalSizeBytes = item.originalSizeBytes,
                targetDisplayName = targetName,
                targetMimeType = "video/mp4",
                outputCategory = OutputCategory.VIDEOS,
                outputBaseTreeUri = outputBaseTreeUri,
                tempFile = tempFile,
                requireSmallerThanOriginal = true,
                originalsPolicy = settings.originalsPolicy,
                verifyTempOutput = { candidate ->
                    videoEngine.verifyEncodedVideo(candidate, encodeResult.durationMillis)
                }
            )

            mapOutcomeToItem(
                item = item,
                outcome = outcome,
                targetMimeType = "video/mp4",
                engineLabel = encodeResult.engineLabel,
                resolutionNote = "${encodeResult.width}×${encodeResult.height}",
                pendingMediaDeleteUris = pendingMediaDeleteUris
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    /**
     * P1-37: Media3 Transformer has no pause API, so a manual-batch pause
     * mid-encode cancels the Transformer (via the encode job's cancellation
     * handler, which also deletes the partial temp file) and the encode is
     * restarted from scratch on resume. The original is never touched until
     * a complete encode commits, so restart is delete-safe; the cost is the
     * already-encoded portion. Auto-scan (respectPause=false) and batch
     * cancel/watchdog timeout propagate as CancellationException unchanged.
     */
    private suspend fun encodeVideoRespectingPause(
        item: CompressFileItem,
        sourceUri: Uri,
        options: CompressJobOptions,
        tempFile: File,
        onVideoProgress: ((Int) -> Unit)?,
        respectPause: Boolean
    ): VideoEncodeResult {
        while (true) {
            if (respectPause) awaitIfPaused()
            currentCoroutineContext().ensureActive()
            // Set only by the pause watcher, so a pause-then-quick-resume
            // (isPaused already false again when the cancellation lands)
            // still restarts instead of looking like a batch cancel.
            val cancelledForPause = java.util.concurrent.atomic.AtomicBoolean(false)
            try {
                return supervisorScope {
                    val encodeJob = async {
                        videoEngine.compressToTempFile(
                            sourceUri = sourceUri,
                            sourceSizeBytes = item.originalSizeBytes,
                            options = options,
                            tempOutputFile = tempFile,
                            onProgressPercent = onVideoProgress
                        )
                    }
                    val pauseWatcher = if (respectPause) {
                        launch {
                            isPaused.first { it }
                            // Debounce a pause/resume double-tap so a
                            // momentary pause does not throw away the encode.
                            delay(PAUSE_DEBOUNCE_MS)
                            if (isPaused.value) {
                                cancelledForPause.set(true)
                                encodeJob.cancel()
                            }
                        }
                    } else {
                        null
                    }
                    try {
                        encodeJob.await()
                    } finally {
                        pauseWatcher?.cancel()
                    }
                }
            } catch (cancelled: CancellationException) {
                // Only a pause-cancelled manual batch restarts the encode.
                // Batch cancel/watchdog/caller cancellation must propagate.
                if (!cancelledForPause.get() ||
                    !currentCoroutineContext().isActive
                ) {
                    throw cancelled
                }
                // Partial output was deleted by the Transformer's
                // cancellation handler; make sure no stale temp remains
                // before the restart writes the same path. (That handler's
                // delete is posted to the main looper ahead of any restart
                // work, so it cannot delete the restarted encode.)
                runCatching { tempFile.delete() }
            }
        }
    }

    private suspend fun compressArchiveItem(
        item: CompressFileItem,
        sourceUri: Uri,
        parentTreeUri: Uri?,
        outputBaseTreeUri: Uri?,
        options: CompressJobOptions,
        settings: CompressSettings,
        pendingMediaDeleteUris: MutableList<Uri>?,
        onItemProgress: ((Int) -> Unit)?,
        respectPause: Boolean
    ): CompressFileItem {
        val plan = archiveEngine.buildSingleFilePlan(item.name, options.archiveFormat)
        // Respect the user's Document Quality slider exactly. Forcing level 19
        // here made documents spin for a long time and silently ignored both
        // the slider and the auto-compress level cap.
        val docExt = item.name.substringAfterLast('.', "").lowercase(java.util.Locale.US)
        val effectiveZstdLevel = options.archiveZstdLevel.coerceIn(1, 19)
        val isPdf = docExt == "pdf"
        val tempFile = safeFileReplacer.createStagingTempFile(
            if (isPdf) ".pdf" else plan.tempSuffix
        )
        // Scope cancellation to THIS item's job: batch cancel, auto-compress
        // watchdog timeout, and caller cancellation all cancel this job,
        // while a previously cancelled batch cannot affect a later auto run
        // (the old global flag + stale activeBatchJob check did exactly that).
        val itemJob = currentCoroutineContext()[Job]
        fun throwIfItemCancelled() {
            if (itemJob?.isActive == false) {
                throw CancellationException("Compression cancelled")
            }
        }
        // Exact source page count so PDF verification can require a match
        // (rasterized output must never silently lose pages).
        val sourcePdfPageCount = if (isPdf) {
            PdfCompressor.probePageCount(context, sourceUri)
        } else {
            -1
        }
        return try {
            val engineLabel = try {
                if (isPdf) {
                    val pdfResult = PdfCompressor.compressPdfToTempFile(
                        context = context,
                        sourceUri = sourceUri,
                        tempOutputFile = tempFile,
                        jpegQuality = settings.effectiveQuality.coerceIn(55, 85),
                        onProgressPercent = onItemProgress,
                        onChunkCheck = {
                            throwIfItemCancelled()
                            if (respectPause) waitWhilePausedBlocking(itemJob)
                            throwIfItemCancelled()
                        }
                    )
                    when (pdfResult) {
                        PdfCompressResult.SUCCESS -> "PDF Recompress"
                        // Clear, specific note instead of a generic
                        // archive failure; original is untouched.
                        PdfCompressResult.PASSWORD_PROTECTED -> return item.copy(
                            status = FileJobStatus.FAILED,
                            statusNote = "Password-protected PDF · Original kept",
                            progressPercent = 0
                        )
                        PdfCompressResult.FAILED -> error("PDF render failed")
                    }
                } else archiveEngine.compressSingleToTempFile(
                    sourceUri = sourceUri,
                    originalName = item.name,
                    expectedSourceSize = item.originalSizeBytes,
                    zstdLevel = effectiveZstdLevel,
                    format = options.archiveFormat,
                    tempOutputFile = tempFile,
                    onChunkCheck = {
                        throwIfItemCancelled()
                        // Only a manual batch pauses here; an auto-scan item
                        // must not freeze because a batch is paused (P1-37).
                        if (respectPause) waitWhilePausedBlocking(itemJob)
                        throwIfItemCancelled()
                    },
                    onProgressPercent = onItemProgress
                )
            } catch (c: CancellationException) {
                throw c
            } catch (err: Throwable) {
                CrashReporter.recordNonFatal("ArchiveEncode", err)
                tempFile.delete()
                return item.copy(
                    status = FileJobStatus.FAILED,
                    statusNote = "Archive failed · Original kept",
                    progressPercent = 0
                )
            }

            onItemProgress?.invoke(96)
            currentCoroutineContext().ensureActive()
            if (respectPause) awaitIfPaused()
            val outcome = safeFileReplacer.verifyAndCommit(
                sourceUri = sourceUri,
                parentTreeUri = parentTreeUri,
                originalName = item.name,
                sourceMimeType = item.mimeType,
                originalSizeBytes = item.originalSizeBytes,
                targetDisplayName = if (isPdf) item.name else plan.targetDisplayName,
                targetMimeType = if (isPdf) "application/pdf" else plan.targetMimeType,
                outputCategory = OutputCategory.ARCHIVES,
                outputBaseTreeUri = outputBaseTreeUri,
                tempFile = tempFile,
                requireSmallerThanOriginal = true,
                originalsPolicy = settings.originalsPolicy,
                verifyTempOutput = { candidate ->
                    if (isPdf) PdfCompressor.verifyPdf(candidate, sourcePdfPageCount)
                    else archiveEngine.verifyArchiveTempFile(
                        archiveFile = candidate,
                        format = options.archiveFormat,
                        expectedOriginalBytes = item.originalSizeBytes
                    )
                }
            )

            mapOutcomeToItem(
                item = item,
                outcome = outcome,
                targetMimeType = if (isPdf) "application/pdf" else plan.targetMimeType,
                engineLabel = engineLabel,
                resolutionNote = null,
                pendingMediaDeleteUris = pendingMediaDeleteUris
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private suspend fun mapOutcomeToItem(
        item: CompressFileItem,
        outcome: CommitOutcome,
        targetMimeType: String,
        engineLabel: String,
        resolutionNote: String?,
        pendingMediaDeleteUris: MutableList<Uri>?
    ): CompressFileItem {
        return when (outcome) {
            is CommitOutcome.Committed -> {
                outcome.pendingDeleteConsentUri?.let { uri ->
                    pendingMediaDeleteUris?.add(uri)
                    // P1-23: persist immediately, not only in memory, so the
                    // consent request survives process death/notifications
                    // being off and is re-surfaced on the next launch.
                    persistDeleteConsentUris(listOf(uri))
                }
                outcome.recoveryIntentSender?.let { sender ->
                    // Android 10's one-shot sender cannot be persisted, but
                    // the original's URI can: on the next launch the delete
                    // is re-attempted to obtain a fresh sender (P1-23).
                    val sourceUri = runCatching { Uri.parse(item.uriString) }.getOrNull()
                    if (sourceUri != null) {
                        persistDeleteConsentUris(listOf(sourceUri))
                        emitDeleteConsentRequest(sender, listOf(sourceUri))
                    } else {
                        _deleteConsentRequests.tryEmit(sender)
                    }
                }

                val saved = (item.originalSizeBytes - outcome.outputSizeBytes).coerceAtLeast(0L)
                // P1-25: if the original could not be deleted and no consent
                // flow exists, a duplicate remains and no space was saved —
                // history/totals must not count it. The output is kept.
                val countedSavedBytes = if (outcome.originalDeleteFailed) 0L else saved
                runCatching {
                    dao.insertHistory(
                        CompressionHistoryEntity(
                            fileName = item.name,
                            sourceUri = item.uriString,
                            outputUri = outcome.outputUri.toString(),
                            mimeType = targetMimeType,
                            mediaKind = item.kind.name,
                            engineUsed = engineLabel,
                            originalBytes = item.originalSizeBytes,
                            compressedBytes = outcome.outputSizeBytes,
                            savedBytes = countedSavedBytes,
                            completedAtMillis = System.currentTimeMillis()
                        )
                    )
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    CrashReporter.recordNonFatal("insertHistory", err)
                }

                val deleteNote = when {
                    outcome.pendingDeleteConsentUri != null ||
                        outcome.recoveryIntentSender != null ->
                        "Original delete needs your approval"
                    outcome.originalDeleteFailed ->
                        "Original could not be deleted · No space saved yet"
                    else -> null
                }
                val detail = listOfNotNull(engineLabel, resolutionNote, deleteNote)
                    .joinToString(" · ")
                item.copy(
                    // P1-25: not a clean DONE — savedBytes (derived from
                    // status) stays 0 and batch/auto totals exclude it,
                    // while compressed size/output remain available.
                    status = if (outcome.originalDeleteFailed) {
                        FileJobStatus.DONE_ORIGINAL_KEPT
                    } else {
                        FileJobStatus.DONE
                    },
                    compressedSizeBytes = outcome.outputSizeBytes,
                    outputUriString = outcome.outputUri.toString(),
                    statusNote = detail,
                    progressPercent = 100
                )
            }
            is CommitOutcome.SkippedNoGain -> item.copy(
                status = FileJobStatus.SKIPPED,
                compressedSizeBytes = null,
                outputUriString = null,
                statusNote = outcome.reason,
                progressPercent = 0
            )
            is CommitOutcome.FailedVerification -> item.copy(
                status = FileJobStatus.FAILED,
                compressedSizeBytes = null,
                outputUriString = null,
                statusNote = "${outcome.reason} · Original kept",
                progressPercent = 0
            )
        }
    }

    private data class RawInspectedEntry(
        val uri: Uri,
        val parentTreeUri: Uri?,
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long
    )

    private fun queryRawUriMetadata(
        uri: Uri,
        parentTreeUri: Uri?
    ): RawInspectedEntry? {
        if (uri.scheme == "file") {
            val file = File(uri.path ?: return null)
            if (!file.exists() || !file.isFile) return null
            val mime = guessMimeFromName(file.name)
            return RawInspectedEntry(
                uri = uri,
                parentTreeUri = parentTreeUri,
                displayName = file.name,
                mimeType = mime,
                sizeBytes = file.length()
            )
        }

        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        var size = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        name = cursor.getString(nameIdx)
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }
        }
        // Fast-path MIME from extension when unambiguous to save a Binder IPC per picked photo
        val extMime = guessMimeFromKnownExtensionOrNull(name)
        val mime = extMime
            ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
            ?: guessMimeFromName(name)
        return RawInspectedEntry(
            uri = uri,
            parentTreeUri = parentTreeUri,
            displayName = name,
            mimeType = mime,
            sizeBytes = size
        )
    }

    /**
     * Only reads disk bytes for SHA-256 fingerprinting when 2+ files in the selection share
     * the exact same [RawInspectedEntry.sizeBytes]. Unique-sized files incur ZERO disk reads.
     */
    private fun materializeInspectedItemsWithLazyCollisionFingerprints(
        entries: List<RawInspectedEntry>
    ): List<CompressFileItem> {
        if (entries.isEmpty()) return emptyList()

        val sizeCounts = HashMap<Long, Int>(entries.size)
        for (entry in entries) {
            if (entry.sizeBytes > 0L) {
                sizeCounts[entry.sizeBytes] = (sizeCounts[entry.sizeBytes] ?: 0) + 1
            }
        }

        val seenFingerprints = HashMap<String, String>()
        val results = ArrayList<CompressFileItem>(entries.size)
        for (entry in entries) {
            val hasSizeCollision = entry.sizeBytes > 0L && (sizeCounts[entry.sizeBytes] ?: 0) >= 2
            results.add(
                buildInspectedItem(
                    uri = entry.uri,
                    parentTreeUri = entry.parentTreeUri,
                    displayName = entry.displayName,
                    mimeType = entry.mimeType,
                    sizeBytes = entry.sizeBytes,
                    seenFingerprints = if (hasSizeCollision) seenFingerprints else null
                )
            )
        }
        return results
    }

    private fun buildInspectedItem(
        uri: Uri,
        parentTreeUri: Uri?,
        displayName: String,
        mimeType: String,
        sizeBytes: Long,
        seenFingerprints: MutableMap<String, String>?
    ): CompressFileItem {
        val lowerMime = mimeType.lowercase(Locale.US)
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)

        val isSupportedImage = lowerMime in SUPPORTED_IMAGE_MIMES || ext in SUPPORTED_IMAGE_EXTS
        val isVideo = lowerMime.startsWith("video/") || ext in VIDEO_EXTS
        val isAlreadyCompressed = !isSupportedImage && !isVideo &&
            ArchiveCompressionEngine.isAlreadyCompressedExtension(displayName, lowerMime)

        val fingerprint = if (seenFingerprints != null && sizeBytes > 0L && !isAlreadyCompressed) {
            computeFastFingerprint(uri, sizeBytes)
        } else {
            null
        }
        val duplicateOf = if (fingerprint != null && seenFingerprints != null) {
            val existing = seenFingerprints[fingerprint]
            if (existing == null) {
                seenFingerprints[fingerprint] = displayName
                null
            } else {
                existing
            }
        } else {
            null
        }

        var durationMs: Long? = null
        var resLabel: String? = null
        val kind: MediaKind
        val initialStatus: FileJobStatus
        val note: String?

        when {
            isSupportedImage -> {
                kind = MediaKind.IMAGE
                initialStatus = if (duplicateOf != null) FileJobStatus.SKIPPED else FileJobStatus.QUEUED
                note = duplicateOf?.let { "Duplicate of $it" }
            }
            isVideo -> {
                kind = MediaKind.VIDEO
                val probed = runCatching { videoEngine.probeVideo(uri, sizeBytes) }.getOrNull()
                durationMs = probed?.durationMillis
                resLabel = probed?.let { "${it.displayWidth}×${it.displayHeight}" }
                initialStatus = if (duplicateOf != null) FileJobStatus.SKIPPED else FileJobStatus.QUEUED
                note = duplicateOf?.let { "Duplicate of $it" } ?: resLabel
            }
            isAlreadyCompressed -> {
                kind = MediaKind.ALREADY_COMPRESSED
                initialStatus = FileJobStatus.SKIPPED
                note = "Already compressed — skipped"
            }
            else -> {
                kind = MediaKind.ARCHIVE_CANDIDATE
                initialStatus = if (duplicateOf != null) FileJobStatus.SKIPPED else FileJobStatus.QUEUED
                note = duplicateOf?.let { "Duplicate of $it" }
            }
        }

        return CompressFileItem(
            id = UUID.randomUUID().toString(),
            uriString = uri.toString(),
            parentTreeUriString = parentTreeUri?.toString(),
            name = displayName,
            mimeType = mimeType,
            kind = kind,
            originalSizeBytes = sizeBytes,
            status = initialStatus,
            statusNote = note,
            resolutionLabel = resLabel,
            contentFingerprint = fingerprint,
            duplicateOfName = duplicateOf,
            durationMillis = durationMs
        )
    }

    /**
     * O(1) RAM & <1 ms SHA-256 content fingerprint combining exact byte length + head/tail 64 KB blocks,
     * reusing a ThreadLocal scratch buffer and zero-regex hex encoding.
     */
    internal fun computeFastFingerprint(uri: Uri, sizeBytes: Long): String? {
        if (sizeBytes <= 0L) return null
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            var s = sizeBytes
            repeat(8) {
                digest.update((s and 0xFF).toByte())
                s = s ushr 8
            }

            val window = FINGERPRINT_WINDOW_BYTES
            val buf = fingerprintBufferPool.get() ?: ByteArray(window).also { fingerprintBufferPool.set(it) }
            if (uri.scheme == "file") {
                val file = File(requireNotNull(uri.path))
                RandomAccessFile(file, "r").use { raf ->
                    val headRead = raf.read(buf)
                    if (headRead > 0) digest.update(buf, 0, headRead)
                    if (sizeBytes > window) {
                        val tailOffset = (sizeBytes - window).coerceAtLeast(headRead.toLong())
                        raf.seek(tailOffset)
                        val tailRead = raf.read(buf)
                        if (tailRead > 0) digest.update(buf, 0, tailRead)
                    }
                }
            } else {
                val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                if (pfd != null) {
                    pfd.use { desc ->
                        FileInputStream(desc.fileDescriptor).use { fis ->
                            val ch = fis.channel
                            val headBuf = java.nio.ByteBuffer.wrap(buf)
                            val headRead = ch.read(headBuf, 0L)
                            if (headRead > 0) digest.update(buf, 0, headRead)
                            if (sizeBytes > window) {
                                val tailOffset = (sizeBytes - window).coerceAtLeast(headRead.coerceAtLeast(0).toLong())
                                val tailBuf = java.nio.ByteBuffer.wrap(buf)
                                val tailRead = ch.read(tailBuf, tailOffset)
                                if (tailRead > 0) digest.update(buf, 0, tailRead)
                            }
                        }
                    }
                } else {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        var remaining = window
                        while (remaining > 0) {
                            val r = stream.read(buf, 0, remaining)
                            if (r <= 0) break
                            digest.update(buf, 0, r)
                            remaining -= r
                        }
                    } ?: return null
                }
            }

            bytesToHexFast(digest.digest())
        }.getOrNull()
    }

    private fun hasMyCompressCategorySubdir(dir: DocumentFile): Boolean {
        val children = runCatching { dir.listFiles() }.getOrDefault(emptyArray())
        return children.any { sub ->
            sub.isDirectory && (
                sub.name.equals(OutputCategory.PHOTOS.folderName, ignoreCase = true) ||
                    sub.name.equals(OutputCategory.VIDEOS.folderName, ignoreCase = true) ||
                    sub.name.equals(OutputCategory.ARCHIVES.folderName, ignoreCase = true)
                )
        }
    }

    private fun guessMimeFromKnownExtensionOrNull(name: String): String? {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return null
        return when (name.substring(dot + 1).lowercase(Locale.US)) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            "3gp" -> "video/3gpp"
            "avi" -> "video/x-msvideo"
            "zst", "tzst" -> "application/zstd"
            "zip" -> "application/zip"
            else -> null
        }
    }

    private fun guessMimeFromName(name: String): String {
        guessMimeFromKnownExtensionOrNull(name)?.let { return it }
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isEmpty()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    companion object {
        private const val UI_THROTTLE_MS = 50L
        private const val PAUSE_DEBOUNCE_MS = 250L
        private const val FINGERPRINT_WINDOW_BYTES = 64 * 1024
        const val NOTIFICATION_CHANNEL_ID = "my_compress_quiet_done"
        const val NOTIFICATION_ID_BATCH = 1001
        const val NOTIFICATION_ID_AUTO = 1002
        const val NOTIFICATION_ID_DELETE_CONSENT = 1003
        private const val DELETE_CONSENT_PREFS_NAME = "pending_delete_consent"
        private const val DELETE_CONSENT_PREFS_KEY = "uris"
        private const val MAX_PERSISTED_DELETE_CONSENT_URIS = 500

        private val HEX_DIGITS = "0123456789abcdef".toCharArray()
        private val fingerprintBufferPool = ThreadLocal<ByteArray>()

        private fun bytesToHexFast(bytes: ByteArray): String {
            val out = CharArray(bytes.size * 2)
            for (i in bytes.indices) {
                val v = bytes[i].toInt() and 0xFF
                out[i * 2] = HEX_DIGITS[v ushr 4]
                out[i * 2 + 1] = HEX_DIGITS[v and 0x0F]
            }
            return String(out)
        }

        val SUPPORTED_IMAGE_MIMES = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")
        val SUPPORTED_IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp")
        val VIDEO_EXTS = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v", "ts")
        val DOCUMENT_EXTS = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "epub", "rtf")
    }
}
