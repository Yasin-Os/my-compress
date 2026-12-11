package com.yasin.mycompress.ui.screens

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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.contract.BatchRunState
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.contract.UpdateDownloadState
import com.yasin.mycompress.ui.contract.UpdateReleaseInfo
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
                            text = "My Compress",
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
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "compact_stats_header") {
                CompactStatsHeaderCard(state = state)
            }

            if (availableUpdate != null) {
                item(key = "update_available_card") {
                    UpdateAvailableCard(
                        release = availableUpdate,
                        downloadState = state.update.downloadState,
                        onUpdateNow = onUpdateNow,
                        onDismiss = onDismissUpdate
                    )
                }
            }

            item(key = "primary_compress_hero") {
                PrimaryActionCard(
                    isInspecting = state.isInspectingSelection,
                    destinationLabel = state.settings.outputBaseLabel,
                    onPickPhotosAndVideos = onPickPhotosAndVideos,
                    onPickAnyFiles = onPickAnyFiles,
                    onPickFolder = onPickFolder
                )
            }

            if (state.files.isNotEmpty()) {
                item(key = "compact_batch_strip") {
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

            item(key = "tidy_status_section") {
                TidyToolsCard(
                    state = state,
                    onAddAutoFolder = onAddAutoCompressFolder,
                    onScanAutoNow = onRunAutoScanNow,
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

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = MyCompressIcons.ShieldCheck,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Update v${release.versionName}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            if (release.notes.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = release.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.86f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            when (downloadState) {
                is UpdateDownloadState.Downloading -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    if (downloadState.progressFraction >= 0f) {
                        LinearProgressIndicator(
                            progress = { downloadState.progressFraction.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50)),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val pct = (downloadState.progressFraction.coerceIn(0f, 1f) * 100f).roundToInt()
                        val dlStr = FormatUtils.formatBytes(downloadState.downloadedBytes)
                        val totStr = FormatUtils.formatBytes(downloadState.totalBytes)
                        Text(
                            text = "$pct% · $dlStr / $totStr",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50)),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Downloading · ${FormatUtils.formatBytes(downloadState.downloadedBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                        )
                    }
                }
                is UpdateDownloadState.ReadyToInstall -> {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Verified · ready to install",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
                is UpdateDownloadState.Error -> {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = downloadState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                UpdateDownloadState.Idle -> Unit
            }

            Spacer(modifier = Modifier.height(12.dp))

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
}

@Composable
private fun CompactStatsHeaderCard(state: MyCompressUiState) {
    val savedStr = remember(state.savedTotals.totalSavedBytes) {
        FormatUtils.formatBytes(state.savedTotals.totalSavedBytes)
    }
    val freeStr = remember(state.storageOverview.freeBytes) {
        FormatUtils.formatBytes(state.storageOverview.freeBytes)
    }
    val totalStr = remember(state.storageOverview.totalBytes) {
        FormatUtils.formatBytes(state.storageOverview.totalBytes)
    }
    val photosStr = remember(state.savedTotals.imageSavedBytes) {
        FormatUtils.formatCompactMb(state.savedTotals.imageSavedBytes)
    }
    val videosStr = remember(state.savedTotals.videoSavedBytes) {
        FormatUtils.formatCompactMb(state.savedTotals.videoSavedBytes)
    }
    val archivesStr = remember(state.savedTotals.archiveSavedBytes) {
        FormatUtils.formatCompactMb(state.savedTotals.archiveSavedBytes)
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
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
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                    )
                    Text(
                        text = savedStr,
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Text(
                    text = "${state.savedTotals.totalCompressedFiles} files",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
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
                progress = { state.storageOverview.usedFraction },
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
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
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
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.08f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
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
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Compress",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (isInspecting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(
                        text = "→ $destinationLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onPickPhotosAndVideos,
                enabled = !isInspecting,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(imageVector = MyCompressIcons.Photo, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Photos & Videos",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onPickAnyFiles,
                    enabled = !isInspecting,
                    shape = RoundedCornerShape(14.dp),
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
                    shape = RoundedCornerShape(14.dp),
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
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            val title = when (state.batchState) {
                BatchRunState.READY -> "${state.files.size} selected · ≈ −${FormatUtils.formatCompactMb(state.estimatedSavedBytesCurrent)}"
                BatchRunState.RUNNING -> "Compressing ${state.completedCount}/${state.totalActionableCount}"
                BatchRunState.PAUSED -> "Paused ${state.completedCount}/${state.totalActionableCount}"
                BatchRunState.COMPLETED -> if (state.savedDoneCount > 0) {
                    "Saved ${FormatUtils.formatBytes(state.batchSavedBytes)} → ${state.batchDestinationSummary}"
                } else {
                    "Already small · Originals kept"
                }
                BatchRunState.CANCELLED -> "Cancelled · Originals kept"
                BatchRunState.IDLE -> "Idle"
            }

            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (state.batchState == BatchRunState.RUNNING || state.batchState == BatchRunState.PAUSED) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { state.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (state.batchState) {
                    BatchRunState.READY -> {
                        Button(onClick = onOpenCompressSetup, modifier = Modifier.weight(1f)) {
                            Text("Start")
                        }
                        TextButton(onClick = onClearBatch) { Text("Clear") }
                    }
                    BatchRunState.RUNNING -> {
                        FilledTonalButton(onClick = onPauseBatch) { Text("Pause") }
                        OutlinedButton(onClick = onOpenCompressSetup, modifier = Modifier.weight(1f)) {
                            Text("View")
                        }
                    }
                    BatchRunState.PAUSED -> {
                        Button(onClick = onResumeBatch) { Text("Resume") }
                        OutlinedButton(onClick = onOpenCompressSetup, modifier = Modifier.weight(1f)) {
                            Text("View")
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
}

@Composable
private fun TidyToolsCard(
    state: MyCompressUiState,
    onAddAutoFolder: () -> Unit,
    onScanAutoNow: () -> Unit,
    onRunBenchmark: () -> Unit
) {
    val activeFolders = state.watchedFolders.filter { it.enabled }
    val bench = state.benchmark

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Row 1: Auto-Compress
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = MyCompressIcons.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-Compress",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = if (activeFolders.isEmpty()) {
                            "Watch folders for new files"
                        } else {
                            "${activeFolders.size} active (${activeFolders.first().displayName})"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (activeFolders.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onScanAutoNow,
                        enabled = !state.isAutoScanRunning,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (state.isAutoScanRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Scan")
                        }
                    }
                } else {
                    FilledTonalButton(
                        onClick = onAddAutoFolder,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Add")
                    }
                }
            }

            // Row 2: Speed Benchmark
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = MyCompressIcons.SpeedBolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Speed Test",
                            style = MaterialTheme.typography.titleSmall
                        )
                        val res = bench.lastResult
                        Text(
                            text = if (bench.isRunning) {
                                "Testing 10 photos…"
                            } else if (res != null) {
                                String.format(
                                    Locale.US,
                                    "MozJPEG %.1f · Turbo %.1f MB/s",
                                    res.mozJpegMbPerSec,
                                    res.turboMbPerSec
                                )
                            } else {
                                "MozJPEG vs Turbo MB/s"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalButton(
                        onClick = onRunBenchmark,
                        enabled = !bench.isRunning,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (bench.isRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Test")
                        }
                    }
                }

                val res = bench.lastResult
                if (res != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiniSpeedBadge(
                            label = "MozJPEG",
                            value = String.format(Locale.US, "%.1f MB/s (−%d%%)", res.mozJpegMbPerSec, (res.mozJpegSavingRatio * 100f).roundToInt()),
                            modifier = Modifier.weight(1f)
                        )
                        MiniSpeedBadge(
                            label = "Turbo",
                            value = String.format(Locale.US, "%.1f MB/s (−%d%%)", res.turboMbPerSec, (res.turboSavingRatio * 100f).roundToInt()),
                            modifier = Modifier.weight(1f)
                        )
                    }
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
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        }
    }
}
