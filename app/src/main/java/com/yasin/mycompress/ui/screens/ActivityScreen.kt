package com.yasin.mycompress.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.components.AppCardDefaults
import com.yasin.mycompress.ui.components.AppSectionCard
import com.yasin.mycompress.ui.components.FileJobRow
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.components.HistoryLogRow
import com.yasin.mycompress.ui.components.TrashItemCardRow
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.icons.MyCompressIcons

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ActivityScreen(
    state: MyCompressUiState,
    bottomBarPadding: PaddingValues = PaddingValues(),
    onOpenCompressedFolder: () -> Unit,
    onOpenCompressedFile: (String, String) -> Unit,
    onShareCompressedFile: (String, String) -> Unit,
    onRestoreTrashItem: (String) -> Unit,
    onEmptyTrash: () -> Unit = {},
    onClearHistory: () -> Unit = {},
    onClearBatch: () -> Unit
) {
    // 0 = All sections in separate cards, 1 = History, 2 = Active Batch, 3 = 7-Day Trash
    var selectedFilter by rememberSaveable { mutableIntStateOf(0) }

    val totalSavedFormatted = remember(state.savedTotals.totalSavedBytes) {
        FormatUtils.formatBytes(state.savedTotals.totalSavedBytes)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Activity") },
                actions = {
                    TextButton(onClick = onOpenCompressedFolder) {
                        Icon(
                            imageVector = MyCompressIcons.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open Folder")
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
                .padding(top = innerPadding.calculateTopPadding())
                .padding(bottom = bottomBarPadding.calculateBottomPadding()),
            contentPadding = PaddingValues(
                horizontal = AppCardDefaults.ScreenHorizontalPadding,
                vertical = AppCardDefaults.ScreenVerticalPadding
            ),
            verticalArrangement = Arrangement.spacedBy(AppCardDefaults.CardSpacing)
        ) {
            // Card 1: Activity Overview & Section Filter Card
            item(key = "activity_filter_card", contentType = "filter_card") {
                AppSectionCard(
                    title = "Activity Overview",
                    subtitle = "$totalSavedFormatted saved · ${state.settings.outputBaseLabel}",
                    icon = MyCompressIcons.History,
                    trailingHeader = {
                        OutlinedButton(onClick = onOpenCompressedFolder) {
                            Text("Folder")
                        }
                    }
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedFilter == 0,
                            onClick = { selectedFilter = 0 },
                            label = { Text("All") }
                        )
                        FilterChip(
                            selected = selectedFilter == 1,
                            onClick = { selectedFilter = 1 },
                            label = { Text("History (${state.recentHistory.size})") }
                        )
                        FilterChip(
                            selected = selectedFilter == 2,
                            onClick = { selectedFilter = 2 },
                            label = { Text("Batch (${state.files.size})") }
                        )
                        FilterChip(
                            selected = selectedFilter == 3,
                            onClick = { selectedFilter = 3 },
                            label = { Text("Trash (${state.trashItems.size})") }
                        )
                    }
                }
            }

            // Section Group A: Active Batch (distinct summary card + virtualized item cards)
            if (selectedFilter == 0 || selectedFilter == 2) {
                item(key = "sec_batch_card", contentType = "section_header_card") {
                    AppSectionCard(
                        title = "Active Batch (${state.files.size})",
                        subtitle = if (state.files.isEmpty()) {
                            "Files currently queued or compressed in this session"
                        } else {
                            "Destination: ${state.settings.outputBaseLabel}"
                        },
                        icon = MyCompressIcons.ArchiveFile,
                        trailingHeader = if (state.files.isNotEmpty()) {
                            {
                                TextButton(onClick = onClearBatch) {
                                    Text("Clear")
                                }
                            }
                        } else {
                            null
                        }
                    ) {
                        if (state.files.isEmpty()) {
                            Text(
                                text = "No active batch right now.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = "${state.overallProgressPercent}% overall · ${state.savedDoneCount} saved · ${state.completedCount}/${state.totalActionableCount} processed",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                if (state.files.isNotEmpty()) {
                    items(
                        items = state.files,
                        key = { "b_${it.id}" },
                        contentType = { "batch_item" }
                    ) { file ->
                        FileJobRow(
                            item = file,
                            onOpenOutput = onOpenCompressedFile,
                            onShareOutput = onShareCompressedFile
                        )
                    }
                }
            }

            // Section Group B: Compression History (distinct summary card + virtualized item cards)
            if (selectedFilter == 0 || selectedFilter == 1) {
                item(key = "sec_history_card", contentType = "section_header_card") {
                    AppSectionCard(
                        title = "Compression History (${state.recentHistory.size})",
                        subtitle = "Verified smaller outputs saved to Compressed/",
                        icon = MyCompressIcons.SqueezedFileLogo,
                        trailingHeader = if (state.recentHistory.isNotEmpty()) {
                            {
                                TextButton(onClick = onClearHistory) {
                                    Text("Clear")
                                }
                            }
                        } else {
                            null
                        }
                    ) {
                        if (state.recentHistory.isEmpty()) {
                            Text(
                                text = "No compressed files yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = "${state.savedTotals.totalCompressedFiles} lifetime files · $totalSavedFormatted reclaimed",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                if (state.recentHistory.isNotEmpty()) {
                    items(
                        items = state.recentHistory,
                        key = { "h_${it.id}" },
                        contentType = { "history_item" }
                    ) { item ->
                        HistoryLogRow(
                            item = item,
                            onOpenOutput = onOpenCompressedFile,
                            onShareOutput = onShareCompressedFile
                        )
                    }
                }
            }

            // Section Group C: 7-Day Safety Trash (distinct summary card + virtualized item cards)
            if (selectedFilter == 0 || selectedFilter == 3) {
                item(key = "sec_trash_card", contentType = "section_header_card") {
                    AppSectionCard(
                        title = "7-Day Safety Trash (${state.trashItems.size})",
                        subtitle = "Originals auto-clean after 7 days · restore anytime",
                        icon = MyCompressIcons.Trash,
                        trailingHeader = if (state.trashItems.isNotEmpty()) {
                            {
                                TextButton(onClick = onEmptyTrash) {
                                    Text("Empty", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        } else {
                            null
                        }
                    ) {
                        if (state.trashItems.isEmpty()) {
                            Text(
                                text = "7-day Trash is empty.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            val trashBytes = remember(state.trashItems) {
                                FormatUtils.formatBytes(state.trashItems.sumOf { it.originalSizeBytes })
                            }
                            Text(
                                text = "${state.trashItems.size} recoverable original(s) ($trashBytes)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (state.trashItems.isNotEmpty()) {
                    items(
                        items = state.trashItems,
                        key = { "t_${it.id}" },
                        contentType = { "trash_item" }
                    ) { trash ->
                        TrashItemCardRow(
                            item = trash,
                            onRestore = onRestoreTrashItem
                        )
                    }
                }
            }
        }
    }
}
