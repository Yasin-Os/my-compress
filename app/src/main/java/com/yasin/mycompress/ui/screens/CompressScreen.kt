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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.components.CompactSwitchRow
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

private val VIDEO_BITRATE_CHOICES: List<Pair<String, Int?>> = listOf(
    "Auto" to null,
    "2 Mbps" to 2_000,
    "4 Mbps" to 4_000,
    "6 Mbps" to 6_000,
    "8 Mbps" to 8_000
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CompressScreen(
    state: MyCompressUiState,
    onNavigateBack: () -> Unit,
    onSelectPreset: (QualityPreset) -> Unit,
    onCustomQualityChange: (Int) -> Unit,
    onSelectMaxResolution: (MaxResolution) -> Unit,
    onSelectVideoBitrateKbps: (Int?) -> Unit,
    onToggleTurboMode: (Boolean) -> Unit,
    onTogglePngToWebp: (Boolean) -> Unit,
    onToggleKeepExif: (Boolean) -> Unit,
    onToggleSkipDuplicates: (Boolean) -> Unit,
    onSelectArchiveFormat: (ArchiveFormat) -> Unit,
    onStartBatch: () -> Unit,
    onPauseBatch: () -> Unit,
    onResumeBatch: () -> Unit,
    onCancelBatch: () -> Unit,
    onOpenCompressedFile: (String, String) -> Unit,
    onShareCompressedFile: (String, String) -> Unit
) {
    val controlsEditable = state.batchState != BatchRunState.RUNNING &&
        state.batchState != BatchRunState.PAUSED

    val totalSelectedBytes = remember(state.files) { state.totalSelectedBytes }
    val estimatedSavedNow = remember(state.files, state.jobOptions, state.settings) {
        state.estimatedSavedBytesCurrent
    }
    val estimatedAfterBytes = (totalSelectedBytes - estimatedSavedNow).coerceAtLeast(0L)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Compress") },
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
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "live_savings_preview_banner") {
                LiveSavingsPreviewCard(
                    state = state,
                    totalBytes = totalSelectedBytes,
                    estimatedSavedBytes = estimatedSavedNow,
                    estimatedAfterBytes = estimatedAfterBytes,
                    onStartBatch = onStartBatch,
                    onPauseBatch = onPauseBatch,
                    onResumeBatch = onResumeBatch,
                    onCancelBatch = onCancelBatch
                )
            }

            item(key = "quality_and_resolution_section") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SectionHeader(
                            title = "Quality (${state.jobOptions.quality}%)",
                            subtitle = state.jobOptions.preset.shortHint
                        )
                        Spacer(modifier = Modifier.height(10.dp))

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
                                val presetEstBytes = remember(
                                    state.files,
                                    state.jobOptions,
                                    state.settings,
                                    preset
                                ) {
                                    state.estimateSavedBytesForPreset(preset)
                                }
                                val chipLabel = if (totalSelectedBytes > 0L) {
                                    "${preset.label} ${preset.defaultQuality}% · −${FormatUtils.formatCompactMb(presetEstBytes)}"
                                } else {
                                    "${preset.label} ${preset.defaultQuality}%"
                                }
                                FilterChip(
                                    selected = state.jobOptions.preset == preset,
                                    onClick = { onSelectPreset(preset) },
                                    enabled = controlsEditable,
                                    label = { Text(chipLabel) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Custom: ${state.jobOptions.quality}%",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = "≈ −${FormatUtils.formatBytes(estimatedSavedNow)}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = state.jobOptions.quality.toFloat(),
                            onValueChange = { onCustomQualityChange(it.roundToInt()) },
                            valueRange = 10f..100f,
                            enabled = controlsEditable
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        SectionHeader(
                            title = "Max Resolution",
                            subtitle = "Downscales 4K/large photos & videos cleanly"
                        )
                        Spacer(modifier = Modifier.height(8.dp))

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

                        if (state.videoCount > 0) {
                            Spacer(modifier = Modifier.height(14.dp))
                            SectionHeader(
                                title = "Video Bitrate (${state.videoCount} video${if (state.videoCount == 1) "" else "s"})",
                                subtitle = "Media3 hardware H.265/HEVC (H.264 fallback)"
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                VIDEO_BITRATE_CHOICES.forEach { (label, kbps) ->
                                    FilterChip(
                                        selected = state.jobOptions.customVideoBitrateKbps == kbps,
                                        onClick = { onSelectVideoBitrateKbps(kbps) },
                                        enabled = controlsEditable,
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "toggles_section") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CompactSwitchRow(
                            title = "Turbo Mode",
                            hint = if (state.jobOptions.turboModeEnabled) {
                                "4–5× faster photos (libjpeg-turbo)"
                            } else {
                                "Off · MozJPEG maximum space saved"
                            },
                            checked = state.jobOptions.turboModeEnabled,
                            enabled = controlsEditable,
                            onCheckedChange = onToggleTurboMode
                        )

                        CompactSwitchRow(
                            title = "PNG → Lossless WebP",
                            hint = "25–45% smaller screenshots with zero quality loss",
                            checked = state.jobOptions.convertPngToWebp,
                            enabled = controlsEditable,
                            onCheckedChange = onTogglePngToWebp
                        )

                        CompactSwitchRow(
                            title = "Keep EXIF",
                            hint = "Preserve date, camera & location tags",
                            checked = state.jobOptions.keepExif,
                            enabled = controlsEditable,
                            onCheckedChange = onToggleKeepExif
                        )

                        CompactSwitchRow(
                            title = "Skip Duplicates",
                            hint = if (state.duplicateCount > 0) {
                                "${state.duplicateCount} duplicate(s) detected in selection"
                            } else {
                                "Skip byte-identical duplicate files"
                            },
                            checked = state.jobOptions.skipDuplicates,
                            enabled = controlsEditable,
                            onCheckedChange = onToggleSkipDuplicates
                        )

                        if (state.archiveCandidateCount > 0) {
                            Column {
                                SectionHeader(
                                    title = "Archive Format (Zstd L${state.jobOptions.archiveZstdLevel})",
                                    subtitle = "Lossless compression with XXH64/CRC verification"
                                )
                                Spacer(modifier = Modifier.height(6.dp))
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

            item(key = "selected_files_header") {
                SectionHeader(
                    title = "Files (${state.files.size})",
                    subtitle = "Output → ${state.settings.outputBaseLabel}/{Photos, Videos, Archives}"
                )
            }

            items(
                items = state.files,
                key = { it.id },
                contentType = { it.kind }
            ) { item ->
                FileJobRow(
                    item = item,
                    onOpenOutput = onOpenCompressedFile,
                    onShareOutput = onShareCompressedFile
                )
            }
        }
    }
}

@Composable
private fun LiveSavingsPreviewCard(
    state: MyCompressUiState,
    totalBytes: Long,
    estimatedSavedBytes: Long,
    estimatedAfterBytes: Long,
    onStartBatch: () -> Unit,
    onPauseBatch: () -> Unit,
    onResumeBatch: () -> Unit,
    onCancelBatch: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            val isFinished = state.batchState == BatchRunState.COMPLETED
            val headlineLabel = if (isFinished) "Actual space saved" else "Estimated space saved"
            val headlineValue = if (isFinished) {
                FormatUtils.formatBytes(state.batchSavedBytes)
            } else {
                "≈ ${FormatUtils.formatBytes(estimatedSavedBytes)}"
            }

            Text(
                text = headlineLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
            )
            Text(
                text = headlineValue,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = "${FormatUtils.formatBytes(totalBytes)} → ≈ ${FormatUtils.formatBytes(estimatedAfterBytes)} · ${state.totalActionableCount} actionable",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
            )

            if (state.batchState == BatchRunState.RUNNING || state.batchState == BatchRunState.PAUSED) {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { state.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${state.completedCount}/${state.totalActionableCount} · Saved ${FormatUtils.formatBytes(state.batchSavedBytes)} so far",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (state.batchState) {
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
                    else -> {
                        Button(
                            onClick = onStartBatch,
                            enabled = state.totalActionableCount > 0,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text(
                                if (state.batchState == BatchRunState.COMPLETED) {
                                    "Compress Again"
                                } else {
                                    "Compress ${state.totalActionableCount} File(s)"
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
