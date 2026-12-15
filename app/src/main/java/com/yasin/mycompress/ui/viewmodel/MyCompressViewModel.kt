package com.yasin.mycompress.ui.viewmodel

import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.engine.autocompress.DefaultAutoCompressGateway
import com.yasin.mycompress.engine.update.AppUpdateParser
import com.yasin.mycompress.engine.update.DefaultAppUpdateGateway
import com.yasin.mycompress.ui.contract.AccentPalette
import com.yasin.mycompress.ui.contract.AppThemeMode
import com.yasin.mycompress.ui.contract.AppUpdateGateway
import com.yasin.mycompress.ui.contract.ArchiveFormat
import com.yasin.mycompress.ui.contract.AutoCompressGateway
import com.yasin.mycompress.ui.contract.BatchCompressionGateway
import com.yasin.mycompress.ui.contract.BatchProgressSnapshot
import com.yasin.mycompress.ui.contract.BatchRunState
import com.yasin.mycompress.ui.contract.BenchmarkGateway
import com.yasin.mycompress.ui.contract.BenchmarkState
import com.yasin.mycompress.ui.contract.CompressFileItem
import com.yasin.mycompress.ui.contract.CompressJobOptions
import com.yasin.mycompress.ui.contract.CompressSettings
import com.yasin.mycompress.ui.contract.CustomVideoBitrate
import com.yasin.mycompress.ui.contract.DualBenchmarkResult
import com.yasin.mycompress.ui.contract.HistoryLogItem
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.MediaKind
import com.yasin.mycompress.ui.contract.MediaSampleStats
import com.yasin.mycompress.ui.contract.MyCompressUiEvent
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.contract.OriginalsPolicy
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.contract.QualityResolutionLink
import com.yasin.mycompress.ui.contract.SavedTotals
import com.yasin.mycompress.ui.contract.SettingsGateway
import com.yasin.mycompress.ui.contract.StorageOverview
import com.yasin.mycompress.ui.contract.StorageStatsGateway
import com.yasin.mycompress.ui.contract.TrashGateway
import com.yasin.mycompress.ui.contract.TrashItem
import com.yasin.mycompress.ui.contract.UpdateCheckOutcome
import com.yasin.mycompress.ui.contract.UpdateDownloadProgress
import com.yasin.mycompress.ui.contract.UpdateDownloadState
import com.yasin.mycompress.ui.contract.UpdateReleaseInfo
import com.yasin.mycompress.ui.contract.UpdateUiState
import com.yasin.mycompress.ui.contract.VerifiedApkOutcome
import com.yasin.mycompress.ui.contract.VideoCodec
import com.yasin.mycompress.ui.contract.VideoQualityPreset
import com.yasin.mycompress.ui.contract.WatchedFolderItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

class MyCompressViewModel(
    private val batchGateway: BatchCompressionGateway = UnwiredBatchGateway,
    private val storageGateway: StorageStatsGateway = UnwiredStorageGateway,
    private val settingsGateway: SettingsGateway = UnwiredSettingsGateway,
    private val trashGateway: TrashGateway = UnwiredTrashGateway,
    private val autoCompressGateway: AutoCompressGateway = UnwiredAutoCompressGateway,
    private val benchmarkGateway: BenchmarkGateway = UnwiredBenchmarkGateway,
    private val appUpdateGateway: AppUpdateGateway = UnwiredAppUpdateGateway,
    initialSettings: CompressSettings = CompressSettings(),
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    private val vmErrorHandler = CrashReporter.coroutineExceptionHandler("ViewModel") {
        _uiState.update { state ->
            state.copy(
                isInspectingSelection = false,
                isAutoScanRunning = false,
                update = state.update.copy(isChecking = false)
            )
        }
        emitUiEvent(MyCompressUiEvent.ShowMessage("Action failed safely — originals untouched."))
    }

    private val _uiState = MutableStateFlow(
        MyCompressUiState(
            settings = initialSettings,
            jobOptions = initialSettings.toJobOptions(),
            update = UpdateUiState(
                installedVersionName = appUpdateGateway.installedVersionName,
                installedVersionCode = appUpdateGateway.installedVersionCode
            )
        )
    )
    val uiState: StateFlow<MyCompressUiState> = _uiState.asStateFlow()

    // P2-79: one-shot events (delete consent, install, messages) must not
    // be silently dropped. A generous buffer with the default SUSPEND
    // overflow (never DROP_OLDEST) plus [emitUiEvent]'s suspending fallback
    // keeps every event until a collector receives it.
    private val _uiEvents = MutableSharedFlow<MyCompressUiEvent>(
        extraBufferCapacity = 64
    )
    val uiEvents: SharedFlow<MyCompressUiEvent> = _uiEvents.asSharedFlow()

    private fun emitUiEvent(event: MyCompressUiEvent) {
        if (!_uiEvents.tryEmit(event)) {
            // Buffer full / no collector yet (e.g. mid-rotation): park the
            // event in a coroutine that suspends until it is delivered.
            viewModelScope.launch { _uiEvents.emit(event) }
        }
    }

    private var hasInitializedJobFromSettings = false
    private var hasEvaluatedLaunchUpdateCheck = false
    private var lastStorageRefreshElapsedMs: Long = 0L

    // Synchronous in-flight guards: assigned before the coroutine body runs, so a
    // double-tap can never start a second check/download/batch/benchmark/scan.
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var batchStartJob: Job? = null
    // Monotonic batch run id source (P1-67); only touched on the main thread
    // (UI actions + gateway collectors), so a plain counter is enough.
    private var nextBatchRunId: Long = 0L
    private var benchmarkJob: Job? = null
    private var autoScanJob: Job? = null

    // Locally persisted settings awaiting their DataStore echo, and the slider-
    // preview window during which a stale settings emission must not snap the
    // preview back. Entries expire so a suppressed echo can never wedge updates.
    private val pendingLocalSettings = ArrayDeque<Pair<Long, CompressSettings>>()
    private var settingsPreviewUntilMs: Long = 0L

    init {
        observeGateways()
        // P1-23: re-surface delete consent persisted by an earlier run that
        // was never answered (notifications off/dismissed, process death).
        // Delayed past the launch splash so the system dialog does not pop
        // over it; the gateway emits on the existing consent flow.
        viewModelScope.launch(vmErrorHandler) {
            delay(1_500L)
            runCatching { batchGateway.surfacePendingDeleteConsent() }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    CrashReporter.recordNonFatal("surfacePendingDeleteConsent", err)
                }
        }
        refreshStorageStats(force = true)
        autoScanJob = viewModelScope.launch(vmErrorHandler) {
            // Defer expired-trash disk cleanup & MediaStore sampling until after the ~1s launch splash finishes
            kotlinx.coroutines.delay(1_300L)
            runCatching { trashGateway.purgeExpiredTrash() }
            refreshMediaSamples()
            // Catch files moved into watched folders while the app was closed
            val autoCount = try {
                runCatching {
                    autoCompressGateway.runImmediateScan(onFileDetected = {
                        _uiState.update { s -> s.copy(isAutoScanRunning = true) }
                    })
                }.getOrDefault(0)
            } finally {
                _uiState.update { it.copy(isAutoScanRunning = false) }
            }
            if (autoCount > 0) {
                _uiState.update { it.copy(autoConfettiCount = it.autoConfettiCount + 1) }
            }
        }
    }

    /**
     * Collects [flow] forever, restarting with backoff if collection throws, so
     * one transient failure (DB/DataStore hiccup) cannot permanently freeze
     * settings/totals/trash updates. Normal completion (unwired empty flows)
     * stops the loop instead of busy-recollecting.
     */
    private fun <T> launchCollector(flow: Flow<T>, onEach: suspend (T) -> Unit) {
        viewModelScope.launch(vmErrorHandler) {
            var backoffMs = 1_000L
            while (true) {
                try {
                    flow.collect { value ->
                        backoffMs = 1_000L
                        onEach(value)
                    }
                    break
                } catch (c: CancellationException) {
                    throw c
                } catch (err: Throwable) {
                    CrashReporter.recordNonFatal("collector", err)
                    delay(backoffMs)
                    backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
                }
            }
        }
    }

    private fun observeGateways() {
        launchCollector(storageGateway.savedTotals) { totals ->
            _uiState.update { if (it.savedTotals == totals) it else it.copy(savedTotals = totals) }
        }
        launchCollector(storageGateway.recentHistory) { history ->
            _uiState.update { if (it.recentHistory == history) it else it.copy(recentHistory = history) }
        }
        launchCollector(settingsGateway.settings) { settings ->
            // A stale emission must not overwrite a newer local edit or an
            // in-progress slider preview (which is not persisted yet).
            val nowMs = clockMillis()
            while (pendingLocalSettings.isNotEmpty() &&
                nowMs - pendingLocalSettings.first().first > 5_000L
            ) {
                pendingLocalSettings.removeFirst()
            }
            val pendingIndex = pendingLocalSettings.indexOfFirst { it.second == settings }
            val effectiveSettings = when {
                pendingIndex >= 0 -> {
                    repeat(pendingIndex + 1) { pendingLocalSettings.removeFirst() }
                    if (pendingLocalSettings.isEmpty()) settings else _uiState.value.settings
                }
                pendingLocalSettings.isNotEmpty() -> _uiState.value.settings
                nowMs < settingsPreviewUntilMs -> {
                    val preview = _uiState.value.settings
                    settings.copy(
                        accentPalette = preview.accentPalette,
                        customPrimaryArgb = preview.customPrimaryArgb,
                        useCustomSurfaceTint = preview.useCustomSurfaceTint,
                        defaultPreset = preview.defaultPreset,
                        customQuality = preview.customQuality,
                        defaultMaxResolution = preview.defaultMaxResolution,
                        videoPreset = preview.videoPreset,
                        videoCustomBitrateKbps = preview.videoCustomBitrateKbps,
                        customVideoBitrateKbps = preview.customVideoBitrateKbps,
                        videoMaxResolution = preview.videoMaxResolution
                    )
                }
                else -> settings
            }
            _uiState.update { current ->
                val updatedJobOptions = if (!hasInitializedJobFromSettings &&
                    current.batchState == BatchRunState.IDLE
                ) {
                    hasInitializedJobFromSettings = true
                    effectiveSettings.toJobOptions()
                } else {
                    current.jobOptions
                }
                if (current.settings == effectiveSettings && current.jobOptions == updatedJobOptions) {
                    current
                } else {
                    current.copy(settings = effectiveSettings, jobOptions = updatedJobOptions)
                }
            }

                // Wait for persisted DataStore settings before evaluating launch auto-check so
                // if the user turned "Check for updates" OFF, zero network packets are ever sent.
            if (!hasEvaluatedLaunchUpdateCheck) {
                hasEvaluatedLaunchUpdateCheck = true
                maybeRunSilentLaunchUpdateCheck(settings)
            }
        }
        launchCollector(batchGateway.batchProgress) { snapshot ->
            // A run that reaches RUNNING/COMPLETED without startBatch() (e.g.
            // gateway-restored) still needs a fresh id, or an identical repeat
            // batch would reuse the last confetti key (P1-67).
            val prev = _uiState.value
            val runId = when {
                snapshot.runState == BatchRunState.RUNNING &&
                    prev.batchState != BatchRunState.RUNNING &&
                    prev.batchState != BatchRunState.PAUSED -> ++nextBatchRunId
                snapshot.runState == BatchRunState.COMPLETED &&
                    (prev.batchState == BatchRunState.RUNNING ||
                        prev.batchState == BatchRunState.PAUSED) &&
                    prev.batchRunId == 0L -> ++nextBatchRunId
                else -> prev.batchRunId
            }
            _uiState.update { current ->
                current.copy(
                    batchState = snapshot.runState,
                    files = snapshot.files,
                    completedCount = snapshot.completedCount,
                    totalActionableCount = snapshot.totalActionableCount,
                    batchSavedBytes = snapshot.batchSavedBytes,
                    batchRunId = runId
                )
            }
            if (snapshot.runState == BatchRunState.COMPLETED) {
                refreshStorageStats()
            }
        }
        launchCollector(batchGateway.deleteConsentRequests) { intentSender ->
            emitUiEvent(MyCompressUiEvent.RequestSystemDeleteConsent(intentSender))
        }
        launchCollector(trashGateway.trashItems) { items ->
            _uiState.update { it.copy(trashItems = items) }
        }
        launchCollector(autoCompressGateway.watchedFolders) { folders ->
            _uiState.update { it.copy(watchedFolders = folders) }
        }
    }

    fun showUserMessage(message: String) {
        emitUiEvent(MyCompressUiEvent.ShowMessage(message))
    }

    fun updateBatteryOptimizationStatus(ignored: Boolean) {
        _uiState.update {
            if (it.isBatteryOptimizationIgnored == ignored) it else it.copy(isBatteryOptimizationIgnored = ignored)
        }
    }

    // ========================================================================
    // In-App Self-Update Actions (6h Throttled Auto-Check, Manual Check, Verify & Install)
    // ========================================================================

    private fun maybeRunSilentLaunchUpdateCheck(persistedSettings: CompressSettings) {
        if (!persistedSettings.checkUpdatesEnabled) return
        // P2-77: the AUTOMATIC launch check is throttled to once per
        // 6 hours using the persisted timestamp (previously written but
        // never read). A manual "Check now" always runs immediately.
        // NOTE: this replaces the earlier check-on-every-launch behaviour
        // for automatic checks only.
        viewModelScope.launch(vmErrorHandler) {
            // Defer network TLS handshake until after the ~1s launch splash completes
            kotlinx.coroutines.delay(1_400L)
            val settings = _uiState.value.settings
            if (!settings.checkUpdatesEnabled) return@launch
            // Yasin's explicit rule: check on every launch, no throttle.
            performUpdateCheck(manual = false)
        }
    }

    fun updateCheckUpdatesEnabled(enabled: Boolean) {
        persistSettings { it.copy(checkUpdatesEnabled = enabled) }
        if (!enabled) {
            // Actually stop in-flight work, not just its UI state, so no
            // download continues and no install prompt appears afterwards.
            updateCheckJob?.cancel()
            updateDownloadJob?.cancel()
            _uiState.update { state ->
                state.copy(
                    update = state.update.copy(
                        isChecking = false,
                        downloadState = UpdateDownloadState.Idle
                    )
                )
            }
        }
    }

    fun checkForUpdatesManually() {
        val currentSettings = _uiState.value.settings
        if (!currentSettings.checkUpdatesEnabled) {
            // Hard rule: when toggle is OFF, make ZERO network calls
            emitUiEvent(MyCompressUiEvent.ShowMessage("Turn on 'Check for updates' first."))
            return
        }
        performUpdateCheck(manual = true)
    }

    /** Re-hashes a cached APK; a name/existence check alone is never trusted. */
    private suspend fun isCachedApkVerified(file: File, expectedSha256: String): Boolean =
        withContext(Dispatchers.IO) {
            AppUpdateParser.isApkSha256Verified(file, expectedSha256)
        }

    private fun performUpdateCheck(manual: Boolean) {
        val snapshot = _uiState.value
        if (!snapshot.settings.checkUpdatesEnabled) return
        if (snapshot.update.isChecking || updateCheckJob?.isActive == true) return
        _uiState.update { it.copy(update = it.update.copy(isChecking = true)) }

        updateCheckJob = viewModelScope.launch(vmErrorHandler) {

            val now = clockMillis()
            val outcome = runCatching {
                appUpdateGateway.checkForUpdate(
                    checkUpdatesEnabled = _uiState.value.settings.checkUpdatesEnabled
                )
            }.getOrElse { err ->
                if (err is CancellationException) throw err
                UpdateCheckOutcome.Failed(err.message ?: "Error")
            }

            // Record the timestamp only after a SUCCESSFUL check, so the
            // 6-hour automatic throttle (P2-77) never suppresses retries
            // after an offline/failed launch check. Manual checks are
            // never throttled and reset the dismissed version as before.
            if (outcome !is UpdateCheckOutcome.Disabled) {
                val succeeded = outcome is UpdateCheckOutcome.UpdateAvailable ||
                    outcome is UpdateCheckOutcome.UpToDate
                persistSettings { s ->
                    val resetDismissed = if (manual) 0 else s.dismissedUpdateVersionCode
                    s.copy(
                        lastUpdateCheckEpochMillis = if (succeeded) now
                        else s.lastUpdateCheckEpochMillis,
                        dismissedUpdateVersionCode = resetDismissed
                    )
                }
            }

            when (outcome) {
                is UpdateCheckOutcome.UpdateAvailable -> {
                    val keepReady = _uiState.value.update.downloadState
                        as? UpdateDownloadState.ReadyToInstall
                    val cachedVerified = keepReady != null &&
                        keepReady.versionName == outcome.release.versionName &&
                        isCachedApkVerified(File(keepReady.apkFilePath), outcome.release.sha256)
                    if (keepReady != null && !cachedVerified) {
                        runCatching { File(keepReady.apkFilePath).delete() }
                    }
                    _uiState.update { state ->
                        val nextDownloadState = if (cachedVerified && keepReady != null &&
                            state.settings.checkUpdatesEnabled
                        ) {
                            keepReady
                        } else {
                            UpdateDownloadState.Idle
                        }
                        state.copy(
                            update = state.update.copy(
                                isChecking = false,
                                availableUpdate = outcome.release,
                                downloadState = nextDownloadState
                            )
                        )
                    }
                    if (manual) {
                        emitUiEvent(
                            MyCompressUiEvent.ShowMessage("Update v${outcome.release.versionName} available!")
                        )
                    }
                }
                is UpdateCheckOutcome.UpToDate -> {
                    _uiState.update { state ->
                        state.copy(
                            update = state.update.copy(
                                isChecking = false,
                                availableUpdate = null,
                                downloadState = UpdateDownloadState.Idle
                            )
                        )
                    }
                    if (manual) {
                        emitUiEvent(
                            MyCompressUiEvent.ShowMessage("Up to date (v${appUpdateGateway.installedVersionName}).")
                        )
                    }
                }
                is UpdateCheckOutcome.Failed -> {
                    _uiState.update { state ->
                        state.copy(update = state.update.copy(isChecking = false))
                    }
                    // Silent on launch auto-check; concise feedback only when user tapped "Check now"
                    if (manual) {
                        emitUiEvent(
                            MyCompressUiEvent.ShowMessage("Could not check for updates right now.")
                        )
                    }
                }
                is UpdateCheckOutcome.Disabled -> {
                    _uiState.update { state ->
                        state.copy(update = state.update.copy(isChecking = false))
                    }
                }
            }
        }.also { job ->
            job.invokeOnCompletion { cause ->
                if (cause is CancellationException) {
                    _uiState.update { it.copy(update = it.update.copy(isChecking = false)) }
                }
            }
        }
    }

    fun dismissAvailableUpdate() {
        val versionCode = _uiState.value.update.availableUpdate?.versionCode ?: return
        // "Later" must stop an in-flight download too, or the install prompt
        // would still appear after the user dismissed the update.
        updateDownloadJob?.cancel()
        persistSettings { it.copy(dismissedUpdateVersionCode = versionCode) }
        _uiState.update { state ->
            state.copy(update = state.update.copy(downloadState = UpdateDownloadState.Idle))
        }
    }

    fun startUpdateDownloadAndInstall() {
        val snapshot = _uiState.value
        if (!snapshot.settings.checkUpdatesEnabled) return
        val release = snapshot.update.availableUpdate ?: return
        val currentDownload = snapshot.update.downloadState
        if (currentDownload is UpdateDownloadState.Downloading) return
        if (updateDownloadJob?.isActive == true) return

        if (currentDownload is UpdateDownloadState.ReadyToInstall &&
            currentDownload.versionName == release.versionName
        ) {
            // Never install a cached APK on name alone: re-verify its SHA-256
            // against the manifest first; on mismatch delete and re-download.
            updateDownloadJob = viewModelScope.launch(vmErrorHandler) {
                val cached = File(currentDownload.apkFilePath)
                if (isCachedApkVerified(cached, release.sha256)) {
                    if (_uiState.value.settings.checkUpdatesEnabled &&
                        _uiState.value.settings.dismissedUpdateVersionCode < release.versionCode
                    ) {
                        emitUiEvent(
                            MyCompressUiEvent.InstallVerifiedUpdateApk(
                                currentDownload.apkFilePath,
                                release.sha256
                            )
                        )
                    }
                } else {
                    runCatching { cached.delete() }
                    _uiState.update { state ->
                        state.copy(update = state.update.copy(
                            downloadState = UpdateDownloadState.Idle))
                    }
                    updateDownloadJob = null
                    beginUpdateDownload(release)
                }
            }
            return
        }

        beginUpdateDownload(release)
    }

    private fun beginUpdateDownload(release: UpdateReleaseInfo) {
        if (updateDownloadJob?.isActive == true) return
        updateDownloadJob = viewModelScope.launch(vmErrorHandler) {
            _uiState.update { state ->
                state.copy(
                    update = state.update.copy(
                        downloadState = UpdateDownloadState.Downloading(
                            progressFraction = 0f,
                            downloadedBytes = 0L,
                            totalBytes = 0L
                        )
                    )
                )
            }

            val result = appUpdateGateway.downloadAndVerifyUpdate(
                release = release,
                checkUpdatesEnabled = _uiState.value.settings.checkUpdatesEnabled,
                onProgress = { prog ->
                    _uiState.update { state ->
                        if (state.update.downloadState !is UpdateDownloadState.Downloading) {
                            state
                        } else {
                            state.copy(
                                update = state.update.copy(
                                    downloadState = UpdateDownloadState.Downloading(
                                        progressFraction = prog.fraction,
                                        downloadedBytes = prog.downloadedBytes,
                                        totalBytes = prog.totalBytes
                                    )
                                )
                            )
                        }
                    }
                }
            )

            when (result) {
                is VerifiedApkOutcome.Verified -> {
                    val path = result.apkFile.absolutePath
                    val stillWanted = _uiState.value.settings.checkUpdatesEnabled &&
                        _uiState.value.settings.dismissedUpdateVersionCode < release.versionCode &&
                        _uiState.value.update.availableUpdate?.versionCode == release.versionCode
                    if (!stillWanted) {
                        // Turned off / dismissed while downloading: no prompt.
                        _uiState.update { state ->
                            state.copy(update = state.update.copy(
                                downloadState = UpdateDownloadState.Idle))
                        }
                        return@launch
                    }
                    _uiState.update { state ->
                        state.copy(
                            update = state.update.copy(
                                downloadState = UpdateDownloadState.ReadyToInstall(
                                    apkFilePath = path,
                                    versionName = release.versionName
                                )
                            )
                        )
                    }
                    emitUiEvent(
                        MyCompressUiEvent.InstallVerifiedUpdateApk(path, release.sha256)
                    )
                }
                is VerifiedApkOutcome.Sha256Mismatch -> {
                    val errText = "SHA-256 verification failed — file deleted."
                    _uiState.update { state ->
                        state.copy(
                            update = state.update.copy(
                                downloadState = UpdateDownloadState.Error(errText)
                            )
                        )
                    }
                    emitUiEvent(MyCompressUiEvent.ShowMessage(errText))
                }
                is VerifiedApkOutcome.Failed -> {
                    _uiState.update { state ->
                        state.copy(
                            update = state.update.copy(
                                downloadState = UpdateDownloadState.Error(result.reason)
                            )
                        )
                    }
                    emitUiEvent(MyCompressUiEvent.ShowMessage(result.reason))
                }
            }
        }.also { job ->
            job.invokeOnCompletion { cause ->
                if (cause is CancellationException) {
                    _uiState.update { state ->
                        if (state.update.downloadState is UpdateDownloadState.Downloading) {
                            state.copy(update = state.update.copy(
                                downloadState = UpdateDownloadState.Idle))
                        } else {
                            state
                        }
                    }
                }
            }
        }
    }

    // ========================================================================
    // Storage & Selection Actions (Unlimited photos, 4K+ videos, & files)
    // ========================================================================

    fun refreshStorageStats(force: Boolean = false) {
        val now = clockMillis()
        if (!force && lastStorageRefreshElapsedMs > 0L && (now - lastStorageRefreshElapsedMs) in 0L until 1_500L) {
            return
        }
        lastStorageRefreshElapsedMs = now
        viewModelScope.launch(vmErrorHandler) {
            val overview = runCatching { storageGateway.getDeviceStorageOverview() }
                .getOrDefault(StorageOverview())
            _uiState.update {
                if (it.storageOverview == overview) it else it.copy(storageOverview = overview)
            }
        }
    }

    fun refreshMediaSamples() {
        viewModelScope.launch(vmErrorHandler) {
            val sampled = runCatching { storageGateway.sampleDeviceMediaStats() }
                .getOrDefault(MediaSampleStats())
            _uiState.update { current ->
                if (current.mediaSamples == sampled) current else current.copy(mediaSamples = sampled)
            }
        }
    }

    fun onFilesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(vmErrorHandler) {
            _uiState.update { it.copy(isInspectingSelection = true) }
            val inspected = runCatching { batchGateway.inspectFiles(uris) }
                .onFailure { CrashReporter.recordNonFatal("onFilesPicked", it) }
                .getOrElse {
                    _uiState.update { s -> s.copy(isInspectingSelection = false) }
                    emitUiEvent(MyCompressUiEvent.ShowMessage("Could not read selected files."))
                    return@launch
                }
            applyInspectedSelection(inspected, emptyHint = "No readable files in selection.")
        }
    }

    fun onFolderPicked(treeUri: Uri?) {
        if (treeUri == null) return
        viewModelScope.launch(vmErrorHandler) {
            _uiState.update { it.copy(isInspectingSelection = true) }
            val inspected = runCatching { batchGateway.inspectFolder(treeUri) }
                .onFailure { CrashReporter.recordNonFatal("onFolderPicked", it) }
                .getOrElse {
                    _uiState.update { s -> s.copy(isInspectingSelection = false) }
                    emitUiEvent(MyCompressUiEvent.ShowMessage("Could not open folder."))
                    return@launch
                }
            applyInspectedSelection(inspected, emptyHint = "Selected folder is empty.")
        }
    }

    private fun applyInspectedSelection(items: List<CompressFileItem>, emptyHint: String) {
        val options = _uiState.value.settings.toJobOptions()
        val actionable = countActionableItems(items, options.skipDuplicates)
        _uiState.update { current ->
            current.copy(
                isInspectingSelection = false,
                files = items,
                batchState = if (items.isEmpty()) BatchRunState.IDLE else BatchRunState.READY,
                completedCount = 0,
                totalActionableCount = actionable,
                batchSavedBytes = 0L,
                jobOptions = options
            )
        }
        if (items.isNotEmpty()) {
            emitUiEvent(MyCompressUiEvent.OpenCompressSetup)
        } else {
            emitUiEvent(MyCompressUiEvent.ShowMessage(emptyHint))
        }
    }

    private fun countActionableItems(items: List<CompressFileItem>, skipDuplicates: Boolean): Int {
        return items.count { item ->
            val compressibleKind = item.kind == MediaKind.IMAGE ||
                item.kind == MediaKind.VIDEO ||
                item.kind == MediaKind.ARCHIVE_CANDIDATE
            compressibleKind && !(skipDuplicates && item.isDuplicate)
        }
    }

    // ========================================================================
    // Per-Batch Compress Screen Option Updates (Live MB-Saved Preview)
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
        val clamped = quality.coerceIn(10, 100)
        val linkedRes = QualityResolutionLink.resolutionForPhotoQuality(clamped)
        _uiState.update { current ->
            current.copy(
                jobOptions = current.jobOptions.copy(
                    preset = QualityPreset.CUSTOM,
                    quality = clamped,
                    maxResolution = linkedRes
                )
            )
        }
    }

    fun setJobMaxResolution(maxResolution: MaxResolution) {
        val linkedQuality = QualityResolutionLink.qualityForResolution(maxResolution)
        _uiState.update { current ->
            current.copy(
                jobOptions = current.jobOptions.copy(
                    preset = QualityPreset.CUSTOM,
                    quality = linkedQuality,
                    maxResolution = maxResolution
                )
            )
        }
    }

    fun setJobTargetPhotoSizeKb(targetKb: Int?) {
        _uiState.update { current ->
            current.copy(jobOptions = current.jobOptions.copy(targetPhotoSizeKb = targetKb?.takeIf { it > 0 }))
        }
    }

    fun selectJobVideoPreset(preset: VideoQualityPreset) {
        _uiState.update { current ->
            val customKbps = if (preset == VideoQualityPreset.CUSTOM) {
                current.jobOptions.customVideoBitrateKbps ?: current.settings.videoCustomBitrateKbps
            } else {
                null
            }
            current.copy(
                jobOptions = current.jobOptions.copy(
                    videoPreset = preset,
                    customVideoBitrateKbps = customKbps
                )
            )
        }
    }

    fun setJobVideoBitrateKbps(bitrateKbps: Int?) {
        _uiState.update { current ->
            if (bitrateKbps != null && bitrateKbps > 0) {
                val clamped = CustomVideoBitrate.clamp(bitrateKbps)
                val linkedRes = QualityResolutionLink.resolutionForVideoBitrateKbps(clamped)
                current.copy(
                    jobOptions = current.jobOptions.copy(
                        videoPreset = VideoQualityPreset.CUSTOM,
                        customVideoBitrateKbps = clamped,
                        videoMaxResolution = linkedRes
                    )
                )
            } else {
                val preset = if (current.jobOptions.videoPreset == VideoQualityPreset.CUSTOM) {
                    VideoQualityPreset.BALANCED
                } else {
                    current.jobOptions.videoPreset
                }
                current.copy(
                    jobOptions = current.jobOptions.copy(
                        videoPreset = preset,
                        customVideoBitrateKbps = null
                    )
                )
            }
        }
    }

    fun setJobVideoMaxResolution(maxResolution: MaxResolution) {
        val linkedKbps = QualityResolutionLink.videoBitrateKbpsForResolution(maxResolution)
        _uiState.update { current ->
            current.copy(
                jobOptions = current.jobOptions.copy(
                    videoPreset = VideoQualityPreset.CUSTOM,
                    customVideoBitrateKbps = linkedKbps,
                    videoMaxResolution = maxResolution
                )
            )
        }
    }

    fun setJobVideoCodec(codec: VideoCodec) {
        _uiState.update { current ->
            current.copy(jobOptions = current.jobOptions.copy(preferHevcHardware = codec.preferHevc))
        }
    }

    fun setJobRemoveVideoAudio(removeAudio: Boolean) {
        _uiState.update { current ->
            current.copy(jobOptions = current.jobOptions.copy(removeVideoAudio = removeAudio))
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

    fun setJobSkipDuplicates(skipDuplicates: Boolean) {
        _uiState.update { current ->
            val newActionable = countActionableItems(current.files, skipDuplicates)
            current.copy(
                totalActionableCount = newActionable,
                jobOptions = current.jobOptions.copy(skipDuplicates = skipDuplicates)
            )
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
        if (batchStartJob?.isActive == true ||
            snapshot.batchState == BatchRunState.RUNNING ||
            snapshot.batchState == BatchRunState.PAUSED
        ) return
        val actionable = countActionableItems(snapshot.files, snapshot.jobOptions.skipDuplicates)
        if (actionable == 0) {
            emitUiEvent(
                MyCompressUiEvent.ShowMessage("All selected files are already compressed or duplicates.")
            )
            return
        }
        _uiState.update {
            it.copy(
                batchState = BatchRunState.RUNNING,
                totalActionableCount = actionable,
                batchRunId = ++nextBatchRunId
            )
        }
        batchStartJob = viewModelScope.launch(vmErrorHandler) {
            runCatching {
                batchGateway.startBatch(
                    items = snapshot.files,
                    options = snapshot.jobOptions,
                    settings = snapshot.settings
                )
            }.onFailure { err ->
                CrashReporter.recordNonFatal("startBatch", err)
                _uiState.update { state -> state.copy(batchState = BatchRunState.READY) }
                emitUiEvent(MyCompressUiEvent.ShowMessage("Could not start compression."))
            }
        }
    }

    // P2-82: each control is only valid from its own state(s). Calling the
    // gateway from the wrong state (e.g. pause while IDLE) set flags that
    // poisoned the next batch, and cancel while IDLE falsely showed
    // CANCELLED. State only changes after the gateway call succeeds.
    fun pauseBatch() {
        if (_uiState.value.batchState != BatchRunState.RUNNING) return
        viewModelScope.launch(vmErrorHandler) {
            val ok = runCatching { batchGateway.pauseBatch() }
                .onFailure { err -> if (err is CancellationException) throw err }
                .isSuccess
            if (ok) {
                _uiState.update { current ->
                    if (current.batchState == BatchRunState.RUNNING) {
                        current.copy(batchState = BatchRunState.PAUSED)
                    } else {
                        current
                    }
                }
            }
        }
    }

    fun resumeBatch() {
        if (_uiState.value.batchState != BatchRunState.PAUSED) return
        viewModelScope.launch(vmErrorHandler) {
            val ok = runCatching { batchGateway.resumeBatch() }
                .onFailure { err -> if (err is CancellationException) throw err }
                .isSuccess
            if (ok) {
                _uiState.update { current ->
                    if (current.batchState == BatchRunState.PAUSED) {
                        current.copy(batchState = BatchRunState.RUNNING)
                    } else {
                        current
                    }
                }
            }
        }
    }

    fun cancelBatch() {
        val state = _uiState.value.batchState
        if (state != BatchRunState.RUNNING && state != BatchRunState.PAUSED) return
        viewModelScope.launch(vmErrorHandler) {
            val ok = runCatching { batchGateway.cancelBatch() }
                .onFailure { err -> if (err is CancellationException) throw err }
                .isSuccess
            if (ok) {
                _uiState.update { current ->
                    if (current.batchState == BatchRunState.RUNNING ||
                        current.batchState == BatchRunState.PAUSED
                    ) {
                        current.copy(batchState = BatchRunState.CANCELLED)
                    } else {
                        current
                    }
                }
                refreshStorageStats()
            }
        }
    }

    fun clearBatchList() {
        // Clearing mid-run would silently cancel the batch; the user must
        // Cancel first. READY/COMPLETED/CANCELLED/IDLE may be dismissed.
        val state = _uiState.value.batchState
        if (state == BatchRunState.RUNNING || state == BatchRunState.PAUSED) return
        viewModelScope.launch(vmErrorHandler) {
            val ok = runCatching { batchGateway.clearBatch() }
                .onFailure { err -> if (err is CancellationException) throw err }
                .isSuccess
            if (ok) {
                _uiState.update { current ->
                    if (current.batchState == BatchRunState.RUNNING ||
                        current.batchState == BatchRunState.PAUSED
                    ) {
                        current
                    } else {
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
        }
    }

    fun onSystemDeleteConsentResult(granted: Boolean) {
        viewModelScope.launch(vmErrorHandler) {
            runCatching { batchGateway.onSystemDeleteConsentResult(granted) }
        }
    }

    // ========================================================================
    // Target-Folder Auto-Compress Actions
    // ========================================================================

    fun onAutoCompressFolderPicked(treeUri: Uri?) {
        if (treeUri == null) return
        viewModelScope.launch(vmErrorHandler) {
            val added = autoCompressGateway.addTargetFolder(treeUri, compressExistingNow = true)
            if (added != null) {
                emitUiEvent(
                    MyCompressUiEvent.ShowMessage("Auto-compress watching ${added.displayName} — existing + new files.")
                )
            } else {
                emitUiEvent(
                    MyCompressUiEvent.ShowMessage("Cannot watch restricted system folder.")
                )
            }
        }
    }

    fun setWatchedFolderEnabled(folderId: String, enabled: Boolean) {
        viewModelScope.launch(vmErrorHandler) {
            autoCompressGateway.setFolderEnabled(folderId, enabled)
        }
    }

    fun removeWatchedFolder(folderId: String) {
        viewModelScope.launch(vmErrorHandler) {
            val removed = runCatching { autoCompressGateway.removeTargetFolder(folderId) }
                .onFailure { err -> if (err is CancellationException) throw err }
                .getOrDefault(false)
            emitUiEvent(
                MyCompressUiEvent.ShowMessage(
                    if (removed) "Removed folder from auto-compress."
                    else "Could not remove folder from auto-compress."
                )
            )
        }
    }

    init {
        // Foreground auto-detect: silent scan every 45s while app is open,
        // so new files are caught without manual Scan (WorkManager content
        // trigger can be delayed/blocked by OEM battery managers).
        viewModelScope.launch(vmErrorHandler) {
            while (true) {
                kotlinx.coroutines.delay(45_000L)
                if (_uiState.value.watchedFolders.any { it.enabled }) {
                    runAutoCompressScanNow(silent = true)
                }
            }
        }
    }

    fun runAutoCompressScanNow(silent: Boolean = false) {
        if (_uiState.value.isAutoScanRunning || autoScanJob?.isActive == true) return
        autoScanJob = viewModelScope.launch(vmErrorHandler) {
            // Manual Scan tap gets instant feedback; silent (resume) scan stays
            // invisible until a new file is actually detected
            if (!silent) {
                _uiState.update { it.copy(isAutoScanRunning = true) }
            }
            val compressedCount = try {
                kotlinx.coroutines.withTimeoutOrNull(600_000L) {
                    runCatching {
                        autoCompressGateway.runImmediateScan(onFileDetected = {
                            _uiState.update { s -> s.copy(isAutoScanRunning = true) }
                        })
                    }.getOrDefault(0)
                } ?: 0
            } finally {
                _uiState.update { it.copy(isAutoScanRunning = false) }
            }
            refreshStorageStats()
            if (compressedCount > 0) {
                _uiState.update { it.copy(autoConfettiCount = it.autoConfettiCount + 1) }
            }
            val msg = if (compressedCount > 0) {
                "Auto-compressed $compressedCount new file(s)."
            } else {
                "No new files found in watched folders."
            }
            if (!silent || compressedCount > 0) {
                emitUiEvent(MyCompressUiEvent.ShowMessage(msg))
            }
        }
    }

    // ========================================================================
    // Theme, Destination Folder & Persisted Settings Actions
    // ========================================================================

    fun updateBackgroundTheme(theme: String) {
        persistSettings { it.copy(backgroundTheme = theme) }
    }

    fun updateThemeMode(mode: AppThemeMode) {
        persistSettings { it.copy(themeMode = mode) }
    }

    fun updateAccentPalette(palette: AccentPalette) {
        persistSettings { current ->
            val syncedPrimary = if (palette != AccentPalette.CUSTOM && palette != AccentPalette.DYNAMIC) {
                (0xFF shl 24) or (palette.swatchHex.toInt() and 0x00FFFFFF)
            } else {
                current.customPrimaryArgb
            }
            current.copy(
                accentPalette = palette,
                customPrimaryArgb = syncedPrimary
            )
        }
    }

    /**
     * Updates the active primary/accent color in-memory immediately (zero DataStore disk I/O)
     * so dragging Hue/Saturation/Value sliders previews across the whole app at locked 60fps.
     */
    fun previewCustomPrimaryColor(argb: Int) {
        settingsPreviewUntilMs = clockMillis() + 1_500L
        val opaque = (0xFF shl 24) or (argb and 0x00FFFFFF)
        _uiState.update { state ->
            if (state.settings.accentPalette == AccentPalette.CUSTOM &&
                state.settings.customPrimaryArgb == opaque &&
                !state.settings.useCustomSurfaceTint
            ) {
                state
            } else {
                state.copy(
                    settings = state.settings.copy(
                        accentPalette = AccentPalette.CUSTOM,
                        customPrimaryArgb = opaque,
                        useCustomSurfaceTint = false
                    )
                )
            }
        }
    }

    fun commitCustomPrimaryColor(argb: Int) {
        val opaque = (0xFF shl 24) or (argb and 0x00FFFFFF)
        persistSettings {
            it.copy(
                accentPalette = AccentPalette.CUSTOM,
                customPrimaryArgb = opaque,
                useCustomSurfaceTint = false
            )
        }
    }

    fun onOutputBaseFolderPicked(treeUri: Uri?) {
        if (treeUri == null) return
        val folderName = DefaultAutoCompressGateway.resolveReadableFolderName(treeUri, null)
        val label = if (folderName.endsWith("Compressed", ignoreCase = true)) {
            folderName
        } else {
            "$folderName/Compressed"
        }
        persistSettings {
            it.copy(
                outputBaseTreeUri = treeUri.toString(),
                outputBaseLabel = label
            )
        }
        emitUiEvent(MyCompressUiEvent.ShowMessage("Destination set to $label"))
    }

    fun resetOutputBaseFolderToDefault() {
        persistSettings {
            it.copy(
                outputBaseTreeUri = null,
                outputBaseLabel = CompressSettings.DEFAULT_COMPRESSED_FOLDER_LABEL
            )
        }
        emitUiEvent(
            MyCompressUiEvent.ShowMessage("Destination reset to ${CompressSettings.DEFAULT_COMPRESSED_FOLDER_LABEL}")
        )
    }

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

    /**
     * In-memory 60fps live update while dragging the Photos quality slider (zero DataStore disk I/O),
     * auto-attaching the linked resolution tier.
     */
    fun previewDefaultCustomQuality(quality: Int) {
        settingsPreviewUntilMs = clockMillis() + 1_500L
        val clamped = quality.coerceIn(10, 100)
        val linkedRes = QualityResolutionLink.resolutionForPhotoQuality(clamped)
        _uiState.update { state ->
            if (state.settings.defaultPreset == QualityPreset.CUSTOM &&
                state.settings.customQuality == clamped &&
                state.settings.defaultMaxResolution == linkedRes
            ) {
                state
            } else {
                val updated = state.settings.copy(
                    defaultPreset = QualityPreset.CUSTOM,
                    customQuality = clamped,
                    defaultMaxResolution = linkedRes
                )
                val syncJob = if (state.batchState == BatchRunState.IDLE) updated.toJobOptions() else state.jobOptions
                state.copy(settings = updated, jobOptions = syncJob)
            }
        }
    }

    fun updateDefaultCustomQuality(quality: Int) {
        val clamped = quality.coerceIn(10, 100)
        val linkedRes = QualityResolutionLink.resolutionForPhotoQuality(clamped)
        persistSettings { current ->
            current.copy(
                defaultPreset = QualityPreset.CUSTOM,
                customQuality = clamped,
                defaultMaxResolution = linkedRes
            )
        }
    }

    fun updateDefaultMaxResolution(resolution: MaxResolution) {
        val linkedQuality = QualityResolutionLink.qualityForResolution(resolution)
        persistSettings {
            it.copy(
                defaultPreset = QualityPreset.CUSTOM,
                customQuality = linkedQuality,
                defaultMaxResolution = resolution
            )
        }
    }

    fun updateTargetPhotoSizeKb(targetKb: Int?) {
        persistSettings { it.copy(targetPhotoSizeKb = targetKb?.takeIf { kb -> kb > 0 }) }
    }

    fun updateVideoPreset(preset: VideoQualityPreset) {
        persistSettings { current ->
            current.copy(
                videoPreset = preset,
                customVideoBitrateKbps = if (preset == VideoQualityPreset.CUSTOM) {
                    CustomVideoBitrate.clamp(current.videoCustomBitrateKbps)
                } else {
                    null
                }
            )
        }
    }

    /**
     * In-memory 60fps live update while dragging the Videos bitrate slider (zero DataStore disk I/O),
     * auto-attaching the linked video resolution tier.
     */
    fun previewVideoCustomBitrateKbps(bitrateKbps: Int) {
        settingsPreviewUntilMs = clockMillis() + 1_500L
        val clamped = CustomVideoBitrate.clamp(bitrateKbps)
        val linkedRes = QualityResolutionLink.resolutionForVideoBitrateKbps(clamped)
        _uiState.update { state ->
            if (state.settings.videoPreset == VideoQualityPreset.CUSTOM &&
                state.settings.videoCustomBitrateKbps == clamped &&
                state.settings.videoMaxResolution == linkedRes
            ) {
                state
            } else {
                val updated = state.settings.copy(
                    videoPreset = VideoQualityPreset.CUSTOM,
                    videoCustomBitrateKbps = clamped,
                    customVideoBitrateKbps = clamped,
                    videoMaxResolution = linkedRes
                )
                val syncJob = if (state.batchState == BatchRunState.IDLE) updated.toJobOptions() else state.jobOptions
                state.copy(settings = updated, jobOptions = syncJob)
            }
        }
    }

    fun updateVideoCustomBitrateKbps(bitrateKbps: Int) {
        val clamped = CustomVideoBitrate.clamp(bitrateKbps)
        val linkedRes = QualityResolutionLink.resolutionForVideoBitrateKbps(clamped)
        persistSettings { current ->
            current.copy(
                videoPreset = VideoQualityPreset.CUSTOM,
                videoCustomBitrateKbps = clamped,
                customVideoBitrateKbps = clamped,
                videoMaxResolution = linkedRes
            )
        }
    }

    fun updateVideoMaxResolution(resolution: MaxResolution) {
        val linkedKbps = QualityResolutionLink.videoBitrateKbpsForResolution(resolution)
        persistSettings {
            it.copy(
                videoPreset = VideoQualityPreset.CUSTOM,
                videoCustomBitrateKbps = linkedKbps,
                customVideoBitrateKbps = linkedKbps,
                videoMaxResolution = resolution
            )
        }
    }

    fun updateVideoCodec(codec: VideoCodec) {
        persistSettings { it.copy(preferHevcHardware = codec.preferHevc) }
    }

    fun updateRemoveVideoAudio(removeAudio: Boolean) {
        persistSettings { it.copy(removeVideoAudio = removeAudio) }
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

    fun updateDefaultSkipDuplicates(skipDuplicates: Boolean) {
        persistSettings { it.copy(skipDuplicatesByDefault = skipDuplicates) }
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

    fun updateAutoChargingOnly(chargingOnly: Boolean) {
        persistSettings { it.copy(autoChargingOnly = chargingOnly) }
        viewModelScope.launch(vmErrorHandler) {
            autoCompressGateway.syncWorkSchedule(chargingOnly, _uiState.value.settings.autoIdleOnly)
        }
    }

    fun updateAutoIdleOnly(idleOnly: Boolean) {
        persistSettings { it.copy(autoIdleOnly = idleOnly) }
        viewModelScope.launch(vmErrorHandler) {
            autoCompressGateway.syncWorkSchedule(_uiState.value.settings.autoChargingOnly, idleOnly)
        }
    }

    fun exportSettingsBackup(writeJsonToDestination: suspend (String) -> Boolean) {
        viewModelScope.launch(vmErrorHandler) {
            val ok = withContext(Dispatchers.IO) {
                val json = settingsGateway.exportBackupJson()
                writeJsonToDestination(json)
            }
            emitUiEvent(
                MyCompressUiEvent.ShowMessage(
                    if (ok) "Settings backup exported." else "Could not export settings."
                )
            )
        }
    }

    fun importSettingsBackup(readJsonFromSource: suspend () -> String?) {
        viewModelScope.launch(vmErrorHandler) {
            val ok = withContext(Dispatchers.IO) {
                val json = readJsonFromSource() ?: return@withContext false
                settingsGateway.importBackupJson(json)
            }
            if (ok) {
                pendingLocalSettings.clear()
                settingsPreviewUntilMs = 0L
                val s = _uiState.value.settings
                autoCompressGateway.syncWorkSchedule(s.autoChargingOnly, s.autoIdleOnly)
            }
            emitUiEvent(
                MyCompressUiEvent.ShowMessage(
                    if (ok) "Settings restored from backup." else "Invalid settings backup file."
                )
            )
        }
    }

    private fun persistSettings(transform: (CompressSettings) -> CompressSettings) {
        val updated = transform(_uiState.value.settings)
        settingsPreviewUntilMs = maxOf(settingsPreviewUntilMs, clockMillis() + 1_500L)
        if (updated != _uiState.value.settings) {
            pendingLocalSettings.addLast(clockMillis() to updated)
            while (pendingLocalSettings.size > 16) pendingLocalSettings.removeFirst()
        }
        _uiState.update { state ->
            val syncJob = if (state.batchState == BatchRunState.IDLE) {
                updated.toJobOptions()
            } else {
                state.jobOptions
            }
            state.copy(settings = updated, jobOptions = syncJob)
        }
        viewModelScope.launch(vmErrorHandler) {
            runCatching { settingsGateway.updateSettings(updated) }
        }
    }

    // ========================================================================
    // Trash, History Cleanup & Dual-Engine Benchmark Actions
    // ========================================================================

    fun restoreFromTrash(trashItemId: String) {
        viewModelScope.launch(vmErrorHandler) {
            val restored = runCatching { trashGateway.restoreFromTrash(trashItemId) }
                .getOrDefault(false)
            val msg = if (restored) {
                "Original restored from Trash."
            } else {
                "Could not restore file from Trash."
            }
            emitUiEvent(MyCompressUiEvent.ShowMessage(msg))
            refreshStorageStats()
        }
    }

    fun deleteTrashItem(trashItemId: String) {
        viewModelScope.launch(vmErrorHandler) {
            val ok = runCatching { trashGateway.deleteTrashItem(trashItemId) }
                .getOrDefault(false)
            emitUiEvent(
                MyCompressUiEvent.ShowMessage(
                    if (ok) "Deleted from Trash." else "Could not delete."
                )
            )
        }
    }

    fun emptyAllTrash() {
        viewModelScope.launch(vmErrorHandler) {
            val removed = runCatching { trashGateway.emptyAllTrash() }.getOrDefault(0)
            emitUiEvent(
                MyCompressUiEvent.ShowMessage(
                    if (removed > 0) "Emptied Trash ($removed file(s) freed)." else "Trash is already empty."
                )
            )
            refreshStorageStats(force = true)
        }
    }

    fun clearCompressionHistory() {
        viewModelScope.launch(vmErrorHandler) {
            val cleared = runCatching { storageGateway.clearCompressionHistory() }
                .onFailure { err -> if (err is CancellationException) throw err }
                .getOrDefault(false)
            emitUiEvent(
                MyCompressUiEvent.ShowMessage(
                    if (cleared) "Compression history cleared."
                    else "Could not clear compression history."
                )
            )
        }
    }

    fun runBenchmark() {
        val current = _uiState.value
        if (current.benchmark.isRunning || benchmarkJob?.isActive == true) return
        val quality = current.settings.effectiveQuality
        _uiState.update {
            it.copy(
                benchmark = BenchmarkState(
                    isRunning = true,
                    lastResult = it.benchmark.lastResult,
                    message = "Testing MozJPEG & Turbo on 10 photos…"
                )
            )
        }
        benchmarkJob = viewModelScope.launch(vmErrorHandler) {
            runCatching { benchmarkGateway.runDualEngineBenchmark(quality = quality) }
                .onSuccess { res ->
                    val mozPct = (res.mozJpegSavingRatio * 100f).roundToInt()
                    val turboPct = (res.turboSavingRatio * 100f).roundToInt()
                    val summary = String.format(
                        Locale.US,
                        "MozJPEG %.1f MB/s (−%d%%) · Turbo %.1f MB/s (−%d%%)",
                        res.mozJpegMbPerSec,
                        mozPct,
                        res.turboMbPerSec,
                        turboPct
                    )
                    val qAdjust = (quality - 82) * 0.0115f
                    val calibratedMozQ82 = (res.mozJpegSavingRatio + qAdjust).coerceIn(0.30f, 0.82f)
                    val calibratedTurboQ82 = (res.turboSavingRatio + qAdjust).coerceIn(0.25f, 0.78f)
                    persistSettings { s ->
                        s.copy(
                            calibratedMozJpegSavingRatioQ82 = calibratedMozQ82,
                            calibratedTurboSavingRatioQ82 = calibratedTurboQ82
                        )
                    }
                    _uiState.update {
                        it.copy(
                            benchmark = BenchmarkState(
                                isRunning = false,
                                lastResult = res,
                                message = summary
                            )
                        )
                    }
                }
                .onFailure { err ->
                    CrashReporter.recordNonFatal("runBenchmark", err)
                    _uiState.update {
                        it.copy(
                            benchmark = BenchmarkState(
                                isRunning = false,
                                lastResult = it.benchmark.lastResult,
                                message = "Benchmark could not complete on this device."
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
        private val autoCompressGateway: AutoCompressGateway = UnwiredAutoCompressGateway,
        private val benchmarkGateway: BenchmarkGateway = UnwiredBenchmarkGateway,
        private val appUpdateGateway: AppUpdateGateway = UnwiredAppUpdateGateway,
        private val initialSettingsSeed: () -> CompressSettings = { CompressSettings() }
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(MyCompressViewModel::class.java))
            return MyCompressViewModel(
                batchGateway = batchGateway,
                storageGateway = storageGateway,
                settingsGateway = settingsGateway,
                trashGateway = trashGateway,
                autoCompressGateway = autoCompressGateway,
                benchmarkGateway = benchmarkGateway,
                appUpdateGateway = appUpdateGateway,
                initialSettings = initialSettingsSeed()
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
        settings: CompressSettings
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
    override suspend fun exportBackupJson(): String = "{}"
    override suspend fun importBackupJson(jsonText: String): Boolean = false
}

private object UnwiredTrashGateway : TrashGateway {
    override val trashItems: Flow<List<TrashItem>> = emptyFlow()
    override suspend fun restoreFromTrash(trashItemId: String): Boolean = false
    override suspend fun purgeExpiredTrash(): Int = 0
}

private object UnwiredAutoCompressGateway : AutoCompressGateway {
    override val watchedFolders: Flow<List<WatchedFolderItem>> = emptyFlow()
    override suspend fun addTargetFolder(treeUri: Uri, compressExistingNow: Boolean): WatchedFolderItem? = null
    override suspend fun setFolderEnabled(folderId: String, enabled: Boolean) = Unit
    override suspend fun removeTargetFolder(folderId: String): Boolean = false
    override suspend fun runImmediateScan(onFileDetected: ((String) -> Unit)?): Int = 0
    override suspend fun syncWorkSchedule(chargingOnly: Boolean, idleOnly: Boolean) = Unit
}

private object UnwiredBenchmarkGateway : BenchmarkGateway {
    override suspend fun runDualEngineBenchmark(quality: Int): DualBenchmarkResult =
        DualBenchmarkResult(0f, 0f, 0L, 0f, 0f, 0L)
}

private object UnwiredAppUpdateGateway : AppUpdateGateway {
    override val installedVersionCode: Int = 7
    override val installedVersionName: String = "0.7.0"
    override suspend fun checkForUpdate(checkUpdatesEnabled: Boolean): UpdateCheckOutcome =
        UpdateCheckOutcome.Disabled
    override suspend fun downloadAndVerifyUpdate(
        release: UpdateReleaseInfo,
        checkUpdatesEnabled: Boolean,
        onProgress: (UpdateDownloadProgress) -> Unit
    ): VerifiedApkOutcome = VerifiedApkOutcome.Failed("Unwired")
}
