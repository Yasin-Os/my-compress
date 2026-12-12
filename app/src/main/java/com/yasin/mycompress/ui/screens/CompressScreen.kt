package com.yasin.mycompress.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.components.AppCardDefaults
import com.yasin.mycompress.ui.components.AppSectionCard
import com.yasin.mycompress.ui.components.CompactSwitchRow
import com.yasin.mycompress.ui.components.FileJobRow
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.contract.ArchiveFormat
import com.yasin.mycompress.ui.contract.BatchRunState
import com.yasin.mycompress.ui.contract.CompressSettings
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.contract.SavingsEstimator
import com.yasin.mycompress.ui.contract.VideoCodec
import com.yasin.mycompress.ui.contract.VideoQualityPreset
import com.yasin.mycompress.ui.icons.MyCompressIcons
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CompressScreen(
    state: MyCompressUiState,
    onNavigateBack: () -> Unit,
    onSelectPreset: (QualityPreset) -> Unit,
    onCustomQualityChange: (Int) -> Unit,
    onSelectMaxResolution: (MaxResolution) -> Unit,
    onSelectTargetPhotoSizeKb: (Int?) -> Unit = {},
    onSelectVideoPreset: (VideoQualityPreset) -> Unit = {},
    onSelectVideoBitrateKbps: (Int?) -> Unit,
    onSelectVideoMaxResolution: (MaxResolution) -> Unit = {},
    onSelectVideoCodec: (VideoCodec) -> Unit = {},
    onToggleRemoveVideoAudio: (Boolean) -> Unit = {},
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
    onShareCompressedFile: (String, String) -> Unit,
    onShareBatchOutputs: (List<Pair<String, String>>) -> Unit = {}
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

    val initialVideoKbps = state.jobOptions.customVideoBitrateKbps
        ?: state.jobOptions.videoPreset.base1080pHevcKbps
    var videoBitrateSlider by remember(initialVideoKbps) {
        mutableFloatStateOf(initialVideoKbps.coerceIn(500, 16_000).toFloat())
    }
    val liveVideoKbps = (videoBitrateSlider.roundToInt() / 100) * 100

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
                    onShareBatchOutputs = {
                        onShareBatchOutputs(state.doneOutputsForSharing)
                    },
                    onDoneBack = onNavigateBack
                )
            }

            if (state.imageCount > 0) {
                item(key = "photo_quality_section", contentType = "quality_card") {
                    AppSectionCard(
                        title = "Photos · $liveQuality%",
                        subtitle = state.jobOptions.preset.shortHint,
                        icon = MyCompressIcons.Photo,
                        verticalSpacing = 8.dp
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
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
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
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

                        Text(
                            text = "Max Photo Size Limit",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CompressSettings.PHOTO_TARGET_SIZE_CHOICES_KB.forEach { (label, kb) ->
                                FilterChip(
                                    selected = state.jobOptions.targetPhotoSizeKb == kb,
                                    onClick = { onSelectTargetPhotoSizeKb(kb) },
                                    enabled = controlsEditable,
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }

            if (state.videoCount > 0) {
                item(key = "video_customize_section", contentType = "video_card") {
                    val videoSubtitle = if (state.jobOptions.videoPreset == VideoQualityPreset.CUSTOM ||
                        state.jobOptions.customVideoBitrateKbps != null
                    ) {
                        val mbps = String.format(Locale.US, "%.1f Mbps", liveVideoKbps / 1000f)
                        "Custom $mbps · ${state.jobOptions.videoCodec.label}"
                    } else {
                        "${state.jobOptions.videoPreset.label} · ${state.jobOptions.videoCodec.label} · ${state.jobOptions.videoMaxResolution.label}"
                    }
                    AppSectionCard(
                        title = "Videos (${state.videoCount})",
                        subtitle = videoSubtitle,
                        icon = MyCompressIcons.Video,
                        verticalSpacing = 8.dp
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            VideoQualityPreset.entries.forEach { vPreset ->
                                FilterChip(
                                    selected = state.jobOptions.videoPreset == vPreset,
                                    onClick = {
                                        if (vPreset != VideoQualityPreset.CUSTOM) {
                                            videoBitrateSlider = vPreset.base1080pHevcKbps.toFloat()
                                        }
                                        onSelectVideoPreset(vPreset)
                                    },
                                    enabled = controlsEditable,
                                    label = { Text(vPreset.label) }
                                )
                            }
                        }

                        val customKbpsLabel = String.format(Locale.US, "Custom Bitrate · %.1f Mbps (%d kbps)", liveVideoKbps / 1000f, liveVideoKbps)
                        Text(
                            text = customKbpsLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = videoBitrateSlider,
                            onValueChange = { next ->
                                videoBitrateSlider = next
                                val snapped = ((next.roundToInt() / 100) * 100).coerceIn(500, 16_000)
                                if (snapped != state.jobOptions.customVideoBitrateKbps) {
                                    onSelectVideoBitrateKbps(snapped)
                                }
                            },
                            valueRange = 500f..16_000f,
                            enabled = controlsEditable
                        )

                        Text(
                            text = "Video Resolution & Codec",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MaxResolution.entries.forEach { res ->
                                FilterChip(
                                    selected = state.jobOptions.videoMaxResolution == res,
                                    onClick = { onSelectVideoMaxResolution(res) },
                                    enabled = controlsEditable,
                                    label = { Text(res.label) }
                                )
                            }
                            VideoCodec.entries.forEach { codec ->
                                FilterChip(
                                    selected = state.jobOptions.videoCodec == codec,
                                    onClick = { onSelectVideoCodec(codec) },
                                    enabled = controlsEditable,
                                    label = { Text(codec.label) }
                                )
                            }
                        }

                        CompactSwitchRow(
                            title = "Mute Audio Track",
                            hint = "Strips audio stream for extra savings",
                            checked = state.jobOptions.removeVideoAudio,
                            enabled = controlsEditable,
                            onCheckedChange = onToggleRemoveVideoAudio
                        )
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
    onShareBatchOutputs: () -> Unit,
    onDoneBack: () -> Unit
) {
    val isRunningOrPaused = state.batchState == BatchRunState.RUNNING ||
        state.batchState == BatchRunState.PAUSED
    val isFinished = state.batchState == BatchRunState.COMPLETED

    val targetOverallFraction = when {
        isFinished -> 1f
        isRunningOrPaused -> state.progressFraction.coerceIn(0.01f, 0.995f)
        else -> 0f
    }
    val animatedOverallFraction by animateFloatAsState(
        targetValue = targetOverallFraction,
        animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
        label = "overallBatchPct"
    )
    val animatedOverallPercent = (animatedOverallFraction * 100f).roundToInt().coerceIn(
        if (isRunningOrPaused && state.totalActionableCount > 0) 1 else 0,
        if (isRunningOrPaused) 99 else 100
    )

    Surface(
        shape = AppCardDefaults.Shape,
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        shadowElevation = AppCardDefaults.ShadowElevation,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            when {
                isRunningOrPaused -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (state.batchState == BatchRunState.PAUSED) "Batch Paused" else "Compressing Batch",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "${state.completedCount} of ${state.totalActionableCount} files · Saved ${FormatUtils.formatBytes(state.batchSavedBytes)}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.86f)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "$animatedOverallPercent%",
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { animatedOverallFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(9.dp)
                            .clip(RoundedCornerShape(50)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f)
                    )

                    val activeName = state.activeRunningFileName
                    val activeRawPct = state.activeRunningFilePercent
                    if (activeName != null && activeRawPct != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        key(activeName) {
                            val animatedActiveFileFraction by animateFloatAsState(
                                targetValue = (activeRawPct / 100f).coerceIn(0.01f, 0.99f),
                                animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
                                label = "activeFilePct"
                            )
                            val activeDisplayPct = (animatedActiveFileFraction * 100f)
                                .roundToInt()
                                .coerceIn(1, 99)
                            val extraWorkers = (state.runningFileCount - 1).coerceAtLeast(0)
                            val labelWithParallel = if (extraWorkers > 0) {
                                "$activeName (+$extraWorkers)"
                            } else {
                                activeName
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.08f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Current: $labelWithParallel",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "$activeDisplayPct%",
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontFeatureSettings = "tnum"
                                            ),
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(5.dp))
                                    LinearProgressIndicator(
                                        progress = { animatedActiveFileFraction },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(50)),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f)
                                    )
                                }
                            }
                        }
                    }
                }

                isFinished -> {
                    if (state.savedDoneCount > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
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
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Text(
                                    text = "100%",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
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
                }

                else -> {
                    val estPct = if (totalBytes > 0L) {
                        ((estimatedSavedBytes * 100.0) / totalBytes.toDouble()).roundToInt().coerceIn(0, 95)
                    } else {
                        0
                    }
                    Text(
                        text = "Estimated space saved (~$estPct%)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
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
                                Text("Folder")
                            }
                            if (state.doneOutputsForSharing.isNotEmpty()) {
                                FilledTonalButton(
                                    onClick = onShareBatchOutputs,
                                    shape = AppCardDefaults.InnerShape,
                                    modifier = Modifier.height(46.dp)
                                ) {
                                    Icon(MyCompressIcons.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Share")
                                }
                            }
                            OutlinedButton(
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
