package com.yasin.mycompress.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.components.AppCardDefaults
import com.yasin.mycompress.ui.components.AppSectionCard
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.contract.BatchRunState
import com.yasin.mycompress.ui.contract.BenchmarkState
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
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = MyCompressIcons.SqueezedFileLogo,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "My Compressor",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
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
            verticalArrangement = Arrangement.spacedBy(AppCardDefaults.CardSpacing)
        ) {
            // Card 1: Space Saved & Device Storage Summary
            item(key = "compact_stats_header", contentType = "stats_card") {
                CompactStatsHeaderCard(
                    savedTotals = state.savedTotals,
                    storageOverview = state.storageOverview
                )
            }

            // Card 2 (conditional): Self-Update Release Card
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

            // Card 3: Primary Compress Actions
            item(key = "primary_compress_hero", contentType = "compress_actions_card") {
                PrimaryActionCard(
                    isInspecting = state.isInspectingSelection,
                    destinationLabel = state.settings.outputBaseLabel,
                    onPickPhotosAndVideos = onPickPhotosAndVideos,
                    onPickAnyFiles = onPickAnyFiles,
                    onPickFolder = onPickFolder
                )
            }

            // Card 4 (conditional): Active Batch Status Card
            if (state.files.isNotEmpty()) {
                item(key = "compact_batch_strip", contentType = "batch_status_card") {
                    CompactBatchStatusCard(
                        state = state,
                        onOpenCompressSetup = onOpenCompressSetup,
                        onOpenCompressedFolder = onOpenCompressedFolder,
                        onPauseBatch = onPauseBatch,
                        onResumeBatch = onResumeBatch,
                        onClearBatch = onClearBatch
                    )
                }
            }

            // Card 5: Target-Folder Auto-Compress Card (separate distinct card)
            item(key = "auto_compress_section", contentType = "auto_compress_card") {
                AutoCompressHomeCard(
                    watchedFolders = state.watchedFolders,
                    isAutoScanRunning = state.isAutoScanRunning,
                    onAddAutoFolder = onAddAutoCompressFolder,
                    onScanAutoNow = onRunAutoScanNow
                )
            }

            // Card 6: Dual-Engine Speed Benchmark Card (separate distinct card)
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
        title = "Update v${release.versionName}",
        subtitle = "Verified GitHub self-update",
        icon = MyCompressIcons.ShieldCheck,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    ) {
        if (release.notes.isNotBlank()) {
            Text(
                text = release.notes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.9f),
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
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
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
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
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
                enabled = !isDownloading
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
                        is UpdateDownloadState.ReadyToInstall -> "Install"
                        is UpdateDownloadState.Error -> "Retry"
                        else -> "Update"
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
    storageOverview: StorageOverview
) {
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
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = "Space saved",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                    Text(
                        text = savedStr,
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.10f)
                ) {
                    Text(
                        text = "${savedTotals.totalCompressedFiles} files",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatChip("Photos", photosStr, Modifier.weight(1f))
                StatChip("Videos", videosStr, Modifier.weight(1f))
                StatChip("Archives", archivesStr, Modifier.weight(1f))
            }

            Spacer(modifier = Modifier.height(14.dp))

            LinearProgressIndicator(
                progress = { storageOverview.usedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(50)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "$freeStr free of $totalStr",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.84f)
            )
        }
    }
}

@Composable
private fun StatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.09f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun PrimaryActionCard(
    isInspecting: Boolean,
    destinationLabel: String,
    onPickPhotosAndVideos: () -> Unit,
    onPickAnyFiles: () -> Unit,
    onPickFolder: () -> Unit
) {
    AppSectionCard(
        title = "Compress Media & Files",
        subtitle = "Destination: $destinationLabel",
        icon = MyCompressIcons.SqueezedFileLogo,
        trailingHeader = if (isInspecting) {
            { CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp) }
        } else {
            null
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
                onClick = onPickAnyFiles,
                enabled = !isInspecting,
                shape = AppCardDefaults.InnerShape,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Icon(MyCompressIcons.ArchiveFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Files")
            }
            FilledTonalButton(
                onClick = onPickFolder,
                enabled = !isInspecting,
                shape = AppCardDefaults.InnerShape,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Icon(MyCompressIcons.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Folder")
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
                    Button(onClick = onOpenCompressSetup, modifier = Modifier.weight(1f)) {
                        Text("Configure & Start")
                    }
                    TextButton(onClick = onClearBatch) { Text("Clear") }
                }
                BatchRunState.RUNNING -> {
                    FilledTonalButton(onClick = onPauseBatch) { Text("Pause") }
                    OutlinedButton(onClick = onOpenCompressSetup, modifier = Modifier.weight(1f)) {
                        Text("View Progress")
                    }
                }
                BatchRunState.PAUSED -> {
                    Button(onClick = onResumeBatch) { Text("Resume") }
                    OutlinedButton(onClick = onOpenCompressSetup, modifier = Modifier.weight(1f)) {
                        Text("View Progress")
                    }
                }
                BatchRunState.COMPLETED -> {
                    if (state.savedDoneCount > 0) {
                        Button(onClick = onOpenCompressedFolder, modifier = Modifier.weight(1f)) {
                            Icon(MyCompressIcons.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Folder")
                        }
                    } else {
                        FilledTonalButton(onClick = onOpenCompressSetup, modifier = Modifier.weight(1f)) {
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
    val subtitle = if (activeFolders.isEmpty()) {
        "Automatically compress new files in watched folders"
    } else {
        "${activeFolders.size} active folder(s) · ${activeFolders.first().displayName}"
    }

    AppSectionCard(
        title = "Auto-Compress",
        subtitle = subtitle,
        icon = MyCompressIcons.Folder
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = onAddAutoFolder,
                shape = AppCardDefaults.InnerShape,
                modifier = Modifier.weight(1f)
            ) {
                Text(if (activeFolders.isEmpty()) "Add Watched Folder" else "Add Another")
            }
            if (activeFolders.isNotEmpty()) {
                OutlinedButton(
                    onClick = onScanAutoNow,
                    enabled = !isAutoScanRunning,
                    shape = AppCardDefaults.InnerShape
                ) {
                    if (isAutoScanRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Scanning")
                    } else {
                        Text("Scan Now")
                    }
                }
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
        benchmark.isRunning -> "Benchmarking 10 sample photos across 4 cores…"
        res != null -> String.format(
            Locale.US,
            "MozJPEG %.1f MB/s · Turbo %.1f MB/s",
            res.mozJpegMbPerSec,
            res.turboMbPerSec
        )
        else -> "Compare on-device MozJPEG vs Turbo throughput"
    }

    AppSectionCard(
        title = "Engine Speed Test",
        subtitle = subtitle,
        icon = MyCompressIcons.SpeedBolt,
        trailingHeader = {
            FilledTonalButton(
                onClick = onRunBenchmark,
                enabled = !benchmark.isRunning,
                shape = RoundedCornerShape(12.dp)
            ) {
                if (benchmark.isRunning) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                } else {
                    Text(if (res == null) "Run Test" else "Re-test")
                }
            }
        }
    ) {
        if (res != null) {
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
        } else {
            Text(
                text = "Calibrates live MB-saved estimates to your phone's CPU.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
