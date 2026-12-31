package ir.rakhsh.dl.ui.torrent

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.R
import ir.rakhsh.dl.torrent.TorrentStatus
import ir.rakhsh.dl.torrent.TorrentTask
import ir.rakhsh.dl.ui.components.IconTile
import ir.rakhsh.dl.ui.components.SoftCard
import ir.rakhsh.dl.ui.components.SoftDialogAction
import ir.rakhsh.dl.ui.components.SoftActionStyle
import ir.rakhsh.dl.ui.components.SoftActionDialog
import ir.rakhsh.dl.ui.components.SoftIconButton
import ir.rakhsh.dl.ui.components.SoftInputDialog
import ir.rakhsh.dl.ui.components.SoftPrimaryButton
import ir.rakhsh.dl.ui.components.SoftRowCard
import ir.rakhsh.dl.ui.components.SoftTopBar
import ir.rakhsh.dl.ui.components.primaryGradientBrush
import ir.rakhsh.dl.util.formatBytes
import ir.rakhsh.dl.util.formatSpeed
import ir.rakhsh.dl.util.ltr
import ir.rakhsh.dl.util.resourceFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Built-in torrent list: magnet links and .torrent files, small glass rows with progress,
 * pause/resume and remove. Actual transfer lives in TorrentManager.
 */
@Composable
fun TorrentScreen(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tasks by container.torrents.tasks.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var magnet by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<TorrentTask?>(null) }
    var settingsTarget by remember { mutableStateOf<TorrentTask?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }
            }.getOrNull()
            val result = if (bytes == null || bytes.isEmpty()) {
                Result.failure(IllegalArgumentException("empty file"))
            } else {
                container.torrents.addTorrent(bytes)
            }
            message = if (result.isSuccess) {
                context.getString(R.string.torrent_added)
            } else {
                context.getString(R.string.torrent_invalid_file)
            }
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            SoftTopBar {
                IconTile(
                    icon = Icons.Rounded.FolderOpen,
                    tint = MaterialTheme.colorScheme.primary,
                    size = 36.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.torrent_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val active = tasks.count { it.active }
                    if (tasks.isNotEmpty()) {
                        Text(
                            text = resourceFormat(R.string.torrent_summary, active, tasks.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (tasks.any { it.active }) {
                    SoftIconButton(
                        onClick = { container.torrents.pauseAll() },
                        icon = Icons.Rounded.Pause,
                        contentDescription = stringResource(R.string.torrent_pause_all),
                        highlighted = true,
                    )
                    Spacer(Modifier.width(6.dp))
                }
                if (tasks.any { !it.active && it.status != TorrentStatus.DONE }) {
                    SoftIconButton(
                        onClick = { container.torrents.resumeAll() },
                        icon = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.torrent_resume_all),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                SoftIconButton(
                    onClick = { showAdd = true },
                    icon = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.torrent_add),
                    tint = MaterialTheme.colorScheme.primary,
                    highlighted = true,
                )
            }
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .padding(inner)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp, start = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (tasks.isEmpty()) {
                item {
                    SoftCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 26.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            IconTile(
                                icon = Icons.Rounded.Description,
                                tint = MaterialTheme.colorScheme.primary,
                                size = 52.dp,
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.torrent_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.torrent_empty_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SoftPrimaryButton(
                                    text = stringResource(R.string.torrent_add_magnet),
                                    icon = Icons.Rounded.ContentPaste,
                                    height = 40.dp,
                                    onClick = { showAdd = true },
                                )
                                ir.rakhsh.dl.ui.components.SoftSecondaryButton(
                                    text = stringResource(R.string.torrent_pick_file),
                                    icon = Icons.Rounded.FolderOpen,
                                    height = 40.dp,
                                    onClick = { picker.launch(arrayOf("application/x-bittorrent", "*/*")) },
                                )
                            }
                        }
                    }
                }
            } else {
                // The manager keeps ids unique; this guard covers older task files just in case,
                // because a repeated LazyColumn key crashes the screen during layout.
                items(tasks.distinctBy { it.id }, key = { it.id }) { task ->
                    TorrentRow(
                        task = task,
                        onPause = { container.torrents.pause(task.id) },
                        onResume = { container.torrents.resume(task.id) },
                        onSettings = { settingsTarget = task },
                        onDelete = { deleteTarget = task },
                    )
                }
                item {
                    Text(
                        text = stringResource(R.string.torrent_storage_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }

    if (showAdd) {
        SoftInputDialog(
            onDismiss = { showAdd = false },
            title = stringResource(R.string.torrent_add_magnet),
            body = stringResource(R.string.torrent_add_hint),
            confirmText = stringResource(R.string.action_add),
            dismissText = stringResource(R.string.action_cancel),
            confirmEnabled = magnet.isNotBlank(),
            onConfirm = {
                val result = container.torrents.addMagnet(magnet)
                message = if (result.isSuccess) {
                    context.getString(R.string.torrent_added)
                } else {
                    context.getString(R.string.torrent_invalid_magnet)
                }
                magnet = ""
                showAdd = false
            },
        ) {
            OutlinedTextField(
                value = magnet,
                onValueChange = { magnet = it },
                label = { Text(stringResource(R.string.torrent_magnet_label)) },
                placeholder = { Text("magnet:?xt=urn:btih:...") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.torrent_pick_file),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        showAdd = false
                        picker.launch(arrayOf("application/x-bittorrent", "*/*"))
                    }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            )
        }
    }

    message?.let { text ->
        SoftActionDialog(
            onDismiss = { message = null },
            title = stringResource(R.string.torrent_title),
            body = text,
            actions = listOf(
                SoftDialogAction(
                    text = stringResource(R.string.action_ok),
                    style = SoftActionStyle.PRIMARY,
                    onClick = { message = null },
                ),
            ),
        )
    }

    settingsTarget?.let { task ->
        TorrentSettingsDialog(
            task = task,
            onDismiss = { settingsTarget = null },
            onSave = { seeding, down, up ->
                container.torrents.setLimits(task.id, down, up)
                container.torrents.setSeeding(task.id, seeding)
                settingsTarget = null
            },
        )
    }

    deleteTarget?.let { task ->
        SoftActionDialog(
            onDismiss = { deleteTarget = null },
            title = stringResource(R.string.torrent_delete_title),
            body = stringResource(R.string.torrent_delete_body, task.name),
            actions = listOf(
                SoftDialogAction(
                    text = stringResource(R.string.torrent_delete_keep),
                    style = SoftActionStyle.SECONDARY,
                    onClick = {
                        container.torrents.remove(task.id, deleteFiles = false)
                        deleteTarget = null
                    },
                ),
                SoftDialogAction(
                    text = stringResource(R.string.torrent_delete_all),
                    style = SoftActionStyle.DANGER,
                    onClick = {
                        container.torrents.remove(task.id, deleteFiles = true)
                        deleteTarget = null
                    },
                ),
                SoftDialogAction(
                    text = stringResource(R.string.action_cancel),
                    style = SoftActionStyle.SECONDARY,
                    onClick = { deleteTarget = null },
                ),
            ),
        )
    }
}

@Composable
private fun TorrentRow(
    task: TorrentTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onSettings: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    SoftRowCard {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(
                    icon = Icons.Rounded.Description,
                    tint = when (task.status) {
                        TorrentStatus.DONE -> scheme.tertiary
                        TorrentStatus.ERROR -> scheme.error
                        else -> scheme.primary
                    },
                    size = 38.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = task.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = statusLine(task),
                        style = MaterialTheme.typography.labelSmall,
                        color = when (task.status) {
                            TorrentStatus.ERROR -> scheme.error
                            TorrentStatus.DONE -> scheme.tertiary
                            else -> scheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (task.peers > 0 || task.uploaded > 0L || (task.status == TorrentStatus.DONE && task.seeding)) {
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = statsLine(task),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                when (task.status) {
                    TorrentStatus.DONE -> Unit
                    TorrentStatus.PAUSED, TorrentStatus.ERROR -> SoftIconButton(
                        onClick = onResume,
                        icon = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.torrent_resume),
                        tint = scheme.primary,
                        size = 34.dp,
                    )
                    else -> SoftIconButton(
                        onClick = onPause,
                        icon = Icons.Rounded.Pause,
                        contentDescription = stringResource(R.string.torrent_pause),
                        size = 34.dp,
                    )
                }
                SoftIconButton(
                    onClick = onSettings,
                    icon = Icons.Rounded.Tune,
                    contentDescription = stringResource(R.string.torrent_settings_title),
                    size = 34.dp,
                )
                Spacer(Modifier.width(4.dp))
                SoftIconButton(
                    onClick = onDelete,
                    icon = Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.action_delete),
                    tint = scheme.error,
                    size = 34.dp,
                )
            }
            Spacer(Modifier.height(9.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(scheme.surfaceVariant.copy(alpha = 0.8f)),
            ) {
                val fraction = task.progress.coerceIn(0f, 1f)
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(primaryGradientBrush()),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = progressLabel(task),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                if (task.speedBps > 0 && task.status == TorrentStatus.DOWNLOADING) {
                    Text(
                        text = formatSpeed(task.speedBps),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun statusLine(task: TorrentTask): String = when (task.status) {
    TorrentStatus.METADATA -> stringResource(R.string.torrent_status_metadata)
    TorrentStatus.QUEUED -> stringResource(R.string.torrent_status_queued)
    TorrentStatus.DOWNLOADING -> stringResource(R.string.torrent_status_downloading)
    TorrentStatus.PAUSED -> stringResource(R.string.torrent_status_paused)
    TorrentStatus.DONE -> if (task.seeding) {
        stringResource(R.string.torrent_status_seeding)
    } else {
        stringResource(R.string.torrent_status_done)
    }
    TorrentStatus.ERROR -> task.error ?: stringResource(R.string.torrent_status_error)
}

@Composable
private fun statsLine(task: TorrentTask): String {
    val peers = resourceFormat(R.string.torrent_peers, task.peers)
    return if (task.uploaded > 0L) {
        "↑ ${ltr(formatBytes(task.uploaded))}  ·  $peers"
    } else {
        peers
    }
}

private fun progressLabel(task: TorrentTask): String {
    val percent = (task.progress * 100f).toInt().coerceIn(0, 100)
    return if (task.totalLength > 0L) {
        "$percent%  ·  ${formatBytes(task.downloaded)} / ${formatBytes(task.totalLength)}"
    } else {
        "$percent%  ·  ${formatBytes(task.downloaded)}"
    }
}
