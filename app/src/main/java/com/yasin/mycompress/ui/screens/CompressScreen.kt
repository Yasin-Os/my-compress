package com.yasin.mycompress.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.components.FileJobRow
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.components.SectionHeader
import com.yasin.mycompress.ui.contract.ArchiveFormat
import com.yasin.mycompress.ui.contract.BatchRunState
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.icons.MyCompressIcons
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CompressScreen(
    state: MyCompressUiState,
    onNavigateBack: () -> Unit,
    onSelectPreset: (QualityPreset) -> Unit,
    onCustomQualityChange: (Int) -> Unit,
    onSelectMaxResolution: (MaxResolution) -> Unit,
    onToggleTurboMode: (Boolean) -> Unit,
    onTogglePngToWebp: (Boolean) -> Unit,
    onToggleKeepExif: (Boolean) -> Unit,
    onSelectArchiveFormat: (ArchiveFormat) -> Unit,
    onStartBatch: () -> Unit,
    onPauseBatch: () -> Unit,
    onResumeBatch: () -> Unit,
    onCancelBatch: () -> Unit
) {
    val controlsEditable = state.batchState != BatchRunState.RUNNING &&
        state.batchState != BatchRunState.PAUSED

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Compress Options") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = MyCompressIcons.ArrowBack,
                            contentDescription = "Back"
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
            if (state.videoSkippedCount > 0) {
                item(key = "video_v03_notice") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = MyCompressIcons.Video,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "${state.videoSkippedCount} video file(s) listed and skipped in v0.1. Video compression (including 4K any-to-any downscaling via Media3 HW H.265) is coming in v0.3.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            item(key = "quality_section") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        SectionHeader(
                            title = "Target Photo Quality (${state.jobOptions.quality}%)",
                            subtitle = state.jobOptions.preset.summary
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                QualityPreset.ORIGINAL,
                                QualityPreset.HIGH,
                                QualityPreset.BALANCED,
                                QualityPreset.SMALL
                            ).forEach { preset ->
                                FilterChip(
                                    selected = state.jobOptions.preset == preset,
                                    onClick = { onSelectPreset(preset) },
                                    enabled = controlsEditable,
                                    label = { Text("${preset.label} (${preset.defaultQuality}%)") }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Custom quality slider: ${state.jobOptions.quality}%",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = state.jobOptions.quality.toFloat(),
                            onValueChange = { onCustomQualityChange(it.roundToInt()) },
                            valueRange = 10f..100f,
                            enabled = controlsEditable
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        SectionHeader(
                            title = "Max Photo Resolution",
                            subtitle = state.jobOptions.maxResolution.description
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MaxResolution.entries.forEach { res ->
                                FilterChip(
                                    selected = state.jobOptions.maxResolution == res,
                                    onClick = { onSelectMaxResolution(res) },
                                    enabled = controlsEditable,
                                    label = { Text(res.label) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "toggles_section") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        LabeledSwitchRow(
                            title = "Turbo Mode (4–5× faster)",
                            subtitle = if (state.jobOptions.turboModeEnabled) {
                                "Uses built-in libjpeg-turbo for fastest speed (~12% larger than MozJPEG)."
                            } else {
                                "Off: uses MozJPEG trellis encoder for maximum .jpg space savings."
                            },
                            checked = state.jobOptions.turboModeEnabled,
                            enabled = controlsEditable,
                            onCheckedChange = onToggleTurboMode
                        )

                        LabeledSwitchRow(
                            title = "Convert PNG → Lossless WebP",
                            subtitle = "Shrinks screenshots and transparent PNGs by ~25–45% with zero pixel loss.",
                            checked = state.jobOptions.convertPngToWebp,
                            enabled = controlsEditable,
                            onCheckedChange = onTogglePngToWebp
                        )

                        LabeledSwitchRow(
                            title = "Keep EXIF Metadata",
                            subtitle = if (state.jobOptions.keepExif) {
                                "Preserves photo date, camera model, and location tags."
                            } else {
                                "Strips camera & GPS metadata while keeping photo upright."
                            },
                            checked = state.jobOptions.keepExif,
                            enabled = controlsEditable,
                            onCheckedChange = onToggleKeepExif
                        )

                        if (state.archiveCandidateCount > 0) {
                            Column {
                                SectionHeader(
                                    title = "General Files Archive Format (Level ${state.jobOptions.archiveZstdLevel})",
                                    subtitle = state.jobOptions.archiveFormat.description
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ArchiveFormat.entries.forEach { fmt ->
                                        FilterChip(
                                            selected = state.jobOptions.archiveFormat == fmt,
                                            onClick = { onSelectArchiveFormat(fmt) },
                                            enabled = controlsEditable,
                                            label = { Text(fmt.label) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "pre_action_summary_and_cta") {
                PreActionExecutionCard(
                    state = state,
                    onStartBatch = onStartBatch,
                    onPauseBatch = onPauseBatch,
                    onResumeBatch = onResumeBatch,
                    onCancelBatch = onCancelBatch
                )
            }

            item(key = "file_preview_header") {
                SectionHeader(
                    title = "Files in This Batch (${state.files.size})",
                    subtitle = "${state.imageCount} photos · ${state.archiveCandidateCount} general files · ${state.videoSkippedCount + state.alreadyCompressedSkippedCount} skipped"
                )
            }

            items(
                items = state.files,
                key = { it.id },
                contentType = { it.kind }
            ) { item ->
                FileJobRow(item = item)
            }
        }
    }
}

@Composable
private fun PreActionExecutionCard(
    state: MyCompressUiState,
    onStartBatch: () -> Unit,
    onPauseBatch: () -> Unit,
    onResumeBatch: () -> Unit,
    onCancelBatch: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            val encoderName = if (state.jobOptions.turboModeEnabled) "Turbo JPEG" else "MozJPEG"
            Text(
                text = "What will happen before anything is replaced",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "• Compresses ${state.imageCount} photo(s) with $encoderName at ${state.jobOptions.quality}% and ${state.archiveCandidateCount} file(s) with lossless ${state.jobOptions.archiveFormat.extension}.\n" +
                    "• Verifies every output in a temp file first (full image decode & 64-bit checksum).\n" +
                    "• Originals policy: ${state.settings.originalsPolicy.title}.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )

            if (state.batchState == BatchRunState.RUNNING ||
                state.batchState == BatchRunState.PAUSED ||
                state.batchState == BatchRunState.COMPLETED
            ) {
                Spacer(modifier = Modifier.height(14.dp))
                LinearProgressIndicator(
                    progress = { state.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(9.dp)
                        .clip(RoundedCornerShape(50))
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${state.completedCount} / ${state.totalActionableCount} processed · Saved ${FormatUtils.formatBytes(state.batchSavedBytes)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            when (state.batchState) {
                BatchRunState.RUNNING -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilledTonalButton(
                            onClick = onPauseBatch,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 54.dp)
                        ) {
                            Icon(imageVector = MyCompressIcons.Pause, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pause Batch")
                        }
                        OutlinedButton(
                            onClick = onCancelBatch,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 54.dp)
                        ) {
                            Text("Cancel Safely")
                        }
                    }
                }
                BatchRunState.PAUSED -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onResumeBatch,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 54.dp)
                        ) {
                            Icon(imageVector = MyCompressIcons.Play, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Resume Batch")
                        }
                        OutlinedButton(
                            onClick = onCancelBatch,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 54.dp)
                        ) {
                            Text("Cancel Safely")
                        }
                    }
                }
                else -> {
                    Button(
                        onClick = onStartBatch,
                        enabled = state.totalActionableCount > 0,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                    ) {
                        Text(
                            text = if (state.batchState == BatchRunState.COMPLETED) {
                                "Run Again (${state.totalActionableCount} items)"
                            } else {
                                "Start Compression (${state.totalActionableCount} items)"
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun LabeledSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange
        )
    }
}
