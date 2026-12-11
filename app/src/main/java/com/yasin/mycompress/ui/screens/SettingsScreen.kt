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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.components.SectionHeader
import com.yasin.mycompress.ui.components.TrashBottomSheet
import com.yasin.mycompress.ui.contract.ArchiveFormat
import com.yasin.mycompress.ui.contract.MaxResolution
import com.yasin.mycompress.ui.contract.MyCompressUiState
import com.yasin.mycompress.ui.contract.OriginalsPolicy
import com.yasin.mycompress.ui.contract.QualityPreset
import com.yasin.mycompress.ui.icons.MyCompressIcons
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: MyCompressUiState,
    onNavigateBack: () -> Unit,
    onSelectDefaultPreset: (QualityPreset) -> Unit,
    onDefaultCustomQualityChange: (Int) -> Unit,
    onSelectDefaultMaxResolution: (MaxResolution) -> Unit,
    onToggleDefaultTurboMode: (Boolean) -> Unit,
    onToggleDefaultPngToWebp: (Boolean) -> Unit,
    onToggleDefaultKeepExif: (Boolean) -> Unit,
    onArchiveLevelChange: (Int) -> Unit,
    onSelectArchiveFormat: (ArchiveFormat) -> Unit,
    onSelectOriginalsPolicy: (OriginalsPolicy) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onRestoreTrashItem: (String) -> Unit
) {
    var showTrashSheet by remember { mutableStateOf(false) }
    val settings = state.settings

    if (showTrashSheet) {
        TrashBottomSheet(
            items = state.trashItems,
            onRestore = onRestoreTrashItem,
            onDismiss = { showTrashSheet = false }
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
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "image_defaults") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        SectionHeader(
                            title = "Default Photo Quality (${settings.effectiveQuality}%)",
                            subtitle = "Applied automatically whenever you pick new photos."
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
                                    selected = settings.defaultPreset == preset,
                                    onClick = { onSelectDefaultPreset(preset) },
                                    label = { Text("${preset.label} (${preset.defaultQuality}%)") }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Custom slider: ${settings.effectiveQuality}%",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = settings.effectiveQuality.toFloat(),
                            onValueChange = { onDefaultCustomQualityChange(it.roundToInt()) },
                            valueRange = 10f..100f
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        SectionHeader(
                            title = "Default Max Resolution",
                            subtitle = settings.defaultMaxResolution.description
                        )
                        Spacer(modifier = Modifier.height(8.dp))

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

                        Spacer(modifier = Modifier.height(16.dp))
                        LabeledSwitchRow(
                            title = "Default to Turbo Mode",
                            subtitle = "Use libjpeg-turbo (4–5× faster) instead of MozJPEG max-savings trellis.",
                            checked = settings.turboModeEnabled,
                            onCheckedChange = onToggleDefaultTurboMode
                        )

                        Spacer(modifier = Modifier.height(14.dp))
                        LabeledSwitchRow(
                            title = "Convert PNG → Lossless WebP",
                            subtitle = "Save 25–45% on screenshots & transparent PNGs losslessly.",
                            checked = settings.convertPngToWebp,
                            onCheckedChange = onToggleDefaultPngToWebp
                        )

                        Spacer(modifier = Modifier.height(14.dp))
                        LabeledSwitchRow(
                            title = "Keep EXIF Metadata",
                            subtitle = "Keep capture date, camera info, and GPS coordinates.",
                            checked = settings.keepExif,
                            onCheckedChange = onToggleDefaultKeepExif
                        )
                    }
                }
            }

            item(key = "archive_defaults") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        SectionHeader(
                            title = "Lossless File Archive Engine",
                            subtitle = "Zstandard (zstd) level ${settings.archiveLevel}. Level 3 (default) gives fast 150+ MB/s compression; higher levels squeeze extra bytes using more CPU."
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Slider(
                            value = settings.archiveLevel.toFloat(),
                            onValueChange = { onArchiveLevelChange(it.roundToInt()) },
                            valueRange = 1f..19f,
                            steps = 17
                        )
                        Spacer(modifier = Modifier.height(8.dp))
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
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        SectionHeader(
                            title = "Originals Safety Policy",
                            subtitle = "Originals are never touched until the compressed temp file decodes cleanly and passes checksum verification."
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        OriginalsPolicy.entries.forEach { policy ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectOriginalsPolicy(policy) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                RadioButton(
                                    selected = settings.originalsPolicy == policy,
                                    onClick = { onSelectOriginalsPolicy(policy) }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = policy.title,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = policy.explanation,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = { showTrashSheet = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(imageVector = MyCompressIcons.Trash, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Manage 7-Day Trash (${state.trashItems.size} items)")
                        }
                    }
                }
            }

            item(key = "notifications_and_privacy") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        LabeledSwitchRow(
                            title = "Batch Completion Notifications",
                            subtitle = "Show a quiet alert when a large folder finishes compressing.",
                            checked = settings.notificationsEnabled,
                            onCheckedChange = onToggleNotifications
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "My Compress v0.1 · 100% On-Device · Zero Internet Permission · Unlimited & Free Forever",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
