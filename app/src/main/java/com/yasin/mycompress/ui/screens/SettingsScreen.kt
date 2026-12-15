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
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.yasin.mycompress.data.settings.DataStoreSettingsGateway
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.ui.components.AppCardDefaults
import com.yasin.mycompress.ui.components.CompactSegmentedRow
import com.yasin.mycompress.ui.components.ConfirmDestructiveDialog
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.components.rememberDebouncedInt
import com.yasin.mycompress.ui.components.TrashBottomSheet
import com.yasin.mycompress.ui.contract.AppThemeMode
import com.yasin.mycompress.ui.contract.ArchiveFormat
import com.yasin.mycompress.ui.contract.CompressSettings
import com.yasin.mycompress.ui.contract.CustomVideoBitrate
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.MediaSampleStats
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.contract.OriginalsPolicy
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.contract.QualityResolutionLink
import com.yasin.mycompress.ui.contract.SavingsEstimator
import com.yasin.mycompress.ui.contract.SingleMediaEstimate
import com.yasin.mycompress.ui.contract.UpdateDownloadState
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
    UPDATE_GLOW(0L),
    SCALE_POP(35L),
    SLIDE_FROM_LEFT(70L),
    SLIDE_FROM_RIGHT(105L),
    SQUEEZE_UNFOLD(140L),
    RISE_GLIDE(175L),
    COMPRESS_SETTLE(210L),
    CASCADE_DROP(245L)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: MyCompressUiState,
    bottomBarPadding: PaddingValues = PaddingValues(),
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectBackgroundTheme: (String) -> Unit = {},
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
    @Suppress("UNUSED_PARAMETER") onSelectDefaultPreset: (QualityPreset) -> Unit = {},
    onPreviewDefaultCustomQuality: (Int) -> Unit = {},
    onDefaultCustomQualityChange: (Int) -> Unit,
    onSelectDefaultMaxResolution: (MaxResolution) -> Unit,
    onSelectTargetPhotoSizeKb: (Int?) -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onSelectVideoPreset: (VideoQualityPreset) -> Unit = {},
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
    onCheckUpdatesNow: () -> Unit = {},
    onUpdateNow: () -> Unit = {}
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
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 2. APPEARANCE — Theme Mode + ONE unified Rainbow Accent Picker
            item(key = "sec_appearance", contentType = "settings_appearance") {
                SectionMotionBox(style = SectionMotionStyle.SCALE_POP) {
                    CompactAppearanceCard(
                        settings = settings,
                        onSelectThemeMode = onSelectThemeMode,
                        onSelectBackgroundTheme = onSelectBackgroundTheme,
                        onPreviewCustomPrimaryColor = onPreviewCustomPrimaryColor,
                        onCommitCustomPrimaryColor = onCommitCustomPrimaryColor
                    )
                }
            }

            // 3. PHOTOS — Single clean quality slider + auto-linked resolution row + live MB-saved preview
            item(key = "sec_photos", contentType = "settings_photos") {
                SectionMotionBox(style = SectionMotionStyle.SLIDE_FROM_LEFT) {
                    CompactPhotosSettingsCard(
                        settings = settings,
                        samples = mediaSamples,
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

            // 4. VIDEOS — Single clean bitrate slider + auto-linked resolution row + live savings preview
            item(key = "sec_videos", contentType = "settings_videos") {
                SectionMotionBox(style = SectionMotionStyle.SLIDE_FROM_RIGHT) {
                    CompactVideosSettingsCard(
                        settings = settings,
                        samples = mediaSamples,
                        onPreviewVideoCustomBitrateKbps = onPreviewVideoCustomBitrateKbps,
                        onCommitVideoCustomBitrateKbps = onUpdateVideoCustomBitrateKbps,
                        onSelectVideoMaxResolution = onSelectVideoMaxResolution,
                        onSelectVideoCodec = onSelectVideoCodec,
                        onToggleRemoveVideoAudio = onToggleRemoveVideoAudio
                    )
                }
            }

            // 5. ARCHIVES — Tidy Zstd level slider + container format
            item(key = "sec_archives", contentType = "settings_archives") {
                SectionMotionBox(style = SectionMotionStyle.SQUEEZE_UNFOLD) {
                    CompactArchivesSettingsCard(
                        settings = settings,
                        onArchiveLevelChange = onArchiveLevelChange,
                        onSelectArchiveFormat = onSelectArchiveFormat
                    )
                }
            }

            // 6. AUTO-COMPRESS — Watched folders + single-row schedule & battery pills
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

            // 7. SAFETY, DESTINATION & TRASH — 3-segment policy + destination + Trash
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

            // 8. BACKUP & DIAGNOSTICS — Notifications, JSON backup, history & crash logs
            item(key = "sec_backup_diagnostics", contentType = "settings_diagnostics") {
                SectionMotionBox(style = SectionMotionStyle.CASCADE_DROP) {
                    CompactBackupDiagnosticsCard(
                        state = state,
                        crashLogCount = crashLogCount,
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

            // 1. APP UPDATE — Very Top in MyCloud-app style (dynamic badge + 6h auto-check switch)
            item(key = "sec_app_update", contentType = "settings_update") {
                SectionMotionBox(style = SectionMotionStyle.UPDATE_GLOW) {
                    MyCloudStyleUpdateCard(
                        state = state,
                        onToggleCheckUpdates = onToggleCheckUpdates,
                        onCheckUpdatesNow = onCheckUpdatesNow,
                        onUpdateNow = onUpdateNow
                    )
                }
            }


            // 9. COPYRIGHT FOOTER — Clean centered credit at the bottom of Settings
            item(key = "sec_copyright_footer", contentType = "settings_footer") {
                SettingsCopyrightFooter(
                    versionName = state.update.installedVersionName,
                    versionCode = state.update.installedVersionCode
                )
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
    val slidePx = remember(density) { with(density) { 20.dp.toPx() } }

    LaunchedEffect(style) {
        if (progress.value < 1f) {
            if (style.delayMs > 0L) delay(style.delayMs)
            when (style) {
                SectionMotionStyle.UPDATE_GLOW,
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
                        animationSpec = tween(durationMillis = 270, easing = LinearOutSlowInEasing)
                    )
                }
                else -> {
                    progress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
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
                alpha = (0.20f + 0.80f * p).coerceIn(0f, 1f)
                when (style) {
                    SectionMotionStyle.UPDATE_GLOW -> {
                        val s = 0.96f + 0.04f * p
                        scaleX = s
                        scaleY = s
                        translationY = -slidePx * 0.4f * inv
                    }
                    SectionMotionStyle.SCALE_POP -> {
                        val s = 0.95f + 0.05f * p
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
                        scaleY = 0.90f + 0.10f * p
                        translationY = -slidePx * 0.3f * inv
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    }
                    SectionMotionStyle.RISE_GLIDE -> {
                        translationY = slidePx * inv
                    }
                    SectionMotionStyle.COMPRESS_SETTLE -> {
                        scaleX = 0.94f + 0.06f * p
                        translationY = slidePx * 0.4f * inv
                    }
                    SectionMotionStyle.CASCADE_DROP -> {
                        val s = 0.96f + 0.04f * p
                        scaleX = s
                        scaleY = s
                        translationY = -slidePx * 0.45f * inv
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
        shape = AppCardDefaults.Shape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.58f)),
        shadowElevation = AppCardDefaults.ShadowElevation
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(11.dp))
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
                    Spacer(modifier = Modifier.width(8.dp))
                    trailingHeader()
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f))
            content()
        }
    }
}

// ============================================================================
// 1. APP UPDATE — Very Top in MyCloud-app Style (Action Bar + Badge + Auto Switch)
// ============================================================================

@Composable
private fun MyCloudStyleUpdateCard(
    state: MyCompressUiState,
    onToggleCheckUpdates: (Boolean) -> Unit,
    onCheckUpdatesNow: () -> Unit,
    onUpdateNow: () -> Unit
) {
    val settings = state.settings
    val update = state.update
    val dlState = update.downloadState
    val avail = update.availableUpdate
    val hasNewUpdate = settings.checkUpdatesEnabled &&
        avail != null &&
        avail.versionCode > update.installedVersionCode

    val isDownloading = dlState is UpdateDownloadState.Downloading
    val isReady = dlState is UpdateDownloadState.ReadyToInstall
    val isHighlighted = hasNewUpdate || isDownloading || isReady

    val accentColor = MaterialTheme.colorScheme.primary
    val borderBrush = if (isHighlighted) {
        Brush.linearGradient(
            colors = listOf(
                accentColor.copy(alpha = 0.65f),
                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f),
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
        )
    }

    val titleText = when {
        dlState is UpdateDownloadState.ReadyToInstall -> "Update Ready (v${dlState.versionName})"
        dlState is UpdateDownloadState.Downloading -> "Updating App…"
        hasNewUpdate && avail != null -> "New Update (v${avail.versionName})"
        else -> "App Update"
    }

    val subtitleText = when {
        dlState is UpdateDownloadState.ReadyToInstall -> "SHA-256 verified · tap to install"
        dlState is UpdateDownloadState.Downloading -> {
            if (dlState.totalBytes > 0L) {
                "${FormatUtils.formatBytes(dlState.downloadedBytes)} / ${FormatUtils.formatBytes(dlState.totalBytes)} · verifying SHA-256"
            } else {
                "Downloading ${FormatUtils.formatBytes(dlState.downloadedBytes)} · verifying SHA-256"
            }
        }
        !settings.checkUpdatesEnabled -> "Offline mode · zero network calls"
        dlState is UpdateDownloadState.Error -> dlState.message
        update.isChecking -> "Checking GitHub release channel…"
        hasNewUpdate && avail != null -> avail.notes.ifBlank { "Verified GitHub release available" }
        else -> "v${update.installedVersionName} (${update.installedVersionCode}) · Tap to check for updates"
    }

    val badgeText = when {
        dlState is UpdateDownloadState.ReadyToInstall -> "Install Now"
        !settings.checkUpdatesEnabled -> "v${update.installedVersionName}"
        update.isChecking -> "Checking…"
        dlState is UpdateDownloadState.Downloading -> {
            if (dlState.progressFraction >= 0f) {
                "${(dlState.progressFraction.coerceIn(0f, 1f) * 100f).roundToInt()}%"
            } else {
                "…"
            }
        }
        hasNewUpdate -> "Update Now"
        else -> "Check Now"
    }

    // Installing an already-downloaded verified APK needs no network, so the
    // auto-check switch must not block it (P1-75).
    val canTapAction = (settings.checkUpdatesEnabled || isReady) &&
        !update.isChecking && !isDownloading

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ),
        shape = AppCardDefaults.Shape,
        color = if (isHighlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.36f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        border = BorderStroke(if (isHighlighted) 1.4.dp else 1.dp, borderBrush),
        shadowElevation = AppCardDefaults.ShadowElevation
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Primary MyCloud-style clickable update action row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = canTapAction) {
                        if (hasNewUpdate || isReady) {
                            onUpdateNow()
                        } else {
                            onCheckUpdatesNow()
                        }
                    }
                    .padding(horizontal = 15.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = accentColor.copy(alpha = 0.15f),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (update.isChecking || isDownloading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = accentColor
                            )
                        } else {
                            Icon(
                                imageVector = MyCompressIcons.SystemUpdate,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(13.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isHighlighted) accentColor else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (dlState is UpdateDownloadState.Error) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isHighlighted && (settings.checkUpdatesEnabled || isReady)) {
                        accentColor
                    } else {
                        accentColor.copy(alpha = if (settings.checkUpdatesEnabled || isReady) 0.14f else 0.08f)
                    }
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = if (isHighlighted && (settings.checkUpdatesEnabled || isReady)) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            accentColor.copy(alpha = if (settings.checkUpdatesEnabled || isReady) 1f else 0.65f)
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                if (canTapAction && !isHighlighted) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = MyCompressIcons.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (dlState is UpdateDownloadState.Downloading) {
                Box(modifier = Modifier.padding(horizontal = 15.dp, vertical = 4.dp)) {
                    if (dlState.progressFraction >= 0f) {
                        LinearProgressIndicator(
                            progress = { dlState.progressFraction.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(50)),
                            color = accentColor
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(50)),
                            color = accentColor
                        )
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f),
                modifier = Modifier.padding(horizontal = 15.dp)
            )

            // Auto-check toggle row (6h throttled launch check + strict zero network when OFF)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleCheckUpdates(!settings.checkUpdatesEnabled) }
                    .padding(horizontal = 15.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-check for updates",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Every 6h via GitHub · SHA-256 verified",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.checkUpdatesEnabled,
                    onCheckedChange = onToggleCheckUpdates,
                    modifier = Modifier.semantics {
                        contentDescription = "Auto-check for updates"
                    }
                )
            }
        }
    }
}

// ============================================================================
// 2. APPEARANCE — Theme Mode (System / Light / Dark) + ONE Custom Accent Picker
// ============================================================================

@Composable
private fun CompactAppearanceCard(
    settings: CompressSettings,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectBackgroundTheme: (String) -> Unit = {},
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
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(13.dp)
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

        Text(
            text = "Live Background",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        val bgThemes = com.yasin.mycompress.ui.components.BackgroundTheme.entries
        CompactSegmentedRow(
            options = bgThemes.map { it.label },
            selectedIndex = bgThemes.indexOfFirst { it.name == settings.backgroundTheme }
                .coerceAtLeast(0),
            onSelect = { idx -> onSelectBackgroundTheme(bgThemes[idx].name) }
        )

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
                        .height(7.dp)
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
                    modifier = Modifier.semantics { contentDescription = "Accent hue" }
                )
            }
        }

        AnimatedVisibility(
            visible = expandFineTune,
            enter = expandVertically(tween(200)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
        ) {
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
                        modifier = Modifier.semantics { contentDescription = "Accent saturation" }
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
                        modifier = Modifier.semantics { contentDescription = "Accent brightness" }
                    )
                }
            }
        }
    }
}

// ============================================================================
// 3. PHOTOS — Single Quality Slider + Auto-Linked Resolution Row + Live Savings
// ============================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompactPhotosSettingsCard(
    settings: CompressSettings,
    samples: MediaSampleStats,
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
    // Local-only while dragging, commit on release (P1-68): no per-step
    // ViewModel preview update recomposing the whole screen.
    val liveResolution = if (liveQuality == settings.effectiveQuality) {
        settings.defaultMaxResolution
    } else {
        QualityResolutionLink.resolutionForPhotoQuality(liveQuality)
    }

    var showSizeCapRow by rememberSaveable {
        mutableStateOf(settings.targetPhotoSizeKb != null)
    }

    // Debounced estimate input (P1-68): title/slider stay live, the
    // estimate recomputes once the drag settles.
    val estimateQuality = rememberDebouncedInt(liveQuality)
    val estimateResolution = if (estimateQuality == settings.effectiveQuality) {
        settings.defaultMaxResolution
    } else {
        QualityResolutionLink.resolutionForPhotoQuality(estimateQuality)
    }
    val liveEstimate = remember(
        samples.samplePhotoBytes,
        estimateQuality,
        estimateResolution,
        settings.turboModeEnabled,
        settings.targetPhotoSizeKb,
        settings.calibratedMozJpegSavingRatioQ82,
        settings.calibratedTurboSavingRatioQ82
    ) {
        SavingsEstimator.estimatePhotoSample(
            samplePhotoBytes = samples.samplePhotoBytes,
            quality = estimateQuality,
            maxResolution = estimateResolution,
            turboModeEnabled = settings.turboModeEnabled,
            targetPhotoSizeKb = settings.targetPhotoSizeKb,
            settings = settings
        )
    }

    val activeCapLabel = CompressSettings.PHOTO_TARGET_SIZE_CHOICES_KB
        .firstOrNull { it.second == settings.targetPhotoSizeKb }
        ?.first

    CompactSettingsCard(
        title = "Photos · $liveQuality%",
        subtitle = "${QualityResolutionLink.photoTierLabel(liveQuality)} · ${liveResolution.label}",
        icon = MyCompressIcons.Photo
    ) {
        LiveEstimateBanner(
            estimate = liveEstimate,
            unitName = "per photo",
            sourceCaption = "Sampled from ${samples.photoSourceLabel}"
        )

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
                onValueChange = { next -> qualitySlider = next },
                onValueChangeFinished = {
                    onCommitDefaultCustomQuality(qualitySlider.roundToInt())
                },
                valueRange = 10f..100f,
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = "Default photo quality" }
            )
        }

        if (liveQuality >= 100) {
            Text(
                text = "Q100% — files may not shrink and will be skipped. Try ~82%.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        CompactSegmentedRow(
            options = MaxResolution.entries.map { it.shortLabel },
            selectedIndex = MaxResolution.entries.indexOf(liveResolution).coerceAtLeast(0),
            onSelect = { idx ->
                val chosen = MaxResolution.entries[idx]
                qualitySlider = QualityResolutionLink.qualityForResolution(chosen).toFloat()
                onSelectDefaultMaxResolution(chosen)
            }
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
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
            val hasCap = settings.targetPhotoSizeKb != null
            FilterChip(
                selected = hasCap || showSizeCapRow,
                onClick = { showSizeCapRow = !showSizeCapRow },
                label = {
                    Text(
                        text = if (hasCap && activeCapLabel != null) "≤ $activeCapLabel" else "Size Cap",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            )
        }

        AnimatedVisibility(
            visible = showSizeCapRow || settings.targetPhotoSizeKb != null,
            enter = expandVertically(tween(180)) + fadeIn(tween(150)),
            exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
        ) {
            val capChoices = CompressSettings.PHOTO_TARGET_SIZE_CHOICES_KB
            val selectedCapIdx = capChoices
                .indexOfFirst { it.second == settings.targetPhotoSizeKb }
                .coerceAtLeast(0)
            CompactSegmentedRow(
                options = capChoices.map { it.first },
                selectedIndex = selectedCapIdx,
                onSelect = { idx ->
                    val chosenKb = capChoices[idx].second
                    onSelectTargetPhotoSizeKb(chosenKb)
                    if (chosenKb == null) showSizeCapRow = false
                }
            )
        }
    }
}

// ============================================================================
// 4. VIDEOS — Single Bitrate Slider + Auto-Linked Resolution Row + Live Savings
// ============================================================================

@Composable
private fun CompactVideosSettingsCard(
    settings: CompressSettings,
    samples: MediaSampleStats,
    onPreviewVideoCustomBitrateKbps: (Int) -> Unit,
    onCommitVideoCustomBitrateKbps: (Int) -> Unit,
    onSelectVideoMaxResolution: (MaxResolution) -> Unit,
    onSelectVideoCodec: (VideoCodec) -> Unit,
    onToggleRemoveVideoAudio: (Boolean) -> Unit
) {
    val seedKbps = (if (settings.videoPreset == VideoQualityPreset.CUSTOM) {
        settings.videoCustomBitrateKbps
    } else {
        settings.videoPreset.base1080pHevcKbps
    }).let(CustomVideoBitrate::clamp)

    var bitrateSlider by remember(seedKbps) {
        mutableFloatStateOf(seedKbps.toFloat())
    }
    LaunchedEffect(seedKbps) {
        bitrateSlider = seedKbps.toFloat()
    }
    val liveKbps = CustomVideoBitrate.clamp((bitrateSlider.roundToInt() / 100) * 100)
    val liveResolution = if (liveKbps == seedKbps) {
        settings.videoMaxResolution
    } else {
        QualityResolutionLink.resolutionForVideoBitrateKbps(liveKbps)
    }

    val estimateKbps = rememberDebouncedInt(liveKbps)
    val estimateResolution = if (estimateKbps == seedKbps) {
        settings.videoMaxResolution
    } else {
        QualityResolutionLink.resolutionForVideoBitrateKbps(estimateKbps)
    }
    val liveVideoEstimate = remember(
        samples.sampleVideoBytes,
        samples.sampleVideoDurationMillis,
        samples.sampleVideoWidth,
        samples.sampleVideoHeight,
        estimateKbps,
        estimateResolution,
        settings.preferHevcHardware,
        settings.removeVideoAudio
    ) {
        SavingsEstimator.estimateVideoSample(
            sampleVideoBytes = samples.sampleVideoBytes,
            durationMillis = samples.sampleVideoDurationMillis,
            srcWidth = samples.sampleVideoWidth,
            srcHeight = samples.sampleVideoHeight,
            videoPreset = VideoQualityPreset.CUSTOM,
            customVideoBitrateKbps = estimateKbps,
            videoMaxResolution = estimateResolution,
            preferHevcHardware = settings.preferHevcHardware,
            removeVideoAudio = settings.removeVideoAudio
        )
    }

    val mbpsDisplay = String.format(Locale.US, "%.1f Mbps", liveKbps / 1000f)

    CompactSettingsCard(
        title = "Videos · $mbpsDisplay",
        subtitle = "${QualityResolutionLink.videoTierLabel(liveKbps)} · ${settings.videoCodec.label} · ${liveResolution.label}",
        icon = MyCompressIcons.Video
    ) {
        LiveEstimateBanner(
            estimate = liveVideoEstimate,
            unitName = "per video",
            sourceCaption = "Sampled from ${samples.videoSourceLabel} · ${settings.videoCodec.label}"
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = mbpsDisplay,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.width(72.dp)
            )
            Slider(
                value = bitrateSlider,
                onValueChange = { next -> bitrateSlider = next },
                onValueChangeFinished = {
                    val snapped = CustomVideoBitrate.clamp((bitrateSlider.roundToInt() / 100) * 100)
                    onCommitVideoCustomBitrateKbps(snapped)
                },
                valueRange = CustomVideoBitrate.MIN_KBPS.toFloat()..CustomVideoBitrate.MAX_KBPS.toFloat(),
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = "Default video bitrate" }
            )
        }

        CompactSegmentedRow(
            options = MaxResolution.entries.map { it.shortLabel },
            selectedIndex = MaxResolution.entries.indexOf(liveResolution).coerceAtLeast(0),
            onSelect = { idx ->
                val chosen = MaxResolution.entries[idx]
                bitrateSlider = QualityResolutionLink.videoBitrateKbpsForResolution(chosen).toFloat()
                onSelectVideoMaxResolution(chosen)
            }
        )

        val h265Est = remember(
            samples.sampleVideoBytes,
            samples.sampleVideoDurationMillis,
            estimateKbps,
            estimateResolution,
            settings.removeVideoAudio
        ) {
            SavingsEstimator.estimateVideoSample(
                sampleVideoBytes = samples.sampleVideoBytes,
                durationMillis = samples.sampleVideoDurationMillis,
                srcWidth = samples.sampleVideoWidth,
                srcHeight = samples.sampleVideoHeight,
                videoPreset = VideoQualityPreset.CUSTOM,
                customVideoBitrateKbps = estimateKbps,
                videoMaxResolution = estimateResolution,
                preferHevcHardware = true,
                removeVideoAudio = settings.removeVideoAudio
            )
        }
        val h264Est = remember(
            samples.sampleVideoBytes,
            samples.sampleVideoDurationMillis,
            estimateKbps,
            estimateResolution,
            settings.removeVideoAudio
        ) {
            SavingsEstimator.estimateVideoSample(
                sampleVideoBytes = samples.sampleVideoBytes,
                durationMillis = samples.sampleVideoDurationMillis,
                srcWidth = samples.sampleVideoWidth,
                srcHeight = samples.sampleVideoHeight,
                videoPreset = VideoQualityPreset.CUSTOM,
                customVideoBitrateKbps = estimateKbps,
                videoMaxResolution = estimateResolution,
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
                    "H.265 (≈ −${h265Est.savedPercent}%)",
                    "H.264 (≈ −${h264Est.savedPercent}%)"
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
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.58f),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "≈ ${FormatUtils.formatBytes(estimate.beforeBytes)} → ≈ ${FormatUtils.formatBytes(estimate.afterBytes)} $unitName",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = sourceCaption,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.76f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primary
            ) {
                Text(
                    text = "≈ −${estimate.savedPercent}%",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

// ============================================================================
// 5. ARCHIVES — Compact Zstd Level + Output Container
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
    // Engine caps the effective level at 13 (auto-compress at 10), and
    // ZIP maps the level to Deflate — title/estimate must say what
    // actually runs, not "Zstd" for every format (P2-95).
    val effectiveLevel = minOf(liveLevel, 13)
    val isZip = settings.archiveFormat == ArchiveFormat.ZIP_FALLBACK
    val zipDeflateLevel = when {
        effectiveLevel <= 2 -> 3
        effectiveLevel <= 5 -> 6
        effectiveLevel <= 12 -> 7
        else -> 9
    }
    val estPct = remember(effectiveLevel, settings.archiveFormat) {
        when (settings.archiveFormat) {
            ArchiveFormat.ZIP_FALLBACK -> 48
            else -> ((0.55f + (effectiveLevel - 3) * 0.008f).coerceIn(0.48f, 0.72f) * 100f).roundToInt()
        }
    }

    CompactSettingsCard(
        title = when (settings.archiveFormat) {
            ArchiveFormat.ZIP_FALLBACK -> "Documents · ZIP"
            ArchiveFormat.TAR_ZSTD -> "Documents · Tar+Zstd L$effectiveLevel"
            ArchiveFormat.ZSTD_SINGLE -> "Documents · Zstd L$effectiveLevel"
        },
        subtitle = if (isZip) {
            "Lossless .zip · Deflate L$zipDeflateLevel"
        } else {
            "Lossless ${settings.archiveFormat.label} · max L13, auto L10"
        },
        icon = MyCompressIcons.ArchiveFile
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Level $liveLevel",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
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
                    .semantics { contentDescription = "Document archive level" }
            )
        }
        CompactSegmentedRow(
            options = listOf("Fast", "Balanced", "Max"),
            selectedIndex = when {
                liveLevel <= 3 -> 0
                liveLevel <= 10 -> 1
                else -> 2
            },
            onSelect = { idx ->
                val level = when (idx) {
                    0 -> 3
                    1 -> 10
                    else -> 19
                }
                zstdSlider = level.toFloat()
                onArchiveLevelChange(level)
            }
        )
        Text(
            text = "Rough estimate only: text & logs may save ≈ $estPct% at this level; " +
                "already-compressed files save ~0% and actual results vary by file. " +
                "Note: PDF pages are rebuilt as images — selectable text and links are lost.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        CompactSegmentedRow(
            options = ArchiveFormat.entries.map { it.label },
            selectedIndex = ArchiveFormat.entries.indexOf(settings.archiveFormat).coerceAtLeast(0),
            onSelect = { idx -> onSelectArchiveFormat(ArchiveFormat.entries[idx]) }
        )
    }
}

// ============================================================================
// 6. AUTO-COMPRESS — Compact Folder Watcher + 1-Row Schedule & Battery Pills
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
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp),
            ) {
                Text("+ Folder", style = MaterialTheme.typography.labelMedium)
            }
        }
    ) {
        AnimatedVisibility(visible = state.watchedFolders.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.watchedFolders.forEach { folder ->
                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 11.dp, vertical = 6.dp),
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
                                onCheckedChange = { onToggleWatchedFolder(folder.id, it) },
                                modifier = Modifier.semantics {
                                    contentDescription = "Auto-compress ${folder.displayName}"
                                }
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
// 7. SAFETY, DESTINATION & TRASH — Compact 3-Segment Policy + Folder + Trash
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
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }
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

    CompactSettingsCard(
        title = "Safety & Destination",
        subtitle = settings.outputBaseLabel,
        icon = MyCompressIcons.ShieldCheck
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "${settings.outputBaseLabel}/",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            FilledTonalButton(
                onClick = onPickOutputBaseFolder,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text("Change", style = MaterialTheme.typography.labelSmall)
            }
            OutlinedButton(
                onClick = onOpenCompressedFolder,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text("Open", style = MaterialTheme.typography.labelSmall)
            }
            if (settings.outputBaseTreeUri != null) {
                TextButton(
                    onClick = onResetOutputBaseFolder,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text("Reset", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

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
            ) {
                Icon(MyCompressIcons.Trash, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Trash (${state.trashItems.size})", style = MaterialTheme.typography.labelSmall)
            }
            if (state.trashItems.isNotEmpty()) {
                TextButton(
                    onClick = { showEmptyTrashConfirm = true },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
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
// 8. BACKUP & DIAGNOSTICS — Notifications, JSON Backup, History & Crash Logs
// ============================================================================

@Composable
private fun CompactBackupDiagnosticsCard(
    state: MyCompressUiState,
    crashLogCount: Int,
    onToggleNotifications: (Boolean) -> Unit,
    onExportSettingsBackup: () -> Unit,
    onImportSettingsBackup: () -> Unit,
    onClearHistory: () -> Unit,
    onViewCrashLogs: () -> Unit,
    onShareCrashLogsNow: () -> Unit
) {
    val settings = state.settings
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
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

    CompactSettingsCard(
        title = "Backup & Diagnostics",
        subtitle = "Settings JSON · History (${state.recentHistory.size}) · Logs ($crashLogCount)",
        icon = MyCompressIcons.Settings
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleNotifications(!settings.notificationsEnabled) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Batch notifications",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Show progress & space saved for background runs",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = settings.notificationsEnabled,
                onCheckedChange = onToggleNotifications,
                modifier = Modifier.semantics {
                    contentDescription = "Batch notifications"
                }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = onExportSettingsBackup,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier
                    .weight(1f)
            ) {
                Text("Export JSON", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = onImportSettingsBackup,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier
                    .weight(1f)
            ) {
                Text("Import JSON", style = MaterialTheme.typography.labelMedium)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Flight recorder ($crashLogCount)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (state.recentHistory.isNotEmpty()) {
                TextButton(
                    onClick = { showClearHistoryConfirm = true },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("Clear History", style = MaterialTheme.typography.labelSmall)
                }
            }
            TextButton(
                onClick = onViewCrashLogs,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text("View Logs", style = MaterialTheme.typography.labelSmall)
            }
            if (crashLogCount > 0) {
                TextButton(
                    onClick = onShareCrashLogsNow,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("Share", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

// ============================================================================
// 9. SETTINGS BOTTOM COPYRIGHT FOOTER — "© Yasin Adnan" + "Powered by: Yasin Adnan"
// ============================================================================

@Composable
private fun SettingsCopyrightFooter(
    versionName: String,
    versionCode: Int
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = "My Compressor v$versionName ($versionCode)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
        )
        Text(
            text = "© Yasin Adnan",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Powered by: Yasin Adnan",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
