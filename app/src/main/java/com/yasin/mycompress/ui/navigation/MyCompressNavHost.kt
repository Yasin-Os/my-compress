package com.yasin.mycompress.ui.navigation

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.yasin.mycompress.ui.contract.MyCompressUiEvent
import com.yasin.mycompress.ui.screens.CompressScreen
import com.yasin.mycompress.ui.screens.HomeScreen
import com.yasin.mycompress.ui.screens.SettingsScreen
import com.yasin.mycompress.ui.viewmodel.MyCompressViewModel
import android.content.IntentSender

object Routes {
    const val HOME = "home"
    const val COMPRESS = "compress"
    const val SETTINGS = "settings"
}

@Composable
fun MyCompressNavHost(
    viewModel: MyCompressViewModel,
    onPickPhotosAndFiles: () -> Unit,
    onPickPhotosOnly: () -> Unit,
    onPickFolder: () -> Unit,
    onRequestNotificationPermissionIfNeeded: () -> Unit,
    onLaunchDeleteConsent: (IntentSender) -> Unit,
    navController: NavHostController = rememberNavController()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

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
                    onPickPhotosAndFiles = onPickPhotosAndFiles,
                    onPickPhotosOnly = onPickPhotosOnly,
                    onPickFolder = onPickFolder,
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
                    onRestoreTrashItem = viewModel::restoreFromTrash
                )
            }

            composable(Routes.COMPRESS) {
                CompressScreen(
                    state = state,
                    onNavigateBack = { navController.popBackStack() },
                    onSelectPreset = viewModel::selectJobPreset,
                    onCustomQualityChange = viewModel::setJobCustomQuality,
                    onSelectMaxResolution = viewModel::setJobMaxResolution,
                    onToggleTurboMode = viewModel::setJobTurboMode,
                    onTogglePngToWebp = viewModel::setJobConvertPngToWebp,
                    onToggleKeepExif = viewModel::setJobKeepExif,
                    onSelectArchiveFormat = viewModel::setJobArchiveFormat,
                    onStartBatch = viewModel::startBatch,
                    onPauseBatch = viewModel::pauseBatch,
                    onResumeBatch = viewModel::resumeBatch,
                    onCancelBatch = viewModel::cancelBatch
                )
            }

            composable(Routes.SETTINGS) {
                SettingsScreen(
                    state = state,
                    onNavigateBack = { navController.popBackStack() },
                    onSelectDefaultPreset = viewModel::updateDefaultPreset,
                    onDefaultCustomQualityChange = viewModel::updateDefaultCustomQuality,
                    onSelectDefaultMaxResolution = viewModel::updateDefaultMaxResolution,
                    onToggleDefaultTurboMode = viewModel::updateDefaultTurboMode,
                    onToggleDefaultPngToWebp = viewModel::updateDefaultConvertPngToWebp,
                    onToggleDefaultKeepExif = viewModel::updateDefaultKeepExif,
                    onArchiveLevelChange = viewModel::updateArchiveLevel,
                    onSelectArchiveFormat = viewModel::updateArchiveFormat,
                    onSelectOriginalsPolicy = viewModel::updateOriginalsPolicy,
                    onToggleNotifications = { enabled ->
                        if (enabled) onRequestNotificationPermissionIfNeeded()
                        viewModel.updateNotificationsEnabled(enabled)
                    },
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
