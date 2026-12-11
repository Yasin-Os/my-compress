package com.yasin.mycompress.ui.navigation

import android.content.IntentSender
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.ui.contract.MyCompressUiEvent
import com.yasin.mycompress.ui.screens.CompressScreen
import com.yasin.mycompress.ui.screens.HomeScreen
import com.yasin.mycompress.ui.screens.SettingsScreen
import com.yasin.mycompress.ui.viewmodel.MyCompressViewModel

object Routes {
    const val HOME = "home"
    const val COMPRESS = "compress"
    const val SETTINGS = "settings"
}

@Composable
fun MyCompressNavHost(
    viewModel: MyCompressViewModel,
    onPickPhotosAndVideos: () -> Unit,
    onPickAnyFiles: () -> Unit,
    onPickFolderForBatch: () -> Unit,
    onPickAutoCompressFolder: () -> Unit,
    onPickOutputBaseFolder: () -> Unit,
    onExportSettingsBackup: () -> Unit,
    onImportSettingsBackup: () -> Unit,
    onOpenCompressedFile: (String, String) -> Unit,
    onShareCompressedFile: (String, String) -> Unit,
    onShareCrashLogs: (String) -> Unit,
    onRequestBatteryOptimizationExemption: () -> Unit,
    onRequestNotificationPermissionIfNeeded: () -> Unit,
    onLaunchDeleteConsent: (IntentSender) -> Unit,
    navController: NavHostController = rememberNavController()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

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
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = Routes.HOME
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    state = state,
                    onPickPhotosAndVideos = onPickPhotosAndVideos,
                    onPickAnyFiles = onPickAnyFiles,
                    onPickFolder = onPickFolderForBatch,
                    onAddAutoCompressFolder = onPickAutoCompressFolder,
                    onRunAutoScanNow = viewModel::runAutoCompressScanNow,
                    onOpenCompressSetup = {
                        navController.navigate(Routes.COMPRESS) { launchSingleTop = true }
                    },
                    onOpenSettings = {
                        navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
                    },
                    onPauseBatch = viewModel::pauseBatch,
                    onResumeBatch = viewModel::resumeBatch,
                    onCancelBatch = viewModel::cancelBatch,
                    onClearBatch = viewModel::clearBatchList,
                    onRunBenchmark = viewModel::runBenchmark,
                    onRestoreTrashItem = viewModel::restoreFromTrash,
                    onOpenCompressedFile = onOpenCompressedFile,
                    onShareCompressedFile = onShareCompressedFile
                )
            }

            composable(Routes.COMPRESS) {
                CompressScreen(
                    state = state,
                    onNavigateBack = { navController.popBackStack() },
                    onSelectPreset = viewModel::selectJobPreset,
                    onCustomQualityChange = viewModel::setJobCustomQuality,
                    onSelectMaxResolution = viewModel::setJobMaxResolution,
                    onSelectVideoBitrateKbps = viewModel::setJobVideoBitrateKbps,
                    onToggleTurboMode = viewModel::setJobTurboMode,
                    onTogglePngToWebp = viewModel::setJobConvertPngToWebp,
                    onToggleKeepExif = viewModel::setJobKeepExif,
                    onToggleSkipDuplicates = viewModel::setJobSkipDuplicates,
                    onSelectArchiveFormat = viewModel::setJobArchiveFormat,
                    onStartBatch = viewModel::startBatch,
                    onPauseBatch = viewModel::pauseBatch,
                    onResumeBatch = viewModel::resumeBatch,
                    onCancelBatch = viewModel::cancelBatch,
                    onOpenCompressedFile = onOpenCompressedFile,
                    onShareCompressedFile = onShareCompressedFile
                )
            }

            composable(Routes.SETTINGS) {
                SettingsScreen(
                    state = state,
                    onNavigateBack = { navController.popBackStack() },
                    onPickOutputBaseFolder = onPickOutputBaseFolder,
                    onResetOutputBaseFolder = viewModel::resetOutputBaseFolderToDefault,
                    onAddWatchedFolder = onPickAutoCompressFolder,
                    onToggleWatchedFolder = viewModel::setWatchedFolderEnabled,
                    onRemoveWatchedFolder = viewModel::removeWatchedFolder,
                    onToggleAutoChargingOnly = viewModel::updateAutoChargingOnly,
                    onToggleAutoIdleOnly = viewModel::updateAutoIdleOnly,
                    onRequestBatteryOptimizationExemption = onRequestBatteryOptimizationExemption,
                    onSelectDefaultPreset = viewModel::updateDefaultPreset,
                    onDefaultCustomQualityChange = viewModel::updateDefaultCustomQuality,
                    onSelectDefaultMaxResolution = viewModel::updateDefaultMaxResolution,
                    onSelectDefaultVideoBitrateKbps = viewModel::updateDefaultVideoBitrateKbps,
                    onToggleDefaultTurboMode = viewModel::updateDefaultTurboMode,
                    onToggleDefaultPngToWebp = viewModel::updateDefaultConvertPngToWebp,
                    onToggleDefaultKeepExif = viewModel::updateDefaultKeepExif,
                    onToggleDefaultSkipDuplicates = viewModel::updateDefaultSkipDuplicates,
                    onArchiveLevelChange = viewModel::updateArchiveLevel,
                    onSelectArchiveFormat = viewModel::updateArchiveFormat,
                    onSelectOriginalsPolicy = viewModel::updateOriginalsPolicy,
                    onToggleNotifications = { enabled ->
                        if (enabled) onRequestNotificationPermissionIfNeeded()
                        viewModel.updateNotificationsEnabled(enabled)
                    },
                    onExportSettingsBackup = onExportSettingsBackup,
                    onImportSettingsBackup = onImportSettingsBackup,
                    onShareCrashLogs = onShareCrashLogs,
                    onRestoreTrashItem = viewModel::restoreFromTrash
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
        )
    }
}
