package com.yasin.mycompress.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.components.AppCardDefaults
import com.yasin.mycompress.ui.components.AppSectionCard
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.contract.BatchRunState
import com.yasin.mycompress.ui.contract.BenchmarkState
import com.yasin.mycompress.ui.contract.CompressSettings
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.contract.SavedTotals
import com.yasin.mycompress.ui.contract.StorageOverview
import com.yasin.mycompress.ui.contract.UpdateDownloadState
import com.yasin.mycompress.ui.contract.UpdateReleaseInfo
import com.yasin.mycompress.ui.contract.WatchedFolderItem
import com.yasin.mycompress.ui.icons.MyCompressIcons
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: MyCompressUiState,
    bottomBarPadding: PaddingValues = PaddingValues(),
    onPickPhotosAndVideos: () -> Unit,
    onPickAnyFiles: () -> Unit,
    onPickFolder: () -> Unit,
    onAddAutoCompressFolder: () -> Unit,
    onRunAutoScanNow: () -> Unit,
    onOpenCompressSetup: () -> Unit,
    onOpenCompressedFolder: () -> Unit,
    onPauseBatch: () -> Unit,
    onResumeBatch: () -> Unit,
    onClearBatch: () -> Unit,
    onRunBenchmark: () -> Unit,
    onUpdateNow: () -> Unit = {},
    onDismissUpdate: () -> Unit = {}
) {
    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = MyCompressIcons.SqueezedFileLogo,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "My Compressor",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                actions = {
                    // Output folder, top corner
                    FilledTonalButton(
                        onClick = onOpenCompressedFolder,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(
                            MyCompressIcons.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Output", style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent
                )
            )
        }
    ) { innerPadding ->
        val availableUpdate = state.visibleHomeUpdate

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .padding(bottom = bottomBarPadding.calculateBottomPadding()),
            contentPadding = PaddingValues(
                horizontal = AppCardDefaults.ScreenHorizontalPadding,
                vertical = AppCardDefaults.ScreenVerticalPadding
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Self-Update Release Card (top visibility when a new GitHub release arrives)
            if (availableUpdate != null) {
                item(key = "update_available_card", contentType = "update_card") {
                    UpdateAvailableCard(
                        release = availableUpdate,
                        downloadState = state.update.downloadState,
                        onUpdateNow = onUpdateNow,
                        onDismiss = onDismissUpdate
                    )
                }
            }

            // 2. Hero Space Saved & Device Storage Summary Card
            item(key = "compact_stats_header", contentType = "stats_card") {
                CompactStatsHeaderCard(
                    savedTotals = state.savedTotals,
                    storageOverview = state.storageOverview,
                    history = state.recentHistory
                )
            }

            // 4. Primary Quick Compress Actions Card
            item(key = "primary_compress_hero", contentType = "compress_actions_card") {
                PrimaryActionCard(
                    isInspecting = state.isInspectingSelection,
                    settings = state.settings,
                    onPickPhotosAndVideos = onPickPhotosAndVideos,
                    onPickAnyFiles = onPickAnyFiles,
                    onPickFolder = onPickFolder,
                    onOpenCompressedFolder = onOpenCompressedFolder,
                    onAddAutoCompressFolder = onAddAutoCompressFolder
                )
            }

            // 5. Auto-Compress live status (is it working?)
            item(key = "auto_status_card", contentType = "auto_status_card") {
                AutoCompressHomeCard(
                    watchedFolders = state.watchedFolders,
                    isAutoScanRunning = state.isAutoScanRunning,
                    onAddAutoFolder = onAddAutoCompressFolder,
                    onScanAutoNow = onRunAutoScanNow
                )
            }

            // 6. Dual-Engine Speed Benchmark Card (zero-waste compact row, expands with results)
            item(key = "speed_benchmark_section", contentType = "benchmark_card") {
                SpeedBenchmarkHomeCard(
                    benchmark = state.benchmark,
                    onRunBenchmark = onRunBenchmark
                )
            }
        }
    }
}

@Composable
private fun UpdateAvailableCard(
    release: UpdateReleaseInfo,
    downloadState: UpdateDownloadState,
    onUpdateNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDownloading = downloadState is UpdateDownloadState.Downloading

    AppSectionCard(
        title = "New Update · v${release.versionName}",
        subtitle = "SHA-256 verified GitHub release",
        icon = MyCompressIcons.SystemUpdate,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.40f),
        verticalSpacing = 8.dp
    ) {
        if (release.notes.isNotBlank()) {
            Text(
                text = release.notes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.90f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }

        when (downloadState) {
            is UpdateDownloadState.Downloading -> {
                if (downloadState.progressFraction >= 0f) {
                    LinearProgressIndicator(
                        progress = { downloadState.progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = MaterialTheme.colorScheme.primary
                    )
                    val pct = (downloadState.progressFraction.coerceIn(0f, 1f) * 100f).roundToInt()
                    val dlStr = FormatUtils.formatBytes(downloadState.downloadedBytes)
                    val totStr = FormatUtils.formatBytes(downloadState.totalBytes)
                    Text(
                        text = "$pct% · $dlStr / $totStr",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.86f)
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Downloading · ${FormatUtils.formatBytes(downloadState.downloadedBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.86f)
                    )
                }
            }
            is UpdateDownloadState.ReadyToInstall -> {
                Text(
                    text = "SHA-256 verified · ready to install",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            is UpdateDownloadState.Error -> {
                Text(
                    text = downloadState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            UpdateDownloadState.Idle -> Unit
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onUpdateNow,
                enabled = !isDownloading,
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isDownloading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Updating…")
                } else {
                    val actionLabel = when (downloadState) {
                        is UpdateDownloadState.ReadyToInstall -> "Install Now"
                        is UpdateDownloadState.Error -> "Retry"
                        else -> "Update Now"
                    }
                    Text(actionLabel)
                }
            }
            TextButton(
                onClick = onDismiss,
                enabled = !isDownloading
            ) {
                Text("Dismiss")
            }
        }
    }
}

@Composable
private fun CompactStatsHeaderCard(
    savedTotals: SavedTotals,
    storageOverview: StorageOverview,
    history: List<com.yasin.mycompress.ui.contract.HistoryLogItem> = emptyList()
) {
    var selectedKind by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<com.yasin.mycompress.ui.contract.MediaKind?>(null)
    }
    val kind = selectedKind
    if (kind != null) {
        val items = history.filter { it.mediaKind == kind }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { selectedKind = null },
            title = {
                Text(
                    when (kind) {
                        com.yasin.mycompress.ui.contract.MediaKind.IMAGE -> "Compressed Photos"
                        com.yasin.mycompress.ui.contract.MediaKind.VIDEO -> "Compressed Videos"
                        else -> "Compressed Documents"
                    }
                )
            },
            text = {
                if (items.isEmpty()) {
                    Text("Nothing compressed yet.")
                } else {
                    androidx.compose.foundation.lazy.LazyColumn(
                        modifier = Modifier.height(320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(items.size) { i ->
                            val item = items[i]
                            Column {
                                Text(
                                    item.fileName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                                Text(
                                    "${FormatUtils.formatBytes(item.originalBytes)} -> " +
                                        "${FormatUtils.formatBytes(item.compressedBytes)} " +
                                        "(-${FormatUtils.formatBytes(item.savedBytes)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedKind = null }) { Text("Close") }
            }
        )
    }
    val savedStr = remember(savedTotals.totalSavedBytes) {
        FormatUtils.formatBytes(savedTotals.totalSavedBytes)
    }
    val freeStr = remember(storageOverview.freeBytes) {
        FormatUtils.formatBytes(storageOverview.freeBytes)
    }
    val totalStr = remember(storageOverview.totalBytes) {
        FormatUtils.formatBytes(storageOverview.totalBytes)
    }
    val photosStr = remember(savedTotals.imageSavedBytes) {
        FormatUtils.formatCompactMb(savedTotals.imageSavedBytes)
    }
    val videosStr = remember(savedTotals.videoSavedBytes) {
        FormatUtils.formatCompactMb(savedTotals.videoSavedBytes)
    }
    val archivesStr = remember(savedTotals.archiveSavedBytes) {
        FormatUtils.formatCompactMb(savedTotals.archiveSavedBytes)
    }

    Surface(
        shape = AppCardDefaults.Shape,
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        shadowElevation = AppCardDefaults.ShadowElevation,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column {
                    Text(
                        text = "Total Space Saved",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.80f)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = savedStr,
                        style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.11f)
                ) {
                    Text(
                        text = if (savedTotals.totalCompressedFiles == 1) "1 file" else "${savedTotals.totalCompressedFiles} files",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatChip(
                    label = "Photos",
                    onClick = { selectedKind = com.yasin.mycompress.ui.contract.MediaKind.IMAGE },
                    value = "${savedTotals.imageCount}",
                    icon = MyCompressIcons.Photo,
                    modifier = Modifier.weight(1f)
                )
                StatChip(
                    label = "Videos",
                    onClick = { selectedKind = com.yasin.mycompress.ui.contract.MediaKind.VIDEO },
                    value = "${savedTotals.videoCount}",
                    icon = MyCompressIcons.Video,
                    modifier = Modifier.weight(1f)
                )
                StatChip(
                    label = "Docs",
                    onClick = { selectedKind = com.yasin.mycompress.ui.contract.MediaKind.ARCHIVE_CANDIDATE },
                    value = "${savedTotals.documentCount}",
                    icon = MyCompressIcons.ArchiveFile,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Device Storage",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                )
                Text(
                    text = "$freeStr free / $totalStr",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f)
                )
            }
            Spacer(modifier = Modifier.height(5.dp))
            LinearProgressIndicator(
                progress = { storageOverview.usedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f)
            )
        }
    }
}

@Composable
private fun StatChip(
    label: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Surface(
        onClick = { onClick?.invoke() },
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.09f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.74f),
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PrimaryActionCard(
    isInspecting: Boolean,
    settings: CompressSettings,
    onPickPhotosAndVideos: () -> Unit,
    onPickAnyFiles: () -> Unit,
    onPickFolder: () -> Unit,
    onOpenCompressedFolder: () -> Unit,
    onAddAutoCompressFolder: () -> Unit = {}
) {
    val profileSummary = remember(
        settings.effectiveQuality,
        settings.preferHevcHardware,
        settings.originalsPolicy
    ) {
        "Q${settings.effectiveQuality}% · ${settings.videoCodec.label} · ${settings.originalsPolicy.shortLabel}"
    }

    AppSectionCard(
        title = "Quick Compress",
        subtitle = profileSummary,
        icon = MyCompressIcons.SqueezedFileLogo,
        verticalSpacing = 10.dp,
        trailingHeader = if (isInspecting) {
            { CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp) }
        } else {
            {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onOpenCompressedFolder)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = MyCompressIcons.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = settings.outputBaseLabel.substringAfterLast('/'),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    ) {
        Button(
            onClick = onPickPhotosAndVideos,
            enabled = !isInspecting,
            shape = AppCardDefaults.InnerShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Icon(imageVector = MyCompressIcons.Photo, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Photos & Videos",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = onPickFolder,
                enabled = !isInspecting,
                shape = AppCardDefaults.InnerShape,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Icon(MyCompressIcons.ArchiveFile, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Files")
            }
            FilledTonalButton(
                onClick = onAddAutoCompressFolder,
                enabled = !isInspecting,
                shape = AppCardDefaults.InnerShape,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Icon(MyCompressIcons.Folder, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Auto-Compress")
            }
        }
    }
}

@Composable
private fun CompactBatchStatusCard(
    state: MyCompressUiState,
    onOpenCompressSetup: () -> Unit,
    onOpenCompressedFolder: () -> Unit,
    onPauseBatch: () -> Unit,
    onResumeBatch: () -> Unit,
    onClearBatch: () -> Unit
) {
    val estSaved = remember(state.files, state.jobOptions, state.settings) {
        state.estimatedSavedBytesCurrent
    }
    val isRunningOrPaused = state.batchState == BatchRunState.RUNNING ||
        state.batchState == BatchRunState.PAUSED
    val targetOverall = when {
        state.batchState == BatchRunState.COMPLETED -> 1f
        isRunningOrPaused -> state.progressFraction.coerceIn(0.01f, 0.995f)
        else -> 0f
    }
    val animatedOverallFraction by animateFloatAsState(
        targetValue = targetOverall,
        animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
        label = "homeBatchOverallPct"
    )
    val animatedOverallPercent = (animatedOverallFraction * 100f).roundToInt().coerceIn(
        if (isRunningOrPaused && state.totalActionableCount > 0) 1 else 0,
        if (isRunningOrPaused) 99 else 100
    )

    val subtitle = when (state.batchState) {
        BatchRunState.READY -> "${state.files.size} selected · ≈ −${FormatUtils.formatCompactMb(estSaved)}"
        BatchRunState.RUNNING -> "${state.completedCount}/${state.totalActionableCount} files · Saved ${FormatUtils.formatBytes(state.batchSavedBytes)}"
        BatchRunState.PAUSED -> "Paused ${state.completedCount}/${state.totalActionableCount}"
        BatchRunState.COMPLETED -> if (state.savedDoneCount > 0) {
            "Saved ${FormatUtils.formatBytes(state.batchSavedBytes)} → ${state.batchDestinationSummary}"
        } else {
            "Already small · Originals kept"
        }
        BatchRunState.CANCELLED -> "Cancelled · Originals kept"
        BatchRunState.IDLE -> "Idle"
    }

    AppSectionCard(
        title = "Active Batch",
        subtitle = subtitle,
        icon = MyCompressIcons.ArchiveFile,
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.36f),
        verticalSpacing = 9.dp,
        trailingHeader = if (isRunningOrPaused) {
            {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "$animatedOverallPercent%",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        } else {
            null
        }
    ) {
        if (isRunningOrPaused) {
            LinearProgressIndicator(
                progress = { animatedOverallFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(50))
            )
            val activeName = state.activeRunningFileName
            val activeRawPct = state.activeRunningFilePercent
            if (activeName != null && activeRawPct != null) {
                key(activeName) {
                    val animatedFileFrac by animateFloatAsState(
                        targetValue = (activeRawPct / 100f).coerceIn(0.01f, 0.99f),
                        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
                        label = "homeActiveFilePct"
                    )
                    val filePct = (animatedFileFrac * 100f).roundToInt().coerceIn(1, 99)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = activeName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "$filePct%",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (state.batchState) {
                BatchRunState.READY -> {
                    Button(
                        onClick = onOpenCompressSetup,
                        shape = AppCardDefaults.InnerShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Configure & Start")
                    }
                    TextButton(onClick = onClearBatch) { Text("Clear") }
                }
                BatchRunState.RUNNING -> {
                    FilledTonalButton(
                        onClick = onPauseBatch,
                        shape = AppCardDefaults.InnerShape
                    ) {
                        Text("Pause")
                    }
                    OutlinedButton(
                        onClick = onOpenCompressSetup,
                        shape = AppCardDefaults.InnerShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("View Progress")
                    }
                }
                BatchRunState.PAUSED -> {
                    Button(
                        onClick = onResumeBatch,
                        shape = AppCardDefaults.InnerShape
                    ) {
                        Text("Resume")
                    }
                    OutlinedButton(
                        onClick = onOpenCompressSetup,
                        shape = AppCardDefaults.InnerShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("View Progress")
                    }
                }
                BatchRunState.COMPLETED -> {
                    if (state.savedDoneCount > 0) {
                        Button(
                            onClick = onOpenCompressedFolder,
                            shape = AppCardDefaults.InnerShape,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(MyCompressIcons.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Folder")
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onOpenCompressSetup,
                            shape = AppCardDefaults.InnerShape,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Details")
                        }
                    }
                    TextButton(onClick = onClearBatch) { Text("Dismiss") }
                }
                BatchRunState.CANCELLED, BatchRunState.IDLE -> {
                    TextButton(onClick = onClearBatch) { Text("Dismiss") }
                }
            }
        }
    }
}

@Composable
private fun AutoCompressHomeCard(
    watchedFolders: List<WatchedFolderItem>,
    isAutoScanRunning: Boolean,
    onAddAutoFolder: () -> Unit,
    onScanAutoNow: () -> Unit
) {
    val activeFolders = remember(watchedFolders) {
        watchedFolders.filter { it.enabled }
    }
    val subtitle = if (isAutoScanRunning) {
        "Scanning now…"
    } else if (activeFolders.isEmpty()) {
        "OFF · tap + Folder to start auto-compress"
    } else {
        val totalAutoSaved = FormatUtils.formatCompactMb(activeFolders.sumOf { it.totalSavedBytes })
        val autoCount = activeFolders.sumOf { it.autoCompressedCount }
        val lastScan = activeFolders.mapNotNull { it.lastScanEpochMillis }.maxOrNull()
        val lastText = if (lastScan == null) {
            "not scanned yet"
        } else {
            val mins = ((System.currentTimeMillis() - lastScan) / 60000L).coerceAtLeast(0L)
            when {
                mins < 1L -> "just scanned"
                mins < 60L -> "${mins}m ago"
                else -> "${mins / 60L}h ago"
            }
        }
        "ON · ${activeFolders.size} folder · $autoCount done (−$totalAutoSaved) · $lastText"
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ),
        shape = AppCardDefaults.Shape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f)),
        shadowElevation = AppCardDefaults.ShadowElevation
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = MyCompressIcons.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(11.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-Compress",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                if (activeFolders.isEmpty()) {
                    FilledTonalButton(
                        onClick = onAddAutoFolder,
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("+ Folder", style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    OutlinedButton(
                        onClick = onScanAutoNow,
                        enabled = !isAutoScanRunning,
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        if (isAutoScanRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Scan", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    FilledTonalButton(
                        onClick = onAddAutoFolder,
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("+ Add", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            if (activeFolders.isNotEmpty()) {
                AutoCompressLiveStrip(
                    folderName = activeFolders.first().displayName,
                    isScanning = isAutoScanRunning
                )
            }
        }
    }
}

/** Live squeeze animation: target folder being compressed. */
@Composable
private fun AutoCompressLiveStrip(folderName: String, isScanning: Boolean) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(
        label = "autoStrip"
    )
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(
                durationMillis = if (isScanning) 1400 else 3200,
                easing = androidx.compose.animation.core.LinearEasing
            ),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart
        ),
        label = "autoStripT"
    )
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.foundation.Canvas(
            modifier = Modifier.size(width = 64.dp, height = 30.dp)
        ) {
            // folder body squeezing between two arrows
            val squeeze = 0.5f + 0.5f * kotlin.math.sin(t * 6.28318f).toFloat()
            val folderW = size.width * (0.62f - 0.20f * squeeze)
            val folderH = size.height * 0.72f
            val left = (size.width - folderW) / 2f
            val top = (size.height - folderH) / 2f
            drawRoundRect(
                color = primary.copy(alpha = 0.85f),
                topLeft = androidx.compose.ui.geometry.Offset(left, top),
                size = androidx.compose.ui.geometry.Size(folderW, folderH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f)
            )
            drawRoundRect(
                color = primary.copy(alpha = 0.45f),
                topLeft = androidx.compose.ui.geometry.Offset(left, top - 4f),
                size = androidx.compose.ui.geometry.Size(folderW * 0.42f, 7f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f)
            )
            // arrows pressing in
            val arrowGap = 3f + 5f * (1f - squeeze)
            val cy = size.height / 2f
            val leftTip = left - arrowGap
            val rightTip = left + folderW + arrowGap
            drawLine(
                primary, androidx.compose.ui.geometry.Offset(leftTip - 9f, cy),
                androidx.compose.ui.geometry.Offset(leftTip, cy), strokeWidth = 3f
            )
            drawLine(
                primary, androidx.compose.ui.geometry.Offset(leftTip - 5f, cy - 4f),
                androidx.compose.ui.geometry.Offset(leftTip, cy), strokeWidth = 3f
            )
            drawLine(
                primary, androidx.compose.ui.geometry.Offset(leftTip - 5f, cy + 4f),
                androidx.compose.ui.geometry.Offset(leftTip, cy), strokeWidth = 3f
            )
            drawLine(
                primary, androidx.compose.ui.geometry.Offset(rightTip + 9f, cy),
                androidx.compose.ui.geometry.Offset(rightTip, cy), strokeWidth = 3f
            )
            drawLine(
                primary, androidx.compose.ui.geometry.Offset(rightTip + 5f, cy - 4f),
                androidx.compose.ui.geometry.Offset(rightTip, cy), strokeWidth = 3f
            )
            drawLine(
                primary, androidx.compose.ui.geometry.Offset(rightTip + 5f, cy + 4f),
                androidx.compose.ui.geometry.Offset(rightTip, cy), strokeWidth = 3f
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isScanning) {
                    "Compressing $folderName…"
                } else {
                    "Watching $folderName"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            androidx.compose.foundation.Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
            ) {
                drawRoundRect(
                    color = track,
                    topLeft = androidx.compose.ui.geometry.Offset.Zero,
                    size = size,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f)
                )
                val fill = if (isScanning) {
                    (t * 1.4f) % 1f
                } else {
                    0.25f + 0.20f * (0.5f + 0.5f * kotlin.math.sin(t * 6.28318f).toFloat())
                }
                drawRoundRect(
                    color = primary,
                    topLeft = androidx.compose.ui.geometry.Offset.Zero,
                    size = androidx.compose.ui.geometry.Size(
                        size.width * fill.coerceIn(0.05f, 1f), size.height
                    ),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f)
                )
            }
        }
    }
}

@Composable
private fun SpeedBenchmarkHomeCard(
    benchmark: BenchmarkState,
    onRunBenchmark: () -> Unit
) {
    val res = benchmark.lastResult
    val subtitle = when {
        benchmark.isRunning -> "Testing 10 sample photos across 4 cores…"
        res != null -> String.format(
            Locale.US,
            "MozJPEG %.1f MB/s · Turbo %.1f MB/s",
            res.mozJpegMbPerSec,
            res.turboMbPerSec
        )
        else -> "Calibrate MozJPEG vs Turbo throughput"
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ),
        shape = AppCardDefaults.Shape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f)),
        shadowElevation = AppCardDefaults.ShadowElevation
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = MyCompressIcons.SpeedBolt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(11.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Engine Speed Test",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onRunBenchmark,
                    enabled = !benchmark.isRunning,
                    shape = RoundedCornerShape(11.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    if (benchmark.isRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp)
                    } else {
                        Text(
                            text = if (res == null) "Run Test" else "Re-test",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            if (res != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MiniSpeedBadge(
                        label = "MozJPEG",
                        value = String.format(
                            Locale.US,
                            "%.1f MB/s (−%d%%)",
                            res.mozJpegMbPerSec,
                            (res.mozJpegSavingRatio * 100f).roundToInt()
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    MiniSpeedBadge(
                        label = "Turbo",
                        value = String.format(
                            Locale.US,
                            "%.1f MB/s (−%d%%)",
                            res.turboMbPerSec,
                            (res.turboSavingRatio * 100f).roundToInt()
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniSpeedBadge(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
