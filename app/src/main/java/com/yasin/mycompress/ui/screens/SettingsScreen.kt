package com.yasin.mycompress.ui.screens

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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.ui.components.CompactSwitchRow
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.components.TrashBottomSheet
import com.yasin.mycompress.ui.contract.AccentPalette
import com.yasin.mycompress.ui.contract.AppThemeMode
import com.yasin.mycompress.ui.contract.ArchiveFormat
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.contract.OriginalsPolicy
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.icons.MyCompressIcons
import kotlin.math.roundToInt

private val DEFAULT_VIDEO_BITRATES: List<Pair<String, Int?>> = listOf(
    "Auto" to null,
    "2 Mbps" to 2_000,
    "4 Mbps" to 4_000,
    "6 Mbps" to 6_000,
    "8 Mbps" to 8_000
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: MyCompressUiState,
    bottomBarPadding: PaddingValues = PaddingValues(),
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectAccentPalette: (AccentPalette) -> Unit,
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
    var showTrashSheet by remember { mutableStateOf(false) }
    var showCrashLogDialog by remember { mutableStateOf(false) }
    var crashLogCount by remember { mutableIntStateOf(CrashReporter.getLogCount(context)) }
    var crashLogPreviewText by remember { mutableStateOf("") }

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
                                CrashReporter.clearLogs(context)
                                crashLogCount = 0
                                crashLogPreviewText = ""
                                showCrashLogDialog = false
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
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. APPEARANCE
            item(key = "sec_appearance") {
                SettingsSectionCard(title = "Appearance") {
                    Text(
                        text = "Theme",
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

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Accent color",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AccentPalette.entries.forEach { palette ->
                            val isSelected = settings.accentPalette == palette
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectAccentPalette(palette) },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(Color(palette.swatchHex))
                                            .border(
                                                width = if (isSelected) 1.5.dp else 0.5.dp,
                                                color = MaterialTheme.colorScheme.outline,
                                                shape = CircleShape
                                            )
                                    )
                                },
                                label = { Text(palette.label) }
                            )
                        }
                    }
                }
            }

            // 2. PHOTOS
            item(key = "sec_photos") {
                SettingsSectionCard(title = "Photos") {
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

            // 3. VIDEOS
            item(key = "sec_videos") {
                SettingsSectionCard(title = "Videos") {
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

            // 4. ARCHIVES
            item(key = "sec_archives") {
                SettingsSectionCard(title = "Archives") {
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

            // 5. AUTO-COMPRESS
            item(key = "sec_autocompress") {
                SettingsSectionCard(title = "Auto-Compress") {
                    FilledTonalButton(onClick = onAddWatchedFolder) {
                        Icon(MyCompressIcons.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Watched Folder")
                    }

                    state.watchedFolders.forEach { folder ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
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

            // 6. SAFETY & TRASH (includes self-created Compressed/ destination folder)
            item(key = "sec_safety_trash") {
                SettingsSectionCard(title = "Safety & Trash") {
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

                    OutlinedButton(onClick = { showTrashSheet = true }) {
                        Icon(MyCompressIcons.Trash, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("7-Day Trash (${state.trashItems.size})")
                    }
                }
            }

            // 7. BACKUP & DIAGNOSTICS
            item(key = "sec_backup_diagnostics") {
                SettingsSectionCard(title = "Backup & Diagnostics") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Version ${state.update.installedVersionName} (${state.update.installedVersionCode})",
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
                                crashLogCount = CrashReporter.getLogCount(context)
                                crashLogPreviewText = CrashReporter.readCombinedLogs(context)
                                showCrashLogDialog = true
                            }
                        ) {
                            Text("View")
                        }
                        if (crashLogCount > 0) {
                            FilledTonalButton(
                                onClick = {
                                    val logs = CrashReporter.readCombinedLogs(context)
                                    if (logs.isNotBlank()) onShareCrashLogs(logs)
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

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content
            )
        }
    }
}
