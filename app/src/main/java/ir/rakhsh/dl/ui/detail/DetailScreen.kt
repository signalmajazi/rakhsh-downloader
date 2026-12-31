package ir.rakhsh.dl.ui.detail

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import ir.rakhsh.dl.util.resourceFormat
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.Features
import ir.rakhsh.dl.R
import ir.rakhsh.dl.cloud.CloudFailure
import ir.rakhsh.dl.data.model.PartSlice
import ir.rakhsh.dl.storage.FileAction
import ir.rakhsh.dl.storage.FileActions
import ir.rakhsh.dl.storage.FileActionResult
import ir.rakhsh.dl.storage.RenameResult
import ir.rakhsh.dl.data.model.DownloadStatus
import ir.rakhsh.dl.ui.components.CategoryColors
import ir.rakhsh.dl.ui.components.categoryVisual
import ir.rakhsh.dl.ui.components.SegmentedProgress
import ir.rakhsh.dl.ui.components.SoftCard
import ir.rakhsh.dl.ui.components.SoftChoicePill
import ir.rakhsh.dl.ui.components.SoftDivider
import ir.rakhsh.dl.ui.components.SoftIconButton
import ir.rakhsh.dl.ui.components.SoftPill
import ir.rakhsh.dl.ui.components.SoftPrimaryButton
import ir.rakhsh.dl.ui.components.SoftSecondaryButton
import ir.rakhsh.dl.ui.components.SoftSmallButton
import ir.rakhsh.dl.ui.components.SoftTopBar
import ir.rakhsh.dl.ui.components.SpeedChart
import ir.rakhsh.dl.ui.components.DeleteDownloadDialog
import ir.rakhsh.dl.ui.components.RenameDialog
import ir.rakhsh.dl.ui.components.FileActionsSheet
import ir.rakhsh.dl.ui.components.PinVerifyDialog
import ir.rakhsh.dl.ui.components.QrShareDialog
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

@Composable
fun DetailScreen(
    container: AppContainer,
    id: Long,
    onBack: () -> Unit,
    onOpenCloudSettings: () -> Unit = {},
) {
    val viewModel: DetailViewModel = viewModel(
        factory = viewModelFactory { initializer { DetailViewModel(container, id) } },
    )
    val entity by viewModel.entity.collectAsStateWithLifecycle()
    val parts by viewModel.parts.collectAsStateWithLifecycle()
    val live by viewModel.live.collectAsStateWithLifecycle()
    val checksum by viewModel.checksum.collectAsStateWithLifecycle()
    val cloudState by viewModel.cloud.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var showFileActions by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }
    // A locked row's action is parked here until the app PIN confirms it.
    var pendingGate by remember { mutableStateOf<(() -> Unit)?>(null) }
    val lockSettings by container.lock.store.state.collectAsStateWithLifecycle()
    val preview by viewModel.preview.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val missingText = stringResource(R.string.file_missing)
    val noAppText = stringResource(R.string.file_no_app)
    val copiedText = stringResource(R.string.folder_path_copied)
    val apkFolderText = stringResource(R.string.apk_open_in_files)
    val lockNeedPinText = stringResource(R.string.lock_need_pin)

    fun guardLocked(locked: Boolean, action: () -> Unit) {
        if (locked && lockSettings.hasPin) {
            pendingGate = action
        } else {
            action()
        }
    }

    fun toggleLock() {
        val current = entity ?: return
        if (current.locked) {
            guardLocked(true) { viewModel.setLocked(false) }
        } else if (!lockSettings.hasPin) {
            scope.launch { snackbar.showSnackbar(lockNeedPinText) }
        } else {
            viewModel.setLocked(true)
        }
    }
    val renameResult by viewModel.renameResult.collectAsStateWithLifecycle()
    val renameDoneText = stringResource(R.string.rename_done)
    val renameInvalidText = stringResource(R.string.rename_invalid)
    val renameFailedText = stringResource(R.string.rename_failed)
    LaunchedEffect(renameResult) {
        val result = renameResult ?: return@LaunchedEffect
        viewModel.consumeRenameResult()
        when (result) {
            RenameResult.OK -> snackbar.showSnackbar(renameDoneText)
            RenameResult.INVALID -> snackbar.showSnackbar(renameInvalidText)
            RenameResult.MISSING -> snackbar.showSnackbar(missingText)
            RenameResult.FAILED -> snackbar.showSnackbar(renameFailedText)
            RenameResult.UNCHANGED -> Unit
        }
    }
    var showProfile by remember { mutableStateOf(false) }
    var partsExpanded by remember { mutableStateOf(false) }

    fun runFileAction(action: FileAction) {
        val current = entity ?: return
        guardLocked(current.locked) {
            when (FileActions.perform(context, current, action)) {
                is FileActionResult.Done -> Unit
                is FileActionResult.Missing -> scope.launch { snackbar.showSnackbar(missingText) }
                is FileActionResult.NoApp -> scope.launch { snackbar.showSnackbar(noAppText) }
                is FileActionResult.Copied -> scope.launch { snackbar.showSnackbar(copiedText) }
                is FileActionResult.OpenedFolder -> scope.launch { snackbar.showSnackbar(apkFolderText) }
            }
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
                containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar, modifier = Modifier.navigationBarsPadding()) },
        topBar = {
            SoftTopBar {
                SoftIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.detail_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = entity?.fileName.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                SoftIconButton(
                    onClick = { toggleLock() },
                    icon = if (entity?.locked == true) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                    contentDescription = stringResource(
                        if (entity?.locked == true) R.string.action_unlock_file else R.string.action_lock_file,
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                SoftIconButton(
                    onClick = { showProfile = true },
                    icon = Icons.Rounded.Tune,
                    contentDescription = stringResource(R.string.action_server_profile),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(6.dp))
                SoftIconButton(
                    onClick = { guardLocked(entity?.locked == true) { confirmDelete = true } },
                    icon = Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.action_delete),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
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

            val previewState = preview
            if (status == DownloadStatus.COMPLETED && previewState !is PreviewState.None) {
                Spacer(Modifier.height(14.dp))
                PreviewCard(previewState)
            }

            Spacer(Modifier.height(18.dp))
            val doneCount = parts.count { it.done }
            val activeCount = parts.count { !it.done && it.downloaded > 0 }
            val waitingCount = (parts.size - doneCount - activeCount).coerceAtLeast(0)
            SoftCard {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.detail_parts),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        if (parts.size > 1) {
                            SoftPill(
                                text = resourceFormat(
                                    R.string.parts_progress,
                                    doneCount,
                                    parts.size,
                                ),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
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
                        maxCells = 40,
                    )
                    if (parts.size > 1) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MapLegend(
                                label = stringResource(R.string.detail_map_done),
                                count = doneCount,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            MapLegend(
                                label = stringResource(R.string.detail_map_active),
                                count = activeCount,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            MapLegend(
                                label = stringResource(R.string.detail_map_waiting),
                                count = waitingCount,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            )
                        }
                    }
                    if (parts.size in 2..40) {
                        Spacer(Modifier.height(10.dp))
                        SoftDivider(inset = 0.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { partsExpanded = !partsExpanded }
                                .padding(top = 4.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(
                                    if (partsExpanded) {
                                        R.string.detail_parts_hide
                                    } else {
                                        R.string.detail_parts_show
                                    },
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            androidx.compose.material3.Icon(
                                imageVector = if (partsExpanded) {
                                    Icons.Rounded.KeyboardArrowUp
                                } else {
                                    Icons.Rounded.KeyboardArrowDown
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        if (partsExpanded) {
                            Spacer(Modifier.height(6.dp))
                            parts.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    pair.forEach { part ->
                                        PartCell(
                                            index = part.idx + 1,
                                            total = parts.size,
                                            downloaded = part.downloaded,
                                            size = part.size,
                                            done = part.done,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (pair.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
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
                        SoftDivider()
                        SwitchRow(
                            title = stringResource(R.string.item_charge_only),
                            description = stringResource(R.string.item_charge_only_desc),
                            checked = entity!!.chargeOnly,
                            onChange = { viewModel.setWaitFlags(wifiOnly = entity!!.wifiOnly, chargeOnly = it) },
                        )
                        SoftDivider()
                        ScheduleBlock(
                            notBefore = entity!!.notBefore,
                            onPick = viewModel::setNotBefore,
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
                        SoftPrimaryButton(
                            text = stringResource(R.string.action_pause),
                            icon = Icons.Rounded.Pause,
                            height = 48.dp,
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.pause() },
                        )
                    }

                    DownloadStatus.PAUSED -> {
                        SoftPrimaryButton(
                            text = stringResource(R.string.action_resume),
                            icon = Icons.Rounded.PlayArrow,
                            height = 48.dp,
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.resume() },
                        )
                    }

                    DownloadStatus.FAILED, DownloadStatus.CANCELED -> {
                        SoftPrimaryButton(
                            text = stringResource(R.string.action_retry),
                            icon = Icons.Rounded.Refresh,
                            height = 48.dp,
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.retry() },
                        )
                    }

                    DownloadStatus.COMPLETED -> {
                        SoftPrimaryButton(
                            text = stringResource(R.string.action_open),
                            icon = Icons.Rounded.OpenInNew,
                            height = 48.dp,
                            modifier = Modifier.weight(1f),
                            onClick = { runFileAction(FileAction.OPEN) },
                        )
                        SoftSecondaryButton(
                            text = stringResource(R.string.action_show_in_folder),
                            icon = Icons.Rounded.FolderOpen,
                            height = 48.dp,
                            modifier = Modifier.weight(1f),
                            onClick = { runFileAction(FileAction.SHOW_IN_FOLDER) },
                        )
                    }
                }
            }

            if (status == DownloadStatus.COMPLETED) {
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SoftSecondaryButton(
                        text = stringResource(R.string.action_share_file),
                        icon = Icons.Rounded.Share,
                        height = 46.dp,
                        modifier = Modifier.weight(1f),
                        onClick = { runFileAction(FileAction.SHARE) },
                    )
                    SoftSecondaryButton(
                        text = stringResource(R.string.action_more_file),
                        icon = Icons.Rounded.MoreVert,
                        height = 46.dp,
                        modifier = Modifier.weight(1f),
                        onClick = { showFileActions = true },
                    )
                }

                if (Features.cloudHost) {
                    Spacer(Modifier.height(16.dp))
                    CloudShareCard(
                        state = cloudState,
                        onStart = viewModel::createOneTimeLink,
                        onRetry = viewModel::createOneTimeLink,
                        onReset = viewModel::resetCloudShare,
                        onOpenHost = onOpenCloudSettings,
                    )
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
            onRename = {
                showFileActions = false
                guardLocked(entity!!.locked) { showRename = true }
            },
            onToggleLock = {
                showFileActions = false
                toggleLock()
            },
            onShareQr = {
                showFileActions = false
                guardLocked(entity!!.locked) { showQr = true }
            },
            onDismiss = { showFileActions = false },
        )
    }

    if (showQr && entity != null) {
        QrShareDialog(
            url = entity!!.url,
            fileName = entity!!.fileName,
            onDismiss = { showQr = false },
        )
    }

    if (showRename && entity != null) {
        RenameDialog(
            fileName = entity!!.fileName,
            onDismiss = { showRename = false },
            onConfirm = { newName ->
                showRename = false
                viewModel.rename(newName)
            },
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

    pendingGate?.let { action ->
        PinVerifyDialog(
            container = container,
            onDismiss = { pendingGate = null },
            onVerified = {
                pendingGate = null
                action()
            },
            titleRes = R.string.lock_confirm_action,
        )
    }
}

@Composable
private fun PreviewCard(state: PreviewState) {
    SoftCard {
        when (state) {
            PreviewState.Loading -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
            }

            is PreviewState.Done -> Box(Modifier.padding(10.dp)) {
                Image(
                    bitmap = state.bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.detail_preview),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .clip(RoundedCornerShape(18.dp)),
                )
            }

            PreviewState.Failed -> Text(
                text = stringResource(R.string.detail_preview_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )

            PreviewState.None -> Unit
        }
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

/**
 * Per-download start time. Presets cover the common "later tonight / before bed" cases;
 * 0 means the row starts as soon as the queue allows.
 */
@Composable
private fun ScheduleBlock(
    notBefore: Long,
    onPick: (Long) -> Unit,
) {
    val now = System.currentTimeMillis()
    val minute = 60_000L
    val hour = 60 * minute
    val morning = remember {
        java.util.Calendar.getInstance().apply {
            timeInMillis = now
            add(java.util.Calendar.DAY_OF_YEAR, 1)
            set(java.util.Calendar.HOUR_OF_DAY, 8)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            text = stringResource(R.string.detail_schedule_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (notBefore > now) {
                stringResource(R.string.detail_schedule_at, ltr(formatDate(notBefore)))
            } else {
                stringResource(R.string.detail_schedule_desc)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            SoftChoicePill(
                text = stringResource(R.string.detail_schedule_off),
                selected = notBefore <= now,
                onClick = { onPick(0) },
                modifier = Modifier.weight(1f),
            )
            SoftChoicePill(
                text = stringResource(R.string.detail_schedule_30m),
                selected = false,
                onClick = { onPick(now + 30 * minute) },
                modifier = Modifier.weight(1f),
            )
            SoftChoicePill(
                text = stringResource(R.string.detail_schedule_1h),
                selected = false,
                onClick = { onPick(now + hour) },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            SoftChoicePill(
                text = stringResource(R.string.detail_schedule_3h),
                selected = false,
                onClick = { onPick(now + 3 * hour) },
                modifier = Modifier.weight(1f),
            )
            SoftChoicePill(
                text = stringResource(R.string.detail_schedule_morning),
                selected = false,
                onClick = { onPick(morning) },
                modifier = Modifier.weight(1f),
            )
        }
    }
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
                    ChecksumState.Idle -> SoftSmallButton(
                        text = stringResource(R.string.checksum_compute),
                        onClick = onCompute,
                        height = 34.dp,
                    )

                    ChecksumState.Running -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )

                    is ChecksumState.Done -> SoftSmallButton(
                        text = stringResource(R.string.checksum_again),
                        onClick = onCompute,
                        height = 34.dp,
                    )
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
private fun MapLegend(label: String, count: Int, color: androidx.compose.ui.graphics.Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(color),
        )
        Text(
            text = "$label ${ltr(count.toString())}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun CloudShareCard(
    state: CloudShareState,
    onStart: () -> Unit,
    onRetry: () -> Unit,
    onReset: () -> Unit,
    onOpenHost: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    SoftCard {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Icon(
                    imageVector = Icons.Rounded.Link,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.cloud_share_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            when {
                state is CloudShareState.Uploading -> {
                    val done = state.fraction >= 1f
                    Text(
                        text = if (done) {
                            stringResource(R.string.cloud_share_linking)
                        } else {
                            resourceFormat(
                                R.string.cloud_share_uploading,
                                (state.fraction * 100).toInt(),
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { if (done) 0f else state.fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = scheme.primary,
                        trackColor = scheme.surfaceVariant,
                    )
                }

                state is CloudShareState.Done -> {
                    val clipboard = LocalClipboardManager.current
                    var copied by remember { mutableStateOf(false) }
                    Text(
                        text = stringResource(R.string.cloud_share_ready),
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.secondary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = ltr(state.url),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    val oneUse = stringResource(R.string.cloud_share_one_use)
                    val details = if (state.expiresAt > 0) {
                        oneUse + " · " + stringResource(
                            R.string.cloud_share_expires,
                            ltr(formatDate(state.expiresAt)),
                        )
                    } else {
                        oneUse
                    }
                    val currentContext = LocalContext.current
                    Text(
                        text = details,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SoftPrimaryButton(
                            text = stringResource(
                                if (copied) R.string.cloud_share_copied else R.string.cloud_share_copy,
                            ),
                            height = 44.dp,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                clipboard.setText(AnnotatedString(state.url))
                                copied = true
                            },
                        )
                        SoftSecondaryButton(
                            text = stringResource(R.string.cloud_share_send),
                            icon = Icons.Rounded.Send,
                            height = 44.dp,
                            modifier = Modifier.weight(1f),
                            onClick = { shareLinkText(currentContext, state.url) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    SoftSmallButton(
                        text = stringResource(R.string.cloud_share_again),
                        height = 36.dp,
                        onClick = onReset,
                    )
                }

                state is CloudShareState.Failed -> {
                    Text(
                        text = cloudFailureText(state.reason),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (state.reason == CloudFailure.NO_HOST) {
                            SoftPrimaryButton(
                                text = stringResource(R.string.cloud_setup_host),
                                height = 44.dp,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenHost,
                            )
                        } else {
                            SoftPrimaryButton(
                                text = stringResource(R.string.cloud_share_retry),
                                height = 44.dp,
                                modifier = Modifier.weight(1f),
                                onClick = onRetry,
                            )
                        }
                        SoftSecondaryButton(
                            text = stringResource(R.string.cloud_share_again),
                            height = 44.dp,
                            modifier = Modifier.weight(1f),
                            onClick = onReset,
                        )
                    }
                }

                else -> {
                    Text(
                        text = stringResource(R.string.cloud_share_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    SoftPrimaryButton(
                        text = stringResource(R.string.cloud_share_action),
                        icon = Icons.Rounded.CloudUpload,
                        height = 46.dp,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onStart,
                    )
                }
            }
        }
    }
}

@Composable
private fun cloudFailureText(reason: CloudFailure): String = when (reason) {
    CloudFailure.NO_HOST -> stringResource(R.string.cloud_fail_no_host)
    CloudFailure.MISSING_FILE -> stringResource(R.string.cloud_fail_missing)
    CloudFailure.UNAUTHORIZED -> stringResource(R.string.cloud_fail_auth)
    CloudFailure.TOO_LARGE -> stringResource(R.string.cloud_fail_too_large)
    CloudFailure.SERVER -> stringResource(R.string.cloud_fail_server)
    CloudFailure.NETWORK -> stringResource(R.string.cloud_fail_network)
}

private fun shareLinkText(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, url)
    runCatching { context.startActivity(Intent.createChooser(intent, null)) }
}

@Composable
private fun PartCell(
    index: Int,
    total: Int,
    downloaded: Long,
    size: Long,
    done: Boolean,
    modifier: Modifier = Modifier,
) {
    val fraction = if (size > 0) {
        (downloaded.toFloat() / size).coerceIn(0f, 1f)
    } else if (done) {
        1f
    } else {
        0f
    }
    val active = !done && downloaded > 0
    val color = when {
        done -> MaterialTheme.colorScheme.secondary
        active -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = resourceFormat(R.string.part_label, index, total),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${(fraction * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = if (done) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = color,
            trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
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

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(22.dp)) {
                Text(
                    text = stringResource(R.string.server_profile_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.server_profile_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ua,
                        onValueChange = { ua = it },
                        label = { Text(stringResource(R.string.server_profile_ua)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = referer,
                        onValueChange = { referer = it },
                        label = { Text(stringResource(R.string.server_profile_referer)) },
                        placeholder = { Text("https://example.com/") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = cookies,
                        onValueChange = { cookies = it },
                        label = { Text(stringResource(R.string.server_profile_cookies)) },
                        maxLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftPrimaryButton(
                        text = stringResource(R.string.action_save),
                        height = 48.dp,
                        modifier = Modifier.weight(1f),
                        onClick = { onSave(ua.trim(), referer.trim(), cookies.trim()) },
                    )
                    SoftSecondaryButton(
                        text = stringResource(R.string.action_cancel),
                        height = 48.dp,
                        modifier = Modifier.weight(1f),
                        onClick = onDismiss,
                    )
                }
            }
        }
    }
}
