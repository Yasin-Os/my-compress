package com.yasin.mycompress.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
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
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.components.FileJobRow
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.components.SectionHeader
import com.yasin.mycompress.ui.components.TrashBottomSheet
import com.yasin.mycompress.ui.contract.BatchRunState
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.icons.MyCompressIcons
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: MyCompressUiState,
    onPickPhotosAndFiles: () -> Unit,
    onPickPhotosOnly: () -> Unit,
    onPickFolder: () -> Unit,
    onOpenCompressSetup: () -> Unit,
    onOpenSettings: () -> Unit,
    onPauseBatch: () -> Unit,
    onResumeBatch: () -> Unit,
    onCancelBatch: () -> Unit,
    onClearBatch: () -> Unit,
    onRunBenchmark: () -> Unit,
    onRestoreTrashItem: (String) -> Unit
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
                            contentDescription = "My Compress Logo",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "My Compress",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = "On-device · Unlimited & Free",
                                style = MaterialTheme.typography.labelMedium,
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
                                contentDescription = "Open 7-day Trash"
                            )
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = MyCompressIcons.Settings,
                            contentDescription = "Open Settings"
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
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "storage_overview") {
                StorageOverviewCard(state = state)
            }

            item(key = "compress_now_actions") {
                CompressNowEntryCard(
                    isInspecting = state.isInspectingSelection,
                    onPickPhotosAndFiles = onPickPhotosAndFiles,
                    onPickPhotosOnly = onPickPhotosOnly,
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

            item(key = "benchmark_card") {
                BenchmarkCard(
                    state = state,
                    onRunBenchmark = onRunBenchmark
                )
            }

            item(key = "files_header") {
                SectionHeader(
                    title = if (state.files.isEmpty()) "Queue & File Activity" else "Selected Files (${state.files.size})",
                    subtitle = if (state.files.isEmpty()) {
                        "Files you pick appear here with before/after sizes and safety status."
                    } else {
                        "${state.imageCount} photos · ${state.archiveCandidateCount} general files · ${state.videoSkippedCount} videos (v0.3)"
                    }
                )
            }

            if (state.files.isEmpty()) {
                item(key = "empty_state") {
                    EmptyQueueCard()
                }
            } else {
                items(
                    items = state.files,
                    key = { it.id },
                    contentType = { it.kind }
                ) { fileItem ->
                    FileJobRow(item = fileItem)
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

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(22.dp)) {
            Text(
                text = "Space saved by this app",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = savedStr,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            if (state.savedTotals.totalCompressedFiles > 0) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Photos: ${FormatUtils.formatBytes(state.savedTotals.imageSavedBytes)} · Files: ${FormatUtils.formatBytes(state.savedTotals.archiveSavedBytes)} (${state.savedTotals.totalCompressedFiles} items)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            LinearProgressIndicator(
                progress = { state.storageOverview.usedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(50)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f)
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Free Space",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                    )
                    Text(
                        text = freeStr,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Total Phone Storage",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                    )
                    Text(
                        text = totalStr,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun CompressNowEntryCard(
    isInspecting: Boolean,
    onPickPhotosAndFiles: () -> Unit,
    onPickPhotosOnly: () -> Unit,
    onPickFolder: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            SectionHeader(
                title = "Compress Now",
                subtitle = "Choose photos, documents, or an entire folder. You will review quality and safety options before anything changes."
            )
            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onPickPhotosAndFiles,
                enabled = !isInspecting,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
            ) {
                if (isInspecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Reading selection…")
                } else {
                    Icon(imageVector = MyCompressIcons.Photo, contentDescription = null)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Pick Files or Media (Unlimited)")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onPickFolder,
                    enabled = !isInspecting,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                ) {
                    Icon(imageVector = MyCompressIcons.Folder, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pick Folder")
                }

                OutlinedButton(
                    onClick = onPickPhotosOnly,
                    enabled = !isInspecting,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                ) {
                    Text("Photo Picker")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = MyCompressIcons.ShieldCheck,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Temp-verified first · No internet · Originals kept safe",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                val headline = when (state.batchState) {
                    BatchRunState.READY -> "Ready to Compress"
                    BatchRunState.RUNNING -> "Compressing Batch…"
                    BatchRunState.PAUSED -> "Batch Paused"
                    BatchRunState.COMPLETED -> "Batch Complete"
                    BatchRunState.CANCELLED -> "Batch Cancelled"
                    BatchRunState.IDLE -> "Batch Queue"
                }
                Text(
                    text = headline,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "${state.completedCount} / ${state.totalActionableCount}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            LinearProgressIndicator(
                progress = { state.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(9.dp)
                    .clip(RoundedCornerShape(50))
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Saved in this batch: ${FormatUtils.formatBytes(state.batchSavedBytes)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (state.batchState) {
                    BatchRunState.READY -> {
                        Button(
                            onClick = onOpenCompressSetup,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Review Quality & Start")
                        }
                        OutlinedButton(
                            onClick = onClearBatch,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Clear")
                        }
                    }
                    BatchRunState.RUNNING -> {
                        FilledTonalButton(
                            onClick = onPauseBatch,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(imageVector = MyCompressIcons.Pause, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pause")
                        }
                        OutlinedButton(
                            onClick = onCancelBatch,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Cancel")
                        }
                    }
                    BatchRunState.PAUSED -> {
                        Button(
                            onClick = onResumeBatch,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(imageVector = MyCompressIcons.Play, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Resume")
                        }
                        OutlinedButton(
                            onClick = onCancelBatch,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Cancel")
                        }
                    }
                    BatchRunState.COMPLETED, BatchRunState.CANCELLED, BatchRunState.IDLE -> {
                        FilledTonalButton(
                            onClick = onOpenCompressSetup,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Compress Options")
                        }
                        TextButton(
                            onClick = onClearBatch,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Dismiss List")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BenchmarkCard(
    state: MyCompressUiState,
    onRunBenchmark: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = MyCompressIcons.SpeedBolt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                val speedHeadline = state.benchmark.throughputMbPerSec?.let {
                    String.format(Locale.US, "Device Speed: %.1f MB/s", it)
                } ?: "Phone Speed Benchmark"
                Text(
                    text = speedHeadline,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = state.benchmark.message
                        ?: "Compresses 10 sample photos on-device to measure real MB/s.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            AssistChip(
                onClick = onRunBenchmark,
                enabled = !state.benchmark.isRunning,
                label = {
                    Text(if (state.benchmark.isRunning) "Testing…" else "Benchmark")
                }
            )
        }
    }
}

@Composable
private fun EmptyQueueCard() {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = MyCompressIcons.SqueezedFileLogo,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(42.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Nothing queued yet",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Tap “Pick Files or Media” or “Pick Folder” above to squeeze JPEG/PNG/WebP photos and archive general files into verified .zst packages—100% privately on your phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
