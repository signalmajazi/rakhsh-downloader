package ir.rakhsh.dl.ui.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.data.db.DownloadEntity
import ir.rakhsh.dl.data.model.Category
import ir.rakhsh.dl.data.model.DownloadItem
import ir.rakhsh.dl.data.model.DownloadRequest
import ir.rakhsh.dl.data.model.DownloadStatus
import ir.rakhsh.dl.R
import ir.rakhsh.dl.data.prefs.SortOrder
import ir.rakhsh.dl.engine.FinishedDownload
import ir.rakhsh.dl.storage.FileAction
import ir.rakhsh.dl.storage.FileActions
import ir.rakhsh.dl.storage.FileActionResult
import ir.rakhsh.dl.storage.ZipExtractor
import ir.rakhsh.dl.util.SearchText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DownloadFilter { ALL, ACTIVE, PAUSED, FAILED }

private data class QueueState(
    val pausedAll: Boolean,
    val parts: Map<Long, List<ir.rakhsh.dl.data.db.DownloadPartEntity>>,
    val settings: ir.rakhsh.dl.data.prefs.AppSettings,
    val waitingForSchedule: Boolean,
    val waitingForNetwork: Boolean,
)

private data class ViewFilters(
    val filter: DownloadFilter,
    val query: String,
    val category: Category?,
    val showCompleted: Boolean,
    val queue: String?,
)

data class DownloadsUiState(
    val items: List<DownloadItem> = emptyList(),
    val filter: DownloadFilter = DownloadFilter.ALL,
    /** Finished downloads stay folded away until the user asks for them. */
    val showCompleted: Boolean = true,
    val hiddenCompletedCount: Int = 0,
    val filterCounts: Map<DownloadFilter, Int> = emptyMap(),
    val category: Category? = null,
    val queue: String? = null,
    val query: String = "",
    val activeCount: Int = 0,
    val totalSpeed: Long = 0,
    val pausedAll: Boolean = false,
    val compact: Boolean = false,
    val sortOrder: SortOrder = SortOrder.NEWEST,
    val confirmDelete: Boolean = true,
    val waitingForSchedule: Boolean = false,
    val waitingForNetwork: Boolean = false,
    val queuedCount: Int = 0,
    val completedCount: Int = 0,
    val completedBytes: Long = 0,
    val activeProgress: Float = 0f,
    /** Whole seconds left for the running downloads, or null while the speed is unknown. */
    val activeEtaSeconds: Long? = null,
    val categoryCounts: Map<Category, Int> = emptyMap(),
    val loading: Boolean = true,
    /** Show the first-run tips card until the user dismisses it. */
    val showOnboarding: Boolean = false,
)

class DownloadsViewModel(private val container: AppContainer) : ViewModel() {

    private val filter = MutableStateFlow(DownloadFilter.ALL)
    private val query = MutableStateFlow("")
    private val category = MutableStateFlow<Category?>(null)
    private val showCompleted = MutableStateFlow(true)
    private val queue = MutableStateFlow<String?>(null)

    /** Distinct queue names in use, offered as chips on the list. */
    val queueNames: StateFlow<List<String>> = container.dao.observeQueueNames()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _undo = MutableStateFlow<DownloadEntity?>(null)
    val undo: StateFlow<DownloadEntity?> = _undo

    /** A short sentence shown in the snackbar; null clears it. */
    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message

    /** The newest finished download, shown as an in-app banner with an open action. */
    private val _justFinished = MutableStateFlow<FinishedDownload?>(null)
    val justFinished: StateFlow<FinishedDownload?> = _justFinished

    private val rowsAndParts = combine(
        container.dao.observeAll(),
        container.dao.observeActiveParts(),
    ) { rows, parts -> rows to parts.groupBy { it.downloadId } }

    private val viewFilters = combine(filter, query, category, showCompleted, queue) { f, q, c, s, queueName ->
        ViewFilters(f, q, c, s, queueName)
    }

    val state: StateFlow<DownloadsUiState> = combine(
        rowsAndParts,
        container.manager.live,
        viewFilters,
        combine(
            container.manager.pausedAll,
            container.manager.parts,
            container.settings.settings,
            container.manager.waitingForSchedule,
            container.manager.waitingForNetwork,
        ) { paused, liveParts, settings, waiting, waitingNet ->
            QueueState(paused, liveParts, settings, waiting, waitingNet)
        },
    ) { rowsAndParts, live, filters, queue ->
        val currentFilter = filters.filter
        val currentQuery = filters.query
        val currentCategory = filters.category
        val currentShowCompleted = filters.showCompleted
        val currentQueue = filters.queue
        val (rows, storedParts) = rowsAndParts
        val pausedAll = queue.pausedAll
        val liveParts = queue.parts
        val settings = queue.settings
        val all = rows.map { entity ->
            DownloadItem.from(entity, live[entity.id], liveParts[entity.id] ?: storedParts[entity.id])
        }
        val matching = all
            .filter { matchesFilter(it, currentFilter) && matchesQuery(it, currentQuery) }
            .filter { currentCategory == null || it.category == currentCategory }
            .filter { currentQueue == null || it.queueName == currentQueue }

        // One straight order, newest first: a download that was just added lands at the top,
        // not at the bottom under a pile of finished files. The sort menu still overrides it.
        val visible = matching
            .filter {
                currentFilter != DownloadFilter.ALL ||
                    currentQuery.isNotBlank() ||
                    currentShowCompleted ||
                    it.status != DownloadStatus.COMPLETED
            }
            .sortedWith(compareByDescending<DownloadItem> { it.pinned }.then(comparatorFor(settings.sortOrder)))

        val hiddenCompleted = if (currentFilter == DownloadFilter.ALL && !currentShowCompleted) {
            matching.count { it.status == DownloadStatus.COMPLETED }
        } else {
            0
        }

        val filterCounts = mapOf(
            DownloadFilter.ALL to (matching.size - hiddenCompleted),
            DownloadFilter.ACTIVE to matching.count {
                it.status == DownloadStatus.QUEUED ||
                    it.status == DownloadStatus.CONNECTING ||
                    it.status == DownloadStatus.DOWNLOADING
            },
            DownloadFilter.PAUSED to matching.count { it.status == DownloadStatus.PAUSED },
            DownloadFilter.FAILED to matching.count {
                it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED
            },
        )

        val completed = all.filter { it.status == DownloadStatus.COMPLETED }
        val active = all.filter { it.status.isActive && it.total > 0 }
        val activeDownloaded = active.sumOf { it.downloaded }
        val activeTotal = active.sumOf { it.total }

        DownloadsUiState(
            items = visible,
            filter = currentFilter,
            showCompleted = currentShowCompleted,
            hiddenCompletedCount = hiddenCompleted,
            filterCounts = filterCounts,
            category = currentCategory,
            queue = currentQueue,
            query = currentQuery,
            activeCount = all.count { it.status.isActive || it.status == DownloadStatus.QUEUED },
            totalSpeed = all.filter { it.status.isActive }.sumOf { it.speedBps },
            pausedAll = pausedAll,
            compact = settings.compactList,
            sortOrder = settings.sortOrder,
            confirmDelete = settings.confirmDelete,
            waitingForSchedule = queue.waitingForSchedule,
            waitingForNetwork = queue.waitingForNetwork,
            queuedCount = all.count { it.status == DownloadStatus.QUEUED },
            completedCount = completed.size,
            completedBytes = completed.sumOf { if (it.total > 0) it.total else it.downloaded },
            activeProgress = if (activeTotal > 0) {
                (activeDownloaded.toFloat() / activeTotal).coerceIn(0f, 1f)
            } else {
                0f
            },
            activeEtaSeconds = run {
                val remaining = activeTotal - activeDownloaded
                val speed = all.filter { it.status.isActive }.sumOf { it.speedBps }
                if (remaining > 0 && speed > 0) remaining / speed else null
            },
            categoryCounts = all.groupingBy { it.category }.eachCount(),
            loading = false,
            showOnboarding = !settings.onboardingDone && all.isEmpty(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DownloadsUiState())

    fun setFilter(value: DownloadFilter) {
        filter.value = value
    }

    fun setQuery(value: String) {
        query.value = value
    }

    fun dismissOnboarding() = viewModelScope.launch {
        container.settings.setOnboardingDone(true)
    }

    fun toggleShowCompleted() {
        showCompleted.value = !showCompleted.value
    }

    fun setCategory(value: Category?) {
        category.value = if (category.value == value) null else value
        if (category.value != null) queue.value = null
    }

    fun setQueue(value: String?) {
        queue.value = if (queue.value == value) null else value
        if (queue.value != null) category.value = null
    }

    fun setSortOrder(value: SortOrder) = viewModelScope.launch {
        container.settings.setSortOrder(value)
    }

    fun pause(id: Long) = viewModelScope.launch { container.manager.pause(id) }

    fun resume(id: Long) = viewModelScope.launch { container.manager.resume(id) }

    fun retry(id: Long) = viewModelScope.launch { container.manager.retry(id) }

    /** Starts over from the saved link, discarding anything the failed attempt learned. */
    fun retryFromOriginal(id: Long) = viewModelScope.launch { container.manager.retryFromOriginal(id) }

    fun cancel(id: Long) = viewModelScope.launch { container.manager.cancel(id) }

    /** Flips the pin flag; pinned rows stay on top of every sort order. */
    fun togglePin(id: Long, pinned: Boolean) = viewModelScope.launch {
        runCatching { container.dao.updatePinned(id, pinned) }
    }

    fun openFile(id: Long) = performFileAction(id, FileAction.OPEN)

    fun showInFolder(id: Long) = performFileAction(id, FileAction.SHOW_IN_FOLDER)

    /** One tap on a finished row opens the system share sheet for the file. */
    fun shareFile(id: Long) = performFileAction(id, FileAction.SHARE)

    /**
     * Unpacks a finished ZIP into "<name> (extracted)" beside the other downloads.
     * Runs off the main thread because even a modest archive has many entries.
     */
    fun extractZip(id: Long) = viewModelScope.launch {
        kotlinx.coroutines.delay(180)
        val entity = container.dao.getById(id) ?: return@launch
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            ZipExtractor.extract(container.context, container.storage, entity)
        }
        _message.value = if (result.ok) R.string.zip_extracted else R.string.zip_extract_failed
    }

    fun dismissMessage() {
        _message.value = null
    }

    fun dismissFinished() {
        _justFinished.value = null
    }

    init {
        // The system notification is easy to miss while the app is open, so the list also
        // says "downloaded" and offers to open the file straight away.
        viewModelScope.launch {
            container.manager.completed.collect { _justFinished.value = it }
        }
    }

    /**
     * Runs the same file action the detail page uses, then reports the outcome once.
     * Nothing is printed to the log: the user either sees the file or a sentence saying why.
     */
    private fun performFileAction(id: Long, action: FileAction) = viewModelScope.launch {
        // The row menu is still closing; give it a beat so the launch is not swallowed.
        kotlinx.coroutines.delay(180)
        val entity = container.dao.getById(id) ?: return@launch
        _message.value = when (FileActions.perform(container.context, entity, action)) {
            is FileActionResult.Done -> null
            is FileActionResult.Missing -> R.string.file_missing
            is FileActionResult.NoApp -> R.string.file_no_app
            is FileActionResult.Copied -> R.string.folder_path_copied
            is FileActionResult.OpenedFolder -> R.string.apk_open_in_files
        }
    }

    /** Queues the same address again, e.g. after the file was deleted or changed upstream. */
    fun redownload(item: DownloadItem) = viewModelScope.launch {
        container.manager.enqueue(
            DownloadRequest(
                url = item.url,
                fileName = item.fileName,
                category = item.category,
            ),
        )
    }

    fun delete(id: Long) = viewModelScope.launch {
        _undo.value = container.manager.delete(id, deleteFile = false)
    }

    fun deleteWithFile(id: Long) = viewModelScope.launch {
        container.manager.delete(id, deleteFile = true)
        _undo.value = null
    }

    fun undoDelete() = viewModelScope.launch {
        _undo.value?.let { container.manager.restoreRow(it) }
        _undo.value = null
    }

    fun dismissUndo() {
        _undo.value = null
    }

    fun clearCompleted(deleteFiles: Boolean) = viewModelScope.launch {
        container.manager.clearCompleted(deleteFiles)
    }

    fun deleteAll(deleteFiles: Boolean) = viewModelScope.launch {
        container.manager.deleteAll(deleteFiles)
    }

    fun pauseAll() = viewModelScope.launch { container.manager.pauseAll() }

    fun resumeAll() = viewModelScope.launch { container.manager.resumeAll() }

    private fun matchesFilter(item: DownloadItem, value: DownloadFilter): Boolean = when (value) {
        DownloadFilter.ALL -> true
        DownloadFilter.ACTIVE -> item.status == DownloadStatus.QUEUED ||
            item.status == DownloadStatus.CONNECTING ||
            item.status == DownloadStatus.DOWNLOADING
        DownloadFilter.PAUSED -> item.status == DownloadStatus.PAUSED
        DownloadFilter.FAILED -> item.status == DownloadStatus.FAILED ||
            item.status == DownloadStatus.CANCELED
    }

    private fun matchesQuery(item: DownloadItem, value: String): Boolean =
        value.isBlank() ||
            SearchText.matches(item.fileName, value) ||
            SearchText.matches(item.url, value)

    private fun comparatorFor(order: SortOrder): Comparator<DownloadItem> = when (order) {
        SortOrder.NEWEST -> compareByDescending { it.createdAt }
        SortOrder.OLDEST -> compareBy { it.createdAt }
        SortOrder.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.fileName }
        SortOrder.SIZE -> compareByDescending { it.total }
    }
}
