package ir.rakhsh.dl.engine

import android.content.Context
import ir.rakhsh.dl.data.db.DownloadDao
import ir.rakhsh.dl.data.db.DownloadEntity
import ir.rakhsh.dl.data.db.DownloadPartEntity
import ir.rakhsh.dl.data.model.Category
import ir.rakhsh.dl.data.model.DownloadRequest
import ir.rakhsh.dl.data.model.DownloadStatus
import ir.rakhsh.dl.data.model.LiveProgress
import ir.rakhsh.dl.data.prefs.AppSettings
import ir.rakhsh.dl.data.prefs.SettingsRepository
import ir.rakhsh.dl.engine.dash.DashDownloader
import ir.rakhsh.dl.engine.dash.DashManifest
import ir.rakhsh.dl.engine.hls.HlsDownloader
import ir.rakhsh.dl.engine.hls.HlsManifest
import ir.rakhsh.dl.storage.StorageManager
import ir.rakhsh.dl.util.ForegroundState
import ir.rakhsh.dl.util.NetworkState
import ir.rakhsh.dl.util.PowerState
import ir.rakhsh.dl.util.SchedulePolicy
import ir.rakhsh.dl.util.WaitPolicy
import ir.rakhsh.dl.util.categoryFor
import ir.rakhsh.dl.util.fileNameFromUrl
import java.io.File
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Owns the queue: which downloads run, which wait, and how their state reaches the database.
 * The engine only moves bytes; everything about ordering and lifecycle lives here.
 */
class DownloadManager(
    private val context: Context,
    private val dao: DownloadDao,
    private val settings: SettingsRepository,
    private val engine: DownloadEngine,
    private val storage: StorageManager,
    private val notifier: Notifier,
    private val network: NetworkState,
    private val probe: HttpProbe,
    private val hls: HlsDownloader,
    private val dash: DashDownloader,
    private val power: PowerState = PowerState(context),
    private val foreground: ForegroundState = ForegroundState(context),
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = ConcurrentHashMap<Long, Job>()
    private val latestParts = ConcurrentHashMap<Long, List<DownloadPartEntity>>()
    private val lastPersist = ConcurrentHashMap<Long, Long>()
    private val dbMutex = Mutex()
    private val pumpMutex = Mutex()
    private var scheduleTicker: Job? = null

    private val _live = MutableStateFlow<Map<Long, LiveProgress>>(emptyMap())
    val live: StateFlow<Map<Long, LiveProgress>> = _live.asStateFlow()

    /** Live part slices per download, refreshed several times a second for the segmented bars. */
    private val _parts = MutableStateFlow<Map<Long, List<DownloadPartEntity>>>(emptyMap())
    val parts: StateFlow<Map<Long, List<DownloadPartEntity>>> = _parts.asStateFlow()

    private val _pausedAll = MutableStateFlow(false)
    val pausedAll: StateFlow<Boolean> = _pausedAll.asStateFlow()

    /** Rows stopped by the global "pause all", so "resume all" never wakes a user's own pauses. */
    private val pausedByAll = ConcurrentHashMap.newKeySet<Long>()

    /**
     * Fires once per finished download. The system notification is easy to miss while the
     * app is open, so the list also shows a banner with an open action.
     */
    private val _completed = MutableSharedFlow<FinishedDownload>(extraBufferCapacity = 8)
    val completed: SharedFlow<FinishedDownload> = _completed.asSharedFlow()

    /** True when a schedule window is currently blocking the queue. */
    private val _waitingForSchedule = MutableStateFlow(false)
    val waitingForSchedule: StateFlow<Boolean> = _waitingForSchedule.asStateFlow()

    fun restore() {
        scope.launch {
            dao.requeueStale()
            val config = settings.settings.first()
            if (config.autoResume) pump()
        }
        startScheduleTicker()
    }

    /**
     * A minute is fine-grained enough for an hourly window and cheap enough to leave running.
     * Outside the window the queue sweep parks active jobs as "waiting" (queued), so they
     * pick up on their own the moment the window opens again — no user action needed.
     */
    private fun startScheduleTicker() {
        if (scheduleTicker?.isActive == true) return
        scheduleTicker = scope.launch {
            while (isActive) {
                delay(SCHEDULE_TICK_MS)
                // Also picks up rows waiting for Wi-Fi or the charger on their own.
                pump()
            }
        }
    }

    /**
     * Resolves what the link actually is before it becomes a row, so the list shows the real
     * file name, size and category from the first moment — not "download-1723..." forever.
     */
    suspend fun enqueue(request: DownloadRequest): Long {
        val config = settings.settings.first()
        val treeUri = request.treeUri ?: runCatching {
            settings.settings.first().downloadTreeUri.takeIf { it.isNotBlank() }
        }.getOrNull()
        // The form usually answered these questions already; only ask again when it did not.
        val known = request.knownLength > 0
        val probed = if (known) {
            null
        } else {
            runCatching { probe.probe(request.url, config.userAgent) }.getOrNull()
        }

        val name = request.fileName?.takeIf { it.isNotBlank() }
            ?: probed?.fileName
            ?: fileNameFromUrl(request.url)
            ?: "download-${System.currentTimeMillis()}"
        val mime = request.mimeType ?: probed?.mimeType
        val category = request.category.takeUnless { it == Category.OTHER }
            ?: categoryFor(name, mime)

        val id = dao.insert(
            DownloadEntity(
                url = request.url,
                fileName = name,
                mimeType = mime,
                totalBytes = if (known) request.knownLength else probed?.length ?: -1,
                etag = if (known) request.knownEtag else probed?.etag,
                lastModified = if (known) request.knownLastModified else probed?.lastModified,
                supportsRanges = if (known) request.knownRanges else probed?.ranges ?: false,
                category = category,
                status = DownloadStatus.QUEUED,
                priority = request.priority,
                speedLimitKbps = request.speedLimitKbps,
                treeUri = treeUri,
                userAgent = request.userAgent?.takeIf { it.isNotBlank() },
                referer = request.referer?.takeIf { it.isNotBlank() },
                cookies = request.cookies?.takeIf { it.isNotBlank() },
                wifiOnly = request.wifiOnly,
                chargeOnly = request.chargeOnly,
            ),
        )
        pump()
        return id
    }

    suspend fun resume(id: Long) {
        val entity = dao.getById(id) ?: return
        if (entity.status == DownloadStatus.COMPLETED) return
        dao.updateStatus(id, DownloadStatus.QUEUED)
        pump()
    }

    suspend fun pause(id: Long) {
        // Mark first so the queue never restarts it while the job unwinds.
        dbMutex.withLock { dao.updateStatus(id, DownloadStatus.PAUSED) }
        jobs[id]?.cancelAndJoin()
        jobs.remove(id)
        val parts = latestParts[id]
        withContext(NonCancellable) {
            dbMutex.withLock {
                if (parts != null) runCatching { dao.insertParts(parts) }
                // A job that reached completion just as the pause arrived stays completed.
                val current = runCatching { dao.getById(id) }.getOrNull()
                if (current?.status != DownloadStatus.COMPLETED) {
                    runCatching { dao.updateStatus(id, DownloadStatus.PAUSED) }
                }
            }
        }
        _live.update { it - id }
        _parts.update { it - id }
        latestParts.remove(id)
        lastPersist.remove(id)
    }

    suspend fun pauseAll() {
        _pausedAll.value = true
        val running = jobs.keys.toList()
        pausedByAll.addAll(running)
        running.forEach { pause(it) }
    }

    /** Wakes only the rows that [pauseAll] stopped; a row the user paused stays paused. */
    suspend fun resumeAll() {
        _pausedAll.value = false
        val ids = pausedByAll.toList()
        pausedByAll.clear()
        ids.forEach { id ->
            val entity = dao.getById(id) ?: return@forEach
            if (entity.status == DownloadStatus.PAUSED) {
                dao.updateStatus(id, DownloadStatus.QUEUED)
            }
        }
        pump()
    }

    suspend fun cancel(id: Long) {
        dao.updateStatus(id, DownloadStatus.CANCELED)
        jobs[id]?.cancelAndJoin()
        jobs.remove(id)
        val entity = dao.getById(id)
        withContext(NonCancellable) {
            dao.deleteById(id)
        }
        _live.update { it - id }
        _parts.update { it - id }
        latestParts.remove(id)
        storage.discard(entity?.localPath)
    }

    suspend fun delete(id: Long, deleteFile: Boolean): DownloadEntity? {
        dao.updateStatus(id, DownloadStatus.CANCELED)
        jobs[id]?.cancelAndJoin()
        jobs.remove(id)
        val entity = dao.getById(id)
        withContext(NonCancellable) {
            dao.deleteById(id)
        }
        _live.update { it - id }
        _parts.update { it - id }
        latestParts.remove(id)
        if (deleteFile) storage.discard(entity?.localPath)
        return entity
    }

    /** Re-inserts a row the user just removed, keeping its id so history stays intact. */
    suspend fun restoreRow(entity: DownloadEntity) {
        dao.insert(entity)
        pump()
    }

    suspend fun deleteAll(deleteFiles: Boolean) {
        dao.all().forEach { entity ->
            jobs[entity.id]?.cancelAndJoin()
            jobs.remove(entity.id)
            latestParts.remove(entity.id)
            _live.update { it - entity.id }
            _parts.update { it - entity.id }
            if (deleteFiles) storage.discard(entity.localPath)
        }
        dao.deleteAll()
    }

    suspend fun clearCompleted(deleteFiles: Boolean) {
        val finished = dao.completed()
        finished.forEach { entity ->
            jobs[entity.id]?.cancelAndJoin()
            jobs.remove(entity.id)
            latestParts.remove(entity.id)
            _parts.update { it - entity.id }
            _live.update { it - entity.id }
            if (deleteFiles) storage.discard(entity.localPath)
        }
        dao.deleteCompleted()
    }

    suspend fun retry(id: Long) {
        jobs[id]?.cancelAndJoin()
        jobs.remove(id)
        latestParts.remove(id)
        _parts.update { it - id }
        withContext(NonCancellable) {
            dbMutex.withLock {
                runCatching {
                    dao.clearParts(id)
                    dao.updateStatus(id, DownloadStatus.QUEUED, null)
                }
            }
        }
        pump()
    }

    suspend fun pump() {
        pumpMutex.withLock {
            if (_pausedAll.value) return@withLock
            val config = settings.settings.first()
            val charging = power.isCharging()
            val unmetered = network.isUnmetered()
            val networkAllowed = !config.wifiOnly || unmetered

            val allowed = scheduleReady(config, charging)
            _waitingForSchedule.value = !allowed

            if (!allowed) {
                // Window closed: stop running jobs but keep them queued, not user-paused, so
                // they continue by themselves when the window opens.
                parkIneligibleLocked(unmetered, charging, networkAllowed, all = true)
                return@withLock
            }

            // Global Wi-Fi rule, per-download Wi-Fi/charger waits and flag changes all land
            // here: anything running that is no longer allowed is parked (still queued).
            parkIneligibleLocked(unmetered, charging, networkAllowed, all = false)
            if (!networkAllowed) return@withLock

            val pending = dao.pending()
            var running = jobs.size
            for (entity in pending) {
                if (running >= config.maxConcurrent) break
                if (jobs.containsKey(entity.id)) continue
                // Re-read: the row may have been paused or re-flagged since pending() ran.
                val fresh = dao.getById(entity.id) ?: continue
                if (!fresh.isPending()) continue
                if (!entityReady(fresh, unmetered, charging)) continue
                launchJob(fresh, config)
                running++
            }
        }
    }

    fun onNetworkChanged(online: Boolean) {
        scope.launch {
            val config = settings.settings.first()
            if (online && config.autoResume) {
                pump()
            } else {
                // Even without automatic resume, losing Wi-Fi must stop a Wi-Fi-only job.
                parkIneligible()
            }
        }
    }

    /** Charger plugged in or pulled out: start waiting rows or stop them at once. */
    fun onPowerChanged() {
        scope.launch {
            pump()
        }
    }

    private suspend fun parkIneligible() {
        pumpMutex.withLock {
            val config = settings.settings.first()
            val charging = power.isCharging()
            val unmetered = network.isUnmetered()
            val networkAllowed = !config.wifiOnly || unmetered
            parkIneligibleLocked(
                unmetered = unmetered,
                charging = charging,
                networkAllowed = networkAllowed,
                all = !scheduleReady(config, charging),
            )
        }
    }

    /** Must be called with [pumpMutex] held. */
    private suspend fun parkIneligibleLocked(
        unmetered: Boolean,
        charging: Boolean,
        networkAllowed: Boolean,
        all: Boolean,
    ) {
        for (id in jobs.keys.toList()) {
            val entity = dao.getById(id) ?: continue
            val canStay = !all && networkAllowed &&
                WaitPolicy.ready(entity.wifiOnly, entity.chargeOnly, unmetered, charging)
            if (!canStay) parkForWait(id)
        }
    }

    /**
     * Stops a running download without marking it as user-paused: progress is already
     * checkpointed by the engine's cancellation handler, and the row goes back to the queue
     * so it continues automatically once its condition holds again.
     */
    private suspend fun parkForWait(id: Long) {
        val job = jobs.remove(id) ?: return
        job.cancelAndJoin()
        withContext(NonCancellable) {
            dbMutex.withLock {
                val current = runCatching { dao.getById(id) }.getOrNull()
                if (current?.status != DownloadStatus.COMPLETED) {
                    runCatching { dao.updateStatus(id, DownloadStatus.QUEUED) }
                }
            }
        }
        _live.update { it - id }
        _parts.update { it - id }
        latestParts.remove(id)
        lastPersist.remove(id)
    }

    private fun DownloadEntity.isPending(): Boolean =
        status == DownloadStatus.QUEUED ||
            status == DownloadStatus.CONNECTING ||
            status == DownloadStatus.DOWNLOADING

    /** A single row may wait for Wi-Fi or the charger even when the global settings allow it. */
    private fun entityReady(entity: DownloadEntity, unmetered: Boolean, charging: Boolean): Boolean =
        WaitPolicy.ready(entity.wifiOnly, entity.chargeOnly, unmetered, charging)

    /** Changes the per-download waits from the detail page and re-checks the queue. */
    suspend fun setWaitFlags(id: Long, wifiOnly: Boolean, chargeOnly: Boolean) {
        dao.updateWaitFlags(id, wifiOnly, chargeOnly)
        pump()
    }

    /** The queue only moves inside the allowed window and, if asked, while charging. */
    private fun scheduleReady(config: AppSettings, charging: Boolean): Boolean {
        if (!config.scheduleEnabled) return true
        val now = Calendar.getInstance()
        val hour = now.get(Calendar.HOUR_OF_DAY)
        // Calendar counts Sunday as 1; the settings use ISO, Monday first.
        val dayOfWeek = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1
        val dayAllowed = SchedulePolicy.isDayAllowed(
            days = config.scheduleDays,
            startHour = config.scheduleStartHour,
            endHour = config.scheduleEndHour,
            dayOfWeek = dayOfWeek,
            hour = hour,
        )
        val inWindow = dayAllowed && SchedulePolicy.isWithinWindow(
            startHour = config.scheduleStartHour,
            endHour = config.scheduleEndHour,
            hour = hour,
        )
        return inWindow && (!config.chargeOnly || charging)
    }

    private fun launchJob(entity: DownloadEntity, config: AppSettings) {
        _live.update {
            it + (entity.id to LiveProgress(entity.downloadedBytes, entity.totalBytes, 0, 0, 0))
        }

        val job = scope.launch(start = CoroutineStart.LAZY) { execute(entity, config) }
        jobs[entity.id] = job
        job.invokeOnCompletion {
            // Only remove our own job; a newer one may already have taken this slot.
            jobs.remove(entity.id, job)
            scope.launch { pump() }
        }
        job.start()

        DownloadService.ensureRunning(context)
    }

    private suspend fun execute(entity: DownloadEntity, config: AppSettings) {
        val saved = dao.parts(entity.id)
        val settled = AtomicBoolean(false)

        val callbacks = object : EngineCallbacks {
            override suspend fun onStatus(status: DownloadStatus) {
                if (settled.get()) return
                dbMutex.withLock {
                    if (settled.get()) return@withLock
                    runCatching { dao.updateStatus(entity.id, status) }
                }
            }

            override suspend fun onMetadata(metadata: EngineMetadata) {
                dbMutex.withLock {
                    runCatching {
                        dao.updateMetadata(
                            id = entity.id,
                            name = metadata.fileName,
                            mime = metadata.mimeType,
                            total = metadata.totalBytes,
                            etag = metadata.etag,
                            lastModified = metadata.lastModified,
                            ranges = metadata.supportsRanges,
                            path = metadata.location,
                        )
                    }
                }
            }

            override suspend fun onPlan(parts: List<DownloadPartEntity>) {
                latestParts[entity.id] = parts
                _parts.update { it + (entity.id to parts) }
                withContext(NonCancellable) {
                    dbMutex.withLock {
                        runCatching {
                            dao.clearParts(entity.id)
                            dao.insertParts(parts)
                        }
                    }
                }
            }

            override suspend fun onProgress(progress: LiveProgress) {
                _live.update { it + (entity.id to progress) }
            }

            override suspend fun onParts(parts: List<DownloadPartEntity>) {
                latestParts[entity.id] = parts
                if (settled.get()) return
                _parts.update { it + (entity.id to parts) }

                // The UI reads the in-memory slices; the database only needs a checkpoint now and then.
                val now = System.currentTimeMillis()
                val last = lastPersist[entity.id] ?: 0L
                if (now - last < PERSIST_INTERVAL_MS) return
                lastPersist[entity.id] = now

                withContext(NonCancellable) {
                    dbMutex.withLock {
                        runCatching {
                            dao.insertParts(parts)
                            dao.updateProgressOnly(
                                id = entity.id,
                                downloaded = parts.sumOf { it.downloaded },
                                total = parts.maxOfOrNull { it.end + 1 } ?: entity.totalBytes,
                            )
                        }
                    }
                }
            }
        }

        try {
            when {
                HlsManifest.isHls(entity.url) -> {
                    val stream = downloadStreaming(entity, config, isDash = false)
                    completeStreaming(entity, config, stream)
                    settled.set(true)
                    return
                }

                DashManifest.isDash(entity.url) -> {
                    val stream = downloadStreaming(entity, config, isDash = true)
                    completeStreaming(entity, config, stream)
                    settled.set(true)
                    return
                }
            }

            val result = engine.run(
                entity = entity,
                savedParts = saved,
                config = EngineConfig(
                    connections = config.connectionsPerDownload,
                    smartSplit = config.smartSplit,
                    speedLimitBps = (entity.speedLimitKbps.takeIf { it > 0 }
                        ?: config.speedLimitKbps).toLong() * 1024L,
                    retryAttempts = config.retryAttempts,
                    bufferSize = config.bufferSizeKb * 1024,
                    userAgent = config.userAgent,
                    partSizeBytes = config.partSizeKb * 1024L,
                    backgroundSpeedLimitBps = config.backgroundSpeedLimitKbps * 1024L,
                    isForeground = { foreground.isForeground },
                ),
                callbacks = callbacks,
            )

            withContext(NonCancellable) {
                dbMutex.withLock {
                    runCatching { dao.insertParts(result.parts) }
                    val marked = runCatching {
                        dao.markCompleted(entity.id, result.location, System.currentTimeMillis())
                    }.isSuccess
                    if (marked) {
                        settled.set(true)
                        if (!entity.treeUri.isNullOrBlank()) {
                            runCatching {
                                dao.updateTree(entity.id, entity.treeUri, result.location)
                            }
                        }
                    }
                }
            }
            // A notification problem must never turn a finished file back into "failed".
            runCatching {
                notifier.notifyCompleted(
                    fileName = entity.fileName,
                    size = result.totalBytes,
                    sound = config.sound,
                    vibrate = config.vibrate,
                    location = result.location,
                    mimeType = entity.mimeType,
                    openFile = config.openAfterComplete,
                    downloadId = entity.id,
                )
            }
            _completed.tryEmit(FinishedDownload(entity.id, entity.fileName, result.totalBytes))
        } catch (cancelled: CancellationException) {
            val parts = latestParts[entity.id]
            withContext(NonCancellable) {
                dbMutex.withLock {
                    runCatching {
                        if (parts != null) {
                            dao.insertParts(parts)
                            // Keep the row's progress in step with the saved slices, so a paused
                            // or waiting download shows where it really stopped.
                            dao.updateProgressOnly(
                                id = entity.id,
                                downloaded = parts.sumOf { it.downloaded },
                                total = parts.maxOfOrNull { it.end + 1 } ?: entity.totalBytes,
                            )
                        }
                    }
                }
            }
            throw cancelled
        } catch (error: Exception) {
            if (settled.get()) return
            val parts = latestParts[entity.id]
            withContext(NonCancellable) {
                dbMutex.withLock {
                    if (settled.get()) return@withLock
                    if (parts != null) {
                        runCatching {
                            dao.insertParts(parts)
                            dao.updateProgressOnly(
                                id = entity.id,
                                downloaded = parts.sumOf { it.downloaded },
                                total = parts.maxOfOrNull { it.end + 1 } ?: entity.totalBytes,
                            )
                        }
                    }
                    // Always record the failure, even if saving the slices above had a problem.
                    runCatching {
                        dao.updateStatus(
                            entity.id,
                            DownloadStatus.FAILED,
                            ErrorCodes.from(error),
                        )
                    }
                }
            }
        } finally {
            _live.update { it - entity.id }
            _parts.update { it - entity.id }
            latestParts.remove(entity.id)
            lastPersist.remove(entity.id)
        }
    }

    /** Finishes a streaming download with the same completion path as a plain file. */
    private suspend fun completeStreaming(
        entity: DownloadEntity,
        config: AppSettings,
        stream: StreamResult,
    ) {
        withContext(NonCancellable) {
            dbMutex.withLock {
                runCatching {
                    dao.updateMetadata(
                        id = entity.id,
                        name = stream.fileName,
                        mime = stream.mimeType,
                        total = stream.size,
                        etag = entity.etag,
                        lastModified = entity.lastModified,
                        ranges = entity.supportsRanges,
                        path = stream.location,
                    )
                    dao.markCompleted(entity.id, stream.location, System.currentTimeMillis())
                    if (!stream.treeUri.isNullOrBlank()) {
                        dao.updateTree(entity.id, stream.treeUri, stream.treePath ?: stream.location)
                    }
                }
            }
        }
        runCatching {
            notifier.notifyCompleted(
                fileName = stream.fileName,
                size = stream.size,
                sound = config.sound,
                vibrate = config.vibrate,
                location = stream.location,
                mimeType = stream.mimeType,
                openFile = config.openAfterComplete,
                downloadId = entity.id,
            )
        }
        _completed.tryEmit(FinishedDownload(entity.id, stream.fileName, stream.size))
    }

    private data class StreamResult(
        val fileName: String,
        val location: String,
        val size: Long,
        val mimeType: String,
        val treeUri: String? = null,
        val treePath: String? = null,
    )

    /**
     * Streaming formats are a list of small files rather than one range-capable URL, so they
     * get their own path. The merged result is copied into the normal destination, which keeps
     * storage, notifications and "open when done" identical to a plain download.
     */
    private suspend fun downloadStreaming(
        entity: DownloadEntity,
        config: AppSettings,
        isDash: Boolean,
    ): StreamResult {
        updateStreamingStatus(entity.id, DownloadStatus.DOWNLOADING)

        val connections = config.connectionsPerDownload.coerceAtMost(6)
        val merged: File
        val extension: String
        val mime: String

        if (isDash) {
            val (file, ext) = dash.download(
                url = entity.url,
                userAgent = config.userAgent,
                connections = connections,
            ) { progress ->
                updateStreamingProgress(
                    entity.id,
                    progress.bytes,
                    progress.segmentsDone,
                    progress.segmentsTotal,
                )
            }
            merged = file
            extension = ext
            mime = if (ext == "webm") "video/webm" else "video/mp4"
        } else {
            merged = hls.download(
                url = entity.url,
                userAgent = config.userAgent,
                connections = connections,
            ) { progress ->
                updateStreamingProgress(
                    entity.id,
                    progress.bytes,
                    progress.segmentsDone,
                    progress.segmentsTotal,
                )
            }
            extension = "ts"
            mime = "video/mp2t"
        }

        val name = entity.fileName
            .removeSuffix(".m3u8")
            .removeSuffix(".mpd")
            .let { if (it.endsWith(".$extension", ignoreCase = true)) it else "$it.$extension" }

        try {
            val handle = storage.openNew(
                name,
                mime,
                entity.category,
                entity.treeUri,
                host = runCatching { java.net.URI(entity.url).host }.getOrNull(),
            )
            val total: Long
            try {
                total = withContext(Dispatchers.IO) {
                    merged.inputStream().use { input ->
                        var position = 0L
                        val buffer = ByteArray(256 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            handle.target.writeAt(position, buffer, 0, read)
                            position += read
                        }
                    }
                    // Read the size before the file is closed; the target also remembers it.
                    val size = handle.target.size()
                    if (size <= 0L) throw java.io.IOException("The merged file is empty")
                    handle.target.finish()
                    size
                }
            } catch (error: Throwable) {
                // A partial stream cannot be resumed; never leave a hidden half file behind.
                if (error is CancellationException) {
                    withContext(NonCancellable) { runCatching { handle.target.discard() } }
                } else {
                    runCatching { handle.target.discard() }
                }
                throw error
            }
            return StreamResult(
                fileName = handle.fileName,
                location = handle.location,
                size = total,
                mimeType = mime,
                treeUri = handle.treeUri,
                treePath = handle.treePath,
            )
        } finally {
            // The merged copy lives in cache; leaving it behind would grow the cache forever.
            merged.parentFile?.deleteRecursively()
        }
    }

    private suspend fun updateStreamingStatus(id: Long, status: DownloadStatus) {
        dbMutex.withLock { runCatching { dao.updateStatus(id, status) } }
    }

    private fun updateStreamingProgress(id: Long, bytes: Long, done: Int, total: Int) {
        _live.update {
            it + (id to LiveProgress(
                downloaded = bytes,
                total = bytes,
                speedBps = 0,
                partsDone = done,
                partsTotal = total,
            ))
        }
    }

    private companion object {
        const val PERSIST_INTERVAL_MS = 2_000L
        const val SCHEDULE_TICK_MS = 60_000L
    }
}

/** A download that just finished, used by the in-app banner. */
data class FinishedDownload(
    val id: Long,
    val fileName: String,
    val size: Long,
)
