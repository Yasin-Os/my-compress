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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.components.FileJobRow
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.components.HistoryLogRow
import com.yasin.mycompress.ui.components.SectionHeader
import com.yasin.mycompress.ui.components.TrashBottomSheet
import com.yasin.mycompress.ui.contract.BatchRunState
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.icons.MyCompressIcons
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: MyCompressUiState,
    onPickPhotosAndVideos: () -> Unit,
    onPickAnyFiles: () -> Unit,
    onPickFolder: () -> Unit,
    onAddAutoCompressFolder: () -> Unit,
    onRunAutoScanNow: () -> Unit,
    onOpenCompressSetup: () -> Unit,
    onOpenSettings: () -> Unit,
    onPauseBatch: () -> Unit,
    onResumeBatch: () -> Unit,
    onCancelBatch: () -> Unit,
    onClearBatch: () -> Unit,
    onRunBenchmark: () -> Unit,
    onRestoreTrashItem: (String) -> Unit,
    onOpenCompressedFile: (String, String) -> Unit,
    onShareCompressedFile: (String, String) -> Unit
) {
    var showTrashSheet by remember { mutableStateOf(false) }

    if (showTrashSheet) {
        TrashBottomSheet(
            items = state.trashItems,
            onRestore = onRestoreTrashItem,
            onDismiss = { showTrashSheet = false }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = MyCompressIcons.SqueezedFileLogo,
                            contentDescription = "My Compress",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "My Compress",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = "On-device · Unlimited · Free",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showTrashSheet = true }) {
                        BadgedBox(
                            badge = {
                                if (state.trashItems.isNotEmpty()) {
                                    Badge { Text(state.trashItems.size.toString()) }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = MyCompressIcons.Trash,
                                contentDescription = "7-day Trash"
                            )
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = MyCompressIcons.Settings,
                            contentDescription = "Settings"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "storage_overview") {
                StorageOverviewCard(state = state)
            }

            item(key = "compress_now_actions") {
                CompressNowEntryCard(
                    isInspecting = state.isInspectingSelection,
                    onPickPhotosAndVideos = onPickPhotosAndVideos,
                    onPickAnyFiles = onPickAnyFiles,
                    onPickFolder = onPickFolder
                )
            }

            if (state.files.isNotEmpty()) {
                item(key = "active_batch_controls") {
                    BatchProgressCard(
                        state = state,
                        onOpenCompressSetup = onOpenCompressSetup,
                        onPauseBatch = onPauseBatch,
                        onResumeBatch = onResumeBatch,
                        onCancelBatch = onCancelBatch,
                        onClearBatch = onClearBatch
                    )
                }
            }

            item(key = "auto_compress_card") {
                AutoCompressSummaryCard(
                    state = state,
                    onAddFolder = onAddAutoCompressFolder,
                    onScanNow = onRunAutoScanNow,
                    onManageInSettings = onOpenSettings
                )
            }

            item(key = "benchmark_card") {
                DualBenchmarkCard(
                    state = state,
                    onRunBenchmark = onRunBenchmark
                )
            }

            if (state.files.isNotEmpty()) {
                item(key = "files_header") {
                    SectionHeader(
                        title = "Current Batch (${state.files.size})",
                        subtitle = "${state.imageCount} photos · ${state.videoCount} videos · ${state.archiveCandidateCount} files"
                    )
                }
                items(
                    items = state.files,
                    key = { "batch_${it.id}" },
                    contentType = { "batch_${it.kind}" }
                ) { fileItem ->
                    FileJobRow(
                        item = fileItem,
                        onOpenOutput = onOpenCompressedFile,
                        onShareOutput = onShareCompressedFile
                    )
                }
            }

            if (state.recentHistory.isNotEmpty()) {
                item(key = "history_header") {
                    SectionHeader(
                        title = "Recent History (${state.recentHistory.size})",
                        subtitle = "Saved in ${state.settings.outputBaseLabel}/{Photos, Videos, Archives}"
                    )
                }
                items(
                    items = state.recentHistory.take(30),
                    key = { "hist_${it.id}" },
                    contentType = { "history_row" }
                ) { historyItem ->
                    HistoryLogRow(
                        item = historyItem,
                        onOpenOutput = onOpenCompressedFile,
                        onShareOutput = onShareCompressedFile
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageOverviewCard(state: MyCompressUiState) {
    val totalStr = remember(state.storageOverview.totalBytes) {
        FormatUtils.formatBytes(state.storageOverview.totalBytes)
    }
    val freeStr = remember(state.storageOverview.freeBytes) {
        FormatUtils.formatBytes(state.storageOverview.freeBytes)
    }
    val savedStr = remember(state.savedTotals.totalSavedBytes) {
        FormatUtils.formatBytes(state.savedTotals.totalSavedBytes)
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
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Space saved",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
                Text(
                    text = "${state.savedTotals.totalCompressedFiles} compressed",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = savedStr,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SavedBreakdownPill(
                    label = "Photos",
                    value = photosStr,
                    modifier = Modifier.weight(1f)
                )
                SavedBreakdownPill(
                    label = "Videos",
                    value = videosStr,
                    modifier = Modifier.weight(1f)
                )
                SavedBreakdownPill(
                    label = "Archives",
                    value = archivesStr,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            LinearProgressIndicator(
                progress = { state.storageOverview.usedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$freeStr free of $totalStr",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
                Text(
                    text = state.settings.outputBaseLabel,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun SavedBreakdownPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.09f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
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
private fun CompressNowEntryCard(
    isInspecting: Boolean,
    onPickPhotosAndVideos: () -> Unit,
    onPickAnyFiles: () -> Unit,
    onPickFolder: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(
                    title = "Compress Now",
                    subtitle = "Photos, 4K videos & files · Verified before replace",
                    modifier = Modifier.weight(1f)
                )
                if (isInspecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.2.dp
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onPickPhotosAndVideos,
                enabled = !isInspecting,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(imageVector = MyCompressIcons.Photo, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Pick Photos & Videos")
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onPickAnyFiles,
                    enabled = !isInspecting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Icon(
                        imageVector = MyCompressIcons.ArchiveFile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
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
                    Icon(
                        imageVector = MyCompressIcons.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Folder")
                }
            }
        }
    }
}

@Composable
private fun BatchProgressCard(
    state: MyCompressUiState,
    onOpenCompressSetup: () -> Unit,
    onPauseBatch: () -> Unit,
    onResumeBatch: () -> Unit,
    onCancelBatch: () -> Unit,
    onClearBatch: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            val headline = when (state.batchState) {
                BatchRunState.READY -> "Ready · ≈ ${FormatUtils.formatBytes(state.estimatedSavedBytesCurrent)} est. saved"
                BatchRunState.RUNNING -> "Compressing ${state.completedCount}/${state.totalActionableCount}"
                BatchRunState.PAUSED -> "Paused ${state.completedCount}/${state.totalActionableCount}"
                BatchRunState.COMPLETED -> "Done · Saved ${FormatUtils.formatBytes(state.batchSavedBytes)}"
                BatchRunState.CANCELLED -> "Cancelled · Originals untouched"
                BatchRunState.IDLE -> "Idle"
            }
            Text(
                text = headline,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { state.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (state.batchState) {
                    BatchRunState.READY -> {
                        Button(
                            onClick = onOpenCompressSetup,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Quality & Start")
                        }
                        OutlinedButton(onClick = onClearBatch) {
                            Text("Clear")
                        }
                    }
                    BatchRunState.RUNNING -> {
                        FilledTonalButton(
                            onClick = onPauseBatch,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(MyCompressIcons.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pause")
                        }
                        OutlinedButton(onClick = onCancelBatch) {
                            Text("Cancel")
                        }
                    }
                    BatchRunState.PAUSED -> {
                        Button(
                            onClick = onResumeBatch,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(MyCompressIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Resume")
                        }
                        OutlinedButton(onClick = onCancelBatch) {
                            Text("Cancel")
                        }
                    }
                    BatchRunState.COMPLETED, BatchRunState.CANCELLED, BatchRunState.IDLE -> {
                        FilledTonalButton(
                            onClick = onOpenCompressSetup,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Details")
                        }
                        TextButton(onClick = onClearBatch) {
                            Text("Dismiss")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoCompressSummaryCard(
    state: MyCompressUiState,
    onAddFolder: () -> Unit,
    onScanNow: () -> Unit,
    onManageInSettings: () -> Unit
) {
    val activeFolders = state.watchedFolders.count { it.enabled }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(
                    title = "Auto-Compress Folders",
                    subtitle = if (state.watchedFolders.isEmpty()) {
                        "Auto-compress new files arriving in chosen folders"
                    } else {
                        "$activeFolders/${state.watchedFolders.size} active · New files only"
                    },
                    modifier = Modifier.weight(1f)
                )
                if (state.watchedFolders.isNotEmpty()) {
                    TextButton(onClick = onManageInSettings) {
                        Text("Manage")
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onAddFolder,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(MyCompressIcons.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Target Folder")
                }
                if (activeFolders > 0) {
                    OutlinedButton(
                        onClick = onScanNow,
                        enabled = !state.isAutoScanRunning,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (state.isAutoScanRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Scan Now")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DualBenchmarkCard(
    state: MyCompressUiState,
    onRunBenchmark: () -> Unit
) {
    val bench = state.benchmark
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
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
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Phone Speed Benchmark",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = bench.message ?: "Measures MozJPEG & Turbo MB/s on 10 photos",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onRunBenchmark,
                    enabled = !bench.isRunning,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (bench.isRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Run")
                    }
                }
            }

            val res = bench.lastResult
            if (res != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EngineSpeedChip(
                        title = "MozJPEG JNI",
                        speedText = String.format(Locale.US, "%.1f MB/s", res.mozJpegMbPerSec),
                        savedText = "−${(res.mozJpegSavingRatio * 100f).roundToInt()}% · ${res.mozJpegElapsedMs} ms",
                        modifier = Modifier.weight(1f)
                    )
                    EngineSpeedChip(
                        title = "Turbo Mode",
                        speedText = String.format(Locale.US, "%.1f MB/s", res.turboMbPerSec),
                        savedText = "−${(res.turboSavingRatio * 100f).roundToInt()}% · ${res.turboElapsedMs} ms",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun EngineSpeedChip(
    title: String,
    speedText: String,
    savedText: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = speedText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = savedText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
