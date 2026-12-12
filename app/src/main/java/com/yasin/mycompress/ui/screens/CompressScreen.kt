package com.yasin.mycompress.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.components.AppCardDefaults
import com.yasin.mycompress.ui.components.AppSectionCard
import com.yasin.mycompress.ui.components.CompactSwitchRow
import com.yasin.mycompress.ui.components.FileJobRow
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.contract.ArchiveFormat
import com.yasin.mycompress.ui.contract.BatchRunState
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.contract.SavingsEstimator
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
    onOpenCompressedFolder: () -> Unit,
    onOpenCompressedFile: (String, String) -> Unit,
    onShareCompressedFile: (String, String) -> Unit
) {
    val controlsEditable = state.batchState != BatchRunState.RUNNING &&
        state.batchState != BatchRunState.PAUSED

    var qualitySlider by remember(state.jobOptions.quality) {
        mutableFloatStateOf(state.jobOptions.quality.toFloat())
    }
    LaunchedEffect(state.jobOptions.quality) {
        qualitySlider = state.jobOptions.quality.toFloat()
    }
    val liveQuality = qualitySlider.roundToInt().coerceIn(10, 100)

    val totalSelectedBytes = state.totalSelectedBytes
    val estimatedSavedNow = remember(state.files, state.jobOptions, state.settings, liveQuality) {
        SavingsEstimator.estimateSavedBytes(
            files = state.files,
            options = state.jobOptions,
            settings = state.settings,
            overrideQuality = liveQuality
        )
    }
    val estimatedAfterBytes = (totalSelectedBytes - estimatedSavedNow).coerceAtLeast(0L)
    val hasVisualMedia = state.imageCount > 0 || state.videoCount > 0
    val hasAnyExtraOptions = state.imageCount > 0 || state.archiveCandidateCount > 0 || state.duplicateCount > 0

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
            contentPadding = PaddingValues(
                horizontal = AppCardDefaults.ScreenHorizontalPadding,
                vertical = AppCardDefaults.ScreenVerticalPadding
            ),
            verticalArrangement = Arrangement.spacedBy(AppCardDefaults.CardSpacing)
        ) {
            item(key = "live_savings_preview_banner", contentType = "preview_card") {
                LiveSavingsPreviewCard(
                    state = state,
                    totalBytes = totalSelectedBytes,
                    estimatedSavedBytes = estimatedSavedNow,
                    estimatedAfterBytes = estimatedAfterBytes,
                    onStartBatch = onStartBatch,
                    onPauseBatch = onPauseBatch,
                    onResumeBatch = onResumeBatch,
                    onCancelBatch = onCancelBatch,
                    onOpenCompressedFolder = onOpenCompressedFolder,
                    onDoneBack = onNavigateBack
                )
            }

            if (hasVisualMedia) {
                item(key = "quality_and_resolution_section", contentType = "quality_card") {
                    AppSectionCard(
                        title = "Quality · $liveQuality%",
                        subtitle = state.jobOptions.preset.shortHint,
                        icon = MyCompressIcons.Photo
                    ) {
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
                                    "${preset.label} · −${FormatUtils.formatCompactMb(presetEstBytes)}"
                                } else {
                                    "${preset.label} ${preset.defaultQuality}%"
                                }
                                FilterChip(
                                    selected = state.jobOptions.preset == preset && liveQuality == preset.defaultQuality,
                                    onClick = {
                                        qualitySlider = preset.defaultQuality.toFloat()
                                        onSelectPreset(preset)
                                    },
                                    enabled = controlsEditable,
                                    label = { Text(chipLabel) }
                                )
                            }
                        }

                        Slider(
                            value = qualitySlider,
                            onValueChange = { next ->
                                qualitySlider = next
                                val rounded = next.roundToInt()
                                if (rounded != state.jobOptions.quality) {
                                    onCustomQualityChange(rounded)
                                }
                            },
                            valueRange = 10f..100f,
                            enabled = controlsEditable
                        )

                        Text(
                            text = "Max Resolution",
                            style = MaterialTheme.typography.labelLarge
                        )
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
                            Text(
                                text = "Video Bitrate (H.265 · Auto caps at source)",
                                style = MaterialTheme.typography.labelLarge
                            )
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

            if (hasAnyExtraOptions) {
                item(key = "context_toggles_section", contentType = "options_card") {
                    AppSectionCard(
                        title = "Engine & Format Options",
                        subtitle = "Per-batch preferences",
                        icon = MyCompressIcons.Settings
                    ) {
                        if (state.imageCount > 0) {
                            CompactSwitchRow(
                                title = "Turbo Mode",
                                hint = "4–5× faster vs MozJPEG max savings",
                                checked = state.jobOptions.turboModeEnabled,
                                enabled = controlsEditable,
                                onCheckedChange = onToggleTurboMode
                            )
                            CompactSwitchRow(
                                title = "PNG → WebP",
                                hint = "Lossless smaller PNGs",
                                checked = state.jobOptions.convertPngToWebp,
                                enabled = controlsEditable,
                                onCheckedChange = onTogglePngToWebp
                            )
                            CompactSwitchRow(
                                title = "Keep EXIF",
                                hint = "Date, camera & GPS",
                                checked = state.jobOptions.keepExif,
                                enabled = controlsEditable,
                                onCheckedChange = onToggleKeepExif
                            )
                        }

                        if (state.duplicateCount > 0) {
                            CompactSwitchRow(
                                title = "Skip Duplicates",
                                hint = "${state.duplicateCount} duplicate(s) detected",
                                checked = state.jobOptions.skipDuplicates,
                                enabled = controlsEditable,
                                onCheckedChange = onToggleSkipDuplicates
                            )
                        }

                        if (state.archiveCandidateCount > 0) {
                            Text(
                                text = "Archive Format (Zstd L${state.jobOptions.archiveZstdLevel})",
                                style = MaterialTheme.typography.labelLarge
                            )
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

            item(key = "selected_files_header", contentType = "files_header_card") {
                AppSectionCard(
                    title = "Selected Files (${state.files.size})",
                    subtitle = "Destination: ${state.settings.outputBaseLabel}",
                    icon = MyCompressIcons.Folder
                ) {
                    Text(
                        text = "${state.totalActionableCount} actionable · never commits larger outputs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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
    onCancelBatch: () -> Unit,
    onOpenCompressedFolder: () -> Unit,
    onDoneBack: () -> Unit
) {
    Surface(
        shape = AppCardDefaults.Shape,
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        shadowElevation = AppCardDefaults.ShadowElevation,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            val isFinished = state.batchState == BatchRunState.COMPLETED
            if (isFinished) {
                if (state.savedDoneCount > 0) {
                    Text(
                        text = "Saved ${FormatUtils.formatBytes(state.batchSavedBytes)}",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "Transferred ${state.savedDoneCount} file(s) to ${state.batchDestinationSummary}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.86f)
                    )
                } else {
                    Text(
                        text = "Already small",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "0 B saved · Originals kept untouched",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.86f)
                    )
                }
            } else {
                Text(
                    text = "Estimated space saved",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
                Text(
                    text = "≈ ${FormatUtils.formatBytes(estimatedSavedBytes)}",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "${FormatUtils.formatBytes(totalBytes)} → ≈ ${FormatUtils.formatBytes(estimatedAfterBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
            }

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
                    text = "${state.completedCount}/${state.totalActionableCount} · Saved ${FormatUtils.formatBytes(state.batchSavedBytes)}",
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
                    BatchRunState.COMPLETED -> {
                        if (state.savedDoneCount > 0) {
                            Button(
                                onClick = onOpenCompressedFolder,
                                shape = AppCardDefaults.InnerShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                            ) {
                                Icon(MyCompressIcons.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open Folder")
                            }
                            FilledTonalButton(
                                onClick = onDoneBack,
                                shape = AppCardDefaults.InnerShape,
                                modifier = Modifier.height(46.dp)
                            ) {
                                Text("Done")
                            }
                        } else {
                            Button(
                                onClick = onDoneBack,
                                shape = AppCardDefaults.InnerShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                            ) {
                                Text("Done")
                            }
                        }
                    }
                    else -> {
                        Button(
                            onClick = onStartBatch,
                            enabled = state.totalActionableCount > 0,
                            shape = AppCardDefaults.InnerShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text("Compress ${state.totalActionableCount} File(s)")
                        }
                    }
                }
            }
        }
    }
}
