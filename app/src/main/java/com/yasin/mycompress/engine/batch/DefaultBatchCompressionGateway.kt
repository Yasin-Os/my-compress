package com.yasin.mycompress.engine.batch

import android.Manifest
import android.app.NotificationChannel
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
import com.yasin.mycompress.engine.archive.ArchiveCompressionEngine
import com.yasin.mycompress.engine.image.ImageCompressionEngine
import com.yasin.mycompress.ui.contract.BatchCompressionGateway
import com.yasin.mycompress.ui.contract.BatchProgressSnapshot
import com.yasin.mycompress.ui.contract.BatchRunState
import com.yasin.mycompress.ui.contract.CompressFileItem
import com.yasin.mycompress.ui.contract.CompressJobOptions
import com.yasin.mycompress.ui.contract.FileJobStatus
import com.yasin.mycompress.ui.contract.MediaKind
import com.yasin.mycompress.ui.contract.OriginalsPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.ArrayDeque
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class DefaultBatchCompressionGateway(
    private val context: Context,
    private val imageEngine: ImageCompressionEngine,
    private val archiveEngine: ArchiveCompressionEngine,
    private val safeFileReplacer: SafeFileReplacer,
    private val dao: MyCompressDao
) : BatchCompressionGateway {

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val imageWorkerDispatcher = Dispatchers.Default.limitedParallelism(4)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val archiveWorkerDispatcher = Dispatchers.IO.limitedParallelism(2)

    private val _batchProgress = MutableStateFlow(BatchProgressSnapshot())
    override val batchProgress: Flow<BatchProgressSnapshot> = _batchProgress.asStateFlow()

    private val _deleteConsentRequests = MutableSharedFlow<IntentSender>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    override val deleteConsentRequests: Flow<IntentSender> = _deleteConsentRequests.asSharedFlow()

    private val isPaused = MutableStateFlow(false)
    private val stateMutex = Mutex()
    private var activeBatchJob: Job? = null

    override suspend fun inspectFiles(uris: List<Uri>): List<CompressFileItem> =
        withContext(Dispatchers.IO) {
            val items = ArrayList<CompressFileItem>(uris.size)
            for (uri in uris) {
                if (!UriSafetyGuard.isSafeUserSelectedUri(context, uri)) continue
                inspectSingleUri(uri = uri, parentTreeUri = null)?.let { items.add(it) }
            }
            items
        }

    /**
     * Iterative BFS traversal of a user-picked SAF directory tree.
     * Supports unlimited file counts without stack overflow and never blocks 4K videos.
     */
    override suspend fun inspectFolder(treeUri: Uri): List<CompressFileItem> =
        withContext(Dispatchers.IO) {
            if (!UriSafetyGuard.isSafeUserSelectedUri(context, treeUri)) {
                return@withContext emptyList()
            }
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
            val results = ArrayList<CompressFileItem>()
            val queue = ArrayDeque<Pair<DocumentFile, Uri>>()
            queue.add(rootDoc to rootDoc.uri)

            while (queue.isNotEmpty()) {
                val (dir, dirUri) = queue.removeFirst()
                val children = dir.listFiles()
                for (child in children) {
                    val childName = child.name ?: continue
                    if (childName.startsWith(".")) continue
                    if (child.isDirectory) {
                        queue.addLast(child to child.uri)
                    } else if (child.isFile) {
                        val mime = child.type ?: guessMimeFromName(childName)
                        val size = child.length().coerceAtLeast(0L)
                        results.add(
                            buildInspectedItem(
                                uri = child.uri,
                                parentTreeUri = dirUri,
                                displayName = childName,
                                mimeType = mime,
                                sizeBytes = size
                            )
                        )
                    }
                }
            }
            results
        }

    override suspend fun startBatch(
        items: List<CompressFileItem>,
        options: CompressJobOptions,
        originalsPolicy: OriginalsPolicy,
        notificationsEnabled: Boolean
    ) {
        activeBatchJob?.cancel()
        isPaused.value = false

        val workingMap = ConcurrentHashMap<String, CompressFileItem>(items.size)
        val orderedIds = items.map { item ->
            val initial = if (item.kind == MediaKind.IMAGE || item.kind == MediaKind.ARCHIVE_CANDIDATE) {
                item.copy(status = FileJobStatus.QUEUED, statusNote = null, compressedSizeBytes = null)
            } else {
                item
            }
            workingMap[item.id] = initial
            item.id
        }

        val actionableItems = orderedIds.mapNotNull { workingMap[it] }.filter {
            it.kind == MediaKind.IMAGE || it.kind == MediaKind.ARCHIVE_CANDIDATE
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
                        val dispatcher = if (item.kind == MediaKind.IMAGE) {
                            imageWorkerDispatcher
                        } else {
                            archiveWorkerDispatcher
                        }
                        async(dispatcher) {
                            awaitIfPaused()
                            ensureActive()

                            workingMap[item.id] = item.copy(
                                status = FileJobStatus.RUNNING,
                                statusNote = if (item.kind == MediaKind.IMAGE) {
                                    if (options.turboModeEnabled) "Turbo JPEG/WebP…" else "MozJPEG / WebP…"
                                } else {
                                    "Lossless ${options.archiveFormat.extension}…"
                                }
                            )
                            publishSnapshot(currentActiveState(), force = false)

                            val updated = processSingleActionableItem(
                                item = item,
                                options = options,
                                originalsPolicy = originalsPolicy,
                                pendingMediaDeleteUris = pendingMediaDeleteUris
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

                publishSnapshot(BatchRunState.COMPLETED, force = true)

                if (pendingMediaDeleteUris.isNotEmpty()) {
                    safeFileReplacer.buildMediaStoreDeleteConsentSender(pendingMediaDeleteUris)
                        ?.let { sender -> _deleteConsentRequests.tryEmit(sender) }
                }

                if (notificationsEnabled) {
                    postCompletionNotification(
                        completedCount = completedCounter.get(),
                        savedBytes = savedBytesCounter.get()
                    )
                }
            } catch (cancelled: CancellationException) {
                safeFileReplacer.cleanupAllStagingFiles()
                for (id in orderedIds) {
                    val cur = workingMap[id] ?: continue
                    if (cur.status == FileJobStatus.RUNNING || cur.status == FileJobStatus.QUEUED) {
                        workingMap[id] = cur.copy(
                            status = FileJobStatus.SKIPPED,
                            statusNote = "Cancelled — original untouched"
                        )
                    }
                }
                publishSnapshot(BatchRunState.CANCELLED, force = true)
                throw cancelled
            }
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
        activeBatchJob?.cancel()
        activeBatchJob = null
        safeFileReplacer.cleanupAllStagingFiles()
    }

    override suspend fun clearBatch() {
        cancelBatch()
        stateMutex.withLock {
            _batchProgress.value = BatchProgressSnapshot()
        }
    }

    override suspend fun onSystemDeleteConsentResult(granted: Boolean) {
        // Android 11+ MediaStore.createDeleteRequest automatically deletes the user-approved URIs on grant.
    }

    private suspend fun awaitIfPaused() {
        if (isPaused.value) {
            isPaused.first { !it }
        }
    }

    private fun currentActiveState(): BatchRunState =
        if (isPaused.value) BatchRunState.PAUSED else BatchRunState.RUNNING

    private suspend fun processSingleActionableItem(
        item: CompressFileItem,
        options: CompressJobOptions,
        originalsPolicy: OriginalsPolicy,
        pendingMediaDeleteUris: MutableList<Uri>
    ): CompressFileItem {
        val sourceUri = Uri.parse(item.uriString)
        val parentTreeUri = item.parentTreeUriString?.let { Uri.parse(it) }

        return when (item.kind) {
            MediaKind.IMAGE -> compressImageItem(
                item = item,
                sourceUri = sourceUri,
                parentTreeUri = parentTreeUri,
                options = options,
                originalsPolicy = originalsPolicy,
                pendingMediaDeleteUris = pendingMediaDeleteUris
            )
            MediaKind.ARCHIVE_CANDIDATE -> compressArchiveItem(
                item = item,
                sourceUri = sourceUri,
                parentTreeUri = parentTreeUri,
                options = options,
                originalsPolicy = originalsPolicy,
                pendingMediaDeleteUris = pendingMediaDeleteUris
            )
            else -> item
        }
    }

    private suspend fun compressImageItem(
        item: CompressFileItem,
        sourceUri: Uri,
        parentTreeUri: Uri?,
        options: CompressJobOptions,
        originalsPolicy: OriginalsPolicy,
        pendingMediaDeleteUris: MutableList<Uri>
    ): CompressFileItem {
        val plan = imageEngine.buildEncodePlan(item.name, item.mimeType, options)
        val tempFile = safeFileReplacer.createStagingTempFile(plan.tempSuffix)
        return try {
            val encodeResult = runCatching {
                imageEngine.compressToTempFile(
                    sourceUri = sourceUri,
                    plan = plan,
                    options = options,
                    tempOutputFile = tempFile
                )
            }.getOrElse { err ->
                tempFile.delete()
                return item.copy(
                    status = FileJobStatus.FAILED,
                    statusNote = "Encode failed · Original untouched (${err.message?.take(40) ?: "decode error"})"
                )
            }

            val outcome = safeFileReplacer.verifyAndCommit(
                sourceUri = sourceUri,
                parentTreeUri = parentTreeUri,
                originalName = item.name,
                sourceMimeType = item.mimeType,
                originalSizeBytes = item.originalSizeBytes,
                targetDisplayName = plan.targetDisplayName,
                targetMimeType = plan.targetMimeType,
                tempFile = tempFile,
                // Any-to-any image mode honors user's chosen target quality/format
                requireSmallerThanOriginal = false,
                originalsPolicy = originalsPolicy,
                verifyTempOutput = { candidate -> imageEngine.verifyEncodedImage(candidate) }
            )

            mapOutcomeToItem(
                item = item,
                outcome = outcome,
                engineLabel = encodeResult.engineLabel,
                resolutionNote = "${encodeResult.width}×${encodeResult.height}",
                pendingMediaDeleteUris = pendingMediaDeleteUris
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private suspend fun compressArchiveItem(
        item: CompressFileItem,
        sourceUri: Uri,
        parentTreeUri: Uri?,
        options: CompressJobOptions,
        originalsPolicy: OriginalsPolicy,
        pendingMediaDeleteUris: MutableList<Uri>
    ): CompressFileItem {
        val plan = archiveEngine.buildSingleFilePlan(item.name, options.archiveFormat)
        val tempFile = safeFileReplacer.createStagingTempFile(plan.tempSuffix)
        return try {
            val engineLabel = runCatching {
                archiveEngine.compressSingleToTempFile(
                    sourceUri = sourceUri,
                    originalName = item.name,
                    expectedSourceSize = item.originalSizeBytes,
                    zstdLevel = options.archiveZstdLevel,
                    format = options.archiveFormat,
                    tempOutputFile = tempFile,
                    onChunkCheck = {
                        if (activeBatchJob?.isCancelled == true) {
                            throw CancellationException("Batch cancelled")
                        }
                        if (isPaused.value) {
                            runBlocking { awaitIfPaused() }
                        }
                    }
                )
            }.getOrElse { err ->
                if (err is CancellationException) throw err
                tempFile.delete()
                return item.copy(
                    status = FileJobStatus.FAILED,
                    statusNote = "Archive failed · Original untouched"
                )
            }

            val outcome = safeFileReplacer.verifyAndCommit(
                sourceUri = sourceUri,
                parentTreeUri = parentTreeUri,
                originalName = item.name,
                sourceMimeType = item.mimeType,
                originalSizeBytes = item.originalSizeBytes,
                targetDisplayName = plan.targetDisplayName,
                targetMimeType = plan.targetMimeType,
                tempFile = tempFile,
                // Lossless archive should only replace original when it actually saves bytes
                requireSmallerThanOriginal = true,
                originalsPolicy = originalsPolicy,
                verifyTempOutput = { candidate ->
                    archiveEngine.verifyArchiveTempFile(
                        archiveFile = candidate,
                        format = options.archiveFormat,
                        expectedOriginalBytes = item.originalSizeBytes
                    )
                }
            )

            mapOutcomeToItem(
                item = item,
                outcome = outcome,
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
        engineLabel: String,
        resolutionNote: String?,
        pendingMediaDeleteUris: MutableList<Uri>
    ): CompressFileItem {
        return when (outcome) {
            is CommitOutcome.Committed -> {
                outcome.pendingDeleteConsentUri?.let { pendingMediaDeleteUris.add(it) }
                outcome.recoveryIntentSender?.let { _deleteConsentRequests.tryEmit(it) }

                val saved = (item.originalSizeBytes - outcome.outputSizeBytes).coerceAtLeast(0L)
                dao.insertHistory(
                    CompressionHistoryEntity(
                        fileName = item.name,
                        sourceUri = item.uriString,
                        outputUri = outcome.outputUri.toString(),
                        mediaKind = item.kind.name,
                        engineUsed = engineLabel,
                        originalBytes = item.originalSizeBytes,
                        compressedBytes = outcome.outputSizeBytes,
                        savedBytes = saved,
                        completedAtMillis = System.currentTimeMillis()
                    )
                )
                val detail = listOfNotNull(engineLabel, resolutionNote).joinToString(" · ")
                item.copy(
                    status = FileJobStatus.DONE,
                    compressedSizeBytes = outcome.outputSizeBytes,
                    statusNote = detail
                )
            }
            is CommitOutcome.SkippedNoGain -> item.copy(
                status = FileJobStatus.SKIPPED,
                statusNote = outcome.reason
            )
            is CommitOutcome.FailedVerification -> item.copy(
                status = FileJobStatus.FAILED,
                statusNote = "${outcome.reason} · Original kept"
            )
        }
    }

    private fun inspectSingleUri(uri: Uri, parentTreeUri: Uri?): CompressFileItem? {
        if (uri.scheme == "file") {
            val file = File(uri.path ?: return null)
            if (!file.exists() || !file.isFile) return null
            val mime = guessMimeFromName(file.name)
            return buildInspectedItem(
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
        val mime = context.contentResolver.getType(uri) ?: guessMimeFromName(name)
        return buildInspectedItem(
            uri = uri,
            parentTreeUri = parentTreeUri,
            displayName = name,
            mimeType = mime,
            sizeBytes = size
        )
    }

    private fun buildInspectedItem(
        uri: Uri,
        parentTreeUri: Uri?,
        displayName: String,
        mimeType: String,
        sizeBytes: Long
    ): CompressFileItem {
        val lowerMime = mimeType.lowercase()
        val ext = displayName.substringAfterLast('.', "").lowercase()

        val isSupportedImage = lowerMime in SUPPORTED_IMAGE_MIMES || ext in SUPPORTED_IMAGE_EXTS
        val isVideo = lowerMime.startsWith("video/") || ext in VIDEO_EXTS
        val isAlreadyCompressed = !isSupportedImage && !isVideo &&
            ArchiveCompressionEngine.isAlreadyCompressedExtension(displayName, lowerMime)

        val kind: MediaKind
        val initialStatus: FileJobStatus
        val note: String?

        when {
            isSupportedImage -> {
                kind = MediaKind.IMAGE
                initialStatus = FileJobStatus.QUEUED
                note = null
            }
            isVideo -> {
                // Videos (including 4K videos) are ALWAYS allowed in selection, never blocked,
                // and cleanly marked skipped in v0.1 with the v0.3 roadmap note.
                kind = MediaKind.VIDEO
                initialStatus = FileJobStatus.SKIPPED
                note = "Video compression coming in v0.3 (4K & any-to-any supported)"
            }
            isAlreadyCompressed -> {
                kind = MediaKind.ALREADY_COMPRESSED
                initialStatus = FileJobStatus.SKIPPED
                note = "Already compressed format — skipped"
            }
            else -> {
                kind = MediaKind.ARCHIVE_CANDIDATE
                initialStatus = FileJobStatus.QUEUED
                note = null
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
            statusNote = note
        )
    }

    private fun guessMimeFromName(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext.isEmpty()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "zst", "tzst" -> "application/zstd"
            else -> "application/octet-stream"
        }
    }

    private fun postCompletionNotification(completedCount: Int, savedBytes: Long) {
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
                "Compression Batches",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            nm.createNotificationChannel(channel)
            val savedMb = String.format(java.util.Locale.US, "%.1f MB", savedBytes / (1024.0 * 1024.0))
            val notification = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("Compression complete")
                .setContentText("Processed $completedCount files · Saved $savedMb on device")
                .setAutoCancel(true)
                .build()
            nm.notify(NOTIFICATION_ID, notification)
        }
    }

    private companion object {
        const val UI_THROTTLE_MS = 65L
        const val NOTIFICATION_CHANNEL_ID = "my_compress_batch_done"
        const val NOTIFICATION_ID = 1001

        val SUPPORTED_IMAGE_MIMES = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")
        val SUPPORTED_IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp")
        val VIDEO_EXTS = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v", "ts")
    }
}
