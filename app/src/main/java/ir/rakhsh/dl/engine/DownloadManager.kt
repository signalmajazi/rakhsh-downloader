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
import ir.rakhsh.dl.util.SiteConnections
import ir.rakhsh.dl.util.SiteHeaders
import ir.rakhsh.dl.util.SpeedEstimator
import ir.rakhsh.dl.util.WaitPolicy
import ir.rakhsh.dl.util.categoryFor
import ir.rakhsh.dl.util.fileNameFromUrl
import java.io.File
import java.io.IOException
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
    private val lastPersistParts = ConcurrentHashMap<Long, List<DownloadPartEntity>>()
    /** One speed estimator per streaming (HLS/DASH) download, keyed by row id. */
    private val streamSpeeds = ConcurrentHashMap<Long, SpeedEstimator>()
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

    /** True when downloads are parked because the phone has no usable connection. */
    private val _waitingForNetwork = MutableStateFlow(false)
    val waitingForNetwork: StateFlow<Boolean> = _waitingForNetwork.asStateFlow()

    /** Coalesces the burst of callbacks a Wi-Fi/cellular handover produces. */
    private var networkJob: Job? = null

    fun restore() {
        scope.launch {
            // A sticky service restart and the app process can both call restore() in the
            // same process. Only rows without a live job are stale; requeueing those would
            // hide a running download from the UI as "queued" with an empty progress ring.
            val runningIds = jobs.keys.toList()
            if (runningIds.isEmpty()) {
                dao.requeueStale()
            } else {
                dao.requeueStaleExcept(runningIds)
            }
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
            runCatching {
                probe.probe(request.url, SiteHeaders.forUrl(config.siteHeaders, request.url)?.userAgent ?: config.userAgent)
            }.getOrNull()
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
                queueName = request.queueName?.trim()?.takeIf { it.isNotEmpty() },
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
        lastPersistParts.remove(id)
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

    /** Stops every running download and drops its row, matching the notification's cancel action. */
    suspend fun cancelActive() {
        jobs.keys.toList().forEach { cancel(it) }
        pausedByAll.clear()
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

    /**
     * Holds a row back until [at] (epoch millis); 0 clears the wait. A running job is stopped
     * first and left queued so the queue starts it by itself when the time comes.
     */
    suspend fun setNotBefore(id: Long, at: Long) {
        val entity = dao.getById(id) ?: return
        if (entity.status.isActive || entity.status == DownloadStatus.CONNECTING) {
            jobs[id]?.cancelAndJoin()
            jobs.remove(id)
            latestParts.remove(id)
            _parts.update { it - id }
            _live.update { it - id }
            withContext(NonCancellable) {
                dbMutex.withLock {
                    val still = dao.getById(id) ?: return@withLock
                    if (still.status != DownloadStatus.COMPLETED) {
                        dao.updateStatus(id, DownloadStatus.QUEUED)
                    }
                }
            }
        }
        dao.updateNotBefore(id, at)
        pump()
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
            val online = network.isOnline()
            val unmetered = network.isUnmetered()
            val networkAllowed = online && (!config.wifiOnly || unmetered)

            val scheduleOpen = scheduleReady(config, charging)
            val allowed = scheduleOpen && online
            _waitingForSchedule.value = !scheduleOpen
            _waitingForNetwork.value = !online

            if (!allowed) {
                // Window closed or no connection: stop running jobs but keep them queued, not
                // user-paused, so they continue by themselves when the window or network opens.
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
                if (fresh.notBefore > System.currentTimeMillis()) continue
                if (!entityReady(fresh, unmetered, charging)) continue
                launchJob(fresh, config)
                running++
            }
        }
    }

    fun onNetworkChanged(online: Boolean) {
        networkJob?.cancel()
        networkJob = scope.launch {
            // A handover fires several callbacks in a few milliseconds (lost, available,
            // capabilities); act once on the final state instead of thrashing the queue.
            delay(NETWORK_DEBOUNCE_MS)
            _waitingForNetwork.value = !online
            val config = settings.settings.first()
            if (!online) {
                parkIneligible()
            } else if (config.autoResume) {
                pump()
            } else {
                // Without automatic resume the queue still stops if it is no longer allowed
                // (for example a Wi-Fi-only row after the handover to cellular).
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
            val online = network.isOnline()
            val unmetered = network.isUnmetered()
            _waitingForNetwork.value = !online
            val networkAllowed = online && (!config.wifiOnly || unmetered)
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
        lastPersistParts.remove(id)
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
                // Remember hosts that refuse byte ranges, so the next file from them starts
                // with one connection instead of probing and falling back again.
                if (!metadata.supportsRanges) {
                    runCatching {
                        val host = java.net.URI(entity.url).host
                        if (!host.isNullOrBlank()) {
                            val current = settings.settings.first().siteConnections
                            if (SiteConnections.get(current, host) == null) {
                                settings.setSiteConnections(SiteConnections.put(current, host, 1))
                            }
                        }
                    }
                }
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

            override suspend fun onReplan(parts: List<DownloadPartEntity>) {
                latestParts[entity.id] = parts
                if (settled.get()) return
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
                if (lastPersistParts[entity.id] == parts) return
                lastPersist[entity.id] = now
                lastPersistParts[entity.id] = parts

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

            var result: EngineResult? = null
            var entityForRun = entity
            var savedForRun = saved
            var lastBest = saved.sumOf { it.downloaded }
            var failedRounds = 0

            while (result == null) {
                try {
                    result = engine.run(
                        entity = entityForRun,
                        savedParts = savedForRun,
                        config = EngineConfig(
                            connections = siteConnectionsFor(config, entityForRun.url),
                            smartSplit = config.smartSplit,
                            dynamicSplit = config.dynamicSplit,
                            speedLimitBps = (entityForRun.speedLimitKbps.takeIf { it > 0 }
                                ?: config.speedLimitKbps).toLong() * 1024L,
                            retryAttempts = config.retryAttempts,
                            bufferSize = config.bufferSizeKb * 1024,
                            userAgent = config.userAgent,
                            siteUserAgent = siteHeaderFor(config, entityForRun.url)?.userAgent,
                            siteReferer = siteHeaderFor(config, entityForRun.url)?.referer,
                            partSizeBytes = config.partSizeKb * 1024L,
                            backgroundSpeedLimitBps = config.backgroundSpeedLimitKbps * 1024L,
                            isForeground = { foreground.isForeground },
                        ),
                        callbacks = callbacks,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    // The engine already retried inside the part. Reaching here means the link
                    // was unusable for a while; save the exact slices before deciding what to do.
                    val parts = latestParts[entity.id] ?: savedForRun
                    persistPartsSlices(entity.id, parts, entity.totalBytes)

                    val temporary = ErrorCodes.isTransient(error)
                    if (!temporary || !config.autoResume) throw error

                    if (!network.isOnline()) {
                        // No connection at all: go back to the queue instead of failing. The
                        // network callback starts it again the moment the link is back.
                        withContext(NonCancellable) {
                            dbMutex.withLock {
                                runCatching { dao.updateStatus(entity.id, DownloadStatus.QUEUED, null) }
                            }
                        }
                        _waitingForNetwork.value = true
                        return
                    }

                    val downloaded = parts.sumOf { it.downloaded }
                    // Bytes saved during this round mean the link works, only badly. Only
                    // rounds that moved nothing count toward giving up.
                    failedRounds = if (downloaded > lastBest) 0 else failedRounds + 1
                    lastBest = downloaded
                    if (failedRounds > MAX_RECONNECT_ROUNDS) throw error

                    delay(reconnectDelayMs(failedRounds))
                    // Reload so the next round resumes into the same file with the metadata
                    // the engine learned (path, etag) during the previous attempt.
                    entityForRun = dao.getById(entity.id) ?: entityForRun
                    savedForRun = latestParts[entity.id] ?: dao.parts(entity.id)
                }
            }

            val finished = result ?: throw IOException("The download did not finish complete")
            val finalName = entityForRun.fileName
            val finalMime = entityForRun.mimeType

            withContext(NonCancellable) {
                dbMutex.withLock {
                    runCatching { dao.insertParts(finished.parts) }
                    val marked = runCatching {
                        dao.markCompleted(entity.id, finished.location, System.currentTimeMillis())
                    }.isSuccess
                    if (marked) {
                        settled.set(true)
                        if (!entity.treeUri.isNullOrBlank()) {
                            runCatching {
                                dao.updateTree(entity.id, entity.treeUri, finished.location)
                            }
                        }
                    }
                }
            }
            // A notification problem must never turn a finished file back into "failed".
            if (config.notifyOnComplete) {
                runCatching {
                    notifier.notifyCompleted(
                        fileName = finalName,
                        size = finished.totalBytes,
                        sound = config.sound,
                        vibrate = config.vibrate,
                        location = finished.location,
                        mimeType = finalMime,
                        openFile = config.openAfterComplete,
                        downloadId = entity.id,
                        locked = entity.locked,
                    )
                }
            }
            _completed.tryEmit(FinishedDownload(entity.id, finalName, finished.totalBytes))
            if (config.removeAfterComplete) {
                // The file stays on disk; only the finished row leaves the list.
                withContext(NonCancellable) {
                    dbMutex.withLock { runCatching { dao.deleteById(entity.id) } }
                }
            }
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
            lastPersistParts.remove(entity.id)
        }
    }

    /** Checkpoints the current slice table so a resume after a drop starts from the exact byte. */
    private suspend fun persistPartsSlices(id: Long, parts: List<DownloadPartEntity>, fallbackTotal: Long) {
        withContext(NonCancellable) {
            dbMutex.withLock {
                runCatching {
                    if (parts.isNotEmpty()) {
                        dao.insertParts(parts)
                        dao.updateProgressOnly(
                            id = id,
                            downloaded = parts.sumOf { it.downloaded },
                            total = parts.maxOfOrNull { it.end + 1 } ?: fallbackTotal,
                        )
                    }
                }
            }
        }
    }

    /** Short pause after a round that made progress; longer backoff when nothing moved. */
    private fun reconnectDelayMs(failedRounds: Int): Long {
        if (failedRounds <= 0) return RECONNECT_GRACE_MS
        val slot = (failedRounds - 1).coerceIn(0, 3)
        return (RECONNECT_BASE_MS shl slot).coerceAtMost(RECONNECT_MAX_MS)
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
        if (config.notifyOnComplete) {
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
                    locked = entity.locked,
                )
            }
        }
        _completed.tryEmit(FinishedDownload(entity.id, stream.fileName, stream.size))
        if (config.removeAfterComplete) {
            withContext(NonCancellable) {
                dbMutex.withLock { runCatching { dao.deleteById(entity.id) } }
            }
        }
    }

    private fun siteHeaderFor(config: AppSettings, url: String) = SiteHeaders.forUrl(config.siteHeaders, url)

    /** Remembered connection count for a host, or the global default. */
    private fun siteConnectionsFor(config: AppSettings, url: String): Int {
        val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return config.connectionsPerDownload
        val remembered = SiteConnections.get(config.siteConnections, host) ?: return config.connectionsPerDownload
        return remembered.coerceIn(1, 32)
    }

    /**
     * Throws away every saved slice and validator of a failed row and starts it again from
     * its original link, as if it had just been added.
     */
    suspend fun retryFromOriginal(id: Long) {
        jobs[id]?.cancelAndJoin()
        jobs.remove(id)
        latestParts.remove(id)
        _parts.update { it - id }
        _live.update { it - id }
        lastPersist.remove(id)
        lastPersistParts.remove(id)
        withContext(NonCancellable) {
            dbMutex.withLock {
                runCatching {
                    dao.clearParts(id)
                    dao.resetForRetry(id)
                }
            }
        }
        pump()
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
        val streamUa = entity.userAgent?.takeIf { it.isNotBlank() }
            ?: siteHeaderFor(config, entity.url)?.userAgent
            ?: config.userAgent
        clearStreamingSpeed(entity.id)
        updateStreamingStatus(entity.id, DownloadStatus.DOWNLOADING)

        val connections = config.connectionsPerDownload.coerceAtMost(6)
        val merged: File
        val extension: String
        val mime: String

        if (isDash) {
            val (file, ext) = dash.download(
                url = entity.url,
                userAgent = streamUa,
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
                userAgent = streamUa,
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
        val estimator = streamSpeeds.getOrPut(id) { SpeedEstimator() }
        val smoothed = estimator.update(bytes, System.currentTimeMillis())
        val totalBytes = if (total > 0) bytes else 0L
        _live.update {
            it + (id to LiveProgress(
                downloaded = bytes,
                // A stream's size is only known once it is merged; reporting bytes as the total
                // made every streaming download look 100% complete from the first tick.
                total = totalBytes,
                speedBps = smoothed,
                partsDone = done,
                partsTotal = total,
            ))
        }
    }

    private fun clearStreamingSpeed(id: Long) {
        streamSpeeds.remove(id)
    }

    private companion object {
        const val PERSIST_INTERVAL_MS = 2_000L
        const val SCHEDULE_TICK_MS = 60_000L
        const val NETWORK_DEBOUNCE_MS = 350L
        const val MAX_RECONNECT_ROUNDS = 5
        const val RECONNECT_GRACE_MS = 500L
        const val RECONNECT_BASE_MS = 1_500L
        const val RECONNECT_MAX_MS = 10_000L
    }
}

/** A download that just finished, used by the in-app banner. */
data class FinishedDownload(
    val id: Long,
    val fileName: String,
    val size: Long,
)
