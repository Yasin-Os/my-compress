package com.yasin.mycompress.ui.viewmodel

import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yasin.mycompress.ui.contract.ArchiveFormat
import com.yasin.mycompress.ui.contract.BatchCompressionGateway
import com.yasin.mycompress.ui.contract.BatchProgressSnapshot
import com.yasin.mycompress.ui.contract.BatchRunState
import com.yasin.mycompress.ui.contract.BenchmarkGateway
import com.yasin.mycompress.ui.contract.BenchmarkResult
import com.yasin.mycompress.ui.contract.BenchmarkState
import com.yasin.mycompress.ui.contract.CompressFileItem
import com.yasin.mycompress.ui.contract.CompressJobOptions
import com.yasin.mycompress.ui.contract.CompressSettings
import com.yasin.mycompress.ui.contract.HistoryLogItem
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.MediaKind
import com.yasin.mycompress.ui.contract.MyCompressUiEvent
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.contract.OriginalsPolicy
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.contract.SavedTotals
import com.yasin.mycompress.ui.contract.SettingsGateway
import com.yasin.mycompress.ui.contract.StorageOverview
import com.yasin.mycompress.ui.contract.StorageStatsGateway
import com.yasin.mycompress.ui.contract.TrashGateway
import com.yasin.mycompress.ui.contract.TrashItem
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

class MyCompressViewModel(
    private val batchGateway: BatchCompressionGateway = UnwiredBatchGateway,
    private val storageGateway: StorageStatsGateway = UnwiredStorageGateway,
    private val settingsGateway: SettingsGateway = UnwiredSettingsGateway,
    private val trashGateway: TrashGateway = UnwiredTrashGateway,
    private val benchmarkGateway: BenchmarkGateway = UnwiredBenchmarkGateway
) : ViewModel() {

    private val _uiState = MutableStateFlow(MyCompressUiState())
    val uiState: StateFlow<MyCompressUiState> = _uiState.asStateFlow()

    private val _uiEvents = MutableSharedFlow<MyCompressUiEvent>(
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val uiEvents: SharedFlow<MyCompressUiEvent> = _uiEvents.asSharedFlow()

    private var hasInitializedJobFromSettings = false

    init {
        observeGateways()
        refreshStorageStats()
        viewModelScope.launch {
            runCatching { trashGateway.purgeExpiredTrash() }
        }
    }

    private fun observeGateways() {
        viewModelScope.launch {
            storageGateway.savedTotals.collect { totals ->
                _uiState.update { it.copy(savedTotals = totals) }
            }
        }
        viewModelScope.launch {
            storageGateway.recentHistory.collect { history ->
                _uiState.update { it.copy(recentHistory = history) }
            }
        }
        viewModelScope.launch {
            settingsGateway.settings.collect { settings ->
                _uiState.update { current ->
                    val updatedJobOptions = if (!hasInitializedJobFromSettings &&
                        current.batchState == BatchRunState.IDLE
                    ) {
                        hasInitializedJobFromSettings = true
                        settings.toJobOptions()
                    } else {
                        current.jobOptions
                    }
                    current.copy(settings = settings, jobOptions = updatedJobOptions)
                }
            }
        }
        viewModelScope.launch {
            batchGateway.batchProgress.collect { snapshot ->
                _uiState.update { current ->
                    current.copy(
                        batchState = snapshot.runState,
                        files = snapshot.files,
                        completedCount = snapshot.completedCount,
                        totalActionableCount = snapshot.totalActionableCount,
                        batchSavedBytes = snapshot.batchSavedBytes
                    )
                }
                if (snapshot.runState == BatchRunState.COMPLETED) {
                    refreshStorageStats()
                }
            }
        }
        viewModelScope.launch {
            batchGateway.deleteConsentRequests.collect { intentSender ->
                _uiEvents.tryEmit(MyCompressUiEvent.RequestSystemDeleteConsent(intentSender))
            }
        }
        viewModelScope.launch {
            trashGateway.trashItems.collect { items ->
                _uiState.update { it.copy(trashItems = items) }
            }
        }
    }

    // ========================================================================
    // Storage & Selection Actions (Unlimited file count & file size)
    // ========================================================================

    fun refreshStorageStats() {
        viewModelScope.launch {
            val overview = runCatching { storageGateway.getDeviceStorageOverview() }
                .getOrDefault(StorageOverview())
            _uiState.update { it.copy(storageOverview = overview) }
        }
    }

    fun onFilesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isInspectingSelection = true) }
            val inspected = runCatching { batchGateway.inspectFiles(uris) }
                .getOrElse {
                    _uiEvents.tryEmit(MyCompressUiEvent.ShowMessage("Could not read selected files."))
                    emptyList()
                }
            applyInspectedSelection(inspected)
        }
    }

    fun onFolderPicked(treeUri: Uri?) {
        if (treeUri == null) return
        viewModelScope.launch {
            _uiState.update { it.copy(isInspectingSelection = true) }
            val inspected = runCatching { batchGateway.inspectFolder(treeUri) }
                .getOrElse {
                    _uiEvents.tryEmit(MyCompressUiEvent.ShowMessage("Could not read selected folder."))
                    emptyList()
                }
            applyInspectedSelection(inspected)
        }
    }

    private fun applyInspectedSelection(items: List<CompressFileItem>) {
        val actionable = items.count {
            it.kind == MediaKind.IMAGE || it.kind == MediaKind.ARCHIVE_CANDIDATE
        }
        _uiState.update { current ->
            current.copy(
                isInspectingSelection = false,
                files = items,
                batchState = if (items.isEmpty()) BatchRunState.IDLE else BatchRunState.READY,
                completedCount = 0,
                totalActionableCount = actionable,
                batchSavedBytes = 0L,
                jobOptions = current.settings.toJobOptions()
            )
        }
        if (items.isNotEmpty()) {
            _uiEvents.tryEmit(MyCompressUiEvent.OpenCompressSetup)
        } else {
            _uiEvents.tryEmit(MyCompressUiEvent.ShowMessage("No files found in selection."))
        }
    }

    // ========================================================================
    // Per-Batch Compress Screen Option Updates
    // ========================================================================

    fun selectJobPreset(preset: QualityPreset) {
        _uiState.update { current ->
            val newQuality = if (preset == QualityPreset.CUSTOM) {
                current.jobOptions.quality
            } else {
                preset.defaultQuality
            }
            current.copy(
                jobOptions = current.jobOptions.copy(
                    preset = preset,
                    quality = newQuality
                )
            )
        }
    }

    fun setJobCustomQuality(quality: Int) {
        val clamped = quality.coerceIn(1, 100)
        _uiState.update { current ->
            current.copy(
                jobOptions = current.jobOptions.copy(
                    preset = QualityPreset.CUSTOM,
                    quality = clamped
                )
            )
        }
    }

    fun setJobMaxResolution(maxResolution: MaxResolution) {
        _uiState.update { current ->
            current.copy(jobOptions = current.jobOptions.copy(maxResolution = maxResolution))
        }
    }

    fun setJobTurboMode(enabled: Boolean) {
        _uiState.update { current ->
            current.copy(jobOptions = current.jobOptions.copy(turboModeEnabled = enabled))
        }
    }

    fun setJobConvertPngToWebp(enabled: Boolean) {
        _uiState.update { current ->
            current.copy(jobOptions = current.jobOptions.copy(convertPngToWebp = enabled))
        }
    }

    fun setJobKeepExif(keepExif: Boolean) {
        _uiState.update { current ->
            current.copy(jobOptions = current.jobOptions.copy(keepExif = keepExif))
        }
    }

    fun setJobArchiveFormat(format: ArchiveFormat) {
        _uiState.update { current ->
            current.copy(jobOptions = current.jobOptions.copy(archiveFormat = format))
        }
    }

    // ========================================================================
    // Batch Execution Controls (Start / Pause / Resume / Cancel / Clear)
    // ========================================================================

    fun startBatch() {
        val snapshot = _uiState.value
        if (snapshot.files.isEmpty()) return
        if (snapshot.totalActionableCount == 0) {
            _uiEvents.tryEmit(
                MyCompressUiEvent.ShowMessage(
                    "No compressible photos or files in selection (videos come in v0.3)."
                )
            )
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(batchState = BatchRunState.RUNNING) }
            runCatching {
                batchGateway.startBatch(
                    items = snapshot.files,
                    options = snapshot.jobOptions,
                    originalsPolicy = snapshot.settings.originalsPolicy,
                    notificationsEnabled = snapshot.settings.notificationsEnabled
                )
            }.onFailure {
                _uiState.update { state -> state.copy(batchState = BatchRunState.READY) }
                _uiEvents.tryEmit(MyCompressUiEvent.ShowMessage("Failed to start compression batch."))
            }
        }
    }

    fun pauseBatch() {
        viewModelScope.launch {
            runCatching { batchGateway.pauseBatch() }
            _uiState.update { current ->
                if (current.batchState == BatchRunState.RUNNING) {
                    current.copy(batchState = BatchRunState.PAUSED)
                } else {
                    current
                }
            }
        }
    }

    fun resumeBatch() {
        viewModelScope.launch {
            runCatching { batchGateway.resumeBatch() }
            _uiState.update { current ->
                if (current.batchState == BatchRunState.PAUSED) {
                    current.copy(batchState = BatchRunState.RUNNING)
                } else {
                    current
                }
            }
        }
    }

    fun cancelBatch() {
        viewModelScope.launch {
            runCatching { batchGateway.cancelBatch() }
            _uiState.update { current ->
                current.copy(batchState = BatchRunState.CANCELLED)
            }
            refreshStorageStats()
        }
    }

    fun clearBatchList() {
        viewModelScope.launch {
            runCatching { batchGateway.clearBatch() }
            _uiState.update { current ->
                current.copy(
                    batchState = BatchRunState.IDLE,
                    files = emptyList(),
                    completedCount = 0,
                    totalActionableCount = 0,
                    batchSavedBytes = 0L
                )
            }
        }
    }

    fun onSystemDeleteConsentResult(granted: Boolean) {
        viewModelScope.launch {
            runCatching { batchGateway.onSystemDeleteConsentResult(granted) }
        }
    }

    // ========================================================================
    // Persisted Settings Actions
    // ========================================================================

    fun updateDefaultPreset(preset: QualityPreset) {
        persistSettings { current ->
            val updatedQuality = if (preset == QualityPreset.CUSTOM) {
                current.customQuality
            } else {
                preset.defaultQuality
            }
            current.copy(defaultPreset = preset, customQuality = updatedQuality)
        }
    }

    fun updateDefaultCustomQuality(quality: Int) {
        val clamped = quality.coerceIn(1, 100)
        persistSettings { current ->
            current.copy(defaultPreset = QualityPreset.CUSTOM, customQuality = clamped)
        }
    }

    fun updateDefaultMaxResolution(resolution: MaxResolution) {
        persistSettings { it.copy(defaultMaxResolution = resolution) }
    }

    fun updateDefaultTurboMode(enabled: Boolean) {
        persistSettings { it.copy(turboModeEnabled = enabled) }
    }

    fun updateDefaultConvertPngToWebp(enabled: Boolean) {
        persistSettings { it.copy(convertPngToWebp = enabled) }
    }

    fun updateDefaultKeepExif(keepExif: Boolean) {
        persistSettings { it.copy(keepExif = keepExif) }
    }

    fun updateArchiveLevel(level: Int) {
        val clamped = level.coerceIn(1, 19)
        persistSettings { it.copy(archiveLevel = clamped) }
    }

    fun updateArchiveFormat(format: ArchiveFormat) {
        persistSettings { it.copy(archiveFormat = format) }
    }

    fun updateOriginalsPolicy(policy: OriginalsPolicy) {
        persistSettings { it.copy(originalsPolicy = policy) }
    }

    fun updateNotificationsEnabled(enabled: Boolean) {
        persistSettings { it.copy(notificationsEnabled = enabled) }
    }

    private fun persistSettings(transform: (CompressSettings) -> CompressSettings) {
        val updated = transform(_uiState.value.settings)
        _uiState.update { state ->
            val syncJob = if (state.batchState == BatchRunState.IDLE) {
                updated.toJobOptions()
            } else {
                state.jobOptions
            }
            state.copy(settings = updated, jobOptions = syncJob)
        }
        viewModelScope.launch {
            runCatching { settingsGateway.updateSettings(updated) }
        }
    }

    // ========================================================================
    // Trash & Benchmark Actions
    // ========================================================================

    fun restoreFromTrash(trashItemId: String) {
        viewModelScope.launch {
            val restored = runCatching { trashGateway.restoreFromTrash(trashItemId) }
                .getOrDefault(false)
            val msg = if (restored) {
                "Original file restored from Trash."
            } else {
                "Could not restore file from Trash."
            }
            _uiEvents.tryEmit(MyCompressUiEvent.ShowMessage(msg))
            refreshStorageStats()
        }
    }

    fun runBenchmark() {
        val current = _uiState.value
        if (current.benchmark.isRunning) return
        val turbo = current.settings.turboModeEnabled
        val quality = current.settings.effectiveQuality
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    benchmark = BenchmarkState(
                        isRunning = true,
                        throughputMbPerSec = it.benchmark.throughputMbPerSec,
                        engineLabel = if (turbo) "Turbo (libjpeg-turbo)" else "MozJPEG JNI",
                        message = "Compressing 10 sample photos on device…"
                    )
                )
            }
            runCatching { benchmarkGateway.runTenImageBenchmark(turboMode = turbo, quality = quality) }
                .onSuccess { result ->
                    val ratioPct = if (result.totalInputBytes > 0L) {
                        ((result.totalInputBytes - result.totalOutputBytes) * 100L / result.totalInputBytes)
                            .coerceAtLeast(0L)
                    } else {
                        0L
                    }
                    val formattedSpeed = String.format(Locale.US, "%.1f MB/s", result.throughputMbPerSec)
                    _uiState.update {
                        it.copy(
                            benchmark = BenchmarkState(
                                isRunning = false,
                                throughputMbPerSec = result.throughputMbPerSec,
                                engineLabel = result.engineLabel,
                                message = "${result.engineLabel}: $formattedSpeed (~$ratioPct% saved across 10 sample images in ${result.elapsedMillis} ms)"
                            )
                        )
                    }
                }
                .onFailure {
                    _uiState.update {
                        it.copy(
                            benchmark = BenchmarkState(
                                isRunning = false,
                                throughputMbPerSec = null,
                                message = "Benchmark failed to complete."
                            )
                        )
                    }
                }
        }
    }

    class Factory(
        private val batchGateway: BatchCompressionGateway = UnwiredBatchGateway,
        private val storageGateway: StorageStatsGateway = UnwiredStorageGateway,
        private val settingsGateway: SettingsGateway = UnwiredSettingsGateway,
        private val trashGateway: TrashGateway = UnwiredTrashGateway,
        private val benchmarkGateway: BenchmarkGateway = UnwiredBenchmarkGateway
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(MyCompressViewModel::class.java))
            return MyCompressViewModel(
                batchGateway = batchGateway,
                storageGateway = storageGateway,
                settingsGateway = settingsGateway,
                trashGateway = trashGateway,
                benchmarkGateway = benchmarkGateway
            ) as T
        }
    }
}

private object UnwiredBatchGateway : BatchCompressionGateway {
    override val batchProgress: Flow<BatchProgressSnapshot> = emptyFlow()
    override val deleteConsentRequests: Flow<IntentSender> = emptyFlow()
    override suspend fun inspectFiles(uris: List<Uri>): List<CompressFileItem> = emptyList()
    override suspend fun inspectFolder(treeUri: Uri): List<CompressFileItem> = emptyList()
    override suspend fun startBatch(
        items: List<CompressFileItem>,
        options: CompressJobOptions,
        originalsPolicy: OriginalsPolicy,
        notificationsEnabled: Boolean
    ) = Unit
    override suspend fun pauseBatch() = Unit
    override suspend fun resumeBatch() = Unit
    override suspend fun cancelBatch() = Unit
    override suspend fun clearBatch() = Unit
    override suspend fun onSystemDeleteConsentResult(granted: Boolean) = Unit
}

private object UnwiredStorageGateway : StorageStatsGateway {
    override val savedTotals: Flow<SavedTotals> = emptyFlow()
    override val recentHistory: Flow<List<HistoryLogItem>> = emptyFlow()
    override suspend fun getDeviceStorageOverview(): StorageOverview = StorageOverview()
}

private object UnwiredSettingsGateway : SettingsGateway {
    override val settings: Flow<CompressSettings> = emptyFlow()
    override suspend fun updateSettings(settings: CompressSettings) = Unit
}

private object UnwiredTrashGateway : TrashGateway {
    override val trashItems: Flow<List<TrashItem>> = emptyFlow()
    override suspend fun restoreFromTrash(trashItemId: String): Boolean = false
    override suspend fun purgeExpiredTrash(): Int = 0
}

private object UnwiredBenchmarkGateway : BenchmarkGateway {
    override suspend fun runTenImageBenchmark(turboMode: Boolean, quality: Int): BenchmarkResult =
        BenchmarkResult(0f, "Unwired", 0L, 0L, 0L)
}
