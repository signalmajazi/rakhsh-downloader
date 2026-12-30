package ir.rakhsh.dl.ui.downloads

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SortByAlpha
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.R
import ir.rakhsh.dl.data.model.Category
import ir.rakhsh.dl.data.model.DownloadItem
import ir.rakhsh.dl.data.model.DownloadStatus
import ir.rakhsh.dl.data.prefs.SortOrder
import ir.rakhsh.dl.ui.components.CategoryColors
import ir.rakhsh.dl.ui.components.DeleteDownloadDialog
import ir.rakhsh.dl.ui.components.DownloadRow
import ir.rakhsh.dl.ui.components.HeroHeader
import ir.rakhsh.dl.ui.components.RenameDialog
import ir.rakhsh.dl.ui.components.EmptyState
import ir.rakhsh.dl.ui.components.PinVerifyDialog
import ir.rakhsh.dl.ui.components.SoftActionDialog
import ir.rakhsh.dl.ui.components.SoftActionStyle
import ir.rakhsh.dl.ui.components.SoftCard
import ir.rakhsh.dl.ui.components.SoftChoicePill
import ir.rakhsh.dl.ui.components.SoftDialogAction
import ir.rakhsh.dl.ui.components.SoftIconButton
import ir.rakhsh.dl.ui.components.SoftRowCard
import ir.rakhsh.dl.ui.components.SoftTopBar
import ir.rakhsh.dl.ui.components.primaryGradientBrush
import ir.rakhsh.dl.storage.DownloadsFolder
import ir.rakhsh.dl.util.extractFirstUrl
import ir.rakhsh.dl.util.formatBytes
import ir.rakhsh.dl.util.formatSpeed
import ir.rakhsh.dl.util.ltr

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadsScreen(
    container: AppContainer,
    onOpenDetail: (Long) -> Unit,
    onAddClick: () -> Unit,
    onOpenStats: () -> Unit = {},
    onQuickPaste: (String) -> Unit = {},
) {
    val viewModel: DownloadsViewModel = viewModel(
        factory = viewModelFactory { initializer { DownloadsViewModel(container) } },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val undo by viewModel.undo.collectAsStateWithLifecycle()
    val messageRes by viewModel.message.collectAsStateWithLifecycle()
    val finished by viewModel.justFinished.collectAsStateWithLifecycle()
    val queueNames by viewModel.queueNames.collectAsStateWithLifecycle()

    var searchActive by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var showCleanup by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val haptics = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current
    val selection = remember { mutableStateListOf<Long>() }
    var selectionMode by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<DownloadItem?>(null) }
    var pendingBulkDelete by remember { mutableStateOf<List<Long>?>(null) }
    var pendingRename by remember { mutableStateOf<DownloadItem?>(null) }
    // A locked row's action is parked here until the app PIN confirms it.
    var pendingGate by remember { mutableStateOf<(() -> Unit)?>(null) }
    val lockSettings by container.lock.store.state.collectAsStateWithLifecycle()

    fun guardLocked(locked: Boolean, action: () -> Unit) {
        if (locked && lockSettings.hasPin) {
            pendingGate = action
        } else {
            action()
        }
    }

    val lockNeedPinText = stringResource(R.string.lock_need_pin)

    // The free-space figure only changes when a file lands, so keying it on the finished count
    // avoids hitting the file system on every progress tick.
    val freeSpace = remember(state.completedCount) { container.storage.freeSpaceBytes() }

    val snackbar = remember { SnackbarHostState() }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    fun toggleLock(item: DownloadItem) {
        if (item.locked) {
            guardLocked(true) { viewModel.setLocked(item.id, false) }
        } else if (!lockSettings.hasPin) {
            scope.launch { snackbar.showSnackbar(lockNeedPinText) }
        } else {
            viewModel.setLocked(item.id, true)
        }
    }

    // A download that was just added belongs at the top of the screen, not only at the top
    // of the list: scroll there once, without fighting the user afterwards.
    val newestId = state.items.maxOfOrNull { it.id }
    var seenNewest by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(newestId) {
        val current = newestId ?: return@LaunchedEffect
        val previous = seenNewest
        seenNewest = current
        if (previous != null && current > previous) {
            listState.animateScrollToItem(0)
        }
    }
    val deletedMessage = stringResource(R.string.toast_deleted)
    val undoLabel = stringResource(R.string.toast_undo)

    // Back leaves selection mode before it leaves the screen.
    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selection.clear()
    }

    val openLabel = stringResource(R.string.action_open)

    // The system notification lives at the top of the screen and is easy to miss, so a
    // finished download also shows up here with a one-tap open.
    LaunchedEffect(finished) {
        val done = finished ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = context.getString(R.string.toast_finished, done.fileName),
            actionLabel = openLabel,
            withDismissAction = true,
            duration = androidx.compose.material3.SnackbarDuration.Long,
        )
        viewModel.dismissFinished()
        if (result == SnackbarResult.ActionPerformed) viewModel.openFile(done.id)
    }

    LaunchedEffect(messageRes) {
        val res = messageRes ?: return@LaunchedEffect
        snackbar.showSnackbar(context.getString(res))
        viewModel.dismissMessage()
    }

    // A link opened from another app and queued in one tap says so here, so the jump to
    // this tab never looks like the download appeared out of nowhere.
    LaunchedEffect(Unit) {
        container.linkMessage.collect { res ->
            if (res == null) return@collect
            container.linkMessage.value = null
            snackbar.showSnackbar(context.getString(res))
        }
    }

    LaunchedEffect(undo) {
        if (undo == null) return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = deletedMessage,
            actionLabel = undoLabel,
            withDismissAction = true,
            duration = androidx.compose.material3.SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete() else viewModel.dismissUndo()
    }

    Scaffold(
                containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            if (selectionMode) {
                SoftTopBar {
                    SoftIconButton(
                        onClick = {
                            selectionMode = false
                            selection.clear()
                        },
                        icon = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.selected_count, selection.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    SoftIconButton(
                        onClick = {
                            val visibleIds = state.items.map { it.id }
                            if (selection.size == visibleIds.size) {
                                selection.clear()
                            } else {
                                selection.clear()
                                selection.addAll(visibleIds)
                            }
                        },
                        icon = Icons.Rounded.SelectAll,
                        contentDescription = stringResource(R.string.action_select_all),
                    )
                    Spacer(Modifier.width(6.dp))
                    SoftIconButton(
                        enabled = selection.isNotEmpty(),
                        onClick = {
                            val ids = selection.toList()
                            ids.forEach { viewModel.pause(it) }
                            selectionMode = false
                            selection.clear()
                        },
                        icon = Icons.Rounded.Pause,
                        contentDescription = stringResource(R.string.action_pause),
                    )
                    Spacer(Modifier.width(6.dp))
                    SoftIconButton(
                        enabled = selection.isNotEmpty(),
                        onClick = {
                            val ids = selection.toList()
                            ids.forEach { viewModel.resume(it) }
                            selectionMode = false
                            selection.clear()
                        },
                        icon = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.action_resume),
                    )
                    Spacer(Modifier.width(6.dp))
                    SoftIconButton(
                        enabled = selection.isNotEmpty(),
                        onClick = {
                            val ids = selection.toList()
                            selectionMode = false
                            selection.clear()
                            guardLocked(state.lockedIds.any { it in ids }) {
                                viewModel.shareMany(ids)
                            }
                        },
                        icon = Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.action_share_file),
                    )
                    Spacer(Modifier.width(6.dp))
                    SoftIconButton(
                        enabled = selection.isNotEmpty(),
                        onClick = {
                            val ids = selection.toList()
                            guardLocked(state.lockedIds.any { it in ids }) {
                                pendingBulkDelete = ids
                            }
                        },
                        icon = Icons.Rounded.DeleteSweep,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            } else if (searchActive) {
                SoftTopBar {
                    SearchField(
                        query = state.query,
                        onQueryChange = viewModel::setQuery,
                        onClose = {
                            viewModel.setQuery("")
                            searchActive = false
                            focusManager.clearFocus()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                SoftTopBar {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_store),
                        contentDescription = null,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (state.activeCount > 0) {
                                buildString {
                                    append(
                                        stringResource(
                                            R.string.notif_summary_title,
                                            state.activeCount,
                                        ),
                                    )
                                    if (state.totalSpeed > 0) {
                                        append(" · ")
                                        append(ltr(formatSpeed(state.totalSpeed)))
                                    }
                                }
                            } else {
                                stringResource(R.string.tab_downloads)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (state.activeCount > 0) {
                        SoftIconButton(
                            onClick = {
                                if (state.pausedAll) viewModel.resumeAll() else viewModel.pauseAll()
                            },
                            icon = if (state.pausedAll) {
                                Icons.Rounded.PlayArrow
                            } else {
                                Icons.Rounded.Pause
                            },
                            contentDescription = stringResource(
                                if (state.pausedAll) R.string.action_resume_all
                                else R.string.action_pause_all,
                            ),
                            highlighted = !state.pausedAll,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    SoftIconButton(
                        onClick = { searchActive = true },
                        icon = Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.action_search),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Box {
                        SoftIconButton(
                            onClick = { sortOpen = true },
                            icon = Icons.Rounded.Sort,
                            contentDescription = stringResource(R.string.action_sort),
                        )
                        DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                            SortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(sortLabel(order))) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = when (order) {
                                                SortOrder.NEWEST -> Icons.Outlined.Schedule
                                                SortOrder.OLDEST -> Icons.Outlined.History
                                                SortOrder.NAME -> Icons.Outlined.SortByAlpha
                                                SortOrder.SIZE -> Icons.Outlined.Storage
                                            },
                                            contentDescription = null,
                                        )
                                    },
                                    trailingIcon = {
                                        if (state.sortOrder == order) {
                                            Icon(Icons.Rounded.Check, contentDescription = null)
                                        }
                                    },
                                    onClick = {
                                        sortOpen = false
                                        viewModel.setSortOrder(order)
                                    },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Box {
                        SoftIconButton(
                            onClick = { menuOpen = true },
                            icon = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.action_more),
                        )
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_open_download_folder)) },
                                leadingIcon = {
                                    Icon(Icons.Outlined.FolderOpen, contentDescription = null)
                                },
                                onClick = {
                                    menuOpen = false
                                    scope.launch { openDownloadsFolder(context, container, snackbar) }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.stats_title)) },
                                leadingIcon = {
                                    Icon(Icons.Outlined.BarChart, contentDescription = null)
                                },
                                onClick = {
                                    menuOpen = false
                                    onOpenStats()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_clear_completed)) },
                                leadingIcon = {
                                    Icon(Icons.Outlined.CleaningServices, contentDescription = null)
                                },
                                onClick = {
                                    menuOpen = false
                                    confirmClear = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_delete_all)) },
                                leadingIcon = {
                                    Icon(Icons.Outlined.DeleteSweep, contentDescription = null)
                                },
                                onClick = {
                                    menuOpen = false
                                    confirmDeleteAll = true
                                },
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (!selectionMode) {
                val shape = RoundedCornerShape(18.dp)
                Row(
                    modifier = Modifier
                        .height(54.dp)
                        .clip(shape)
                        .background(primaryGradientBrush())
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), shape)
                        // Long-press skips the form entirely: the clipboard link is queued at once.
                        .combinedClickable(
                            onClick = onAddClick,
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                val clip = clipboard.getText()?.text?.toString()
                                val link = extractFirstUrl(clip)
                                if (link != null) {
                                    onQuickPaste(link)
                                } else {
                                    onAddClick()
                                }
                            },
                        )
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_add),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                    )
                }
            }
        },
    ) { padding ->
        val archiveOnly = state.filter == DownloadFilter.ALL &&
            state.completedCount > 0 &&
            state.query.isBlank()
        val showEmpty = state.items.isEmpty() && !state.loading && !archiveOnly

        // One list for the whole page: the status card scrolls away with the rows, and the
        // filters stay pinned under the title. Nothing jumps when the content changes.
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(if (state.compact) 6.dp else 10.dp),
        ) {
            if (!selectionMode) {
                item(key = "hero") {
                    HeroHeader(
                        activeCount = (state.activeCount - state.queuedCount).coerceAtLeast(0),
                        queuedCount = state.queuedCount,
                        speedBps = state.totalSpeed,
                        progress = state.activeProgress,
                        freeSpaceBytes = freeSpace,
                        pausedAll = state.pausedAll,
                        waitingForSchedule = state.waitingForSchedule,
                        etaSeconds = state.activeEtaSeconds,
                        onTogglePause = {
                            if (state.pausedAll) viewModel.resumeAll() else viewModel.pauseAll()
                        },
                        onAddClick = onAddClick,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
                    )
                }
            }

            // Finished rows whose file vanished can pile up silently; offer one place
            // to either clear them or fetch them again.
            if (state.missingIds.isNotEmpty() && !selectionMode) {
                item(key = "missing-cleanup") {
                    SoftCard(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .clickable { showCleanup = true },
                        shape = 20.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CleaningServices,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(
                                        R.string.missing_cleanup_title,
                                        state.missingIds.size,
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(R.string.missing_cleanup_desc),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.missing_cleanup_action),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            if (state.waitingForNetwork && !selectionMode) {
                item(key = "network") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.network_waiting),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            if (state.waitingForSchedule && !selectionMode) {
                item(key = "schedule") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.schedule_waiting),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            // A quiet warning only when the disk is genuinely close to full.
            if (freeSpace in 1 until LOW_SPACE_BYTES && !selectionMode) {
                item(key = "low-space") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Text(
                            text = stringResource(
                                R.string.low_space_warning,
                                ltr(formatBytes(freeSpace)),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            if (state.showOnboarding && !selectionMode) {
                item(key = "onboarding") {
                    SoftCard(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        shape = 20.dp,
                    ) {
                      Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(width = 4.dp, height = 16.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(primaryGradientBrush()),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.onboarding_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = viewModel::dismissOnboarding) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.onboarding_dismiss),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.onboarding_tip_paste),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.onboarding_tip_share),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.onboarding_tip_ring),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                    }
                }
            }

            if (!selectionMode) {
                stickyHeader(key = "filters") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.72f)),
                    ) {
                        FilterRow(
                            selected = state.filter,
                            counts = state.filterCounts,
                            onSelect = viewModel::setFilter,
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                        if (state.categoryCounts.size > 1) {
                            CategoryRow(
                                counts = state.categoryCounts,
                                selected = state.category,
                                onSelect = viewModel::setCategory,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                        if (queueNames.isNotEmpty() || state.queue != null) {
                            QueueRow(
                                names = queueNames,
                                selected = state.queue,
                                onSelect = viewModel::setQueue,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                    }
                }
            }

            if (state.query.isNotBlank()) {
                item(key = "search-summary") {
                    Text(
                        text = stringResource(R.string.search_results, state.items.size, state.query.trim()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }

            if (showEmpty) {
                item(key = "empty") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(380.dp),
                    ) {
                        val emptyTitle = if (state.query.isNotBlank()) {
                            R.string.search_no_results
                        } else when (state.filter) {
                            DownloadFilter.ACTIVE -> R.string.empty_active_title
                            DownloadFilter.PAUSED -> R.string.empty_paused_title
                            DownloadFilter.FAILED -> R.string.empty_failed_title
                            DownloadFilter.ALL -> R.string.empty_title
                        }
                        val emptySubtitle = if (state.query.isNotBlank()) {
                            R.string.search_no_results_hint
                        } else when (state.filter) {
                            DownloadFilter.ACTIVE -> R.string.empty_active_subtitle
                            DownloadFilter.PAUSED -> R.string.empty_paused_subtitle
                            DownloadFilter.FAILED -> R.string.empty_failed_subtitle
                            DownloadFilter.ALL -> R.string.empty_subtitle
                        }
                        EmptyState(
                            title = stringResource(emptyTitle),
                            subtitle = stringResource(emptySubtitle),
                            actionLabel = stringResource(R.string.empty_cta),
                            onAction = onAddClick,
                        )
                    }
                }
            } else {
                // The archive control sits above the rows, where the eye starts.
                if (state.filter == DownloadFilter.ALL && state.completedCount > 0) {
                    item(key = "finished-toggle") {
                        Box(Modifier.padding(horizontal = 16.dp)) {
                            FinishedToggle(
                                count = state.completedCount,
                                shown = state.showCompleted,
                                onClick = viewModel::toggleShowCompleted,
                            )
                        }
                    }
                }

                items(items = state.items, key = { it.id }) { item ->
                    DownloadRow(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .animateItem(),
                        item = item,
                        selected = selection.contains(item.id),
                        selecting = selectionMode,
                        onLongPress = {
                            if (selectionMode) {
                                if (selection.contains(item.id)) selection.remove(item.id) else selection.add(item.id)
                                if (selection.isEmpty()) selectionMode = false
                            } else {
                                selectionMode = true
                                selection.add(item.id)
                            }
                        },
                        onOpen = { onOpenDetail(item.id) },
                        onPause = { viewModel.pause(item.id) },
                        onResume = { viewModel.resume(item.id) },
                        onRetry = { viewModel.retry(item.id) },
                        onRetryOriginal = { viewModel.retryFromOriginal(item.id) },
                        onCancel = { viewModel.cancel(item.id) },
                        onDelete = {
                            guardLocked(item.locked) { pendingDelete = item }
                        },
                        onRedownload = {
                            guardLocked(item.locked) { viewModel.redownload(item) }
                        },
                        onOpenFile = {
                            if (item.status == DownloadStatus.COMPLETED) {
                                guardLocked(item.locked) { viewModel.openFile(item.id) }
                            }
                        },
                        onShowInFolder = {
                            guardLocked(item.locked) { viewModel.showInFolder(item.id) }
                        },
                        onShare = {
                            guardLocked(item.locked) { viewModel.shareFile(item.id) }
                        },
                        onExtract = {
                            guardLocked(item.locked) { viewModel.extractZip(item.id) }
                        },
                        onRename = {
                            guardLocked(item.locked) { pendingRename = item }
                        },
                        onTogglePin = { viewModel.togglePin(item.id, !item.pinned) },
                        onToggleLock = { toggleLock(item) },
                        compact = state.compact,
                    )
                }
            }
        }
    }

    pendingRename?.let { item ->
        RenameDialog(
            fileName = item.fileName,
            onDismiss = { pendingRename = null },
            onConfirm = { newName ->
                pendingRename = null
                viewModel.rename(item.id, newName)
            },
        )
    }

    if (showCleanup && state.missingIds.isNotEmpty()) {
        val missing = state.missingIds.toList()
        SoftActionDialog(
            onDismiss = { showCleanup = false },
            title = stringResource(R.string.missing_cleanup_title, missing.size),
            body = stringResource(R.string.missing_cleanup_body, missing.size),
            actions = listOf(
                SoftDialogAction(
                    text = stringResource(R.string.missing_cleanup_redownload),
                    style = SoftActionStyle.PRIMARY,
                ) {
                    showCleanup = false
                    guardLocked(state.lockedIds.any { it in missing }) {
                        viewModel.redownloadMissing(missing)
                    }
                },
                SoftDialogAction(
                    text = stringResource(R.string.missing_cleanup_delete),
                    style = SoftActionStyle.DANGER,
                ) {
                    showCleanup = false
                    guardLocked(state.lockedIds.any { it in missing }) {
                        viewModel.deleteMissing(missing)
                    }
                },
                SoftDialogAction(
                    text = stringResource(R.string.action_cancel),
                    style = SoftActionStyle.SECONDARY,
                ) {
                    showCleanup = false
                },
            ),
        )
    }

    pendingBulkDelete?.let { ids ->
        val selectedItems = state.items.filter { it.id in ids }
        DeleteDownloadDialog(
            fileName = selectedItems.firstOrNull()?.fileName.orEmpty(),
            fileCount = ids.size,
            hasFile = selectedItems.any { it.status == DownloadStatus.COMPLETED },
            onDismiss = { pendingBulkDelete = null },
            onRowOnly = {
                pendingBulkDelete = null
                viewModel.deleteMany(ids, deleteFile = false)
                selectionMode = false
                selection.clear()
            },
            onWithFile = {
                pendingBulkDelete = null
                viewModel.deleteMany(ids, deleteFile = true)
                selectionMode = false
                selection.clear()
            },
        )
    }

    pendingDelete?.let { item ->
        DeleteDownloadDialog(
            fileName = item.fileName,
            hasFile = item.status == DownloadStatus.COMPLETED,
            onDismiss = { pendingDelete = null },
            onRowOnly = {
                pendingDelete = null
                viewModel.delete(item.id)
            },
            onWithFile = {
                pendingDelete = null
                viewModel.deleteWithFile(item.id)
            },
        )
    }

    if (confirmDeleteAll) {
        SoftActionDialog(
            onDismiss = { confirmDeleteAll = false },
            title = stringResource(R.string.delete_all_title),
            body = stringResource(R.string.delete_all_body),
            actions = listOf(
                SoftDialogAction(
                    text = stringResource(R.string.clear_completed_rows),
                    style = SoftActionStyle.PRIMARY,
                ) {
                    confirmDeleteAll = false
                    guardLocked(state.items.any { it.locked }) {
                        viewModel.deleteAll(deleteFiles = false)
                    }
                },
                SoftDialogAction(
                    text = stringResource(R.string.clear_completed_files),
                    style = SoftActionStyle.DANGER,
                ) {
                    confirmDeleteAll = false
                    guardLocked(state.items.any { it.locked }) {
                        viewModel.deleteAll(deleteFiles = true)
                    }
                },
                SoftDialogAction(
                    text = stringResource(R.string.action_cancel),
                    style = SoftActionStyle.SECONDARY,
                ) {
                    confirmDeleteAll = false
                },
            ),
        )
    }

    if (confirmClear) {
        SoftActionDialog(
            onDismiss = { confirmClear = false },
            title = stringResource(R.string.clear_completed_title),
            body = stringResource(R.string.clear_completed_body),
            actions = listOf(
                SoftDialogAction(
                    text = stringResource(R.string.clear_completed_rows),
                    style = SoftActionStyle.PRIMARY,
                ) {
                    confirmClear = false
                    guardLocked(state.items.any { it.locked && it.status == DownloadStatus.COMPLETED }) {
                        viewModel.clearCompleted(deleteFiles = false)
                    }
                },
                SoftDialogAction(
                    text = stringResource(R.string.clear_completed_files),
                    style = SoftActionStyle.DANGER,
                ) {
                    confirmClear = false
                    guardLocked(state.items.any { it.locked && it.status == DownloadStatus.COMPLETED }) {
                        viewModel.clearCompleted(deleteFiles = true)
                    }
                },
                SoftDialogAction(
                    text = stringResource(R.string.action_cancel),
                    style = SoftActionStyle.SECONDARY,
                ) {
                    confirmClear = false
                },
            ),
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

private fun sortLabel(order: SortOrder): Int = when (order) {
    SortOrder.NEWEST -> R.string.sort_newest
    SortOrder.OLDEST -> R.string.sort_oldest
    SortOrder.NAME -> R.string.sort_name
    SortOrder.SIZE -> R.string.sort_size
}

@Composable
private fun FilterRow(
    selected: DownloadFilter,
    counts: Map<DownloadFilter, Int>,
    onSelect: (DownloadFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Finished downloads are not a tab any more; they live folded under the list.
    val options = listOf(
        DownloadFilter.ALL to R.string.filter_all,
        DownloadFilter.ACTIVE to R.string.filter_active,
        DownloadFilter.PAUSED to R.string.filter_paused,
        DownloadFilter.FAILED to R.string.filter_failed,
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (filter, label) ->
            val count = counts[filter] ?: 0
            SoftChoicePill(
                text = if (count > 0) {
                    stringResource(R.string.filter_with_count, stringResource(label), count)
                } else {
                    stringResource(label)
                },
                selected = selected == filter,
                onClick = { onSelect(filter) },
            )
        }
    }
}

/** One quiet row that unfolds the archive instead of giving it a tab of its own. */
@Composable
private fun FinishedToggle(count: Int, shown: Boolean, onClick: () -> Unit) {
    SoftRowCard(onClick = onClick, shape = 18.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = if (shown) {
                    stringResource(R.string.finished_header, count)
                } else {
                    stringResource(R.string.show_finished, count)
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (shown) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun CategoryRow(
    counts: Map<Category, Int>,
    selected: Category?,
    onSelect: (Category?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        counts.entries
            .sortedByDescending { it.value }
            .forEach { (category, count) ->
                val color = CategoryColors.of(category)
                SoftChoicePill(
                    text = "${categoryLabel(category)} · $count",
                    selected = selected == category,
                    onClick = { onSelect(category) },
                    dotColor = color,
                )
            }
    }
}

/** Named queues show up only once something was queued with a name. */
@Composable
private fun QueueRow(
    names: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SoftChoicePill(
            text = stringResource(R.string.filter_all),
            selected = selected == null,
            onClick = { onSelect(null) },
        )
        names.forEach { name ->
            SoftChoicePill(
                text = name,
                selected = selected == name,
                onClick = { onSelect(name) },
                dotColor = MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

@Composable
private fun categoryLabel(category: Category): String = when (category) {
    Category.VIDEO -> stringResource(R.string.category_video)
    Category.MUSIC -> stringResource(R.string.category_music)
    Category.IMAGE -> stringResource(R.string.category_image)
    Category.DOCUMENT -> stringResource(R.string.category_document)
    Category.ARCHIVE -> stringResource(R.string.category_archive)
    Category.APK -> stringResource(R.string.category_apk)
    Category.OTHER -> stringResource(R.string.category_other)
}

/** Below this much free space the list shows a gentle warning instead of waiting for a failure. */
private const val LOW_SPACE_BYTES = 512L * 1024 * 1024

/** Search is the whole screen's job, so the field is a soft pill instead of a form input. */
@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outline.copy(alpha = 0.3f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .height(48.dp)
                .padding(start = 14.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                cursorBrush = SolidColor(scheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focus),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.search_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                                maxLines = 1,
                            )
                        }
                        inner()
                    }
                },
            )
            if (query.isNotEmpty()) {
                SoftIconButton(
                    onClick = { onQueryChange("") },
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.search_clear),
                    size = 34.dp,
                )
                Spacer(Modifier.width(4.dp))
            }
            SoftIconButton(
                onClick = onClose,
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.search_close),
                size = 34.dp,
            )
        }
    }
}

/**
 * Opens the download folder in whatever file manager the phone has. When nothing at all
 * accepts the folder, its path is copied so the trip is not wasted.
 */
private suspend fun openDownloadsFolder(
    context: android.content.Context,
    container: AppContainer,
    snackbar: SnackbarHostState,
) {
    val settings = container.settings.settings.first()
    val folder = settings.downloadFolder.ifBlank { "Rakhsh" }
    val opened = DownloadsFolder.open(context, settings.downloadTreeUri, folder)
    if (!opened) {
        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
        clipboard?.setPrimaryClip(
            android.content.ClipData.newPlainText("folder", "Download/$folder"),
        )
        snackbar.showSnackbar(context.getString(R.string.folder_path_copied))
    }
}
