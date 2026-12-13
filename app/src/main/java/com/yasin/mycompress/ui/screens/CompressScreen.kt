package com.yasin.mycompress.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.components.AppCardDefaults
import com.yasin.mycompress.ui.components.SqueezeCompressAnimation
import com.yasin.mycompress.ui.components.AppSectionCard
import com.yasin.mycompress.ui.components.CompactSegmentedRow
import com.yasin.mycompress.ui.components.CompactSwitchRow
import com.yasin.mycompress.ui.components.FileJobRow
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.contract.ArchiveFormat
import com.yasin.mycompress.ui.contract.BatchRunState
import com.yasin.mycompress.ui.contract.CompressSettings
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.contract.QualityResolutionLink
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
    @Suppress("UNUSED_PARAMETER") onSelectPreset: (QualityPreset) -> Unit = {},
    onCustomQualityChange: (Int) -> Unit,
    onSelectMaxResolution: (MaxResolution) -> Unit,
    onSelectTargetPhotoSizeKb: (Int?) -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onSelectVideoPreset: (VideoQualityPreset) -> Unit = {},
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

    val initialVideoKbps = (state.jobOptions.customVideoBitrateKbps
        ?: state.jobOptions.videoPreset.base1080pHevcKbps).coerceIn(500, 16_000)
    var videoBitrateSlider by remember(initialVideoKbps) {
        mutableFloatStateOf(initialVideoKbps.toFloat())
    }
    LaunchedEffect(initialVideoKbps) {
        videoBitrateSlider = initialVideoKbps.toFloat()
    }
    val liveVideoKbps = ((videoBitrateSlider.roundToInt() / 100) * 100).coerceIn(500, 16_000)

    val totalSelectedBytes = state.totalSelectedBytes
    val estimatedSavedNow = remember(
        state.files,
        state.jobOptions,
        state.settings,
        liveQuality,
        liveVideoKbps
    ) {
        SavingsEstimator.estimateSavedBytes(
            files = state.files,
            options = state.jobOptions.copy(
                quality = liveQuality,
                videoPreset = VideoQualityPreset.CUSTOM,
                customVideoBitrateKbps = liveVideoKbps
            ),
            settings = state.settings,
            overrideQuality = liveQuality
        )
    }
    val estimatedAfterBytes = (totalSelectedBytes - estimatedSavedNow).coerceAtLeast(0L)
    val hasArchiveOrDuplicates = state.archiveCandidateCount > 0 || state.duplicateCount > 0

    var showPhotoCapBar by rememberSaveable {
        mutableStateOf(state.jobOptions.targetPhotoSizeKb != null)
    }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                    val photoEstSaved = remember(
                        state.files,
                        state.jobOptions,
                        state.settings,
                        liveQuality
                    ) {
                        state.estimateImagesSavedBytes(
                            liveQuality = liveQuality,
                            liveResolution = state.jobOptions.maxResolution
                        )
                    }
                    val activeCapLabel = CompressSettings.PHOTO_TARGET_SIZE_CHOICES_KB
                        .firstOrNull { it.second == state.jobOptions.targetPhotoSizeKb }
                        ?.first

                    AppSectionCard(
                        title = "Photos (${state.imageCount})",
                        subtitle = "${QualityResolutionLink.photoTierLabel(liveQuality)} · ${state.jobOptions.maxResolution.label}",
                        icon = MyCompressIcons.Photo,
                        verticalSpacing = 8.dp,
                        trailingHeader = {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f)
                            ) {
                                Text(
                                    text = "≈ −${FormatUtils.formatCompactMb(photoEstSaved)}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "$liveQuality%",
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(52.dp)
                            )
                            Slider(
                                value = qualitySlider,
                                onValueChange = { next ->
                                    qualitySlider = next
                                    val rounded = next.roundToInt().coerceIn(10, 100)
                                    if (rounded != state.jobOptions.quality) {
                                        onCustomQualityChange(rounded)
                                    }
                                },
                                valueRange = 10f..100f,
                                enabled = controlsEditable,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(28.dp)
                            )
                        }

                        CompactSegmentedRow(
                            options = MaxResolution.entries.map { it.shortLabel },
                            selectedIndex = MaxResolution.entries.indexOf(state.jobOptions.maxResolution).coerceAtLeast(0),
                            onSelect = { idx ->
                                val chosen = MaxResolution.entries[idx]
                                qualitySlider = QualityResolutionLink.qualityForResolution(chosen).toFloat()
                                onSelectMaxResolution(chosen)
                            },
                            enabled = controlsEditable
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(
                                selected = state.jobOptions.turboModeEnabled,
                                onClick = { onToggleTurboMode(!state.jobOptions.turboModeEnabled) },
                                enabled = controlsEditable,
                                label = { Text("Turbo 4×", style = MaterialTheme.typography.labelSmall) }
                            )
                            FilterChip(
                                selected = state.jobOptions.convertPngToWebp,
                                onClick = { onTogglePngToWebp(!state.jobOptions.convertPngToWebp) },
                                enabled = controlsEditable,
                                label = { Text("PNG→WebP", style = MaterialTheme.typography.labelSmall) }
                            )
                            FilterChip(
                                selected = state.jobOptions.keepExif,
                                onClick = { onToggleKeepExif(!state.jobOptions.keepExif) },
                                enabled = controlsEditable,
                                label = { Text("Keep EXIF", style = MaterialTheme.typography.labelSmall) }
                            )
                            val hasCap = state.jobOptions.targetPhotoSizeKb != null
                            FilterChip(
                                selected = hasCap || showPhotoCapBar,
                                onClick = { showPhotoCapBar = !showPhotoCapBar },
                                enabled = controlsEditable,
                                label = {
                                    Text(
                                        text = if (hasCap && activeCapLabel != null) "≤ $activeCapLabel" else "Size Cap",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }

                        AnimatedVisibility(
                            visible = showPhotoCapBar || state.jobOptions.targetPhotoSizeKb != null,
                            enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                            exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
                        ) {
                            val capChoices = CompressSettings.PHOTO_TARGET_SIZE_CHOICES_KB
                            val selectedCapIdx = capChoices
                                .indexOfFirst { it.second == state.jobOptions.targetPhotoSizeKb }
                                .coerceAtLeast(0)
                            CompactSegmentedRow(
                                options = capChoices.map { it.first },
                                selectedIndex = selectedCapIdx,
                                onSelect = { idx ->
                                    val chosenKb = capChoices[idx].second
                                    onSelectTargetPhotoSizeKb(chosenKb)
                                    if (chosenKb == null) showPhotoCapBar = false
                                },
                                enabled = controlsEditable
                            )
                        }
                    }
                }
            }

            if (state.videoCount > 0) {
                item(key = "video_customize_section", contentType = "video_card") {
                    val videoEstSaved = remember(
                        state.files,
                        state.jobOptions,
                        state.settings,
                        liveVideoKbps
                    ) {
                        state.estimateVideosSavedBytes(
                            liveVideoKbps = liveVideoKbps,
                            liveResolution = state.jobOptions.videoMaxResolution
                        )
                    }
                    val mbpsLabel = String.format(Locale.US, "%.1f Mbps", liveVideoKbps / 1000f)

                    AppSectionCard(
                        title = "Videos (${state.videoCount})",
                        subtitle = "${QualityResolutionLink.videoTierLabel(liveVideoKbps)} · ${state.jobOptions.videoCodec.label} · ${state.jobOptions.videoMaxResolution.label}",
                        icon = MyCompressIcons.Video,
                        verticalSpacing = 8.dp,
                        trailingHeader = {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f)
                            ) {
                                Text(
                                    text = "≈ −${FormatUtils.formatCompactMb(videoEstSaved)}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = mbpsLabel,
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(72.dp)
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
                                enabled = controlsEditable,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(28.dp)
                            )
                        }

                        CompactSegmentedRow(
                            options = MaxResolution.entries.map { it.shortLabel },
                            selectedIndex = MaxResolution.entries.indexOf(state.jobOptions.videoMaxResolution).coerceAtLeast(0),
                            onSelect = { idx ->
                                val chosen = MaxResolution.entries[idx]
                                videoBitrateSlider = QualityResolutionLink.videoBitrateKbpsForResolution(chosen).toFloat()
                                onSelectVideoMaxResolution(chosen)
                            },
                            enabled = controlsEditable
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CompactSegmentedRow(
                                options = VideoCodec.entries.map { it.label },
                                selectedIndex = VideoCodec.entries.indexOf(state.jobOptions.videoCodec).coerceAtLeast(0),
                                onSelect = { idx -> onSelectVideoCodec(VideoCodec.entries[idx]) },
                                modifier = Modifier.weight(1f),
                                enabled = controlsEditable
                            )
                            FilterChip(
                                selected = state.jobOptions.removeVideoAudio,
                                onClick = { onToggleRemoveVideoAudio(!state.jobOptions.removeVideoAudio) },
                                enabled = controlsEditable,
                                label = { Text("Mute", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }

            if (hasArchiveOrDuplicates) {
                item(key = "context_toggles_section", contentType = "options_card") {
                    AppSectionCard(
                        title = "Archives & Duplicates",
                        subtitle = "Batch handling",
                        icon = MyCompressIcons.ArchiveFile,
                        verticalSpacing = 8.dp
                    ) {
                        if (state.archiveCandidateCount > 0) {
                            Text(
                                text = "Archive Format · Zstd Level ${state.jobOptions.archiveZstdLevel}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            CompactSegmentedRow(
                                options = ArchiveFormat.entries.map { it.label },
                                selectedIndex = ArchiveFormat.entries.indexOf(state.jobOptions.archiveFormat).coerceAtLeast(0),
                                onSelect = { idx -> onSelectArchiveFormat(ArchiveFormat.entries[idx]) },
                                enabled = controlsEditable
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
                    }
                }
            }

            item(key = "selected_files_header", contentType = "files_header_card") {
                AppSectionCard(
                    title = "Selected Files (${state.files.size})",
                    subtitle = "${state.totalActionableCount} actionable · → ${state.settings.outputBaseLabel}",
                    icon = MyCompressIcons.Folder,
                    verticalSpacing = 6.dp
                ) {
                    Text(
                        text = "Never commits larger outputs · originals stay protected",
                        style = MaterialTheme.typography.labelSmall,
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
                                    val activeItem = state.files.firstOrNull { it.name == activeName }
                                    if (activeItem != null && activeItem.originalSizeBytes > 0L) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        SqueezeCompressAnimation(
                                            fileName = activeItem.name,
                                            originalBytes = activeItem.originalSizeBytes,
                                            currentBytes = (activeItem.originalSizeBytes *
                                                (1f - 0.6f * animatedActiveFileFraction)).toLong()
                                                .coerceAtLeast(1L),
                                            progress = animatedActiveFileFraction
                                        )
                                    }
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
