package com.yasin.mycompress.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.diagnostics.CrashReporter
import com.yasin.mycompress.ui.components.CompactSwitchRow
import com.yasin.mycompress.ui.components.FormatUtils
import com.yasin.mycompress.ui.components.SectionHeader
import com.yasin.mycompress.ui.components.TrashBottomSheet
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
    onNavigateBack: () -> Unit,
    onPickOutputBaseFolder: () -> Unit,
    onResetOutputBaseFolder: () -> Unit,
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
    onRestoreTrashItem: (String) -> Unit
) {
    val context = LocalContext.current
    var showTrashSheet by remember { mutableStateOf(false) }
    var showCrashLogDialog by remember { mutableStateOf(false) }
    var crashLogCount by remember { mutableIntStateOf(CrashReporter.getLogCount(context)) }
    var crashLogPreviewText by remember { mutableStateOf("") }

    val settings = state.settings

    // 60fps local slider state so DataStore disk writes only fire on release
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
            title = { Text("Diagnostic Crash Logs") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = crashLogPreviewText.ifBlank { "No crash logs recorded." },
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
            item(key = "output_category_folders") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SectionHeader(
                            title = "Category Output Folders",
                            subtitle = "${settings.outputBaseLabel}/{Photos, Videos, Archives}"
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = onPickOutputBaseFolder) {
                                Text("Choose Base Folder")
                            }
                            if (settings.outputBaseTreeUri != null) {
                                OutlinedButton(onClick = onResetOutputBaseFolder) {
                                    Text("Reset Default")
                                }
                            }
                        }
                    }
                }
            }

            item(key = "auto_compress_settings") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SectionHeader(
                            title = "Target-Folder Auto-Compress",
                            subtitle = "Compresses new files automatically into category folders"
                        )

                        FilledTonalButton(onClick = onAddWatchedFolder) {
                            Icon(MyCompressIcons.Folder, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Watched Folder")
                        }

                        state.watchedFolders.forEach { folder ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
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
                                            text = "${folder.autoCompressedCount} files · ${FormatUtils.formatBytes(folder.totalSavedBytes)} saved",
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
                            title = "Only while charging",
                            hint = "Pause background scans on battery",
                            checked = settings.autoChargingOnly,
                            onCheckedChange = onToggleAutoChargingOnly
                        )

                        CompactSwitchRow(
                            title = "Only when phone idle",
                            hint = "Run while screen is off and device resting",
                            checked = settings.autoIdleOnly,
                            onCheckedChange = onToggleAutoIdleOnly
                        )

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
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
                                            text = "HiOS tip: Phone Master → Auto-start → enable My Compress.",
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
                    }
                }
            }

            item(key = "quality_defaults") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SectionHeader(
                            title = "Default Quality (${qualitySlider.roundToInt()}%)",
                            subtitle = "Used for manual batches and auto-compress"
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

                        Spacer(modifier = Modifier.height(8.dp))
                        Slider(
                            value = qualitySlider,
                            onValueChange = { qualitySlider = it },
                            onValueChangeFinished = {
                                onDefaultCustomQualityChange(qualitySlider.roundToInt())
                            },
                            valueRange = 10f..100f
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        SectionHeader(title = "Default Max Resolution")
                        Spacer(modifier = Modifier.height(6.dp))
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

                        Spacer(modifier = Modifier.height(10.dp))
                        SectionHeader(title = "Default Video Bitrate (HW H.265)")
                        Spacer(modifier = Modifier.height(6.dp))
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

                        Spacer(modifier = Modifier.height(14.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CompactSwitchRow(
                                title = "Default Turbo Mode",
                                hint = "4–5× faster photos vs MozJPEG max savings",
                                checked = settings.turboModeEnabled,
                                onCheckedChange = onToggleDefaultTurboMode
                            )
                            CompactSwitchRow(
                                title = "PNG → Lossless WebP",
                                hint = "Shrink PNGs 25–45% losslessly",
                                checked = settings.convertPngToWebp,
                                onCheckedChange = onToggleDefaultPngToWebp
                            )
                            CompactSwitchRow(
                                title = "Keep EXIF",
                                hint = "Preserve capture date, camera & GPS",
                                checked = settings.keepExif,
                                onCheckedChange = onToggleDefaultKeepExif
                            )
                            CompactSwitchRow(
                                title = "Skip Duplicates",
                                hint = "Skip identical files automatically",
                                checked = settings.skipDuplicatesByDefault,
                                onCheckedChange = onToggleDefaultSkipDuplicates
                            )
                        }
                    }
                }
            }

            item(key = "archive_defaults") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SectionHeader(
                            title = "Archives · Zstd Level ${zstdSlider.roundToInt()}",
                            subtitle = "Level 3 = fastest balance; higher = smaller"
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
            }

            item(key = "originals_safety_policy") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SectionHeader(
                            title = "Originals Safety Policy",
                            subtitle = "Verified before replacing any original"
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        OriginalsPolicy.entries.forEach { policy ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectOriginalsPolicy(policy) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = settings.originalsPolicy == policy,
                                    onClick = { onSelectOriginalsPolicy(policy) }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = policy.title,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = policy.shortHint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        FilledTonalButton(onClick = { showTrashSheet = true }) {
                            Icon(MyCompressIcons.Trash, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open 7-Day Trash (${state.trashItems.size})")
                        }
                    }
                }
            }

            item(key = "backup_and_diagnostics") {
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
                            title = "Quiet Notifications",
                            hint = "Silent summary when batch or auto-compress finishes",
                            checked = settings.notificationsEnabled,
                            onCheckedChange = onToggleNotifications
                        )

                        SectionHeader(
                            title = "Backup & Diagnostics",
                            subtitle = "100% offline settings JSON & crash flight-recorder"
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

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Crash Logs ($crashLogCount)",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = if (crashLogCount == 0) {
                                            "No crashes recorded"
                                        } else {
                                            "Saved locally · Tap View or Share"
                                        },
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
    }
}
