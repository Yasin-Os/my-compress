package com.yasin.mycompress.ui.navigation

import androidx.compose.material.icons.filled.SystemUpdate

import androidx.compose.foundation.layout.Spacer

import androidx.compose.foundation.layout.Column

import androidx.compose.material3.AlertDialog

import android.content.IntentSender
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.ui.contract.MyCompressUiEvent
import com.yasin.mycompress.ui.contract.BatchRunState
import com.yasin.mycompress.ui.contract.BenchmarkState
import com.yasin.mycompress.ui.contract.CompressJobOptions
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.contract.SavedTotals
import com.yasin.mycompress.ui.contract.StorageOverview
import com.yasin.mycompress.ui.contract.UpdateUiState
import com.yasin.mycompress.ui.icons.MyCompressIcons
import com.yasin.mycompress.ui.screens.ActivityScreen
import com.yasin.mycompress.ui.screens.CompressScreen
import com.yasin.mycompress.ui.screens.HomeScreen
import com.yasin.mycompress.ui.screens.SettingsScreen
import com.yasin.mycompress.ui.viewmodel.MyCompressViewModel
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val ACTIVITY = "activity"
    const val SETTINGS = "settings"
    const val COMPRESS = "compress"
}

@Composable
fun MyCompressNavHost(
    viewModel: MyCompressViewModel,
    state: MyCompressUiState? = null,
    onPickPhotosAndVideos: () -> Unit,
    onPickAnyFiles: () -> Unit,
    onPickFolderForBatch: () -> Unit,
    onPickAutoCompressFolder: () -> Unit,
    onPickOutputBaseFolder: () -> Unit,
    onOpenCompressedFolder: (String?, String?, String) -> Unit,
    onExportSettingsBackup: () -> Unit,
    onImportSettingsBackup: () -> Unit,
    onOpenCompressedFile: (String, String) -> Unit,
    onShareCompressedFile: (String, String) -> Unit,
    onShareMultipleCompressedFiles: (List<Pair<String, String>>) -> Unit = {},
    onShareCrashLogs: (String) -> Unit,
    onRequestBatteryOptimizationExemption: () -> Unit,
    onRequestNotificationPermissionIfNeeded: () -> Unit,
    onLaunchDeleteConsent: (IntentSender) -> Unit,
    onInstallUpdateApk: (String, String) -> Unit = { _, _ -> },
    navController: NavHostController = rememberNavController()
) {
    // Single StateFlow collector: only collect viewModel.uiState when caller didn't
    // supply a test snapshot. Keep the State holder (P1-65): reading .value only
    // inside derivedStateOf slices and destination lambdas means a batch-progress
    // tick recomposes the visible screen, not the Scaffold/bottom bar/background.
    val uiStateHolder: State<MyCompressUiState> = if (state != null) {
        rememberUpdatedState(state)
    } else {
        viewModel.uiState.collectAsStateWithLifecycle()
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Routes.HOME
    val showBottomBar = currentRoute != Routes.COMPRESS

    val trashCount by remember {
        derivedStateOf { uiStateHolder.value.trashItems.size }
    }
    val backgroundTheme by remember {
        derivedStateOf {
            runCatching {
                com.yasin.mycompress.ui.components.BackgroundTheme.valueOf(
                    uiStateHolder.value.settings.backgroundTheme
                )
            }.getOrDefault(com.yasin.mycompress.ui.components.BackgroundTheme.LANDING)
        }
    }
    val slimUpdate by remember {
        derivedStateOf { uiStateHolder.value.visibleHomeUpdate }
    }
    val updateDownloadState by remember {
        derivedStateOf { uiStateHolder.value.update.downloadState }
    }
    // Activity/Settings don't display batch progress: hand them a slice with the
    // per-tick fields cleared so derivedStateOf equality stops progress ticks
    // from recomposing those screens at all.
    val activityState by remember {
        derivedStateOf {
            val s = uiStateHolder.value
            s.copy(
                files = emptyList(),
                jobOptions = CompressJobOptions(),
                batchState = BatchRunState.IDLE,
                completedCount = 0,
                totalActionableCount = 0,
                batchSavedBytes = 0L,
                batchRunId = 0L,
                watchedFolders = emptyList(),
                isAutoScanRunning = false,
                autoConfettiCount = 0,
                benchmark = BenchmarkState(),
                update = UpdateUiState(),
                isInspectingSelection = false
            )
        }
    }
    val settingsState by remember {
        derivedStateOf {
            val s = uiStateHolder.value
            s.copy(
                storageOverview = StorageOverview(),
                savedTotals = SavedTotals(),
                // Pre-resolve samples so clearing files doesn't change the card.
                mediaSamples = s.effectiveMediaSamples,
                files = emptyList(),
                jobOptions = CompressJobOptions(),
                batchState = BatchRunState.IDLE,
                completedCount = 0,
                totalActionableCount = 0,
                batchSavedBytes = 0L,
                batchRunId = 0L,
                isAutoScanRunning = false,
                autoConfettiCount = 0,
                benchmark = BenchmarkState(),
                isInspectingSelection = false
            )
        }
    }

    // Home/Compress slices (P1-65): fields those screens never read are
    // cleared, so trash/history/update/storage ticks cannot recompose them.
    // Progress fields stay: both screens genuinely display them, and their
    // child cards already take narrow params and skip when unchanged.
    val homeState by remember {
        derivedStateOf {
            uiStateHolder.value.copy(
                mediaSamples = com.yasin.mycompress.ui.contract.MediaSampleStats(),
                trashItems = emptyList(),
                autoConfettiCount = 0,
                batchRunId = 0L,
                isBatteryOptimizationIgnored = false,
                update = UpdateUiState()
            )
        }
    }
    val compressState by remember {
        derivedStateOf {
            uiStateHolder.value.copy(
                storageOverview = StorageOverview(),
                savedTotals = SavedTotals(),
                recentHistory = emptyList(),
                mediaSamples = com.yasin.mycompress.ui.contract.MediaSampleStats(),
                trashItems = emptyList(),
                watchedFolders = emptyList(),
                isAutoScanRunning = false,
                autoConfettiCount = 0,
                batchRunId = 0L,
                isBatteryOptimizationIgnored = false,
                benchmark = BenchmarkState(),
                update = UpdateUiState(),
                isInspectingSelection = false
            )
        }
    }

    val latestOpenFolder by rememberUpdatedState(onOpenCompressedFolder)
    val openDestinationAction = remember {
        {
            val snap = uiStateHolder.value
            latestOpenFolder(
                snap.settings.outputBaseTreeUri,
                snap.lastCommittedOutputUri,
                snap.settings.outputBaseLabel
            )
        }
    }

    val openCompressSetupAction = remember(navController) {
        {
            navController.navigate(Routes.COMPRESS) { launchSingleTop = true }
        }
    }

    val latestRequestNotifPerm by rememberUpdatedState(onRequestNotificationPermissionIfNeeded)
    val toggleNotificationsAction = remember(viewModel) {
        { enabled: Boolean ->
            if (enabled) latestRequestNotifPerm()
            viewModel.updateNotificationsEnabled(enabled)
        }
    }

    DisposableEffect(navController) {
        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            CrashReporter.updateScreen(destination.route ?: Routes.HOME)
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose {
            navController.removeOnDestinationChangedListener(listener)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.uiEvents.collect { event ->
            when (event) {
                is MyCompressUiEvent.OpenCompressSetup -> {
                    if (navController.currentDestination?.route != Routes.COMPRESS) {
                        navController.navigate(Routes.COMPRESS) {
                            launchSingleTop = true
                        }
                    }
                }
                is MyCompressUiEvent.ShowMessage -> {
                    // Never suspend the collector on a snackbar (P1-72): a queued
                    // delete-consent / install event behind it must fire at once.
                    snackbarScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(
                            event.message,
                            duration = SnackbarDuration.Short
                        )
                    }
                }
                is MyCompressUiEvent.RequestSystemDeleteConsent -> {
                    onLaunchDeleteConsent(event.intentSender)
                }
                is MyCompressUiEvent.InstallVerifiedUpdateApk -> {
                    onInstallUpdateApk(event.apkFilePath, event.expectedSha256)
                }
            }
        }
    }

    fun navigateTopTab(route: String) {
        if (currentRoute == route) return
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }



    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == Routes.HOME,
                        onClick = { navigateTopTab(Routes.HOME) },
                        icon = { Icon(MyCompressIcons.Home, contentDescription = "Home") },
                        label = { Text("Home") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.ACTIVITY,
                        onClick = { navigateTopTab(Routes.ACTIVITY) },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (trashCount > 0) {
                                        Badge { Text(trashCount.toString()) }
                                    }
                                }
                            ) {
                                Icon(MyCompressIcons.History, contentDescription = "Activity")
                            }
                        },
                        label = { Text("Activity") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.SETTINGS,
                        onClick = { navigateTopTab(Routes.SETTINGS) },
                        icon = { Icon(MyCompressIcons.Settings, contentDescription = "Settings") },
                        label = { Text("Settings") }
                    )
                }
            }
        }
    ) { outerPadding ->
        val tabBottomPadding = PaddingValues(bottom = outerPadding.calculateBottomPadding())
        Box(modifier = Modifier.fillMaxSize()) {
            com.yasin.mycompress.ui.components.LiveLandingBackground(
                theme = backgroundTheme
            )
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                enterTransition = { fadeIn(animationSpec = tween(140)) },
                exitTransition = { fadeOut(animationSpec = tween(110)) },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None }
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        state = homeState,
                        bottomBarPadding = tabBottomPadding,
                        onPickPhotosAndVideos = onPickPhotosAndVideos,
                        onPickFolder = onPickAnyFiles,
                        onAddAutoCompressFolder = onPickAutoCompressFolder,
                        onRunAutoScanNow = viewModel::runAutoCompressScanNow,
                        onOpenCompressSetup = openCompressSetupAction,
                        onOpenCompressedFolder = openDestinationAction,
                        onPauseBatch = viewModel::pauseBatch,
                        onResumeBatch = viewModel::resumeBatch,
                        onClearBatch = viewModel::clearBatchList,
                        onCancelBatch = viewModel::cancelBatch,
                        onRunBenchmark = viewModel::runBenchmark
                    )
                }

                composable(Routes.ACTIVITY) {
                    ActivityScreen(
                        state = activityState,
                        bottomBarPadding = tabBottomPadding,
                        onOpenCompressedFolder = openDestinationAction,
                        onOpenCompressedFile = onOpenCompressedFile,
                        onShareCompressedFile = onShareCompressedFile,
                        onRestoreTrashItem = viewModel::restoreFromTrash,
                        onEmptyTrash = viewModel::emptyAllTrash,
                        onDeleteTrashItem = viewModel::deleteTrashItem,
                        onClearHistory = viewModel::clearCompressionHistory,
                        onClearBatch = viewModel::clearBatchList
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        state = settingsState,
                        bottomBarPadding = tabBottomPadding,
                        onSelectThemeMode = viewModel::updateThemeMode,
                        onSelectBackgroundTheme = viewModel::updateBackgroundTheme,
                        onPreviewCustomPrimaryColor = viewModel::previewCustomPrimaryColor,
                        onCommitCustomPrimaryColor = viewModel::commitCustomPrimaryColor,
                        onPickOutputBaseFolder = onPickOutputBaseFolder,
                        onResetOutputBaseFolder = viewModel::resetOutputBaseFolderToDefault,
                        onOpenCompressedFolder = openDestinationAction,
                        onAddWatchedFolder = onPickAutoCompressFolder,
                        onToggleWatchedFolder = viewModel::setWatchedFolderEnabled,
                        onRemoveWatchedFolder = viewModel::removeWatchedFolder,
                        onToggleAutoChargingOnly = viewModel::updateAutoChargingOnly,
                        onToggleAutoIdleOnly = viewModel::updateAutoIdleOnly,
                        onRequestBatteryOptimizationExemption = onRequestBatteryOptimizationExemption,
                        onSelectDefaultPreset = viewModel::updateDefaultPreset,
                        onPreviewDefaultCustomQuality = viewModel::previewDefaultCustomQuality,
                        onDefaultCustomQualityChange = viewModel::updateDefaultCustomQuality,
                        onSelectDefaultMaxResolution = viewModel::updateDefaultMaxResolution,
                        onSelectTargetPhotoSizeKb = viewModel::updateTargetPhotoSizeKb,
                        onSelectVideoPreset = viewModel::updateVideoPreset,
                        onPreviewVideoCustomBitrateKbps = viewModel::previewVideoCustomBitrateKbps,
                        onUpdateVideoCustomBitrateKbps = viewModel::updateVideoCustomBitrateKbps,
                        onSelectVideoMaxResolution = viewModel::updateVideoMaxResolution,
                        onSelectVideoCodec = viewModel::updateVideoCodec,
                        onToggleRemoveVideoAudio = viewModel::updateRemoveVideoAudio,
                        onToggleDefaultTurboMode = viewModel::updateDefaultTurboMode,
                        onToggleDefaultPngToWebp = viewModel::updateDefaultConvertPngToWebp,
                        onToggleDefaultKeepExif = viewModel::updateDefaultKeepExif,
                        onToggleDefaultSkipDuplicates = viewModel::updateDefaultSkipDuplicates,
                        onArchiveLevelChange = viewModel::updateArchiveLevel,
                        onSelectArchiveFormat = viewModel::updateArchiveFormat,
                        onSelectOriginalsPolicy = viewModel::updateOriginalsPolicy,
                        onToggleNotifications = toggleNotificationsAction,
                        onExportSettingsBackup = onExportSettingsBackup,
                        onImportSettingsBackup = onImportSettingsBackup,
                        onShareCrashLogs = onShareCrashLogs,
                        onRestoreTrashItem = viewModel::restoreFromTrash,
                        onEmptyTrash = viewModel::emptyAllTrash,
                        onClearHistory = viewModel::clearCompressionHistory,
                        onRefreshMediaSamples = viewModel::refreshMediaSamples,
                        onToggleCheckUpdates = viewModel::updateCheckUpdatesEnabled,
                        onCheckUpdatesNow = viewModel::checkForUpdatesManually,
                        onUpdateNow = viewModel::startUpdateDownloadAndInstall
                    )
                }

                composable(Routes.COMPRESS) {
                    Box(modifier = Modifier.padding(bottom = 0.dp)) {
                        CompressScreen(
                            state = compressState,
                            onNavigateBack = { navController.popBackStack() },
                            onSelectPreset = viewModel::selectJobPreset,
                            onCustomQualityChange = viewModel::setJobCustomQuality,
                            onSelectMaxResolution = viewModel::setJobMaxResolution,
                            onSelectTargetPhotoSizeKb = viewModel::setJobTargetPhotoSizeKb,
                            onSelectVideoPreset = viewModel::selectJobVideoPreset,
                            onSelectVideoBitrateKbps = viewModel::setJobVideoBitrateKbps,
                            onSelectVideoMaxResolution = viewModel::setJobVideoMaxResolution,
                            onSelectVideoCodec = viewModel::setJobVideoCodec,
                            onToggleRemoveVideoAudio = viewModel::setJobRemoveVideoAudio,
                            onToggleTurboMode = viewModel::setJobTurboMode,
                            onTogglePngToWebp = viewModel::setJobConvertPngToWebp,
                            onToggleKeepExif = viewModel::setJobKeepExif,
                            onToggleSkipDuplicates = viewModel::setJobSkipDuplicates,
                            onSelectArchiveFormat = viewModel::setJobArchiveFormat,
                            onArchiveLevelChange = viewModel::updateArchiveLevel,
                            onStartBatch = viewModel::startBatch,
                            onPauseBatch = viewModel::pauseBatch,
                            onResumeBatch = viewModel::resumeBatch,
                            onCancelBatch = viewModel::cancelBatch,
                            onOpenCompressedFolder = openDestinationAction,
                            onOpenCompressedFile = onOpenCompressedFile,
                            onShareCompressedFile = onShareCompressedFile,
                            onShareBatchOutputs = onShareMultipleCompressedFiles
                        )
                    }
                }
            }
            ConfettiHost(uiStateHolder)
        }
    }


    // MyCloud UpdateAvailableDialog (exact): new version = dialog,
    // downloading/ready = SlimTopUpdateBar below.
    val dialogUpdate = slimUpdate
    if (dialogUpdate != null &&
        updateDownloadState !is com.yasin.mycompress.ui.contract.UpdateDownloadState.Downloading &&
        updateDownloadState !is com.yasin.mycompress.ui.contract.UpdateDownloadState.ReadyToInstall
    ) {
        val notes = dialogUpdate.notes.trim().take(400)
        AlertDialog(
            onDismissRequest = { viewModel.dismissAvailableUpdate() },
            icon = {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.Default.SystemUpdate,
                    contentDescription = null,
                    tint = Color(0xFF2CE0FF),
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text(
                    text = "Update v${dialogUpdate.versionName} available",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = "Your version: ${com.yasin.mycompress.BuildConfig.VERSION_NAME}  \u2192  ${dialogUpdate.versionName}",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 13.sp
                    )
                    if (notes.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = notes,
                            color = Color.White.copy(alpha = 0.75f),
                            fontSize = 13.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.startUpdateDownloadAndInstall() },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF2CE0FF))
                ) {
                    Text(text = "Update", color = Color(0xFF070B14), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissAvailableUpdate() }) {
                    Text(text = "Later", color = Color.White.copy(alpha = 0.8f))
                }
            },
            containerColor = Color(0xFF141824),
            titleContentColor = Color.White,
            textContentColor = Color.White
        )
    }

    // MyCloud SlimTopUpdateBar: 44dp pill, downloading/ready only
    val visibleSlimUpdate = slimUpdate
    if (visibleSlimUpdate != null &&
        (updateDownloadState is com.yasin.mycompress.ui.contract.UpdateDownloadState.Downloading ||
            updateDownloadState is com.yasin.mycompress.ui.contract.UpdateDownloadState.ReadyToInstall)
    ) {
        val dl = updateDownloadState
        Box(modifier = Modifier.fillMaxSize()) {
            androidx.compose.material3.Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                color = Color(0xFF141824),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp, Color(0xFF2CE0FF).copy(alpha = 0.4f)),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                if (dl is com.yasin.mycompress.ui.contract.UpdateDownloadState.Downloading) {
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { dl.progressFraction.coerceIn(0f, 1f) },
                        color = Color(0xFF2CE0FF).copy(alpha = 0.25f),
                        trackColor = Color.Transparent,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier.fillMaxSize()
                        .padding(start = 14.dp, end = 6.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement =
                        androidx.compose.foundation.layout.Arrangement.SpaceBetween
                ) {
                    Text(
                        text = when (dl) {
                            is com.yasin.mycompress.ui.contract.UpdateDownloadState.Downloading ->
                                "Downloading v${visibleSlimUpdate.versionName} \u2022 " +
                                    "${(dl.progressFraction.coerceIn(0f,1f)*100).toInt()}% \u2022 " +
                                    "${dl.downloadedBytes / 1048576}.${(dl.downloadedBytes % 1048576) * 10 / 1048576}/" +
                                    "${dl.totalBytes / 1048576}.${(dl.totalBytes % 1048576) * 10 / 1048576} MB"
                            is com.yasin.mycompress.ui.contract.UpdateDownloadState.ReadyToInstall ->
                                "Update v${visibleSlimUpdate.versionName} Ready"
                            else -> "Update v${visibleSlimUpdate.versionName} available"
                        },
                        color = Color.White, fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { viewModel.startUpdateDownloadAndInstall() },
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF2CE0FF)),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                    ) {
                        Text(
                            if (dl is com.yasin.mycompress.ui.contract.UpdateDownloadState.ReadyToInstall)
                                "Install Now" else "Update",
                            color = Color(0xFF070B14), fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    TextButton(onClick = { viewModel.dismissAvailableUpdate() }) {
                        Text("Later", color = Color.White.copy(alpha = 0.8f), fontSize = 11.5.sp)
                    }
                }
            }
        }
    }
    }
}

/**
 * Single confetti overlay (P1-67). The last-shown key is rememberSaveable, so
 * rotating the phone mid-celebration does not replay it, and an auto-compress
 * finish landing together with a manual batch finish shows one burst, not two
 * stacked ones. The key carries the ViewModel's per-run batch id, so two
 * identical consecutive batches each fire exactly once.
 */
@Composable
private fun ConfettiHost(uiStateHolder: State<MyCompressUiState>) {
    val autoKey by remember {
        derivedStateOf {
            val count = uiStateHolder.value.autoConfettiCount
            if (count > 0) "auto:$count" else null
        }
    }
    val batchKey by remember {
        derivedStateOf {
            val s = uiStateHolder.value
            if (s.batchState == BatchRunState.COMPLETED) {
                "batch:${s.batchRunId}:${s.completedCount}:${s.totalActionableCount}:" +
                    "${s.batchSavedBytes}:${s.lastCommittedOutputUri}"
            } else {
                null
            }
        }
    }
    var lastShownAutoKey by rememberSaveable { mutableStateOf<String?>(null) }
    var lastShownBatchKey by rememberSaveable { mutableStateOf<String?>(null) }
    // Not saveable on purpose: rotation must not replay the burst (the
    // saveable last-shown keys above stop it being re-triggered).
    var showing by remember { mutableStateOf(false) }

    LaunchedEffect(autoKey, batchKey) {
        val unseenAuto = autoKey?.takeIf { it != lastShownAutoKey }
        val unseenBatch = batchKey?.takeIf { it != lastShownBatchKey }
        if (unseenAuto != null || unseenBatch != null) {
            // One burst covers both if they land together.
            if (unseenAuto != null) lastShownAutoKey = unseenAuto
            if (unseenBatch != null) lastShownBatchKey = unseenBatch
            showing = true
        }
    }
    LaunchedEffect(showing) {
        if (showing) {
            kotlinx.coroutines.delay(4_500L)
            showing = false
        }
    }

    if (showing) {
        com.yasin.mycompress.ui.components.ConfettiCelebration()
    }
}
