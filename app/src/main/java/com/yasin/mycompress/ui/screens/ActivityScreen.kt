package com.yasin.mycompress.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.components.FileJobRow
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.components.HistoryLogRow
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
    onClearBatch: () -> Unit
) {
    var selectedSection by rememberSaveable { mutableIntStateOf(0) }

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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .padding(bottom = bottomBarPadding.calculateBottomPadding())
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = selectedSection == 0,
                    onClick = { selectedSection = 0 },
                    label = { Text("History (${state.recentHistory.size})") }
                )
                FilterChip(
                    selected = selectedSection == 1,
                    onClick = { selectedSection = 1 },
                    label = { Text("Batch (${state.files.size})") }
                )
                FilterChip(
                    selected = selectedSection == 2,
                    onClick = { selectedSection = 2 },
                    label = { Text("Trash (${state.trashItems.size})") }
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (selectedSection) {
                    0 -> {
                        if (state.recentHistory.isEmpty()) {
                            item(key = "empty_history") {
                                EmptySectionNote("No compressed files yet.")
                            }
                        } else {
                            items(
                                items = state.recentHistory,
                                key = { "h_${it.id}" },
                                contentType = { "history" }
                            ) { item ->
                                HistoryLogRow(
                                    item = item,
                                    onOpenOutput = onOpenCompressedFile,
                                    onShareOutput = onShareCompressedFile
                                )
                            }
                        }
                    }
                    1 -> {
                        if (state.files.isEmpty()) {
                            item(key = "empty_batch") {
                                EmptySectionNote("No active batch.")
                            }
                        } else {
                            item(key = "batch_bar") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Destination: ${state.settings.outputBaseLabel}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TextButton(onClick = onClearBatch) {
                                        Text("Clear")
                                    }
                                }
                            }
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
                    2 -> {
                        if (state.trashItems.isEmpty()) {
                            item(key = "empty_trash") {
                                EmptySectionNote("7-day Trash is empty.")
                            }
                        } else {
                            items(
                                items = state.trashItems,
                                key = { "t_${it.id}" },
                                contentType = { "trash" }
                            ) { trash ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    tonalElevation = 1.dp,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = trash.originalName,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${FormatUtils.formatBytes(trash.originalSizeBytes)} · ${trash.daysRemaining}d left",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        FilledTonalButton(
                                            onClick = { onRestoreTrashItem(trash.id) },
                                            contentPadding = ButtonDefaults.TextButtonContentPadding
                                        ) {
                                            Text("Restore")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptySectionNote(text: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(18.dp)
        )
    }
}
