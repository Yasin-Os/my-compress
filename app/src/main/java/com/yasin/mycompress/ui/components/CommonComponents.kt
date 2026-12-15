package com.yasin.mycompress.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.contract.CompressFileItem
import com.yasin.mycompress.ui.contract.FileJobStatus
import com.yasin.mycompress.ui.contract.HistoryLogItem
import com.yasin.mycompress.ui.contract.MediaKind
import com.yasin.mycompress.ui.contract.TrashItem
import com.yasin.mycompress.ui.icons.MyCompressIcons
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Debounced copy of a slider value for estimate math (P1-68): labels follow
 * the thumb instantly, but the estimate only recomputes once the value has
 * settled for [delayMillis], not on every drag step.
 */
@Composable
fun rememberDebouncedInt(value: Int, delayMillis: Long = 120L): Int {
    var debounced by remember { mutableIntStateOf(value) }
    LaunchedEffect(value) {
        if (value != debounced) {
            kotlinx.coroutines.delay(delayMillis)
            debounced = value
        }
    }
    return debounced
}

object AppCardDefaults {
    val CornerRadius: Dp = 20.dp
    val Shape: Shape = RoundedCornerShape(CornerRadius)
    val TopCapShape: Shape = RoundedCornerShape(topStart = CornerRadius, topEnd = CornerRadius)
    val BottomCapShape: Shape = RoundedCornerShape(bottomStart = CornerRadius, bottomEnd = CornerRadius)
    val InnerShape: Shape = RoundedCornerShape(14.dp)
    val CardSpacing: Dp = 14.dp
    val ScreenHorizontalPadding: Dp = 16.dp
    val ScreenVerticalPadding: Dp = 12.dp
    val CardContentPadding: Dp = 16.dp
    val ShadowElevation: Dp = 10.dp
}

object FormatUtils {
    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe < 1024L) return "$safe B"
        val kb = safe / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatCompactMb(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        val mb = safe / (1024.0 * 1024.0)
        return when {
            mb >= 1024.0 -> String.format(Locale.US, "%.2f GB", mb / 1024.0)
            mb >= 10.0 -> String.format(Locale.US, "%.0f MB", mb)
            mb >= 0.1 -> String.format(Locale.US, "%.1f MB", mb)
            safe >= 1024L -> String.format(Locale.US, "%.0f KB", safe / 1024.0)
            else -> "0 MB"
        }
    }
}

/** Confirmation gate for destructive actions (P1-71): nothing is deleted on one tap. */
@Composable
fun ConfirmDestructiveDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Unified distinct section card used across Home, Activity, Compress, and Settings
 * with consistent 20.dp corner radius, 1.dp crisp outline border, and lightweight elevation.
 */
@Composable
fun AppSectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailingHeader: (@Composable () -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f),
    borderColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
    shadowElevation: Dp = AppCardDefaults.ShadowElevation,
    verticalSpacing: Dp = 10.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppCardDefaults.Shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = shadowElevation
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppCardDefaults.CardContentPadding),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing)
        ) {
            if (title != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (icon != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (trailingHeader != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        trailingHeader()
                    }
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                )
            }
            content()
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CompactSwitchRow(
    title: String,
    hint: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
fun CompactSegmentedRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(11.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 0.52f else 0.30f)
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
                        if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                    } else {
                        Color.Transparent
                    },
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .then(
                            if (enabled) {
                                Modifier.clickable { onSelect(idx) }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.55f)
                        },
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun FileJobRow(
    item: CompressFileItem,
    onOpenOutput: ((String, String) -> Unit)? = null,
    onShareOutput: ((String, String) -> Unit)? = null,
    modifier: Modifier = Modifier,
    showProgress: Boolean = true
) {
    val icon = when (item.kind) {
        MediaKind.IMAGE -> MyCompressIcons.Photo
        MediaKind.VIDEO -> MyCompressIcons.Video
        MediaKind.ARCHIVE_CANDIDATE, MediaKind.ALREADY_COMPRESSED -> MyCompressIcons.ArchiveFile
    }

    val isRunning = item.status == FileJobStatus.RUNNING
    val targetFraction = when (item.status) {
        FileJobStatus.RUNNING -> (item.effectiveProgressPercent / 100f).coerceIn(0.01f, 0.99f)
        // Output was committed even when the original delete failed (P1-25).
        FileJobStatus.DONE, FileJobStatus.DONE_ORIGINAL_KEPT -> 1f
        else -> 0f
    }
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "fileItemPct"
    )
    val animatedPercent = (animatedFraction * 100f).roundToInt().coerceIn(
        if (isRunning) 1 else 0,
        if (isRunning) 99 else 100
    )

    val originalFormatted = remember(item.originalSizeBytes) {
        FormatUtils.formatBytes(item.originalSizeBytes)
    }
    val compressedFormatted = remember(item.compressedSizeBytes) {
        item.compressedSizeBytes?.let { FormatUtils.formatBytes(it) }
    }
    val savedFormatted = remember(item.savedBytes, item.originalSizeBytes) {
        if (item.savedBytes > 0L && item.originalSizeBytes > 0L) {
            val pct = (item.savedBytes * 100L / item.originalSizeBytes).coerceIn(0L, 99L)
            "−${FormatUtils.formatBytes(item.savedBytes)} ($pct%)"
        } else {
            null
        }
    }

    val borderColor = if (isRunning) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.62f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppCardDefaults.Shape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(if (isRunning) 1.5.dp else 1.dp, borderColor),
        shadowElevation = AppCardDefaults.ShadowElevation
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = when (item.kind) {
                        MediaKind.IMAGE -> MaterialTheme.colorScheme.primaryContainer
                        MediaKind.VIDEO -> MaterialTheme.colorScheme.tertiaryContainer
                        else -> MaterialTheme.colorScheme.secondaryContainer
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = when (item.kind) {
                            MediaKind.IMAGE -> MaterialTheme.colorScheme.onPrimaryContainer
                            MediaKind.VIDEO -> MaterialTheme.colorScheme.onTertiaryContainer
                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(9.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val sizeLine = if (compressedFormatted != null) {
                        "$originalFormatted → $compressedFormatted"
                    } else {
                        originalFormatted
                    }
                    Text(
                        text = sizeLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!item.statusNote.isNullOrBlank()) {
                        Text(
                            text = item.statusNote,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = when (item.status) {
                                FileJobStatus.FAILED,
                                FileJobStatus.DONE_ORIGINAL_KEPT -> MaterialTheme.colorScheme.error
                                FileJobStatus.RUNNING -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                if ((item.status == FileJobStatus.DONE ||
                        item.status == FileJobStatus.DONE_ORIGINAL_KEPT) &&
                    !item.outputUriString.isNullOrBlank()
                ) {
                    val outUri = item.outputUriString
                    if (onOpenOutput != null) {
                        IconButton(
                            onClick = { onOpenOutput(outUri, item.mimeType) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = MyCompressIcons.OpenFile,
                                contentDescription = "Open compressed file",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (onShareOutput != null) {
                        IconButton(
                            onClick = { onShareOutput(outUri, item.mimeType) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = MyCompressIcons.Share,
                                contentDescription = "Share compressed file",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                if (isRunning && showProgress) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Column(
                            horizontalAlignment = Alignment.End,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "$animatedPercent%",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Compressing",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                } else {
                    Column(horizontalAlignment = Alignment.End) {
                        StatusPill(status = item.status)
                        if (savedFormatted != null) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = savedFormatted,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            if (isRunning && showProgress) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { animatedFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                )
            }
        }
    }
}

@Composable
fun HistoryLogRow(
    item: HistoryLogItem,
    onOpenOutput: (String, String) -> Unit,
    onShareOutput: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val icon = when (item.mediaKind) {
        MediaKind.IMAGE -> MyCompressIcons.Photo
        MediaKind.VIDEO -> MyCompressIcons.Video
        else -> MyCompressIcons.ArchiveFile
    }
    val sizeSummary = remember(item.originalBytes, item.compressedBytes, item.savedBytes) {
        val orig = FormatUtils.formatBytes(item.originalBytes)
        val comp = FormatUtils.formatBytes(item.compressedBytes)
        val saved = FormatUtils.formatBytes(item.savedBytes)
        "$orig → $comp (−$saved)"
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppCardDefaults.Shape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        shadowElevation = AppCardDefaults.ShadowElevation
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$sizeSummary · ${item.engineUsed}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (item.outputUriString.isNotBlank()) {
                IconButton(
                    onClick = { onOpenOutput(item.outputUriString, item.mimeType) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = MyCompressIcons.OpenFile,
                        contentDescription = "Open",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { onShareOutput(item.outputUriString, item.mimeType) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = MyCompressIcons.Share,
                        contentDescription = "Share",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun TrashItemCardRow(
    item: TrashItem,
    onRestore: (String) -> Unit,
    modifier: Modifier = Modifier,
    onDelete: ((String) -> Unit)? = null
) {
    val sizeText = remember(item.originalSizeBytes, item.daysRemaining) {
        "${FormatUtils.formatBytes(item.originalSizeBytes)} · ${item.daysRemaining}d left"
    }
    var showDeleteConfirm by remember(item.id) { mutableStateOf(false) }
    if (showDeleteConfirm && onDelete != null) {
        ConfirmDestructiveDialog(
            title = "Delete permanently?",
            text = "\"${item.originalName}\" will be removed from Trash and cannot be restored.",
            confirmLabel = "Delete",
            onConfirm = {
                showDeleteConfirm = false
                onDelete(item.id)
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
    Surface(
        shape = AppCardDefaults.Shape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        shadowElevation = AppCardDefaults.ShadowElevation,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = MyCompressIcons.Trash,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.originalName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = sizeText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            FilledTonalButton(
                onClick = { onRestore(item.id) },
                contentPadding = ButtonDefaults.TextButtonContentPadding
            ) {
                Text("Restore")
            }
            if (onDelete != null) {
                Spacer(modifier = Modifier.width(6.dp))
                TextButton(onClick = { showDeleteConfirm = true }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun StatusPill(status: FileJobStatus) {
    val (bg, fg) = when (status) {
        FileJobStatus.DONE -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        FileJobStatus.DONE_ORIGINAL_KEPT -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        FileJobStatus.RUNNING -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        FileJobStatus.FAILED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        FileJobStatus.SKIPPED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        FileJobStatus.QUEUED -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = bg
    ) {
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashBottomSheet(
    items: List<TrashItem>,
    onRestore: (String) -> Unit,
    onEmptyAll: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var showEmptyConfirm by remember { mutableStateOf(false) }
    if (showEmptyConfirm && onEmptyAll != null) {
        ConfirmDestructiveDialog(
            title = "Empty Trash?",
            text = "All ${items.size} original(s) in Trash will be permanently deleted and cannot be restored.",
            confirmLabel = "Empty Trash",
            onConfirm = {
                showEmptyConfirm = false
                onEmptyAll()
            },
            onDismiss = { showEmptyConfirm = false }
        )
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "7-Day Safety Trash",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Originals auto-clean after 7 days. Restore anytime.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (items.isNotEmpty() && onEmptyAll != null) {
                    TextButton(onClick = { showEmptyConfirm = true }) {
                        Text("Empty All", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))

            if (items.isEmpty()) {
                Surface(
                    shape = AppCardDefaults.InnerShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Trash is empty.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(
                        items = items,
                        key = { it.id },
                        contentType = { "trash_sheet_item" }
                    ) { item ->
                        TrashItemCardRow(
                            item = item,
                            onRestore = onRestore
                        )
                    }
                }
            }
        }
    }
}
