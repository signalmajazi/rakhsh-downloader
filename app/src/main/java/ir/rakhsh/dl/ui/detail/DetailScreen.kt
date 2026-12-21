package ir.rakhsh.dl.ui.detail

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.R
import ir.rakhsh.dl.data.db.DownloadEntity
import ir.rakhsh.dl.data.model.PartSlice
import ir.rakhsh.dl.storage.FileAction
import ir.rakhsh.dl.storage.FileActions
import ir.rakhsh.dl.storage.FileActionResult
import ir.rakhsh.dl.data.model.DownloadStatus
import ir.rakhsh.dl.ui.components.CategoryBadge
import ir.rakhsh.dl.ui.components.CategoryColors
import ir.rakhsh.dl.ui.components.categoryVisual
import ir.rakhsh.dl.ui.components.SegmentedProgress
import ir.rakhsh.dl.ui.components.SoftCard
import ir.rakhsh.dl.ui.components.SpeedChart
import ir.rakhsh.dl.ui.components.DeleteDownloadDialog
import ir.rakhsh.dl.ui.components.FileActionsSheet
import ir.rakhsh.dl.ui.components.IconTile
import ir.rakhsh.dl.ui.components.fileTypeName
import ir.rakhsh.dl.ui.components.errorLabel
import ir.rakhsh.dl.util.formatBytes
import ir.rakhsh.dl.util.formatDate
import ir.rakhsh.dl.util.formatEta
import ir.rakhsh.dl.util.formatSpeed
import ir.rakhsh.dl.util.ltr
import ir.rakhsh.dl.ui.settings.SwitchRow
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    container: AppContainer,
    id: Long,
    onBack: () -> Unit,
) {
    val viewModel: DetailViewModel = viewModel(
        factory = viewModelFactory { initializer { DetailViewModel(container, id) } },
    )
    val entity by viewModel.entity.collectAsStateWithLifecycle()
    val parts by viewModel.parts.collectAsStateWithLifecycle()
    val live by viewModel.live.collectAsStateWithLifecycle()
    val checksum by viewModel.checksum.collectAsStateWithLifecycle()

    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var showFileActions by remember { mutableStateOf(false) }
    var showProfile by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val missingText = stringResource(R.string.file_missing)
    val noAppText = stringResource(R.string.file_no_app)
    val copiedText = stringResource(R.string.folder_path_copied)
    val apkFolderText = stringResource(R.string.apk_open_in_files)

    fun runFileAction(action: FileAction) {
        val current = entity ?: return
        when (FileActions.perform(context, current, action)) {
            is FileActionResult.Done -> Unit
            is FileActionResult.Missing -> scope.launch { snackbar.showSnackbar(missingText) }
            is FileActionResult.NoApp -> scope.launch { snackbar.showSnackbar(noAppText) }
            is FileActionResult.Copied -> scope.launch { snackbar.showSnackbar(copiedText) }
            is FileActionResult.OpenedFolder -> scope.launch { snackbar.showSnackbar(apkFolderText) }
        }
    }

    var history by remember { mutableStateOf(listOf<Float>()) }

    val speed = live?.speedBps ?: 0L
    LaunchedEffect(speed) {
        if (speed > 0) history = (history + speed.toFloat()).takeLast(40)
    }

    val downloaded = live?.downloaded ?: entity?.downloadedBytes ?: 0L
    val total = live?.total?.takeIf { it > 0 } ?: entity?.totalBytes ?: -1L
    val progress = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f
    val status = entity?.status ?: DownloadStatus.QUEUED

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.detail_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = { showProfile = true }) {
                        Icon(
                            Icons.Filled.Tune,
                            contentDescription = stringResource(R.string.action_server_profile),
                        )
                    }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        if (entity == null) return@Scaffold

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
        ) {
            val heroColor = CategoryColors.of(entity!!.category)
            val (heroIcon, _) = categoryVisual(entity!!.category)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(heroColor.copy(alpha = 0.08f))
                    .border(1.dp, heroColor.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
                    .padding(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(
                        icon = heroIcon,
                        tint = heroColor,
                        background = heroColor.copy(alpha = 0.14f),
                        size = 52.dp,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            text = entity!!.fileName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = buildString {
                                append(fileTypeName(entity!!.category))
                                append(" · ")
                                append(
                                    if (status == DownloadStatus.FAILED) {
                                        errorLabel(entity!!.errorMessage)
                                    } else {
                                        statusLabel(status)
                                    },
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = String.format(Locale.US, "%d%%", (progress * 100).toInt()),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                        color = heroColor,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = ltr(
                            buildString {
                                append(formatBytes(downloaded))
                                if (total > 0) {
                                    append(" / ")
                                    append(formatBytes(total))
                                }
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }

                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = heroColor,
                    trackColor = heroColor.copy(alpha = 0.16f),
                )
            }

            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.detail_parts),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (parts.size > 1) {
                    Text(
                        text = stringResource(
                            R.string.parts_progress,
                            parts.count { it.done },
                            parts.size,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            SegmentedProgress(
                parts = parts.map { part ->
                    PartSlice(
                        progress = if (part.size > 0) {
                            (part.downloaded.toFloat() / part.size).coerceIn(0f, 1f)
                        } else if (part.done) 1f else 0f,
                        done = part.done,
                    )
                },
                height = 14.dp,
            )

            if (parts.size in 2..40) {
                Spacer(Modifier.height(12.dp))
                parts.forEach { part ->
                    PartRow(
                        index = part.idx + 1,
                        total = parts.size,
                        downloaded = part.downloaded,
                        size = part.size,
                        done = part.done,
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard(
                    label = stringResource(R.string.detail_speed),
                    value = ltr(formatSpeed(speed)),
                    modifier = Modifier.weight(1f),
                )
                StatCard(
                    label = stringResource(R.string.detail_remaining),
                    value = formatEta(total - downloaded, speed)?.let(::ltr) ?: "—",
                    modifier = Modifier.weight(1f),
                )
                StatCard(
                    label = stringResource(R.string.detail_size),
                    value = ltr(formatBytes(total)),
                    modifier = Modifier.weight(1f),
                )
            }

            if (history.size > 1) {
                Spacer(Modifier.height(20.dp))
                SpeedChart(points = history)
            }

            Spacer(Modifier.height(24.dp))

            InfoRow(label = stringResource(R.string.detail_server), value = ltr(hostOf(entity!!.url)))
            InfoRow(label = stringResource(R.string.detail_created), value = ltr(formatDate(entity!!.createdAt)))
            entity!!.completedAt?.let {
                InfoRow(label = stringResource(R.string.detail_finished), value = ltr(formatDate(it)))
            }
            entity!!.localPath?.let {
                InfoRow(
                    label = stringResource(R.string.detail_path),
                    value = FileActions.locationLabel(context, entity!!),
                )
            }

            if (status != DownloadStatus.COMPLETED) {
                Spacer(Modifier.height(12.dp))
                SoftCard {
                    // SoftCard is a plain Surface; without this Column the two rows are
                    // stacked on top of each other in the same box.
                    Column {
                        SwitchRow(
                            title = stringResource(R.string.item_wifi_only),
                            description = stringResource(R.string.item_wifi_only_desc),
                            checked = entity!!.wifiOnly,
                            onChange = { viewModel.setWaitFlags(wifiOnly = it, chargeOnly = entity!!.chargeOnly) },
                        )
                        HorizontalDivider()
                        SwitchRow(
                            title = stringResource(R.string.item_charge_only),
                            description = stringResource(R.string.item_charge_only_desc),
                            checked = entity!!.chargeOnly,
                            onChange = { viewModel.setWaitFlags(wifiOnly = entity!!.wifiOnly, chargeOnly = it) },
                        )
                    }
                }
            }

            if (status == DownloadStatus.COMPLETED) {
                Spacer(Modifier.height(16.dp))
                ChecksumSection(state = checksum, onCompute = viewModel::computeChecksum)
            }

            Spacer(Modifier.height(24.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                when (status) {
                    DownloadStatus.CONNECTING, DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                        Button(onClick = { viewModel.pause() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_pause))
                        }
                    }

                    DownloadStatus.PAUSED -> {
                        Button(onClick = { viewModel.resume() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_resume))
                        }
                    }

                    DownloadStatus.FAILED, DownloadStatus.CANCELED -> {
                        Button(onClick = { viewModel.retry() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_retry))
                        }
                    }

                    DownloadStatus.COMPLETED -> {
                        Button(
                            onClick = { runFileAction(FileAction.OPEN) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_open))
                        }
                        FilledTonalButton(
                            onClick = { runFileAction(FileAction.SHOW_IN_FOLDER) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_show_in_folder))
                        }
                    }
                }
            }

            if (status == DownloadStatus.COMPLETED) {
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedButton(
                        onClick = { runFileAction(FileAction.SHARE) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_share_file))
                    }
                    OutlinedButton(
                        onClick = { showFileActions = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Filled.MoreVert, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_more_file))
                    }
                }
            }

            Spacer(Modifier.height(40.dp))
        }
    }

    if (showProfile && entity != null) {
        ServerProfileDialog(
            initialUserAgent = entity!!.userAgent.orEmpty(),
            initialReferer = entity!!.referer.orEmpty(),
            initialCookies = entity!!.cookies.orEmpty(),
            onDismiss = { showProfile = false },
            onSave = { ua, ref, cookies ->
                showProfile = false
                viewModel.saveProfile(ua, ref, cookies)
                val wasPaused = entity!!.status == DownloadStatus.PAUSED
                if (!wasPaused) viewModel.pause()
            },
        )
    }

    if (showFileActions && entity != null) {
        FileActionsSheet(
            entity = entity!!,
            locationLabel = FileActions.locationLabel(context, entity!!),
            onAction = { action ->
                showFileActions = false
                // Wait for the sheet to finish closing before starting another activity:
                // a few ROMs drop a launch made while a dialog window is still going away.
                // A launched coroutine is not tied to a state key, so nothing cancels it.
                scope.launch {
                    kotlinx.coroutines.delay(260)
                    runFileAction(action)
                }
            },
            onDismiss = { showFileActions = false },
        )
    }

    if (confirmDelete) {
        DeleteDownloadDialog(
            fileName = entity?.fileName.orEmpty(),
            hasFile = status == DownloadStatus.COMPLETED,
            onDismiss = { confirmDelete = false },
            onRowOnly = {
                confirmDelete = false
                viewModel.delete(deleteFile = false)
                onBack()
            },
            onWithFile = {
                confirmDelete = false
                viewModel.delete(deleteFile = true)
                onBack()
            },
        )
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(110.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun statusLabel(status: DownloadStatus): String = when (status) {
    DownloadStatus.QUEUED -> stringResource(R.string.status_queued)
    DownloadStatus.CONNECTING -> stringResource(R.string.status_connecting)
    DownloadStatus.DOWNLOADING -> stringResource(R.string.status_downloading)
    DownloadStatus.PAUSED -> stringResource(R.string.status_paused)
    DownloadStatus.COMPLETED -> stringResource(R.string.status_completed)
    DownloadStatus.FAILED -> stringResource(R.string.status_failed)
    DownloadStatus.CANCELED -> stringResource(R.string.status_canceled)
}

@Composable
private fun ChecksumSection(state: ChecksumState, onCompute: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.checksum_title),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                when (state) {
                    ChecksumState.Idle -> TextButton(onClick = onCompute) {
                        Text(stringResource(R.string.checksum_compute))
                    }

                    ChecksumState.Running -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )

                    is ChecksumState.Done -> TextButton(onClick = onCompute) {
                        Text(stringResource(R.string.checksum_again))
                    }
                }
            }

            when (state) {
                ChecksumState.Idle -> Text(
                    text = stringResource(R.string.checksum_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                ChecksumState.Running -> Text(
                    text = stringResource(R.string.checksum_running),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                is ChecksumState.Done -> {
                    val selection = LocalClipboardManager.current
                    ChecksumLine("MD5", state.md5, selection)
                    Spacer(Modifier.height(6.dp))
                    ChecksumLine("SHA-256", state.sha256, selection)
                }
            }
        }
    }
}

@Composable
private fun ChecksumLine(
    label: String,
    value: String?,
    clipboard: androidx.compose.ui.platform.ClipboardManager,
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value ?: stringResource(R.string.checksum_failed),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            modifier = Modifier.clickable(enabled = value != null) {
                value?.let { clipboard.setText(AnnotatedString(it)) }
            },
        )
    }
}

@Composable
private fun PartRow(index: Int, total: Int, downloaded: Long, size: Long, done: Boolean) {
    val fraction = if (size > 0) (downloaded.toFloat() / size).coerceIn(0f, 1f) else 0f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.part_label, index, total),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(96.dp),
        )
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .weight(1f)
                .height(4.dp),
            color = if (done) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = "${(fraction * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(38.dp),
        )
    }
}

/** Some servers send a generic type; the extension is a better hint for the viewer. */

private fun hostOf(url: String): String = runCatching {
    java.net.URI(url).host ?: url
}.getOrDefault(url)


/**
 * Per-download request headers. Some hosts answer 403 unless the request looks like it came
 * from their own page, so the user can supply what the browser would have sent.
 */
@Composable
private fun ServerProfileDialog(
    initialUserAgent: String,
    initialReferer: String,
    initialCookies: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    var ua by remember { mutableStateOf(initialUserAgent) }
    var referer by remember { mutableStateOf(initialReferer) }
    var cookies by remember { mutableStateOf(initialCookies) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.server_profile_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.server_profile_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = ua,
                    onValueChange = { ua = it },
                    label = { Text(stringResource(R.string.server_profile_ua)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = referer,
                    onValueChange = { referer = it },
                    label = { Text(stringResource(R.string.server_profile_referer)) },
                    placeholder = { Text("https://example.com/") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = cookies,
                    onValueChange = { cookies = it },
                    label = { Text(stringResource(R.string.server_profile_cookies)) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(ua.trim(), referer.trim(), cookies.trim()) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
