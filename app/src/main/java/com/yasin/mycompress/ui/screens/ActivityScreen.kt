package com.yasin.mycompress.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.components.AppCardDefaults
import com.yasin.mycompress.ui.components.AppSectionCard
import com.yasin.mycompress.ui.components.ConfirmDestructiveDialog
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.components.HistoryLogRow
import com.yasin.mycompress.ui.components.TrashItemCardRow
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.icons.MyCompressIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityScreen(
    state: MyCompressUiState,
    bottomBarPadding: PaddingValues = PaddingValues(),
    onOpenCompressedFolder: () -> Unit,
    onOpenCompressedFile: (String, String) -> Unit,
    onShareCompressedFile: (String, String) -> Unit,
    onRestoreTrashItem: (String) -> Unit,
    onEmptyTrash: () -> Unit = {},
    onDeleteTrashItem: (String) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onClearBatch: () -> Unit
) {
    var historyExpanded by rememberSaveable { mutableStateOf(false) }
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }

    val totalSavedFormatted = remember(state.savedTotals.totalSavedBytes) {
        FormatUtils.formatBytes(state.savedTotals.totalSavedBytes)
    }
    val trashBytes = remember(state.trashItems) {
        FormatUtils.formatBytes(state.trashItems.sumOf { it.originalSizeBytes })
    }

    if (showEmptyTrashConfirm) {
        ConfirmDestructiveDialog(
            title = "Empty Trash?",
            text = "All ${state.trashItems.size} original(s) in Trash will be permanently " +
                "deleted and cannot be restored.",
            confirmLabel = "Empty Trash",
            onConfirm = {
                showEmptyTrashConfirm = false
                onEmptyTrash()
            },
            onDismiss = { showEmptyTrashConfirm = false }
        )
    }
    if (showClearHistoryConfirm) {
        ConfirmDestructiveDialog(
            title = "Clear history?",
            text = "The compressed-files history list will be cleared. " +
                "Your compressed files themselves are not deleted.",
            confirmLabel = "Clear",
            onConfirm = {
                showClearHistoryConfirm = false
                onClearHistory()
            },
            onDismiss = { showClearHistoryConfirm = false }
        )
    }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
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
                    containerColor = androidx.compose.ui.graphics.Color.Transparent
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
            // 7-Day Safety Trash (summary card + virtualized item cards)
            item(key = "sec_trash_card", contentType = "section_header_card") {
                AppSectionCard(
                    title = "7-Day Safety Trash (${state.trashItems.size})",
                    subtitle = "Restore or delete · auto-clean after 7 days",
                    icon = MyCompressIcons.Trash,
                    trailingHeader = if (state.trashItems.isNotEmpty()) {
                        {
                            TextButton(onClick = { showEmptyTrashConfirm = true }) {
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
                        onRestore = onRestoreTrashItem,
                        onDelete = onDeleteTrashItem
                    )
                }
            }

            // Compressed-files history: its own section, not part of Trash (P1-76).
            // Rows are LazyColumn items, so only visible rows compose.
            if (state.recentHistory.isNotEmpty()) {
                item(key = "sec_history_card", contentType = "section_header_card") {
                    AppSectionCard(
                        title = "Compressed Files (${state.recentHistory.size})",
                        subtitle = "${state.savedTotals.totalCompressedFiles} lifetime files · " +
                            "$totalSavedFormatted reclaimed",
                        icon = MyCompressIcons.History,
                        trailingHeader = {
                            TextButton(onClick = { showClearHistoryConfirm = true }) {
                                Text("Clear")
                            }
                        }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { historyExpanded = !historyExpanded }) {
                                Text(
                                    if (historyExpanded) {
                                        "Hide compressed files"
                                    } else {
                                        "Show compressed files (${state.recentHistory.size})"
                                    }
                                )
                            }
                        }
                    }
                }

                if (historyExpanded) {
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
        }
    }
}
