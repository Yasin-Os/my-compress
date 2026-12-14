package com.yasin.mycompress.ui.navigation

import android.content.IntentSender
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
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
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.icons.MyCompressIcons
import com.yasin.mycompress.ui.screens.ActivityScreen
import com.yasin.mycompress.ui.screens.CompressScreen
import com.yasin.mycompress.ui.screens.HomeScreen
import com.yasin.mycompress.ui.screens.SettingsScreen
import com.yasin.mycompress.ui.viewmodel.MyCompressViewModel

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
    onInstallUpdateApk: (String) -> Unit = {},
    navController: NavHostController = rememberNavController()
) {
    // Single StateFlow collector: only collect viewModel.uiState when caller didn't supply a test snapshot
    val effectiveState: MyCompressUiState = if (state != null) {
        state
    } else {
        val liveState by viewModel.uiState.collectAsStateWithLifecycle()
        liveState
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Routes.HOME
    val showBottomBar = currentRoute != Routes.COMPRESS

    val trashCount by remember(effectiveState.trashItems) {
        derivedStateOf { effectiveState.trashItems.size }
    }

    val latestState by rememberUpdatedState(effectiveState)
    val latestOpenFolder by rememberUpdatedState(onOpenCompressedFolder)
    val openDestinationAction = remember {
        {
            val snap = latestState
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
                    snackbarHostState.showSnackbar(event.message)
                }
                is MyCompressUiEvent.RequestSystemDeleteConsent -> {
                    onLaunchDeleteConsent(event.intentSender)
                }
                is MyCompressUiEvent.InstallVerifiedUpdateApk -> {
                    onInstallUpdateApk(event.apkFilePath)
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

    // MyCloud-style update popup: icon, version arrow, notes, Update/Later
    val popupUpdate = effectiveState.visibleHomeUpdate
    if (popupUpdate != null) {
        val notes = popupUpdate.notes.trim().take(400)
        AlertDialog(
            onDismissRequest = { viewModel.dismissAvailableUpdate() },
            icon = {
                Icon(
                    imageVector = MyCompressIcons.SqueezedFileLogo,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text(
                    text = "Update v${popupUpdate.versionName} available",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = "Your version: ${com.yasin.mycompress.BuildConfig.VERSION_NAME}" +
                            "  \u2192  ${popupUpdate.versionName}",
                        fontSize = 13.sp
                    )
                    if (notes.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(text = notes, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.startUpdateDownloadAndInstall() }) {
                    Text("Update", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissAvailableUpdate() }) {
                    Text("Later")
                }
            }
        )
    }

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
                theme = runCatching {
                    com.yasin.mycompress.ui.components.BackgroundTheme.valueOf(
                        effectiveState.settings.backgroundTheme
                    )
                }.getOrDefault(com.yasin.mycompress.ui.components.BackgroundTheme.LANDING)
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
                        state = effectiveState,
                        bottomBarPadding = tabBottomPadding,
                        onPickPhotosAndVideos = onPickPhotosAndVideos,
                        onPickAnyFiles = onPickAnyFiles,
                        onPickFolder = onPickAnyFiles,
                        onAddAutoCompressFolder = onPickAutoCompressFolder,
                        onRunAutoScanNow = viewModel::runAutoCompressScanNow,
                        onOpenCompressSetup = openCompressSetupAction,
                        onOpenCompressedFolder = openDestinationAction,
                        onPauseBatch = viewModel::pauseBatch,
                        onResumeBatch = viewModel::resumeBatch,
                        onClearBatch = viewModel::clearBatchList,
                        onRunBenchmark = viewModel::runBenchmark,
                        onUpdateNow = viewModel::startUpdateDownloadAndInstall,
                        onDismissUpdate = viewModel::dismissAvailableUpdate
                    )
                }

                composable(Routes.ACTIVITY) {
                    ActivityScreen(
                        state = effectiveState,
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
                        state = effectiveState,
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
                            state = effectiveState,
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
            if (effectiveState.autoConfettiCount > 0) {
                var showAutoConfetti by androidx.compose.runtime.remember(
                    effectiveState.autoConfettiCount
                ) { androidx.compose.runtime.mutableStateOf(true) }
                androidx.compose.runtime.LaunchedEffect(effectiveState.autoConfettiCount) {
                    kotlinx.coroutines.delay(4_500L)
                    showAutoConfetti = false
                }
                if (showAutoConfetti) {
                    com.yasin.mycompress.ui.components.ConfettiCelebration()
                }
            }
            if (effectiveState.batchState ==
                com.yasin.mycompress.ui.contract.BatchRunState.COMPLETED
            ) {
                var showConfetti by androidx.compose.runtime.remember(
                    effectiveState.batchSavedBytes,
                    effectiveState.completedCount
                ) { androidx.compose.runtime.mutableStateOf(true) }
                androidx.compose.runtime.LaunchedEffect(
                    effectiveState.batchSavedBytes,
                    effectiveState.completedCount
                ) {
                    kotlinx.coroutines.delay(4_500L)
                    showConfetti = false
                }
                if (showConfetti) {
                    com.yasin.mycompress.ui.components.ConfettiCelebration()
                }
            }
        }
    }
}
