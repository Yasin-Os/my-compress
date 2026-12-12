package com.yasin.mycompress.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.RadioButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yasin.mycompress.data.settings.DataStoreSettingsGateway
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.ui.components.AppCardDefaults
import com.yasin.mycompress.ui.components.AppSectionCard
import com.yasin.mycompress.ui.components.CompactSwitchRow
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.components.TrashBottomSheet
import com.yasin.mycompress.ui.contract.AccentPalette
import com.yasin.mycompress.ui.contract.AppThemeMode
import com.yasin.mycompress.ui.contract.ArchiveFormat
import com.yasin.mycompress.ui.contract.CompressSettings
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.contract.OriginalsPolicy
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.icons.MyCompressIcons
import com.yasin.mycompress.ui.theme.CustomThemeGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val DEFAULT_VIDEO_BITRATES: List<Pair<String, Int?>> = listOf(
    "Auto" to null,
    "2 Mbps" to 2_000,
    "4 Mbps" to 4_000,
    "6 Mbps" to 6_000,
    "8 Mbps" to 8_000
)

private val HUE_RAINBOW_STOPS: List<Color> = listOf(
    Color(0xFFFF0000),
    Color(0xFFFFFF00),
    Color(0xFF00FF00),
    Color(0xFF00FFFF),
    Color(0xFF0000FF),
    Color(0xFFFF00FF),
    Color(0xFFFF0000)
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: MyCompressUiState,
    bottomBarPadding: PaddingValues = PaddingValues(),
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectAccentPalette: (AccentPalette) -> Unit,
    onPreviewCustomPrimaryColor: (Int) -> Unit = {},
    onCommitCustomPrimaryColor: (Int) -> Unit = {},
    onToggleUseCustomSurfaceTint: (Boolean) -> Unit = {},
    onPreviewCustomSurfaceTintColor: (Int) -> Unit = {},
    onCommitCustomSurfaceTintColor: (Int) -> Unit = {},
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
    onDefaultCustomQualityChange: (Int) -> Unit,
    onSelectDefaultMaxResolution: (MaxResolution) -> Unit,
    onSelectDefaultVideoBitrateKbps: (Int?) -> Unit,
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
    onToggleCheckUpdates: (Boolean) -> Unit = {},
    onCheckUpdatesNow: () -> Unit = {}
) {
    val context = LocalContext.current
    val ioScope = rememberCoroutineScope()
    var showTrashSheet by remember { mutableStateOf(false) }
    var showCrashLogDialog by remember { mutableStateOf(false) }
    var crashLogCount by remember { mutableIntStateOf(0) }
    var crashLogPreviewText by remember { mutableStateOf("") }

    // Off-main-thread crash log count probe (never blocks Settings tab transition)
    LaunchedEffect(context) {
        crashLogCount = withContext(Dispatchers.IO) {
            CrashReporter.getLogCount(context)
        }
    }

    val settings = state.settings

    var qualitySlider by remember(settings.effectiveQuality) {
        mutableFloatStateOf(settings.effectiveQuality.toFloat())
    }
    var zstdSlider by remember(settings.archiveLevel) {
        mutableFloatStateOf(settings.archiveLevel.toFloat())
    }
    LaunchedEffect(settings.effectiveQuality) {
        qualitySlider = settings.effectiveQuality.toFloat()
    }
    LaunchedEffect(settings.archiveLevel) {
        zstdSlider = settings.archiveLevel.toFloat()
    }

    if (showTrashSheet) {
        TrashBottomSheet(
            items = state.trashItems,
            onRestore = onRestoreTrashItem,
            onDismiss = { showTrashSheet = false }
        )
    }

    if (showCrashLogDialog) {
        AlertDialog(
            onDismissRequest = { showCrashLogDialog = false },
            title = { Text("Crash Logs") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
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
                vertical = AppCardDefaults.ScreenVerticalPadding
            ),
            verticalArrangement = Arrangement.spacedBy(AppCardDefaults.CardSpacing)
        ) {
            // 1. APPEARANCE (Distinct Card #1 — Theme Mode + Full Custom Color Builder)
            item(key = "sec_appearance", contentType = "settings_appearance_card") {
                AppearanceThemeBuilderCard(
                    settings = settings,
                    onSelectThemeMode = onSelectThemeMode,
                    onSelectAccentPalette = onSelectAccentPalette,
                    onPreviewCustomPrimaryColor = onPreviewCustomPrimaryColor,
                    onCommitCustomPrimaryColor = onCommitCustomPrimaryColor,
                    onToggleUseCustomSurfaceTint = onToggleUseCustomSurfaceTint,
                    onPreviewCustomSurfaceTintColor = onPreviewCustomSurfaceTintColor,
                    onCommitCustomSurfaceTintColor = onCommitCustomSurfaceTintColor
                )
            }

            // 2. PHOTOS (Distinct Card #2)
            item(key = "sec_photos", contentType = "settings_photos_card") {
                AppSectionCard(
                    title = "Photos",
                    subtitle = "Default quality, max resolution & metadata",
                    icon = MyCompressIcons.Photo
                ) {
                    Text(
                        text = "Quality · ${qualitySlider.roundToInt()}%",
                        style = MaterialTheme.typography.labelLarge
                    )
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
                                selected = settings.defaultPreset == preset,
                                onClick = {
                                    qualitySlider = preset.defaultQuality.toFloat()
                                    onSelectDefaultPreset(preset)
                                },
                                label = { Text("${preset.label} ${preset.defaultQuality}%") }
                            )
                        }
                    }
                    Slider(
                        value = qualitySlider,
                        onValueChange = { qualitySlider = it },
                        onValueChangeFinished = {
                            onDefaultCustomQualityChange(qualitySlider.roundToInt())
                        },
                        valueRange = 10f..100f
                    )

                    Text(
                        text = "Max resolution",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MaxResolution.entries.forEach { res ->
                            FilterChip(
                                selected = settings.defaultMaxResolution == res,
                                onClick = { onSelectDefaultMaxResolution(res) },
                                label = { Text(res.label) }
                            )
                        }
                    }

                    CompactSwitchRow(
                        title = "Turbo mode",
                        hint = "4–5× faster vs MozJPEG max savings",
                        checked = settings.turboModeEnabled,
                        onCheckedChange = onToggleDefaultTurboMode
                    )
                    CompactSwitchRow(
                        title = "PNG → WebP",
                        hint = "Lossless smaller PNGs",
                        checked = settings.convertPngToWebp,
                        onCheckedChange = onToggleDefaultPngToWebp
                    )
                    CompactSwitchRow(
                        title = "Keep EXIF",
                        hint = "Date, camera & GPS",
                        checked = settings.keepExif,
                        onCheckedChange = onToggleDefaultKeepExif
                    )
                }
            }

            // 3. VIDEOS (Distinct Card #3)
            item(key = "sec_videos", contentType = "settings_videos_card") {
                AppSectionCard(
                    title = "Videos",
                    subtitle = "Hardware H.265/H.264 bitrate & scaling",
                    icon = MyCompressIcons.Video
                ) {
                    Text(
                        text = "H.265 bitrate (Auto caps at source)",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DEFAULT_VIDEO_BITRATES.forEach { (label, kbps) ->
                            FilterChip(
                                selected = settings.customVideoBitrateKbps == kbps,
                                onClick = { onSelectDefaultVideoBitrateKbps(kbps) },
                                label = { Text(label) }
                            )
                        }
                    }
                    Text(
                        text = "Downscaling follows Max resolution (${settings.defaultMaxResolution.label}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 4. ARCHIVES (Distinct Card #4)
            item(key = "sec_archives", contentType = "settings_archives_card") {
                AppSectionCard(
                    title = "Archives",
                    subtitle = "Lossless Zstandard level & output container",
                    icon = MyCompressIcons.ArchiveFile
                ) {
                    Text(
                        text = "Zstd level ${zstdSlider.roundToInt()}",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Slider(
                        value = zstdSlider,
                        onValueChange = { zstdSlider = it },
                        onValueChangeFinished = {
                            onArchiveLevelChange(zstdSlider.roundToInt())
                        },
                        valueRange = 1f..19f,
                        steps = 17
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ArchiveFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = settings.archiveFormat == fmt,
                                onClick = { onSelectArchiveFormat(fmt) },
                                label = { Text(fmt.label) }
                            )
                        }
                    }
                }
            }

            // 5. AUTO-COMPRESS (Distinct Card #5)
            item(key = "sec_autocompress", contentType = "settings_autocompress_card") {
                AppSectionCard(
                    title = "Auto-Compress",
                    subtitle = "Background folder watcher for new files",
                    icon = MyCompressIcons.Folder
                ) {
                    FilledTonalButton(
                        onClick = onAddWatchedFolder,
                        shape = AppCardDefaults.InnerShape
                    ) {
                        Icon(MyCompressIcons.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Watched Folder")
                    }

                    state.watchedFolders.forEach { folder ->
                        Surface(
                            shape = AppCardDefaults.InnerShape,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = folder.displayName,
                                        style = MaterialTheme.typography.titleSmall,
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
                                    Text("Remove")
                                }
                            }
                        }
                    }

                    CompactSwitchRow(
                        title = "Charging only",
                        hint = "Pause while on battery",
                        checked = settings.autoChargingOnly,
                        onCheckedChange = onToggleAutoChargingOnly
                    )
                    CompactSwitchRow(
                        title = "Idle only",
                        hint = "Run when screen is off",
                        checked = settings.autoIdleOnly,
                        onCheckedChange = onToggleAutoIdleOnly
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (state.isBatteryOptimizationIgnored) {
                                    "Background battery: Unrestricted"
                                } else {
                                    "Background battery: Restricted"
                                },
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "HiOS: Phone Master → Auto-start → enable",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!state.isBatteryOptimizationIgnored) {
                            Spacer(modifier = Modifier.width(8.dp))
                            FilledTonalButton(onClick = onRequestBatteryOptimizationExemption) {
                                Text("Allow")
                            }
                        }
                    }
                }
            }

            // 6. SAFETY & TRASH (Distinct Card #6)
            item(key = "sec_safety_trash", contentType = "settings_safety_card") {
                AppSectionCard(
                    title = "Safety & Trash",
                    subtitle = "Compressed/ destination & 7-day original recovery",
                    icon = MyCompressIcons.ShieldCheck
                ) {
                    Text(
                        text = "Destination folder (auto-created)",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "${settings.outputBaseLabel}/{Photos, Videos, Archives}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = onPickOutputBaseFolder) {
                            Text("Change")
                        }
                        OutlinedButton(onClick = onOpenCompressedFolder) {
                            Text("Open Folder")
                        }
                        if (settings.outputBaseTreeUri != null) {
                            TextButton(onClick = onResetOutputBaseFolder) {
                                Text("Reset")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Originals policy",
                        style = MaterialTheme.typography.labelLarge
                    )
                    OriginalsPolicy.entries.forEach { policy ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectOriginalsPolicy(policy) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.originalsPolicy == policy,
                                onClick = { onSelectOriginalsPolicy(policy) }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column {
                                Text(policy.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    policy.shortHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    CompactSwitchRow(
                        title = "Skip duplicates",
                        hint = "Ignore identical files",
                        checked = settings.skipDuplicatesByDefault,
                        onCheckedChange = onToggleDefaultSkipDuplicates
                    )

                    OutlinedButton(
                        onClick = { showTrashSheet = true },
                        shape = AppCardDefaults.InnerShape
                    ) {
                        Icon(MyCompressIcons.Trash, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("7-Day Trash (${state.trashItems.size})")
                    }
                }
            }

            // 7. BACKUP & DIAGNOSTICS (Distinct Card #7)
            item(key = "sec_backup_diagnostics", contentType = "settings_diagnostics_card") {
                AppSectionCard(
                    title = "Backup & Diagnostics",
                    subtitle = "In-app updater, JSON backup & flight recorder",
                    icon = MyCompressIcons.Settings
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "My Compressor v${state.update.installedVersionName} (${state.update.installedVersionCode})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            val avail = state.update.availableUpdate
                            val subtitle = when {
                                !settings.checkUpdatesEnabled -> "Offline · zero network calls"
                                avail != null && avail.versionCode > state.update.installedVersionCode ->
                                    "v${avail.versionName} ready on Home"
                                else -> "GitHub release channel"
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = onCheckUpdatesNow,
                            enabled = settings.checkUpdatesEnabled && !state.update.isChecking
                        ) {
                            if (state.update.isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Checking")
                            } else {
                                Text("Check now")
                            }
                        }
                    }

                    CompactSwitchRow(
                        title = "Check for updates",
                        hint = "Auto-check every 6h",
                        checked = settings.checkUpdatesEnabled,
                        onCheckedChange = onToggleCheckUpdates
                    )

                    CompactSwitchRow(
                        title = "Notifications",
                        hint = "Silent completion summary",
                        checked = settings.notificationsEnabled,
                        onCheckedChange = onToggleNotifications
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = onExportSettingsBackup,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Export Settings")
                        }
                        OutlinedButton(
                            onClick = onImportSettingsBackup,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Import Settings")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Crash Logs ($crashLogCount)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (crashLogCount == 0) "No crashes" else "Saved on device",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = {
                                ioScope.launch {
                                    val (cnt, combined) = withContext(Dispatchers.IO) {
                                        CrashReporter.getLogCount(context) to
                                            CrashReporter.readCombinedLogs(context)
                                    }
                                    crashLogCount = cnt
                                    crashLogPreviewText = combined
                                    showCrashLogDialog = true
                                }
                            }
                        ) {
                            Text("View")
                        }
                        if (crashLogCount > 0) {
                            FilledTonalButton(
                                onClick = {
                                    ioScope.launch {
                                        val logs = withContext(Dispatchers.IO) {
                                            CrashReporter.readCombinedLogs(context)
                                        }
                                        if (logs.isNotBlank()) onShareCrashLogs(logs)
                                    }
                                }
                            ) {
                                Text("Share")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceThemeBuilderCard(
    settings: CompressSettings,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectAccentPalette: (AccentPalette) -> Unit,
    onPreviewCustomPrimaryColor: (Int) -> Unit,
    onCommitCustomPrimaryColor: (Int) -> Unit,
    onToggleUseCustomSurfaceTint: (Boolean) -> Unit,
    onPreviewCustomSurfaceTintColor: (Int) -> Unit,
    onCommitCustomSurfaceTintColor: (Int) -> Unit
) {
    val activeAccentArgb = when (settings.accentPalette) {
        AccentPalette.CUSTOM -> settings.customPrimaryArgb
        else -> settings.accentPalette.swatchHex.toInt()
    }

    val initialHsv = remember(activeAccentArgb) { CustomThemeGenerator.argbToHsv(activeAccentArgb) }
    var hue by remember { mutableFloatStateOf(initialHsv.hue) }
    var sat by remember { mutableFloatStateOf(initialHsv.saturation) }
    var bri by remember { mutableFloatStateOf(initialHsv.value) }
    var hexInput by remember { mutableStateOf(DataStoreSettingsGateway.formatHexRgb(activeAccentArgb)) }

    // Sync sliders & hex text when user taps a starter preset or imports a backup,
    // without clobbering hue when user drags saturation or brightness to 0.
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

    val initialSurfaceHsv = remember(settings.customSurfaceTintArgb) {
        CustomThemeGenerator.argbToHsv(settings.customSurfaceTintArgb)
    }
    var surfHue by remember { mutableFloatStateOf(initialSurfaceHsv.hue) }
    var surfSat by remember { mutableFloatStateOf(initialSurfaceHsv.saturation.coerceIn(0f, 0.50f)) }
    var surfHexInput by remember {
        mutableStateOf(DataStoreSettingsGateway.formatHexRgb(settings.customSurfaceTintArgb))
    }

    LaunchedEffect(settings.customSurfaceTintArgb) {
        val currentSurfArgb = CustomThemeGenerator.hsvToArgb(surfHue, surfSat, 0.96f)
        if ((currentSurfArgb and 0x00FFFFFF) != (settings.customSurfaceTintArgb and 0x00FFFFFF)) {
            val synced = CustomThemeGenerator.argbToHsv(settings.customSurfaceTintArgb)
            surfHue = synced.hue
            surfSat = synced.saturation.coerceIn(0f, 0.50f)
            surfHexInput = DataStoreSettingsGateway.formatHexRgb(settings.customSurfaceTintArgb)
        }
    }

    AppSectionCard(
        title = "Appearance",
        subtitle = "Theme mode & custom color builder",
        icon = MyCompressIcons.Palette
    ) {
        Text(
            text = "Theme mode",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppThemeMode.entries.forEach { mode ->
                FilterChip(
                    selected = settings.themeMode == mode,
                    onClick = { onSelectThemeMode(mode) },
                    label = { Text(mode.label) }
                )
            }
        }

        Text(
            text = "Starter presets (1-tap starting points)",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AccentPalette.entries.forEach { palette ->
                val isSelected = settings.accentPalette == palette
                val swatchColor = if (palette == AccentPalette.CUSTOM) {
                    Color(DataStoreSettingsGateway.forceOpaqueArgb(settings.customPrimaryArgb))
                } else {
                    Color(palette.swatchHex)
                }
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectAccentPalette(palette) },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .border(
                                    width = if (isSelected) 1.5.dp else 0.75.dp,
                                    color = MaterialTheme.colorScheme.outline,
                                    shape = CircleShape
                                )
                        )
                    },
                    label = { Text(palette.label) }
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        // Custom Accent Color Builder (HSV Sliders + Hex Input + Live Contrast Preview)
        Text(
            text = "Create your own accent color",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )

        val livePickedColor = Color(CustomThemeGenerator.hsvToArgb(hue, sat, bri))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(livePickedColor)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline,
                        shape = RoundedCornerShape(12.dp)
                    )
            )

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
                    val cleanLen = filtered.removePrefix("#").length
                    if (cleanLen == 6) {
                        DataStoreSettingsGateway.parseHexRgbOrNull(filtered)?.let { parsedArgb ->
                            val parsedHsv = CustomThemeGenerator.argbToHsv(parsedArgb)
                            hue = parsedHsv.hue
                            sat = parsedHsv.saturation
                            bri = parsedHsv.value
                            onCommitCustomPrimaryColor(parsedArgb)
                        }
                    }
                },
                label = { Text("Hex (#RRGGBB)") },
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                ),
                modifier = Modifier.weight(1f)
            )

            // Live readability preview pills demonstrating auto-derived onPrimary & onPrimaryContainer
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.End
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = "Button",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "Tonal",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }
        }

        // Hue Slider (0..360°)
        GradientLabeledSlider(
            label = "Hue",
            valueLabel = "${hue.roundToInt()}°",
            value = hue,
            valueRange = 0f..360f,
            gradientColors = HUE_RAINBOW_STOPS,
            onValueChange = { nextHue ->
                hue = nextHue
                val argb = CustomThemeGenerator.hsvToArgb(hue, sat, bri)
                hexInput = DataStoreSettingsGateway.formatHexRgb(argb)
                onPreviewCustomPrimaryColor(argb)
            },
            onValueChangeFinished = {
                onCommitCustomPrimaryColor(CustomThemeGenerator.hsvToArgb(hue, sat, bri))
            }
        )

        // Saturation Slider (0..100%)
        val satStart = remember(hue, bri) { Color(CustomThemeGenerator.hsvToArgb(hue, 0f, bri)) }
        val satEnd = remember(hue, bri) { Color(CustomThemeGenerator.hsvToArgb(hue, 1f, bri)) }
        GradientLabeledSlider(
            label = "Saturation",
            valueLabel = "${(sat * 100f).roundToInt()}%",
            value = sat,
            valueRange = 0f..1f,
            gradientColors = listOf(satStart, satEnd),
            onValueChange = { nextSat ->
                sat = nextSat
                val argb = CustomThemeGenerator.hsvToArgb(hue, sat, bri)
                hexInput = DataStoreSettingsGateway.formatHexRgb(argb)
                onPreviewCustomPrimaryColor(argb)
            },
            onValueChangeFinished = {
                onCommitCustomPrimaryColor(CustomThemeGenerator.hsvToArgb(hue, sat, bri))
            }
        )

        // Brightness / Value Slider (0..100%)
        val briEnd = remember(hue, sat) { Color(CustomThemeGenerator.hsvToArgb(hue, sat, 1f)) }
        GradientLabeledSlider(
            label = "Brightness",
            valueLabel = "${(bri * 100f).roundToInt()}%",
            value = bri,
            valueRange = 0f..1f,
            gradientColors = listOf(Color(0xFF0A0A0A), briEnd),
            onValueChange = { nextBri ->
                bri = nextBri
                val argb = CustomThemeGenerator.hsvToArgb(hue, sat, bri)
                hexInput = DataStoreSettingsGateway.formatHexRgb(argb)
                onPreviewCustomPrimaryColor(argb)
            },
            onValueChangeFinished = {
                onCommitCustomPrimaryColor(CustomThemeGenerator.hsvToArgb(hue, sat, bri))
            }
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        // Optional Custom Background & Card Surface Tint
        CompactSwitchRow(
            title = "Custom background & surface tint",
            hint = "Tint page & cards independently in Light & Dark modes",
            checked = settings.useCustomSurfaceTint,
            onCheckedChange = onToggleUseCustomSurfaceTint
        )

        if (settings.useCustomSurfaceTint) {
            val liveSurfColor = Color(CustomThemeGenerator.hsvToArgb(surfHue, surfSat, 0.94f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(liveSurfColor)
                        )
                    }
                }
                OutlinedTextField(
                    value = surfHexInput,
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
                        surfHexInput = filtered
                        if (filtered.removePrefix("#").length == 6) {
                            DataStoreSettingsGateway.parseHexRgbOrNull(filtered)?.let { parsed ->
                                val parsedHsv = CustomThemeGenerator.argbToHsv(parsed)
                                surfHue = parsedHsv.hue
                                surfSat = parsedHsv.saturation.coerceIn(0f, 0.50f)
                                onCommitCustomSurfaceTintColor(parsed)
                            }
                        }
                    },
                    label = { Text("Surface Tint Hex") },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    ),
                    modifier = Modifier.weight(1f)
                )
            }

            GradientLabeledSlider(
                label = "Surface Hue",
                valueLabel = "${surfHue.roundToInt()}°",
                value = surfHue,
                valueRange = 0f..360f,
                gradientColors = HUE_RAINBOW_STOPS,
                onValueChange = { nextH ->
                    surfHue = nextH
                    val argb = CustomThemeGenerator.hsvToArgb(surfHue, surfSat, 0.94f)
                    surfHexInput = DataStoreSettingsGateway.formatHexRgb(argb)
                    onPreviewCustomSurfaceTintColor(argb)
                },
                onValueChangeFinished = {
                    onCommitCustomSurfaceTintColor(CustomThemeGenerator.hsvToArgb(surfHue, surfSat, 0.94f))
                }
            )

            val tintStart = remember { Color(0xFFF4F4F4) }
            val tintEnd = remember(surfHue) { Color(CustomThemeGenerator.hsvToArgb(surfHue, 0.50f, 0.92f)) }
            GradientLabeledSlider(
                label = "Tint Strength",
                valueLabel = "${(surfSat * 200f).roundToInt()}%",
                value = surfSat,
                valueRange = 0f..0.50f,
                gradientColors = listOf(tintStart, tintEnd),
                onValueChange = { nextS ->
                    surfSat = nextS
                    val argb = CustomThemeGenerator.hsvToArgb(surfHue, surfSat, 0.94f)
                    surfHexInput = DataStoreSettingsGateway.formatHexRgb(argb)
                    onPreviewCustomSurfaceTintColor(argb)
                },
                onValueChangeFinished = {
                    onCommitCustomSurfaceTintColor(CustomThemeGenerator.hsvToArgb(surfHue, surfSat, 0.94f))
                }
            )
        }
    }
}

@Composable
private fun GradientLabeledSlider(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    gradientColors: List<Color>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient(gradientColors))
                .border(
                    width = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(50)
                )
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange
        )
    }
}
