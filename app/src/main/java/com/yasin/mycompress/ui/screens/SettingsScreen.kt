package com.yasin.mycompress.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yasin.mycompress.data.settings.DataStoreSettingsGateway
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.ui.components.AppCardDefaults
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.components.TrashBottomSheet
import com.yasin.mycompress.ui.contract.AppThemeMode
import com.yasin.mycompress.ui.contract.ArchiveFormat
import com.yasin.mycompress.ui.contract.CompressSettings
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.MediaSampleStats
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.contract.OriginalsPolicy
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.contract.SavingsEstimator
import com.yasin.mycompress.ui.contract.SingleMediaEstimate
import com.yasin.mycompress.ui.contract.VideoCodec
import com.yasin.mycompress.ui.contract.VideoQualityPreset
import com.yasin.mycompress.ui.icons.MyCompressIcons
import com.yasin.mycompress.ui.theme.CustomThemeGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

private val HUE_RAINBOW_STOPS: List<Color> = listOf(
    Color(0xFFFF0000),
    Color(0xFFFFFF00),
    Color(0xFF00FF00),
    Color(0xFF00FFFF),
    Color(0xFF0000FF),
    Color(0xFFFF00FF),
    Color(0xFFFF0000)
)

private enum class SectionMotionStyle(val delayMs: Long) {
    SCALE_POP(0L),
    SLIDE_FROM_LEFT(40L),
    SLIDE_FROM_RIGHT(80L),
    SQUEEZE_UNFOLD(120L),
    RISE_GLIDE(160L),
    COMPRESS_SETTLE(200L),
    CASCADE_DROP(240L)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: MyCompressUiState,
    bottomBarPadding: PaddingValues = PaddingValues(),
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onPreviewCustomPrimaryColor: (Int) -> Unit = {},
    onCommitCustomPrimaryColor: (Int) -> Unit = {},
    onPickOutputBaseFolder: () -> Unit,
    onResetOutputBaseFolder: () -> Unit,
    onOpenCompressedFolder: () -> Unit,
    onAddWatchedFolder: () -> Unit,
    onToggleWatchedFolder: (String, Boolean) -> Unit,
    onRemoveWatchedFolder: (String) -> Unit,
    onToggleAutoChargingOnly: (Boolean) -> Unit,
    onToggleAutoIdleOnly: (Boolean) -> Unit,
    onRequestBatteryOptimizationExemption: () -> Unit,
    onSelectDefaultPreset: (QualityPreset) -> Unit,
    onPreviewDefaultCustomQuality: (Int) -> Unit = {},
    onDefaultCustomQualityChange: (Int) -> Unit,
    onSelectDefaultMaxResolution: (MaxResolution) -> Unit,
    onSelectTargetPhotoSizeKb: (Int?) -> Unit = {},
    onSelectVideoPreset: (VideoQualityPreset) -> Unit = {},
    onPreviewVideoCustomBitrateKbps: (Int) -> Unit = {},
    onUpdateVideoCustomBitrateKbps: (Int) -> Unit = {},
    onSelectVideoMaxResolution: (MaxResolution) -> Unit = {},
    onSelectVideoCodec: (VideoCodec) -> Unit = {},
    onToggleRemoveVideoAudio: (Boolean) -> Unit = {},
    onToggleDefaultTurboMode: (Boolean) -> Unit,
    onToggleDefaultPngToWebp: (Boolean) -> Unit,
    onToggleDefaultKeepExif: (Boolean) -> Unit,
    onToggleDefaultSkipDuplicates: (Boolean) -> Unit,
    onArchiveLevelChange: (Int) -> Unit,
    onSelectArchiveFormat: (ArchiveFormat) -> Unit,
    onSelectOriginalsPolicy: (OriginalsPolicy) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onExportSettingsBackup: () -> Unit,
    onImportSettingsBackup: () -> Unit,
    onShareCrashLogs: (String) -> Unit,
    onRestoreTrashItem: (String) -> Unit,
    onEmptyTrash: () -> Unit = {},
    onClearHistory: () -> Unit = {},
    onRefreshMediaSamples: () -> Unit = {},
    onToggleCheckUpdates: (Boolean) -> Unit = {},
    onCheckUpdatesNow: () -> Unit = {}
) {
    val context = LocalContext.current
    val ioScope = rememberCoroutineScope()
    var showTrashSheet by remember { mutableStateOf(false) }
    var showCrashLogDialog by remember { mutableStateOf(false) }
    var crashLogCount by remember { mutableIntStateOf(0) }
    var crashLogPreviewText by remember { mutableStateOf("") }

    LaunchedEffect(context) {
        onRefreshMediaSamples()
        crashLogCount = withContext(Dispatchers.IO) {
            CrashReporter.getLogCount(context)
        }
    }

    val settings = state.settings
    val mediaSamples = remember(state.mediaSamples, state.files, state.recentHistory) {
        state.effectiveMediaSamples
    }

    if (showTrashSheet) {
        TrashBottomSheet(
            items = state.trashItems,
            onRestore = onRestoreTrashItem,
            onEmptyAll = onEmptyTrash,
            onDismiss = { showTrashSheet = false }
        )
    }

    if (showCrashLogDialog) {
        AlertDialog(
            onDismissRequest = { showCrashLogDialog = false },
            title = { Text("Diagnostic Logs") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = crashLogPreviewText.ifBlank { "No crashes recorded." },
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                }
            },
            confirmButton = {
                if (crashLogPreviewText.isNotBlank()) {
                    FilledTonalButton(onClick = { onShareCrashLogs(crashLogPreviewText) }) {
                        Text("Share")
                    }
                }
            },
            dismissButton = {
                Row {
                    if (crashLogCount > 0) {
                        TextButton(
                            onClick = {
                                showCrashLogDialog = false
                                ioScope.launch {
                                    withContext(Dispatchers.IO) {
                                        CrashReporter.clearLogs(context)
                                    }
                                    crashLogCount = 0
                                    crashLogPreviewText = ""
                                }
                            }
                        ) {
                            Text("Clear")
                        }
                    }
                    TextButton(onClick = { showCrashLogDialog = false }) {
                        Text("Close")
                    }
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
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
                vertical = 8.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. APPEARANCE — Drastically compact: Theme Mode + ONE Custom Accent Picker
            item(key = "sec_appearance", contentType = "settings_appearance") {
                SectionMotionBox(style = SectionMotionStyle.SCALE_POP) {
                    CompactAppearanceCard(
                        settings = settings,
                        onSelectThemeMode = onSelectThemeMode,
                        onPreviewCustomPrimaryColor = onPreviewCustomPrimaryColor,
                        onCommitCustomPrimaryColor = onCommitCustomPrimaryColor
                    )
                }
            }

            // 2. PHOTOS — Compact + per-preset & live-slider real-photo savings preview
            item(key = "sec_photos", contentType = "settings_photos") {
                SectionMotionBox(style = SectionMotionStyle.SLIDE_FROM_LEFT) {
                    CompactPhotosSettingsCard(
                        settings = settings,
                        samples = mediaSamples,
                        onSelectDefaultPreset = onSelectDefaultPreset,
                        onPreviewDefaultCustomQuality = onPreviewDefaultCustomQuality,
                        onCommitDefaultCustomQuality = onDefaultCustomQualityChange,
                        onSelectDefaultMaxResolution = onSelectDefaultMaxResolution,
                        onSelectTargetPhotoSizeKb = onSelectTargetPhotoSizeKb,
                        onToggleDefaultTurboMode = onToggleDefaultTurboMode,
                        onToggleDefaultPngToWebp = onToggleDefaultPngToWebp,
                        onToggleDefaultKeepExif = onToggleDefaultKeepExif
                    )
                }
            }

            // 3. VIDEOS — Presets + custom bitrate slider + resolution + H.265/H.264 + per-option savings preview
            item(key = "sec_videos", contentType = "settings_videos") {
                SectionMotionBox(style = SectionMotionStyle.SLIDE_FROM_RIGHT) {
                    CompactVideosSettingsCard(
                        settings = settings,
                        samples = mediaSamples,
                        onSelectVideoPreset = onSelectVideoPreset,
                        onPreviewVideoCustomBitrateKbps = onPreviewVideoCustomBitrateKbps,
                        onCommitVideoCustomBitrateKbps = onUpdateVideoCustomBitrateKbps,
                        onSelectVideoMaxResolution = onSelectVideoMaxResolution,
                        onSelectVideoCodec = onSelectVideoCodec,
                        onToggleRemoveVideoAudio = onToggleRemoveVideoAudio
                    )
                }
            }

            // 4. ARCHIVES — Tidy compact Zstd level + container format
            item(key = "sec_archives", contentType = "settings_archives") {
                SectionMotionBox(style = SectionMotionStyle.SQUEEZE_UNFOLD) {
                    CompactArchivesSettingsCard(
                        settings = settings,
                        onArchiveLevelChange = onArchiveLevelChange,
                        onSelectArchiveFormat = onSelectArchiveFormat
                    )
                }
            }

            // 5. AUTO-COMPRESS — Tidy watched folders + single-row schedule & battery pills
            item(key = "sec_autocompress", contentType = "settings_autocompress") {
                SectionMotionBox(style = SectionMotionStyle.RISE_GLIDE) {
                    CompactAutoCompressCard(
                        state = state,
                        onAddWatchedFolder = onAddWatchedFolder,
                        onToggleWatchedFolder = onToggleWatchedFolder,
                        onRemoveWatchedFolder = onRemoveWatchedFolder,
                        onToggleAutoChargingOnly = onToggleAutoChargingOnly,
                        onToggleAutoIdleOnly = onToggleAutoIdleOnly,
                        onRequestBatteryOptimizationExemption = onRequestBatteryOptimizationExemption
                    )
                }
            }

            // 6. SAFETY, DESTINATION & TRASH — Compact 3-segment policy + destination + Trash
            item(key = "sec_safety_trash", contentType = "settings_safety") {
                SectionMotionBox(style = SectionMotionStyle.COMPRESS_SETTLE) {
                    CompactSafetyAndTrashCard(
                        state = state,
                        onPickOutputBaseFolder = onPickOutputBaseFolder,
                        onResetOutputBaseFolder = onResetOutputBaseFolder,
                        onOpenCompressedFolder = onOpenCompressedFolder,
                        onSelectOriginalsPolicy = onSelectOriginalsPolicy,
                        onToggleDefaultSkipDuplicates = onToggleDefaultSkipDuplicates,
                        onOpenTrashSheet = { showTrashSheet = true },
                        onEmptyTrash = onEmptyTrash
                    )
                }
            }

            // 7. UPDATES, BACKUP & DIAGNOSTICS — Compact updater, JSON backup, history & logs
            item(key = "sec_backup_diagnostics", contentType = "settings_diagnostics") {
                SectionMotionBox(style = SectionMotionStyle.CASCADE_DROP) {
                    CompactBackupDiagnosticsCard(
                        state = state,
                        crashLogCount = crashLogCount,
                        onToggleCheckUpdates = onToggleCheckUpdates,
                        onCheckUpdatesNow = onCheckUpdatesNow,
                        onToggleNotifications = onToggleNotifications,
                        onExportSettingsBackup = onExportSettingsBackup,
                        onImportSettingsBackup = onImportSettingsBackup,
                        onClearHistory = onClearHistory,
                        onViewCrashLogs = {
                            ioScope.launch {
                                val (cnt, combined) = withContext(Dispatchers.IO) {
                                    CrashReporter.getLogCount(context) to
                                        CrashReporter.readCombinedLogs(context)
                                }
                                crashLogCount = cnt
                                crashLogPreviewText = combined
                                showCrashLogDialog = true
                            }
                        },
                        onShareCrashLogsNow = {
                            ioScope.launch {
                                val logs = withContext(Dispatchers.IO) {
                                    CrashReporter.readCombinedLogs(context)
                                }
                                if (logs.isNotBlank()) onShareCrashLogs(logs)
                            }
                        }
                    )
                }
            }
        }
    }
}

/**
 * Distinct, GPU-only (`graphicsLayer`) staggered entrance animation per Settings section.
 * Zero layout relayout frames — runs strictly in the Draw phase at locked 60fps.
 */
@Composable
private fun SectionMotionBox(
    style: SectionMotionStyle,
    content: @Composable () -> Unit
) {
    val progress = remember(style) { Animatable(0f) }
    val density = LocalDensity.current
    val slidePx = remember(density) { with(density) { 22.dp.toPx() } }

    LaunchedEffect(style) {
        if (progress.value < 1f) {
            if (style.delayMs > 0L) delay(style.delayMs)
            when (style) {
                SectionMotionStyle.SCALE_POP,
                SectionMotionStyle.SQUEEZE_UNFOLD -> {
                    progress.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
                SectionMotionStyle.COMPRESS_SETTLE -> {
                    progress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 280, easing = LinearOutSlowInEasing)
                    )
                }
                else -> {
                    progress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 270, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = progress.value.coerceIn(0f, 1f)
                val inv = 1f - p
                alpha = (0.18f + 0.82f * p).coerceIn(0f, 1f)
                when (style) {
                    SectionMotionStyle.SCALE_POP -> {
                        val s = 0.94f + 0.06f * p
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    }
                    SectionMotionStyle.SLIDE_FROM_LEFT -> {
                        translationX = -slidePx * inv
                    }
                    SectionMotionStyle.SLIDE_FROM_RIGHT -> {
                        translationX = slidePx * inv
                    }
                    SectionMotionStyle.SQUEEZE_UNFOLD -> {
                        scaleY = 0.88f + 0.12f * p
                        translationY = -slidePx * 0.35f * inv
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    }
                    SectionMotionStyle.RISE_GLIDE -> {
                        translationY = slidePx * inv
                    }
                    SectionMotionStyle.COMPRESS_SETTLE -> {
                        scaleX = 0.93f + 0.07f * p
                        translationY = slidePx * 0.45f * inv
                    }
                    SectionMotionStyle.CASCADE_DROP -> {
                        val s = 0.96f + 0.04f * p
                        scaleX = s
                        scaleY = s
                        translationY = -slidePx * 0.5f * inv
                    }
                }
            }
    ) {
        content()
    }
}

@Composable
private fun CompactSettingsCard(
    title: String,
    subtitle: String? = null,
    icon: ImageVector,
    trailingHeader: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f)),
        shadowElevation = AppCardDefaults.ShadowElevation
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (trailingHeader != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    trailingHeader()
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            content()
        }
    }
}

@Composable
private fun CompactSegmentedRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(11.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            options.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.Transparent
                    },
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelect(idx) }
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

// ============================================================================
// 1. APPEARANCE — Theme Mode (System / Light / Dark) + ONE Custom Accent Picker
// ============================================================================

@Composable
private fun CompactAppearanceCard(
    settings: CompressSettings,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onPreviewCustomPrimaryColor: (Int) -> Unit,
    onCommitCustomPrimaryColor: (Int) -> Unit
) {
    val activeAccentArgb = settings.effectiveAccentArgb
    val initialHsv = remember(activeAccentArgb) { CustomThemeGenerator.argbToHsv(activeAccentArgb) }
    var hue by remember { mutableFloatStateOf(initialHsv.hue) }
    var sat by remember { mutableFloatStateOf(initialHsv.saturation.coerceAtLeast(0.45f)) }
    var bri by remember { mutableFloatStateOf(initialHsv.value.coerceIn(0.35f, 0.90f)) }
    var hexInput by remember { mutableStateOf(DataStoreSettingsGateway.formatHexRgb(activeAccentArgb)) }
    var expandFineTune by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(activeAccentArgb) {
        val currentSliderArgb = CustomThemeGenerator.hsvToArgb(hue, sat, bri)
        if ((currentSliderArgb and 0x00FFFFFF) != (activeAccentArgb and 0x00FFFFFF)) {
            val synced = CustomThemeGenerator.argbToHsv(activeAccentArgb)
            hue = synced.hue
            sat = synced.saturation
            bri = synced.value
            hexInput = DataStoreSettingsGateway.formatHexRgb(activeAccentArgb)
        }
    }

    val liveColor = Color(CustomThemeGenerator.hsvToArgb(hue, sat, bri))
    val modes = AppThemeMode.entries

    CompactSettingsCard(
        title = "Appearance",
        subtitle = "${settings.themeMode.label} · Accent $hexInput",
        icon = MyCompressIcons.Palette,
        trailingHeader = {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { expandFineTune = !expandFineTune }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(liveColor)
                            .border(0.8.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (expandFineTune) "Done" else "Fine-tune",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    ) {
        CompactSegmentedRow(
            options = modes.map { it.label },
            selectedIndex = modes.indexOf(settings.themeMode).coerceAtLeast(0),
            onSelect = { idx -> onSelectThemeMode(modes[idx]) }
        )

        // Single unified Custom Accent Color Picker (1-drag rainbow Hue bar)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(liveColor)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            )
            Column(modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(HUE_RAINBOW_STOPS))
                )
                Slider(
                    value = hue,
                    onValueChange = { nextHue ->
                        hue = nextHue
                        if (sat < 0.25f) sat = 0.72f
                        if (bri < 0.25f) bri = 0.62f
                        val argb = CustomThemeGenerator.hsvToArgb(hue, sat, bri)
                        hexInput = DataStoreSettingsGateway.formatHexRgb(argb)
                        onPreviewCustomPrimaryColor(argb)
                    },
                    onValueChangeFinished = {
                        onCommitCustomPrimaryColor(CustomThemeGenerator.hsvToArgb(hue, sat, bri))
                    },
                    valueRange = 0f..360f,
                    modifier = Modifier.height(28.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = expandFineTune,
            enter = expandVertically(tween(200)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { raw ->
                            val filtered = buildString {
                                val trimmed = raw.uppercase()
                                if (trimmed.startsWith("#")) append('#')
                                for (c in trimmed.removePrefix("#")) {
                                    if ((c in '0'..'9' || c in 'A'..'F') && length < 7) {
                                        if (isEmpty()) append('#')
                                        append(c)
                                    }
                                }
                            }
                            hexInput = filtered
                            if (filtered.removePrefix("#").length == 6) {
                                DataStoreSettingsGateway.parseHexRgbOrNull(filtered)?.let { parsedArgb ->
                                    val parsedHsv = CustomThemeGenerator.argbToHsv(parsedArgb)
                                    hue = parsedHsv.hue
                                    sat = parsedHsv.saturation
                                    bri = parsedHsv.value
                                    onCommitCustomPrimaryColor(parsedArgb)
                                }
                            }
                        },
                        label = { Text("Hex") },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Column(modifier = Modifier.weight(1.25f)) {
                        Text(
                            text = "Sat ${(sat * 100f).roundToInt()}% · Bri ${(bri * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = sat,
                            onValueChange = { nextSat ->
                                sat = nextSat
                                val argb = CustomThemeGenerator.hsvToArgb(hue, sat, bri)
                                hexInput = DataStoreSettingsGateway.formatHexRgb(argb)
                                onPreviewCustomPrimaryColor(argb)
                            },
                            onValueChangeFinished = {
                                onCommitCustomPrimaryColor(CustomThemeGenerator.hsvToArgb(hue, sat, bri))
                            },
                            valueRange = 0.15f..1f,
                            modifier = Modifier.height(26.dp)
                        )
                        Slider(
                            value = bri,
                            onValueChange = { nextBri ->
                                bri = nextBri
                                val argb = CustomThemeGenerator.hsvToArgb(hue, sat, bri)
                                hexInput = DataStoreSettingsGateway.formatHexRgb(argb)
                                onPreviewCustomPrimaryColor(argb)
                            },
                            onValueChangeFinished = {
                                onCommitCustomPrimaryColor(CustomThemeGenerator.hsvToArgb(hue, sat, bri))
                            },
                            valueRange = 0.25f..0.95f,
                            modifier = Modifier.height(26.dp)
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================
// 2. PHOTOS — Compact + Per-Quality & Live-Slider Real-Photo Savings Preview
// ============================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompactPhotosSettingsCard(
    settings: CompressSettings,
    samples: MediaSampleStats,
    onSelectDefaultPreset: (QualityPreset) -> Unit,
    onPreviewDefaultCustomQuality: (Int) -> Unit,
    onCommitDefaultCustomQuality: (Int) -> Unit,
    onSelectDefaultMaxResolution: (MaxResolution) -> Unit,
    onSelectTargetPhotoSizeKb: (Int?) -> Unit,
    onToggleDefaultTurboMode: (Boolean) -> Unit,
    onToggleDefaultPngToWebp: (Boolean) -> Unit,
    onToggleDefaultKeepExif: (Boolean) -> Unit
) {
    var qualitySlider by remember(settings.effectiveQuality) {
        mutableFloatStateOf(settings.effectiveQuality.toFloat())
    }
    LaunchedEffect(settings.effectiveQuality) {
        qualitySlider = settings.effectiveQuality.toFloat()
    }
    val liveQuality = qualitySlider.roundToInt().coerceIn(10, 100)

    val liveEstimate = remember(
        samples.samplePhotoBytes,
        liveQuality,
        settings.defaultMaxResolution,
        settings.turboModeEnabled,
        settings.targetPhotoSizeKb,
        settings.calibratedMozJpegSavingRatioQ82,
        settings.calibratedTurboSavingRatioQ82
    ) {
        SavingsEstimator.estimatePhotoSample(
            samplePhotoBytes = samples.samplePhotoBytes,
            quality = liveQuality,
            maxResolution = settings.defaultMaxResolution,
            turboModeEnabled = settings.turboModeEnabled,
            targetPhotoSizeKb = settings.targetPhotoSizeKb,
            settings = settings
        )
    }

    val presets = remember {
        listOf(
            QualityPreset.ORIGINAL,
            QualityPreset.HIGH,
            QualityPreset.BALANCED,
            QualityPreset.SMALL
        )
    }

    CompactSettingsCard(
        title = "Photos · Q$liveQuality%",
        subtitle = "${settings.defaultPreset.label} · ${settings.defaultMaxResolution.label}",
        icon = MyCompressIcons.Photo
    ) {
        LiveEstimateBanner(
            estimate = liveEstimate,
            unitName = "per photo",
            sourceCaption = "Sampled from ${samples.photoSourceLabel}"
        )

        // Compact 2x2 grid showing exact per-preset savings preview for Original 95 / High 88 / Balanced 82 / Small 68
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            presets.chunked(2).forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowPresets.forEach { preset ->
                        val est = remember(
                            samples.samplePhotoBytes,
                            preset,
                            settings.defaultMaxResolution,
                            settings.turboModeEnabled,
                            settings.targetPhotoSizeKb,
                            settings.calibratedMozJpegSavingRatioQ82,
                            settings.calibratedTurboSavingRatioQ82
                        ) {
                            SavingsEstimator.estimatePhotoSample(
                                samplePhotoBytes = samples.samplePhotoBytes,
                                quality = preset.defaultQuality,
                                maxResolution = settings.defaultMaxResolution,
                                turboModeEnabled = settings.turboModeEnabled,
                                targetPhotoSizeKb = settings.targetPhotoSizeKb,
                                settings = settings
                            )
                        }
                        val selected = settings.defaultPreset == preset && liveQuality == preset.defaultQuality
                        PresetEstimateTile(
                            title = "${preset.label} ${preset.defaultQuality}%",
                            preview = "~${FormatUtils.formatBytes(est.beforeBytes)} → ~${FormatUtils.formatBytes(est.afterBytes)} · −${est.savedPercent}%",
                            selected = selected,
                            onClick = {
                                qualitySlider = preset.defaultQuality.toFloat()
                                onSelectDefaultPreset(preset)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Custom quality slider with live 60fps preview updates
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Custom $liveQuality%",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.width(76.dp)
            )
            Slider(
                value = qualitySlider,
                onValueChange = { next ->
                    qualitySlider = next
                    onPreviewDefaultCustomQuality(next.roundToInt())
                },
                onValueChangeFinished = {
                    onCommitDefaultCustomQuality(qualitySlider.roundToInt())
                },
                valueRange = 10f..100f,
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
            )
        }

        // Compact single-row resolution selector
        CompactSegmentedRow(
            options = MaxResolution.entries.map { it.shortLabel },
            selectedIndex = MaxResolution.entries.indexOf(settings.defaultMaxResolution).coerceAtLeast(0),
            onSelect = { idx -> onSelectDefaultMaxResolution(MaxResolution.entries[idx]) }
        )

        // Compact single-row Max Photo Size + Engine toggles
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CompressSettings.PHOTO_TARGET_SIZE_CHOICES_KB.forEach { (label, kb) ->
                val chipText = if (kb == null) "Cap: Off" else "≤ $label"
                FilterChip(
                    selected = settings.targetPhotoSizeKb == kb,
                    onClick = { onSelectTargetPhotoSizeKb(kb) },
                    label = { Text(chipText, style = MaterialTheme.typography.labelSmall) }
                )
            }
            FilterChip(
                selected = settings.turboModeEnabled,
                onClick = { onToggleDefaultTurboMode(!settings.turboModeEnabled) },
                label = { Text("Turbo 4×", style = MaterialTheme.typography.labelSmall) }
            )
            FilterChip(
                selected = settings.convertPngToWebp,
                onClick = { onToggleDefaultPngToWebp(!settings.convertPngToWebp) },
                label = { Text("PNG→WebP", style = MaterialTheme.typography.labelSmall) }
            )
            FilterChip(
                selected = settings.keepExif,
                onClick = { onToggleDefaultKeepExif(!settings.keepExif) },
                label = { Text("Keep EXIF", style = MaterialTheme.typography.labelSmall) }
            )
        }
    }
}

// ============================================================================
// 3. VIDEOS — Presets + Custom Bitrate Slider + Resolution + H.265/H.264 + Savings Preview
// ============================================================================

@Composable
private fun CompactVideosSettingsCard(
    settings: CompressSettings,
    samples: MediaSampleStats,
    onSelectVideoPreset: (VideoQualityPreset) -> Unit,
    onPreviewVideoCustomBitrateKbps: (Int) -> Unit,
    onCommitVideoCustomBitrateKbps: (Int) -> Unit,
    onSelectVideoMaxResolution: (MaxResolution) -> Unit,
    onSelectVideoCodec: (VideoCodec) -> Unit,
    onToggleRemoveVideoAudio: (Boolean) -> Unit
) {
    val seedKbps = if (settings.videoPreset == VideoQualityPreset.CUSTOM) {
        settings.videoCustomBitrateKbps
    } else {
        settings.videoPreset.base1080pHevcKbps
    }
    var bitrateSlider by remember(seedKbps, settings.videoPreset) {
        mutableFloatStateOf(seedKbps.coerceIn(500, 16_000).toFloat())
    }
    val liveKbps = ((bitrateSlider.roundToInt() / 100) * 100).coerceIn(500, 16_000)

    val liveVideoEstimate = remember(
        samples.sampleVideoBytes,
        samples.sampleVideoDurationMillis,
        samples.sampleVideoWidth,
        samples.sampleVideoHeight,
        settings.videoPreset,
        liveKbps,
        settings.videoMaxResolution,
        settings.preferHevcHardware,
        settings.removeVideoAudio
    ) {
        SavingsEstimator.estimateVideoSample(
            sampleVideoBytes = samples.sampleVideoBytes,
            durationMillis = samples.sampleVideoDurationMillis,
            srcWidth = samples.sampleVideoWidth,
            srcHeight = samples.sampleVideoHeight,
            videoPreset = settings.videoPreset,
            customVideoBitrateKbps = if (settings.videoPreset == VideoQualityPreset.CUSTOM) liveKbps else null,
            videoMaxResolution = settings.videoMaxResolution,
            preferHevcHardware = settings.preferHevcHardware,
            removeVideoAudio = settings.removeVideoAudio
        )
    }

    val presetGrid = remember {
        listOf(
            VideoQualityPreset.ORIGINAL,
            VideoQualityPreset.HIGH,
            VideoQualityPreset.BALANCED,
            VideoQualityPreset.SMALL
        )
    }

    val headerDetail = if (settings.videoPreset == VideoQualityPreset.CUSTOM) {
        String.format(Locale.US, "Custom %.1f Mbps", liveKbps / 1000f)
    } else {
        settings.videoPreset.label
    }

    CompactSettingsCard(
        title = "Videos · $headerDetail",
        subtitle = "${settings.videoCodec.label} · ${settings.videoMaxResolution.label}",
        icon = MyCompressIcons.Video
    ) {
        LiveEstimateBanner(
            estimate = liveVideoEstimate,
            unitName = "per video",
            sourceCaption = "Sampled from ${samples.videoSourceLabel} · ${settings.videoCodec.label}"
        )

        // 2x2 Video Quality Presets with per-option estimated savings
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            presetGrid.chunked(2).forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowPresets.forEach { preset ->
                        val est = remember(
                            samples.sampleVideoBytes,
                            samples.sampleVideoDurationMillis,
                            samples.sampleVideoWidth,
                            samples.sampleVideoHeight,
                            preset,
                            settings.videoMaxResolution,
                            settings.preferHevcHardware,
                            settings.removeVideoAudio
                        ) {
                            SavingsEstimator.estimateVideoSample(
                                sampleVideoBytes = samples.sampleVideoBytes,
                                durationMillis = samples.sampleVideoDurationMillis,
                                srcWidth = samples.sampleVideoWidth,
                                srcHeight = samples.sampleVideoHeight,
                                videoPreset = preset,
                                customVideoBitrateKbps = null,
                                videoMaxResolution = settings.videoMaxResolution,
                                preferHevcHardware = settings.preferHevcHardware,
                                removeVideoAudio = settings.removeVideoAudio
                            )
                        }
                        val mbpsTag = String.format(Locale.US, "%.1fM", preset.base1080pHevcKbps / 1000f)
                        PresetEstimateTile(
                            title = "${preset.label} ($mbpsTag)",
                            preview = "~${FormatUtils.formatBytes(est.beforeBytes)} → ~${FormatUtils.formatBytes(est.afterBytes)} · −${est.savedPercent}%",
                            selected = settings.videoPreset == preset,
                            onClick = {
                                bitrateSlider = preset.base1080pHevcKbps.toFloat()
                                onSelectVideoPreset(preset)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Custom Bitrate Slider updating savings live
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = String.format(Locale.US, "%.1f Mbps", liveKbps / 1000f),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.width(76.dp)
            )
            Slider(
                value = bitrateSlider,
                onValueChange = { next ->
                    bitrateSlider = next
                    val snapped = ((next.roundToInt() / 100) * 100).coerceIn(500, 16_000)
                    onPreviewVideoCustomBitrateKbps(snapped)
                },
                onValueChangeFinished = {
                    val snapped = ((bitrateSlider.roundToInt() / 100) * 100).coerceIn(500, 16_000)
                    onCommitVideoCustomBitrateKbps(snapped)
                },
                valueRange = 500f..16_000f,
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
            )
        }

        // Video Resolution options (1 compact segmented row)
        CompactSegmentedRow(
            options = MaxResolution.entries.map { it.shortLabel },
            selectedIndex = MaxResolution.entries.indexOf(settings.videoMaxResolution).coerceAtLeast(0),
            onSelect = { idx -> onSelectVideoMaxResolution(MaxResolution.entries[idx]) }
        )

        // Codec choice (H.265 vs H.264) with per-codec savings delta + Mute Audio chip
        val h265Est = remember(
            samples.sampleVideoBytes,
            samples.sampleVideoDurationMillis,
            settings.videoPreset,
            liveKbps,
            settings.videoMaxResolution,
            settings.removeVideoAudio
        ) {
            SavingsEstimator.estimateVideoSample(
                sampleVideoBytes = samples.sampleVideoBytes,
                durationMillis = samples.sampleVideoDurationMillis,
                srcWidth = samples.sampleVideoWidth,
                srcHeight = samples.sampleVideoHeight,
                videoPreset = settings.videoPreset,
                customVideoBitrateKbps = if (settings.videoPreset == VideoQualityPreset.CUSTOM) liveKbps else null,
                videoMaxResolution = settings.videoMaxResolution,
                preferHevcHardware = true,
                removeVideoAudio = settings.removeVideoAudio
            )
        }
        val h264Est = remember(
            samples.sampleVideoBytes,
            samples.sampleVideoDurationMillis,
            settings.videoPreset,
            liveKbps,
            settings.videoMaxResolution,
            settings.removeVideoAudio
        ) {
            SavingsEstimator.estimateVideoSample(
                sampleVideoBytes = samples.sampleVideoBytes,
                durationMillis = samples.sampleVideoDurationMillis,
                srcWidth = samples.sampleVideoWidth,
                srcHeight = samples.sampleVideoHeight,
                videoPreset = settings.videoPreset,
                customVideoBitrateKbps = if (settings.videoPreset == VideoQualityPreset.CUSTOM) liveKbps else null,
                videoMaxResolution = settings.videoMaxResolution,
                preferHevcHardware = false,
                removeVideoAudio = settings.removeVideoAudio
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CompactSegmentedRow(
                options = listOf(
                    "H.265 (−${h265Est.savedPercent}%)",
                    "H.264 (−${h264Est.savedPercent}%)"
                ),
                selectedIndex = if (settings.preferHevcHardware) 0 else 1,
                onSelect = { idx ->
                    onSelectVideoCodec(if (idx == 0) VideoCodec.HEVC_H265 else VideoCodec.AVC_H264)
                },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = settings.removeVideoAudio,
                onClick = { onToggleRemoveVideoAudio(!settings.removeVideoAudio) },
                label = { Text("Mute", style = MaterialTheme.typography.labelSmall) }
            )
        }
    }
}

@Composable
private fun LiveEstimateBanner(
    estimate: SingleMediaEstimate,
    unitName: String,
    sourceCaption: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.62f),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)) {
            Text(
                text = "~${FormatUtils.formatBytes(estimate.beforeBytes)} → ~${FormatUtils.formatBytes(estimate.afterBytes)} $unitName · saves ~${estimate.savedPercent}%",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = sourceCaption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PresetEstimateTile(
    title: String,
    preview: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(11.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
        },
        border = BorderStroke(
            width = if (selected) 1.4.dp else 0.8.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            }
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = preview,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum",
                    fontSize = 10.5.sp
                ),
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ============================================================================
// 4. ARCHIVES — Compact Zstd Level + Output Container
// ============================================================================

@Composable
private fun CompactArchivesSettingsCard(
    settings: CompressSettings,
    onArchiveLevelChange: (Int) -> Unit,
    onSelectArchiveFormat: (ArchiveFormat) -> Unit
) {
    var zstdSlider by remember(settings.archiveLevel) {
        mutableFloatStateOf(settings.archiveLevel.toFloat())
    }
    LaunchedEffect(settings.archiveLevel) {
        zstdSlider = settings.archiveLevel.toFloat()
    }
    val liveLevel = zstdSlider.roundToInt().coerceIn(1, 19)
    val estPct = remember(liveLevel, settings.archiveFormat) {
        when (settings.archiveFormat) {
            ArchiveFormat.ZIP_FALLBACK -> 48
            else -> ((0.55f + (liveLevel - 3) * 0.008f).coerceIn(0.48f, 0.72f) * 100f).roundToInt()
        }
    }

    CompactSettingsCard(
        title = "Archives · Zstd L$liveLevel",
        subtitle = "Lossless ${settings.archiveFormat.label} · saves ~$estPct% on docs & logs",
        icon = MyCompressIcons.ArchiveFile
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Level $liveLevel",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.width(64.dp)
            )
            Slider(
                value = zstdSlider,
                onValueChange = { zstdSlider = it },
                onValueChangeFinished = { onArchiveLevelChange(zstdSlider.roundToInt()) },
                valueRange = 1f..19f,
                steps = 17,
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
            )
        }
        CompactSegmentedRow(
            options = ArchiveFormat.entries.map { it.label },
            selectedIndex = ArchiveFormat.entries.indexOf(settings.archiveFormat).coerceAtLeast(0),
            onSelect = { idx -> onSelectArchiveFormat(ArchiveFormat.entries[idx]) }
        )
    }
}

// ============================================================================
// 5. AUTO-COMPRESS — Compact Folder Watcher + 1-Row Schedule & Battery Pills
// ============================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompactAutoCompressCard(
    state: MyCompressUiState,
    onAddWatchedFolder: () -> Unit,
    onToggleWatchedFolder: (String, Boolean) -> Unit,
    onRemoveWatchedFolder: (String) -> Unit,
    onToggleAutoChargingOnly: (Boolean) -> Unit,
    onToggleAutoIdleOnly: (Boolean) -> Unit,
    onRequestBatteryOptimizationExemption: () -> Unit
) {
    val settings = state.settings
    CompactSettingsCard(
        title = "Auto-Compress",
        subtitle = if (state.watchedFolders.isEmpty()) {
            "Watch folders for new media in background"
        } else {
            "${state.watchedFolders.count { it.enabled }} active watched folder(s)"
        },
        icon = MyCompressIcons.Folder,
        trailingHeader = {
            FilledTonalButton(
                onClick = onAddWatchedFolder,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.height(32.dp)
            ) {
                Text("+ Folder", style = MaterialTheme.typography.labelMedium)
            }
        }
    ) {
        AnimatedVisibility(visible = state.watchedFolders.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.watchedFolders.forEach { folder ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = folder.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${folder.autoCompressedCount} files · ${FormatUtils.formatBytes(folder.totalSavedBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = folder.enabled,
                                onCheckedChange = { onToggleWatchedFolder(folder.id, it) }
                            )
                            TextButton(onClick = { onRemoveWatchedFolder(folder.id) }) {
                                Text("Remove", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilterChip(
                selected = settings.autoChargingOnly,
                onClick = { onToggleAutoChargingOnly(!settings.autoChargingOnly) },
                label = { Text("Charging only", style = MaterialTheme.typography.labelSmall) }
            )
            FilterChip(
                selected = settings.autoIdleOnly,
                onClick = { onToggleAutoIdleOnly(!settings.autoIdleOnly) },
                label = { Text("Idle only", style = MaterialTheme.typography.labelSmall) }
            )
            FilterChip(
                selected = state.isBatteryOptimizationIgnored,
                onClick = {
                    if (!state.isBatteryOptimizationIgnored) {
                        onRequestBatteryOptimizationExemption()
                    }
                },
                label = {
                    Text(
                        text = if (state.isBatteryOptimizationIgnored) "Battery: Unrestricted" else "Allow Background",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            )
        }
    }
}

// ============================================================================
// 6. SAFETY, DESTINATION & TRASH — Compact 3-Segment Policy + Folder + Trash
// ============================================================================

@Composable
private fun CompactSafetyAndTrashCard(
    state: MyCompressUiState,
    onPickOutputBaseFolder: () -> Unit,
    onResetOutputBaseFolder: () -> Unit,
    onOpenCompressedFolder: () -> Unit,
    onSelectOriginalsPolicy: (OriginalsPolicy) -> Unit,
    onToggleDefaultSkipDuplicates: (Boolean) -> Unit,
    onOpenTrashSheet: () -> Unit,
    onEmptyTrash: () -> Unit
) {
    val settings = state.settings
    val policies = OriginalsPolicy.entries

    CompactSettingsCard(
        title = "Safety & Destination",
        subtitle = settings.outputBaseLabel,
        icon = MyCompressIcons.ShieldCheck
    ) {
        // Destination folder row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "${settings.outputBaseLabel}/",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            FilledTonalButton(
                onClick = onPickOutputBaseFolder,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.height(30.dp)
            ) {
                Text("Change", style = MaterialTheme.typography.labelSmall)
            }
            OutlinedButton(
                onClick = onOpenCompressedFolder,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.height(30.dp)
            ) {
                Text("Open", style = MaterialTheme.typography.labelSmall)
            }
            if (settings.outputBaseTreeUri != null) {
                TextButton(
                    onClick = onResetOutputBaseFolder,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text("Reset", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // Originals policy 3-segment compact bar + animated 1-line hint
        CompactSegmentedRow(
            options = policies.map { it.shortLabel },
            selectedIndex = policies.indexOf(settings.originalsPolicy).coerceAtLeast(0),
            onSelect = { idx -> onSelectOriginalsPolicy(policies[idx]) }
        )
        AnimatedContent(
            targetState = settings.originalsPolicy.shortHint,
            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(110)) },
            label = "policyHint"
        ) { hint ->
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Skip duplicates + Trash actions on 1 compact row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = settings.skipDuplicatesByDefault,
                onClick = { onToggleDefaultSkipDuplicates(!settings.skipDuplicatesByDefault) },
                label = { Text("Skip Duplicates", style = MaterialTheme.typography.labelSmall) }
            )
            Spacer(modifier = Modifier.weight(1f))
            OutlinedButton(
                onClick = onOpenTrashSheet,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.height(32.dp)
            ) {
                Icon(MyCompressIcons.Trash, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Trash (${state.trashItems.size})", style = MaterialTheme.typography.labelSmall)
            }
            if (state.trashItems.isNotEmpty()) {
                TextButton(
                    onClick = onEmptyTrash,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(
                        text = "Empty",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

// ============================================================================
// 7. UPDATES, BACKUP & DIAGNOSTICS — Compact Updater, JSON Backup & Logs
// ============================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompactBackupDiagnosticsCard(
    state: MyCompressUiState,
    crashLogCount: Int,
    onToggleCheckUpdates: (Boolean) -> Unit,
    onCheckUpdatesNow: () -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onExportSettingsBackup: () -> Unit,
    onImportSettingsBackup: () -> Unit,
    onClearHistory: () -> Unit,
    onViewCrashLogs: () -> Unit,
    onShareCrashLogsNow: () -> Unit
) {
    val settings = state.settings
    val avail = state.update.availableUpdate
    val updateHint = when {
        !settings.checkUpdatesEnabled -> "Offline · zero network calls"
        avail != null && avail.versionCode > state.update.installedVersionCode ->
            "v${avail.versionName} ready on Home"
        else -> "GitHub release channel"
    }

    CompactSettingsCard(
        title = "My Compressor v${state.update.installedVersionName}",
        subtitle = "Build ${state.update.installedVersionCode} · $updateHint",
        icon = MyCompressIcons.Settings,
        trailingHeader = {
            FilledTonalButton(
                onClick = onCheckUpdatesNow,
                enabled = settings.checkUpdatesEnabled && !state.update.isChecking,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.height(30.dp)
            ) {
                if (state.update.isChecking) {
                    CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.8.dp)
                } else {
                    Text("Check", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilterChip(
                selected = settings.checkUpdatesEnabled,
                onClick = { onToggleCheckUpdates(!settings.checkUpdatesEnabled) },
                label = { Text("Auto-Update Check", style = MaterialTheme.typography.labelSmall) }
            )
            FilterChip(
                selected = settings.notificationsEnabled,
                onClick = { onToggleNotifications(!settings.notificationsEnabled) },
                label = { Text("Notifications", style = MaterialTheme.typography.labelSmall) }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilledTonalButton(
                onClick = onExportSettingsBackup,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
            ) {
                Text("Export JSON", style = MaterialTheme.typography.labelSmall)
            }
            OutlinedButton(
                onClick = onImportSettingsBackup,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
            ) {
                Text("Import JSON", style = MaterialTheme.typography.labelSmall)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Logs ($crashLogCount) · History (${state.recentHistory.size})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (state.recentHistory.isNotEmpty()) {
                TextButton(
                    onClick = onClearHistory,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text("Clear History", style = MaterialTheme.typography.labelSmall)
                }
            }
            TextButton(
                onClick = onViewCrashLogs,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                modifier = Modifier.height(28.dp)
            ) {
                Text("View Logs", style = MaterialTheme.typography.labelSmall)
            }
            if (crashLogCount > 0) {
                TextButton(
                    onClick = onShareCrashLogsNow,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text("Share", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
