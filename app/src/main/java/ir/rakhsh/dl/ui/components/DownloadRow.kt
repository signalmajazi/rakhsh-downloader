package ir.rakhsh.dl.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.rakhsh.dl.R
import ir.rakhsh.dl.data.model.DownloadItem
import ir.rakhsh.dl.data.model.DownloadStatus
import ir.rakhsh.dl.engine.ErrorCodes
import ir.rakhsh.dl.util.formatBytes
import ir.rakhsh.dl.util.formatEta
import ir.rakhsh.dl.util.formatShortDateTime
import ir.rakhsh.dl.util.formatSpeed
import ir.rakhsh.dl.util.ltr
import ir.rakhsh.dl.util.resourceFormat

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadRow(
    item: DownloadItem,
    onOpen: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onRetryOriginal: () -> Unit = {},
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onRedownload: () -> Unit = {},
    onOpenFile: () -> Unit = {},
    onShowInFolder: () -> Unit = {},
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    selected: Boolean = false,
    selecting: Boolean = false,
    onLongPress: () -> Unit = {},
    onTogglePin: () -> Unit = {},
    onShare: () -> Unit = {},
    onExtract: () -> Unit = {},
    onRename: () -> Unit = {},
    onToggleLock: () -> Unit = {},
) {
    var menuOpen by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val vertical = if (compact) 8.dp else 12.dp

    val corner = RoundedCornerShape(if (compact) 20.dp else 24.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (compact) 4.dp else 6.dp,
                shape = corner,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.10f),
                spotColor = Color.Black.copy(alpha = 0.08f),
            )
            .clip(corner)
            .background(
                if (selected) {
                    Brush.linearGradient(listOf(scheme.primaryContainer, scheme.surface))
                } else {
                    Brush.linearGradient(
                        listOf(scheme.surfaceVariant, scheme.surface),
                        start = Offset(0f, 0f),
                        end = Offset(0f, 900f),
                    )
                },
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) scheme.primary else scheme.outlineVariant,
                shape = corner,
            )
            .combinedClickable(
                onClick = if (selecting) onLongPress else onOpen,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                },
            )
            .animateContentSize(),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = vertical, bottom = vertical),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecting) {
                SelectionMark(selected)
                Spacer(Modifier.width(10.dp))
            } else {
                CategoryBadge(item.category, size = if (compact) 36.dp else 44.dp)
                Spacer(Modifier.width(12.dp))
            }

            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // NetGozar's 4dp vertical teal→cyan bar marks the card title.
                    Box(
                        Modifier
                            .size(width = 4.dp, height = 16.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(primaryGradientBrush()),
                    )
                    Spacer(Modifier.width(7.dp))
                    if (item.pinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = stringResource(R.string.action_pin),
                            tint = scheme.primary,
                            modifier = Modifier
                                .padding(end = 5.dp)
                                .size(14.dp),
                        )
                    }
                    if (item.locked) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = stringResource(R.string.lock_file),
                            tint = scheme.primary,
                            modifier = Modifier
                                .padding(end = 5.dp)
                                .size(14.dp),
                        )
                    }
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    val extension = item.fileName.substringAfterLast('.', "")
                    if (extension.isNotEmpty() && extension.length <= 5) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = extension.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = CategoryColors.of(item.category),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(CategoryColors.of(item.category).copy(alpha = 0.12f))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
                Spacer(Modifier.height(if (compact) 1.dp else 3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                statusColor(
                                    item.status,
                                    scheme.error,
                                    scheme.secondary,
                                    scheme.outline,
                                    scheme.primary,
                                ),
                            ),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = statusLine(item),
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            item.status == DownloadStatus.FAILED -> scheme.error
                            item.fileMissing -> scheme.error
                            item.status == DownloadStatus.COMPLETED -> scheme.secondary
                            else -> scheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    val queue = item.queueName
                    if (!queue.isNullOrBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "· $queue",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (!selecting) {
                Spacer(Modifier.width(6.dp))
                RowProgressRing(item, compact)
            }

            if (!selecting) {
                // The one action people reach for most, without opening a menu first.
                QuickAction(item, onPause, onResume, onRetry, onOpenFile, onRedownload)

                Box {
                    SoftIconButton(
                        onClick = { menuOpen = true },
                        icon = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.action_more),
                        size = 36.dp,
                    )
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        when (item.status) {
                            DownloadStatus.CONNECTING, DownloadStatus.DOWNLOADING -> {
                                MenuItem(stringResource(R.string.action_pause), icon = Icons.Outlined.Pause) {
                                    menuOpen = false
                                    onPause()
                                }
                                MenuItem(stringResource(R.string.action_cancel), icon = Icons.Outlined.Close) {
                                    menuOpen = false
                                    onCancel()
                                }
                            }

                            DownloadStatus.QUEUED -> {
                                MenuItem(stringResource(R.string.action_cancel), icon = Icons.Outlined.Close) {
                                    menuOpen = false
                                    onCancel()
                                }
                            }

                            DownloadStatus.PAUSED -> {
                                MenuItem(stringResource(R.string.action_resume), icon = Icons.Outlined.PlayArrow) {
                                    menuOpen = false
                                    onResume()
                                }
                                MenuItem(stringResource(R.string.action_delete), icon = Icons.Outlined.Delete) {
                                    menuOpen = false
                                    onDelete()
                                }
                            }

                            DownloadStatus.FAILED, DownloadStatus.CANCELED -> {
                                MenuItem(stringResource(R.string.action_retry), icon = Icons.Outlined.Refresh) {
                                    menuOpen = false
                                    onRetry()
                                }
                                MenuItem(stringResource(R.string.action_retry_original), icon = Icons.Outlined.History) {
                                    menuOpen = false
                                    onRetryOriginal()
                                }
                                MenuItem(stringResource(R.string.action_delete), icon = Icons.Outlined.Delete) {
                                    menuOpen = false
                                    onDelete()
                                }
                            }

                            DownloadStatus.COMPLETED -> {
                                // A row whose file is gone cannot open, share or rename it;
                                // the useful step is downloading it again.
                                if (!item.fileMissing) {
                                    MenuItem(stringResource(R.string.action_open), icon = Icons.Outlined.OpenInNew) {
                                        menuOpen = false
                                        onOpenFile()
                                    }
                                    MenuItem(stringResource(R.string.action_show_in_folder), icon = Icons.Outlined.FolderOpen) {
                                        menuOpen = false
                                        onShowInFolder()
                                    }
                                    MenuItem(stringResource(R.string.action_share_file), icon = Icons.Outlined.Share) {
                                        menuOpen = false
                                        onShare()
                                    }
                                    MenuItem(stringResource(R.string.action_rename), icon = Icons.Outlined.Edit) {
                                        menuOpen = false
                                        onRename()
                                    }
                                    if (ir.rakhsh.dl.storage.ZipExtractor.isZip(item.fileName)) {
                                        MenuItem(stringResource(R.string.action_extract_zip), icon = Icons.Outlined.Archive) {
                                            menuOpen = false
                                            onExtract()
                                        }
                                    }
                                }
                                MenuItem(stringResource(R.string.action_redownload), icon = Icons.Outlined.Download) {
                                    menuOpen = false
                                    onRedownload()
                                }
                                // One delete entry only; the dialog asks about the file.
                                MenuItem(stringResource(R.string.action_delete), icon = Icons.Outlined.Delete, destructive = true) {
                                    menuOpen = false
                                    onDelete()
                                }
                            }
                        }
                        MenuItem(
                            stringResource(
                                if (item.locked) R.string.action_unlock_file else R.string.action_lock_file,
                            ),
                            icon = if (item.locked) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                        ) {
                            menuOpen = false
                            onToggleLock()
                        }
                        MenuItem(
                            stringResource(
                                if (item.pinned) R.string.action_unpin else R.string.action_pin,
                            ),
                            icon = Icons.Outlined.PushPin,
                        ) {
                            menuOpen = false
                            onTogglePin()
                        }
                        MenuItem(stringResource(R.string.action_copy_link), icon = Icons.Outlined.Link) {
                            menuOpen = false
                            clipboard.setText(
                                androidx.compose.ui.text.AnnotatedString(item.url),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Pause / resume / retry, chosen from the row's current state. */
@Composable
private fun QuickAction(
    item: DownloadItem,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onOpen: () -> Unit,
    onRedownload: () -> Unit,
) {
    val (icon, label, action) = when {
        // The file is gone: offer the only useful step instead of a dead "open".
        item.status == DownloadStatus.COMPLETED && item.fileMissing ->
            Triple(Icons.Rounded.Refresh, R.string.action_redownload, onRedownload)

        item.status == DownloadStatus.CONNECTING || item.status == DownloadStatus.DOWNLOADING ->
            Triple(Icons.Rounded.Pause, R.string.action_pause, onPause)

        item.status == DownloadStatus.PAUSED ->
            Triple(Icons.Rounded.PlayArrow, R.string.action_resume, onResume)

        item.status == DownloadStatus.FAILED || item.status == DownloadStatus.CANCELED ->
            Triple(Icons.Rounded.Refresh, R.string.action_retry, onRetry)

        // A finished file has an obvious next step; give it the same one-tap spot.
        item.status == DownloadStatus.COMPLETED ->
            Triple(Icons.Rounded.OpenInNew, R.string.action_open, onOpen)

        else -> return
    }

    SoftIconButton(
        onClick = action,
        icon = icon,
        contentDescription = stringResource(label),
        tint = MaterialTheme.colorScheme.primary,
        size = 36.dp,
        highlighted = true,
    )
}

/**
 * The compact round dial on each download row: same language as the big header ring, but
 * without the outer ticks so it stays legible at 44dp. Paused rows fade the sweep to the
 * outline colour and failed rows use the error colour, so the state reads at a glance.
 */
@Composable
private fun RowProgressRing(item: DownloadItem, compact: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val size = if (compact) 46.dp else 52.dp
    val color = when {
        item.fileMissing -> scheme.error
        item.status == DownloadStatus.PAUSED -> scheme.outline
        item.status == DownloadStatus.FAILED || item.status == DownloadStatus.CANCELED -> scheme.error
        item.status == DownloadStatus.QUEUED -> scheme.outline
        else -> scheme.primary
    }
    RingProgress(
        progress = if (item.fileMissing) 0f else item.progress,
        size = size,
        strokeWidth = if (compact) 4.dp else 5.dp,
        showTicks = false,
        startColor = color,
        endColor = when {
            item.fileMissing -> scheme.error
            item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.COMPLETED ->
                scheme.secondary
            else -> color
        },
        trackColor = scheme.surfaceVariant,
        segments = if (item.parts.size > 1 && !item.fileMissing) item.parts else emptyList(),
    ) {
        if (item.fileMissing) {
            Icon(
                imageVector = Icons.Rounded.DeleteForever,
                contentDescription = stringResource(R.string.status_file_missing),
                tint = scheme.error,
                modifier = Modifier.size(if (compact) 18.dp else 20.dp),
            )
        } else if (item.status == DownloadStatus.COMPLETED) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(if (compact) 18.dp else 20.dp),
            )
        } else {
            Text(
                text = "${(item.progress.coerceIn(0f, 1f) * 100).toInt()}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
        }
    }
}

@Composable
private fun SelectionMark(selected: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Surface(shape = CircleShape, color = scheme.primary, modifier = Modifier.size(26.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = scheme.onPrimary,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp),
                )
            }
        } else {
            Surface(
                shape = CircleShape,
                color = scheme.surfaceVariant,
                modifier = Modifier.size(26.dp),
            ) {}
        }
    }
}

@Composable
private fun MenuItem(
    label: String,
    icon: ImageVector? = null,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        leadingIcon = icon?.let { vector ->
            {
                Icon(
                    imageVector = vector,
                    contentDescription = null,
                    tint = if (destructive) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        text = {
            Text(
                text = label,
                color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified,
            )
        },
        onClick = onClick,
    )
}

@Composable
private fun statusLine(item: DownloadItem): String {
    // Every row says what kind of thing it is before it says how it is doing.
    val type = fileTypeName(item.category)
    val state = when (item.status) {
        DownloadStatus.QUEUED -> stringResource(R.string.status_queued)
        DownloadStatus.CONNECTING -> stringResource(R.string.status_connecting)
        DownloadStatus.DOWNLOADING -> {
            val eta = formatEta(item.total - item.downloaded, item.speedBps)
            val etaLabel = if (eta != null) " · ${stringResource(R.string.eta_left, ltr(eta))}" else ""
            val sizeLabel = if (item.total > 0) " · ${ltr(formatBytes(item.total))}" else ""
            val partsLabel = if (item.parts.size > 1) {
                " · ${resourceFormat(R.string.parts_progress, item.partsDone, item.partsTotal)}"
            } else {
                ""
            }
            "${ltr(formatSpeed(item.speedBps))}$etaLabel$sizeLabel$partsLabel"
        }

        DownloadStatus.PAUSED -> {
            val sizeText = buildString {
                append(formatBytes(item.downloaded))
                if (item.total > 0) append(" / ${formatBytes(item.total)}")
            }
            "${stringResource(R.string.status_paused)} · ${ltr(sizeText)}"
        }

        DownloadStatus.COMPLETED ->
            if (item.fileMissing) stringResource(R.string.status_file_missing) else ltr(formatBytes(item.total))

        DownloadStatus.FAILED -> errorLabel(item.errorMessage)
        DownloadStatus.CANCELED -> stringResource(R.string.status_canceled)
    }
    val time = when {
        item.status == DownloadStatus.COMPLETED && item.completedAt != null ->
            " · " + stringResource(R.string.row_finished, ltr(formatShortDateTime(item.completedAt)))
        item.status != DownloadStatus.QUEUED && item.status != DownloadStatus.CANCELED ->
            " · " + stringResource(R.string.row_started, ltr(formatShortDateTime(item.createdAt)))
        else -> ""
    }
    val wifiTag = if (item.wifiOnly) " · " + stringResource(R.string.tag_wifi_only) else ""
    val chargeTag = if (item.chargeOnly) " · " + stringResource(R.string.tag_charge_only) else ""
    return "$type · $state$time$wifiTag$chargeTag"
}

/** Stored errors are stable codes, so the sentence follows the UI language. */
@Composable
fun errorLabel(code: String?): String {
    val httpStatus = ErrorCodes.httpStatus(code)
    if (httpStatus != null) return resourceFormat(R.string.error_http, httpStatus)

    return when (code) {
        ErrorCodes.NETWORK -> stringResource(R.string.error_network)
        ErrorCodes.INCOMPLETE -> stringResource(R.string.error_incomplete)
        ErrorCodes.NO_SIZE -> stringResource(R.string.error_no_size)
        ErrorCodes.RANGE -> stringResource(R.string.error_range)
        ErrorCodes.STORAGE -> stringResource(R.string.error_storage)
        ErrorCodes.UNKNOWN, null -> stringResource(R.string.error_unknown)
        // Older rows stored a raw message; showing it is better than hiding the reason.
        else -> code
    }
}

private fun statusColor(
    status: DownloadStatus,
    error: Color,
    done: Color,
    idle: Color,
    active: Color,
): Color = when (status) {
    DownloadStatus.FAILED -> error
    DownloadStatus.COMPLETED -> done
    DownloadStatus.PAUSED, DownloadStatus.QUEUED -> idle
    else -> active
}
