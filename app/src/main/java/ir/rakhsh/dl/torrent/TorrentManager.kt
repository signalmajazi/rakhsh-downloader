package ir.rakhsh.dl.torrent

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import ir.rakhsh.dl.data.model.Category
import ir.rakhsh.dl.engine.ClientHolder
import ir.rakhsh.dl.engine.RateLimiter
import ir.rakhsh.dl.engine.DownloadService
import ir.rakhsh.dl.storage.StorageManager
import ir.rakhsh.dl.storage.TargetHandle
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Collections
import java.util.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import org.json.JSONArray
import org.json.JSONObject

enum class TorrentStatus { METADATA, QUEUED, DOWNLOADING, PAUSED, DONE, ERROR }

/** One torrent the user added, persisted as JSON so the list survives restarts. */
data class TorrentTask(
    val id: String,
    val magnet: String = "",
    val name: String,
    val status: TorrentStatus,
    val meta: TorrentMeta? = null,
    val trackers: List<List<String>> = emptyList(),
    /** Bitmap of finished pieces, hex encoded. */
    val doneHex: String = "",
    val downloaded: Long = 0L,
    val speedBps: Long = 0L,
    /** Bytes served back to peers while seeding. */
    val uploaded: Long = 0L,
    /** Peers seen or connected in the last round. */
    val peers: Int = 0,
    /** Keep serving finished pieces after the download completes. */
    val seeding: Boolean = false,
    /** Download cap for this torrent in KB/s; 0 means unlimited. */
    val speedLimitKbps: Int = 0,
    /** Upload cap while seeding in KB/s; 0 means unlimited. */
    val uploadLimitKbps: Int = 0,
    val error: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    /** Where each file index was created, so a pause or restart writes to the same file. */
    val locations: Map<Int, String> = emptyMap(),
) {
    val totalLength: Long get() = meta?.totalLength ?: 0L
    val progress: Float
        get() = if (totalLength <= 0L) 0f else (downloaded.toFloat() / totalLength).coerceIn(0f, 1f)
    val active: Boolean
        get() = status == TorrentStatus.METADATA ||
            status == TorrentStatus.QUEUED ||
            status == TorrentStatus.DOWNLOADING

    /** True while downloading or while a finished torrent is left seeding. */
    val busy: Boolean get() = active || (status == TorrentStatus.DONE && seeding)
}

/**
 * A small, self-contained BitTorrent client: trackers (HTTP + UDP), peer wire protocol,
 * magnet metadata (BEP 9), SHA-1 verified pieces and multi-file writes into the same
 * Downloads destination the HTTP engine uses. Tasks are stored in a JSON file under
 * filesDir; no database migration is needed.
 */
class TorrentManager(
    private val context: Context,
    private val storage: StorageManager,
    private val clients: ClientHolder,
    private val scope: CoroutineScope,
) {

    private val storeFile = File(context.filesDir, "torrent_tasks.json")
    private val _tasks = MutableStateFlow<List<TorrentTask>>(emptyList())
    val tasks: StateFlow<List<TorrentTask>> = _tasks.asStateFlow()

    private val jobs = Collections.synchronizedMap(HashMap<String, Job>())
    private val stateLock = Any()
    private val writeLock = Any()
    private val persistLock = Any()
    private val speedMarks = HashMap<String, LongArray>()

    private val peerId = ByteArray(20).also {
        "-RK1900-".toByteArray(Charsets.US_ASCII).copyInto(it, 0)
        val rest = ByteArray(12)
        Random().nextBytes(rest)
        rest.copyInto(it, 8)
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    // Reading the store and restarting unfinished tasks used to happen in the constructor,
    // which runs on the main thread the first time the Torrent tab is composed. Any slow
    // disk read or service start there froze or crashed the tab, so it now happens off the
    // main thread and merges with anything the user adds in the meantime.
    init {
        scope.launch(Dispatchers.IO) {
            runCatching { load() }
            runCatching { resumePending() }
        }
    }

    // ---- public API ----

    fun addMagnet(link: String): Result<String> {
        val trimmed = link.trim()
        val magnet = TorrentMetaParser.parseMagnet(trimmed)
            ?: return Result.failure(IllegalArgumentException("Invalid magnet link"))
        return addTask(
            TorrentTask(
                id = magnet.infoHashHex,
                magnet = trimmed,
                name = magnet.displayName.ifBlank { magnet.infoHashHex.take(12) },
                status = TorrentStatus.METADATA,
                trackers = mergeTrackers(magnet.trackers),
            ),
        )
    }

    fun addTorrent(data: ByteArray): Result<String> {
        val meta = runCatching { TorrentMetaParser.parse(data) }.getOrElse {
            return Result.failure(it)
        }
        return addTask(
            TorrentTask(
                id = meta.infoHashHex,
                name = meta.name,
                status = TorrentStatus.QUEUED,
                meta = meta,
                trackers = mergeTrackers(meta.trackers),
            ),
        )
    }

    private fun addTask(task: TorrentTask): Result<String> = synchronized(stateLock) {
        val existing = _tasks.value.firstOrNull { it.id == task.id }
        if (existing != null) {
            // Already known: if it was paused or failed, bring it back instead of duplicating.
            if (existing.status == TorrentStatus.PAUSED || existing.status == TorrentStatus.ERROR) {
                updateLocked(existing.copy(status = TorrentStatus.QUEUED, error = null))
                start(existing.id)
            }
            return Result.success(existing.id)
        }
        _tasks.value = _tasks.value + task
        persist()
        start(task.id)
        Result.success(task.id)
    }

    fun pause(id: String) {
        jobs.remove(id)?.cancel()
        synchronized(stateLock) {
            val task = _tasks.value.firstOrNull { it.id == id } ?: return
            if (task.status == TorrentStatus.DONE) return
            updateLocked(task.copy(status = TorrentStatus.PAUSED, speedBps = 0))
        }
    }

    fun resume(id: String) {
        val task = synchronized(stateLock) {
            val current = _tasks.value.firstOrNull { it.id == id } ?: return
            if (current.status == TorrentStatus.DONE || current.active) return
            current.copy(
                status = if (current.meta == null) TorrentStatus.METADATA else TorrentStatus.QUEUED,
                error = null,
            )
        }
        updateTask(task)
        start(id)
    }

    /** Turns seeding on or off. Enabling on a finished task opens a background seed job. */
    fun setSeeding(id: String, enabled: Boolean) {
        val task = synchronized(stateLock) {
            val current = _tasks.value.firstOrNull { it.id == id } ?: return
            val next = current.copy(seeding = enabled)
            updateLocked(next)
            next
        }
        if (!enabled) {
            jobs.remove(id)?.cancel()
        } else if (task.status == TorrentStatus.DONE) {
            start(id)
        }
    }

    /** Per-torrent transfer caps in KB/s; 0 means unlimited. */
    fun setLimits(id: String, speedLimitKbps: Int?, uploadLimitKbps: Int?) {
        synchronized(stateLock) {
            val current = _tasks.value.firstOrNull { it.id == id } ?: return
            updateLocked(
                current.copy(
                    speedLimitKbps = (speedLimitKbps ?: current.speedLimitKbps).coerceIn(0, 1_000_000),
                    uploadLimitKbps = (uploadLimitKbps ?: current.uploadLimitKbps).coerceIn(0, 1_000_000),
                ),
            )
        }
    }

    fun pauseAll() {
        _tasks.value.filter { it.active }.forEach { pause(it.id) }
    }

    fun resumeAll() {
        _tasks.value.filter { it.status == TorrentStatus.PAUSED || it.status == TorrentStatus.ERROR }
            .forEach { resume(it.id) }
    }

    fun remove(id: String, deleteFiles: Boolean = false) {
        jobs.remove(id)?.cancel()
        val task = _tasks.value.firstOrNull { it.id == id }
        synchronized(stateLock) {
            _tasks.value = _tasks.value.filterNot { it.id == id }
            persist()
        }
        if (deleteFiles) {
            task?.locations?.values?.forEach { location -> storage.discard(location) }
        }
    }

    // ---- persistence ----

    private fun load() {
        if (!storeFile.exists()) return
        val stored = runCatching {
            val root = JSONArray(storeFile.readText(Charsets.UTF_8))
            val list = LinkedHashMap<String, TorrentTask>()
            for (i in 0 until root.length()) {
                val obj = root.optJSONObject(i) ?: continue
                val task = taskFromJson(obj) ?: continue
                // Old versions could write the same id twice; LazyColumn keys must be unique.
                list.putIfAbsent(task.id, task)
            }
            list.values.toList()
        }.getOrNull().orEmpty()
        if (stored.isEmpty()) return
        synchronized(stateLock) {
            // A task added while the file was being read is newer than the stored copy.
            val current = _tasks.value.associateBy { it.id }
            val merged = LinkedHashMap<String, TorrentTask>()
            stored.forEach { merged.putIfAbsent(it.id, it) }
            current.forEach { (id, task) -> merged[id] = task }
            _tasks.value = merged.values.toList()
        }
    }

    /** Keeps the live download state for a task JSON write; tiny enough for every piece. */
    private fun persist() {
        synchronized(persistLock) {
            runCatching {
                val array = JSONArray()
                _tasks.value.forEach { array.put(taskToJson(it)) }
                val tmp = File(storeFile.parentFile, storeFile.name + ".tmp")
                tmp.writeText(array.toString(), Charsets.UTF_8)
                if (!tmp.renameTo(storeFile)) {
                    storeFile.writeText(array.toString(), Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    private fun taskToJson(task: TorrentTask): JSONObject = JSONObject().apply {
        put("id", task.id)
        put("magnet", task.magnet)
        put("name", task.name)
        put("status", task.status.name)
        put("doneHex", task.doneHex)
        put("downloaded", task.downloaded)
        put("uploaded", task.uploaded)
        put("peers", task.peers)
        put("seeding", task.seeding)
        put("speedLimitKbps", task.speedLimitKbps)
        put("uploadLimitKbps", task.uploadLimitKbps)
        put("error", task.error ?: "")
        put("addedAt", task.addedAt)
        put("trackers", JSONArray().apply {
            task.trackers.forEach { tier -> put(JSONArray().apply { tier.forEach { put(it) } }) }
        })
        put("locations", JSONObject().apply { task.locations.forEach { (k, v) -> put(k.toString(), v) } })
        task.meta?.let { meta -> put("meta", metaToJson(meta)) }
    }

    private fun taskFromJson(obj: JSONObject): TorrentTask? {
        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
        val status = runCatching { TorrentStatus.valueOf(obj.optString("status")) }
            .getOrDefault(TorrentStatus.PAUSED)
        val locations = HashMap<Int, String>()
        obj.optJSONObject("locations")?.let { loc ->
            loc.keys().forEach { key ->
                key.toIntOrNull()?.let { index -> locations[index] = loc.optString(key) }
            }
        }
        val trackers = ArrayList<List<String>>()
        obj.optJSONArray("trackers")?.let { tiers ->
            for (i in 0 until tiers.length()) {
                val row = tiers.optJSONArray(i) ?: continue
                val urls = ArrayList<String>()
                for (j in 0 until row.length()) row.optString(j).takeIf { it.isNotBlank() }?.let { urls.add(it) }
                if (urls.isNotEmpty()) trackers.add(urls)
            }
        }
        return TorrentTask(
            id = id,
            magnet = obj.optString("magnet"),
            name = obj.optString("name").ifBlank { id.take(12) },
            status = status,
            meta = obj.optJSONObject("meta")?.let { metaFromJson(it) },
            trackers = trackers,
            doneHex = obj.optString("doneHex"),
            downloaded = obj.optLong("downloaded"),
            uploaded = obj.optLong("uploaded"),
            peers = obj.optInt("peers"),
            seeding = obj.optBoolean("seeding"),
            speedLimitKbps = obj.optInt("speedLimitKbps").coerceIn(0, 1_000_000),
            uploadLimitKbps = obj.optInt("uploadLimitKbps").coerceIn(0, 1_000_000),
            error = obj.optString("error").takeIf { it.isNotBlank() },
            addedAt = obj.optLong("addedAt").takeIf { it > 0 } ?: System.currentTimeMillis(),
            locations = locations,
        )
    }

    private fun metaToJson(meta: TorrentMeta): JSONObject = JSONObject().apply {
        put("infoHash", meta.infoHashHex)
        put("name", meta.name)
        put("pieceLength", meta.pieceLength)
        put("totalLength", meta.totalLength)
        put("private", meta.isPrivate)
        val hashes = ByteArray(meta.pieceHashes.size * 20)
        meta.pieceHashes.forEachIndexed { i, hash -> hash.copyInto(hashes, i * 20, 0, 20) }
        put("pieces", Base64.encodeToString(hashes, Base64.NO_WRAP))
        put("files", JSONArray().apply {
            meta.files.forEach { file ->
                put(JSONObject().apply {
                    put("index", file.index)
                    put("path", file.path)
                    put("length", file.length)
                    put("offset", file.offset)
                })
            }
        })
        put("trackers", JSONArray().apply {
            meta.trackers.forEach { tier -> put(JSONArray().apply { tier.forEach { put(it) } }) }
        })
    }

    private fun metaFromJson(obj: JSONObject): TorrentMeta? {
        val hash = Bencode.fromHex(obj.optString("infoHash")) ?: return null
        val pieceLength = obj.optInt("pieceLength")
        if (pieceLength <= 0) return null
        val raw = runCatching { Base64.decode(obj.optString("pieces"), Base64.DEFAULT) }.getOrNull()
            ?: return null
        val hashes = ArrayList<ByteArray>(raw.size / 20)
        var i = 0
        while (i + 20 <= raw.size) {
            hashes.add(raw.copyOfRange(i, i + 20))
            i += 20
        }
        val files = ArrayList<TorrentFile>()
        obj.optJSONArray("files")?.let { arr ->
            for (k in 0 until arr.length()) {
                val f = arr.optJSONObject(k) ?: continue
                files.add(
                    TorrentFile(
                        index = f.optInt("index", k),
                        path = f.optString("path"),
                        length = f.optLong("length"),
                        offset = f.optLong("offset"),
                    ),
                )
            }
        }
        if (files.isEmpty()) return null
        val trackers = ArrayList<List<String>>()
        obj.optJSONArray("trackers")?.let { tiers ->
            for (t in 0 until tiers.length()) {
                val row = tiers.optJSONArray(t) ?: continue
                val urls = ArrayList<String>()
                for (j in 0 until row.length()) row.optString(j).takeIf { it.isNotBlank() }?.let { urls.add(it) }
                if (urls.isNotEmpty()) trackers.add(urls)
            }
        }
        return TorrentMeta(
            infoHash = hash,
            name = obj.optString("name").ifBlank { "torrent" },
            pieceLength = pieceLength,
            pieceHashes = hashes,
            files = files,
            totalLength = obj.optLong("totalLength", files.sumOf { it.length }),
            trackers = trackers,
            isPrivate = obj.optBoolean("private"),
        )
    }

    private fun resumePending() {
        _tasks.value.filter {
            it.status == TorrentStatus.DOWNLOADING || it.status == TorrentStatus.QUEUED ||
                it.status == TorrentStatus.METADATA ||
                (it.status == TorrentStatus.DONE && it.seeding)
        }.forEach { start(it.id) }
    }

    // ---- engine ----

    private fun start(id: String) {
        if (jobs[id]?.isActive == true) return
        jobs[id] = scope.launch(Dispatchers.IO) { runTask(id) }
        // Starting a foreground service is only legal from the main thread while the app is
        // visible; from a background worker it throws (and used to escape as a crash).
        mainHandler.post {
            runCatching { DownloadService.ensureRunning(context) }
        }
    }

    private suspend fun runTask(id: String) {
        val myJob = coroutineContext[Job]
        var task = find(id) ?: return
        var handles: Map<Int, TargetHandle> = emptyMap()
        try {
            var meta = task.meta
            if (meta == null) {
                val hash = Bencode.fromHex(task.id) ?: throw IOException("Bad info hash")
                val trackers = task.trackers.flatten().ifEmpty { DEFAULT_TRACKERS }
                val raw = MetadataFetcher.fetch(clients.get(), hash, peerId, trackers)
                    ?: throw IOException("No peer shared the torrent metadata")
                meta = TorrentMetaParser.fromInfo(raw, task.trackers.ifEmpty { listOf(DEFAULT_TRACKERS) })
                task = find(id) ?: return
                task = task.copy(
                    meta = meta,
                    name = meta.name,
                    status = TorrentStatus.DOWNLOADING,
                    error = null,
                    downloaded = 0L,
                    doneHex = "",
                    locations = emptyMap(),
                )
                updateTask(task)
            } else if (task.status == TorrentStatus.DONE && task.seeding) {
                // Already complete: don't reopen or republish files just to start seeding.
                seed(id, meta ?: return)
                return
            } else {
                task = task.copy(status = TorrentStatus.DOWNLOADING, error = null)
                updateTask(task)
            }

            val resolved = meta ?: throw IOException("Missing metadata")
            val done = decodeBits(task.doneHex, resolved.pieceCount)
            handles = openHandles(task, resolved)
            if (done.all { it } && resolved.pieceCount > 0) {
                handles.values.forEach { runCatching { it.target.finish() } }
                complete(task.id, resolved)
                if (find(id)?.seeding == true) seed(task.id, resolved)
                return
            }
            downloadAll(task.id, resolved, done, handles)
            if (done.all { it } && resolved.pieceCount > 0) {
                handles.values.forEach { runCatching { it.target.finish() } }
                complete(task.id, resolved)
                if (find(id)?.seeding == true) seed(task.id, resolved)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val current = find(id) ?: return
            updateTask(
                current.copy(
                    status = TorrentStatus.ERROR,
                    error = e.message ?: "Torrent failed",
                    speedBps = 0,
                ),
            )
        } finally {
            handles.values.forEach { runCatching { it.target.close() } }
            if (jobs[id] === myJob) jobs.remove(id)
        }
    }

    private fun openHandles(task: TorrentTask, meta: TorrentMeta): Map<Int, TargetHandle> {
        val out = HashMap<Int, TargetHandle>()
        val locations = HashMap(task.locations)
        var changed = false
        for (file in meta.files) {
            val existing = task.locations[file.index]
            val reopened = existing?.let { loc -> storage.openExisting(loc, null) }
            val handle = if (reopened != null) {
                reopened
            } else {
                val base = if (meta.files.size == 1) {
                    meta.name
                } else {
                    meta.name + " - " + file.path.replace('/', '-')
                }
                val created = storage.openNew(
                    fileName = base.take(140),
                    mime = null,
                    category = Category.OTHER,
                )
                locations[file.index] = created.location
                changed = true
                runCatching { created.target.preallocate(file.length) }
                created
            }
            out[file.index] = handle
        }
        if (changed) {
            val current = find(task.id) ?: task
            updateTask(current.copy(locations = locations))
        }
        return out
    }

    private suspend fun downloadAll(
        taskId: String,
        meta: TorrentMeta,
        done: BooleanArray,
        handles: Map<Int, TargetHandle>,
    ) {
        val inProgress = Collections.synchronizedSet(HashSet<Int>())
        val downloadLimiter = RateLimiter { (find(taskId)?.speedLimitKbps ?: 0) * 1024L }
        var firstAnnounce = true
        var nextAnnounce = 0L
        var peers: List<PeerAddress> = emptyList()
        val random = Random()
        while ((coroutineContext[Job]?.isActive != false) && !done.all { it }) {
            val current = find(taskId) ?: return
            if (current.status != TorrentStatus.DOWNLOADING) return
            val now = System.currentTimeMillis()
            if (now >= nextAnnounce || peers.isEmpty()) {
                val (found, interval) = announceAll(meta, done, if (firstAnnounce) "started" else null)
                firstAnnounce = false
                peers = found
                nextAnnounce = now + interval * 1000L
                updatePeers(taskId, found.size, delta = false)
                if (peers.isEmpty()) {
                    delay(if (interval > 15) 5000 else 1500)
                    nextAnnounce = 0L
                    continue
                }
            }
            val before = done.count { it }
            val batch = peers.shuffled(random).take(MAX_PEERS_PER_ROUND)
            coroutineScope {
                batch.forEach { peer ->
                    launch(Dispatchers.IO) {
                        runPeer(peer, taskId, meta, done, inProgress, handles, downloadLimiter)
                    }
                }
            }
            val progressed = done.count { it } > before
            if (!progressed && !done.all { it }) {
                // Nothing came out of that peer set; ask the trackers again soon.
                nextAnnounce = 0L
                delay(2500)
            }
        }
    }

    private suspend fun runPeer(
        peer: PeerAddress,
        taskId: String,
        meta: TorrentMeta,
        done: BooleanArray,
        inProgress: MutableSet<Int>,
        handles: Map<Int, TargetHandle>,
        limiter: RateLimiter,
    ) {
        val conn = PeerConnection(peer, meta.infoHash, peerId)
        var pending: PieceDownload? = null
        var connected = false
        try {
            conn.connect(6000)
            connected = true
            updatePeers(taskId, 1, delta = true)
            conn.setReadTimeout(12_000)
            if (done.any { it }) conn.sendBitfield(done)
            conn.send(PeerConnection.ID_INTERESTED)
            var unchoked = false
            val deadline = System.currentTimeMillis() + PEER_MAX_MS
            while (System.currentTimeMillis() < deadline && !done.all { it }) {
                if (find(taskId)?.status != TorrentStatus.DOWNLOADING) break
                if (pending == null) {
                    val index = claimPiece(done, inProgress) ?: break
                    pending = PieceDownload(index, meta.pieceSize(index))
                    if (unchoked) requestMore(conn, pending)
                }
                val msg = try {
                    conn.read()
                } catch (e: SocketTimeoutException) {
                    break
                }
                when (msg.id) {
                    PeerConnection.ID_CHOKE -> {
                        unchoked = false
                        pending?.let { inProgress.remove(it.index) }
                        pending = null
                    }
                    PeerConnection.ID_UNCHOKE -> {
                        unchoked = true
                        pending?.let { requestMore(conn, it) }
                    }
                    PeerConnection.ID_PIECE -> {
                        val pd = pending ?: continue
                        if (msg.payload.size < 9) continue
                        val index = readInt(msg.payload, 0)
                        val begin = readInt(msg.payload, 4)
                        if (index != pd.index || begin % BLOCK_SIZE != 0) continue
                        val slot = begin / BLOCK_SIZE
                        if (slot !in 0 until pd.blockCount || pd.blocks[slot] != null) continue
                        val block = msg.payload.copyOfRange(8, msg.payload.size)
                        // A peer may over- or under-send; only an exact block size can fill the slot.
                        val expectedBlock = minOf(BLOCK_SIZE, pd.size - begin)
                        if (block.size != expectedBlock) continue
                        pd.blocks[slot] = block
                        pd.received++
                        limiter.acquire(block.size)
                        if (pd.received >= pd.blockCount) {
                            val data = assemble(pd)
                            val valid = data != null &&
                                Bencode.sha1(data).contentEquals(meta.pieceHashes.getOrNull(pd.index))
                            if (valid && data != null) {
                                writePiece(meta, handles, pd.index, data)
                                inProgress.remove(pd.index)
                                markPiece(taskId, meta, done, pd.index)
                            } else {
                                inProgress.remove(pd.index)
                                pending = null
                                break
                            }
                            pending = null
                        } else {
                            requestMore(conn, pd)
                        }
                    }
                    PeerConnection.ID_KEEP_ALIVE -> Unit
                    else -> Unit
                }
            }
        } catch (e: IOException) {
            // A dead or hostile peer: the piece it was holding is released for the next one.
        } catch (e: Exception) {
            // Malformed data from one peer must never fail the whole torrent.
        } finally {
            pending?.let { inProgress.remove(it.index) }
            conn.close()
            if (connected) updatePeers(taskId, 1, delta = true)
        }
    }

    /**
     * Keeps the finished torrent available to other peers. Pieces are read straight from the
     * saved files, and the upload cap is read on every block so it can change live.
     */
    private suspend fun seed(taskId: String, meta: TorrentMeta) {
        val full = BooleanArray(meta.pieceCount) { true }
        val uploadLimiter = RateLimiter { (find(taskId)?.uploadLimitKbps ?: 0) * 1024L }
        var nextAnnounce = 0L
        var event: String? = "completed"
        while (coroutineContext.isActive) {
            val current = find(taskId) ?: return
            if (!current.seeding || current.status != TorrentStatus.DONE) return
            val now = System.currentTimeMillis()
            if (now >= nextAnnounce) {
                val (found, interval) = announceAll(meta, full, event)
                event = null
                nextAnnounce = now + interval * 1000L
                updatePeers(taskId, found.size, delta = false)
                if (found.isEmpty()) {
                    delay(5000)
                    nextAnnounce = 0L
                    continue
                }
                coroutineScope {
                    found.shuffled().take(SEED_PEERS_PER_ROUND).forEach { peer ->
                        launch(Dispatchers.IO) { runSeedPeer(taskId, meta, peer, uploadLimiter) }
                    }
                }
            }
            delay(1500)
        }
    }

    private suspend fun runSeedPeer(
        taskId: String,
        meta: TorrentMeta,
        peer: PeerAddress,
        limiter: RateLimiter,
    ) {
        val conn = PeerConnection(peer, meta.infoHash, peerId)
        var connected = false
        try {
            conn.connect(6000)
            conn.setReadTimeout(15_000)
            connected = true
            updatePeers(taskId, 1, delta = true)
            conn.sendBitfield(BooleanArray(meta.pieceCount) { true })
            conn.send(PeerConnection.ID_UNCHOKE)
            val deadline = System.currentTimeMillis() + SEED_PEER_MS
            while (System.currentTimeMillis() < deadline) {
                val current = find(taskId) ?: break
                if (!current.seeding || current.status != TorrentStatus.DONE) break
                val msg = try {
                    conn.read()
                } catch (e: SocketTimeoutException) {
                    conn.sendKeepAlive()
                    continue
                }
                when (msg.id) {
                    PeerConnection.ID_REQUEST -> {
                        if (msg.payload.size < 12) continue
                        val index = readInt(msg.payload, 0)
                        val begin = readInt(msg.payload, 4)
                        val length = readInt(msg.payload, 8)
                        if (index !in 0 until meta.pieceCount) continue
                        if (begin < 0 || length <= 0 || length > 16 * 1024) continue
                        if (begin + length > meta.pieceSize(index)) continue
                        val data = readPiece(current, meta, index, begin, length) ?: continue
                        limiter.acquire(data.size)
                        val payload = ByteArray(8 + data.size)
                        writeInt(payload, 0, index)
                        writeInt(payload, 4, begin)
                        data.copyInto(payload, 8)
                        conn.send(PeerConnection.ID_PIECE, payload)
                        addUpload(taskId, data.size.toLong())
                    }
                    PeerConnection.ID_INTERESTED -> conn.send(PeerConnection.ID_UNCHOKE)
                    PeerConnection.ID_KEEP_ALIVE -> Unit
                    else -> Unit
                }
            }
        } catch (e: IOException) {
            // Peer went away; the next announce round finds new ones.
        } catch (e: Exception) {
            // One bad peer must not stop seeding.
        } finally {
            conn.close()
            if (connected) updatePeers(taskId, 1, delta = true)
        }
    }

    private fun readPiece(task: TorrentTask, meta: TorrentMeta, index: Int, begin: Int, length: Int): ByteArray? {
        val start = index.toLong() * meta.pieceLength + begin
        val out = ByteArray(length)
        var filled = 0
        while (filled < length) {
            val global = start + filled
            val file = meta.files.firstOrNull { global >= it.offset && global < it.offset + it.length } ?: return null
            val location = task.locations[file.index] ?: return null
            val want = minOf((length - filled).toLong(), (file.offset + file.length) - global).toInt()
            val chunk = readAt(location, global - file.offset, want) ?: return null
            if (chunk.isEmpty()) return null
            chunk.copyInto(out, filled)
            filled += chunk.size
            if (chunk.size < want) return null
        }
        return out
    }

    /** Reads up to [max] bytes at [offset] from a saved file, plain path or content URI. */
    private fun readAt(location: String, offset: Long, max: Int): ByteArray? = runCatching {
        val stream = if (location.startsWith("content:")) {
            context.contentResolver.openInputStream(Uri.parse(location))
        } else {
            File(location).inputStream()
        } ?: return null
        stream.use { input ->
            var skip = offset
            while (skip > 0) {
                val skipped = input.skip(skip)
                if (skipped <= 0) {
                    if (input.read() < 0) return null
                    skip -= 1
                } else {
                    skip -= skipped
                }
            }
            val buf = ByteArray(max)
            var read = 0
            while (read < max) {
                val n = input.read(buf, read, max - read)
                if (n <= 0) break
                read += n
            }
            buf.copyOf(read)
        }
    }.getOrNull()

    private fun updatePeers(taskId: String, count: Int, delta: Boolean) {
        synchronized(stateLock) {
            val current = _tasks.value.firstOrNull { it.id == taskId } ?: return
            val next = if (delta) (current.peers + count).coerceAtLeast(0) else count.coerceAtLeast(0)
            if (next == current.peers) return
            updateLocked(current.copy(peers = next))
        }
    }

    private fun addUpload(taskId: String, bytes: Long) {
        synchronized(stateLock) {
            val current = _tasks.value.firstOrNull { it.id == taskId } ?: return
            updateLocked(current.copy(uploaded = current.uploaded + bytes))
        }
    }

    private fun claimPiece(done: BooleanArray, inProgress: MutableSet<Int>): Int? {
        synchronized(inProgress) {
            val candidates = ArrayList<Int>()
            for (i in done.indices) {
                if (!done[i] && !inProgress.contains(i)) candidates.add(i)
            }
            if (candidates.isEmpty()) return null
            val pick = candidates.random()
            inProgress.add(pick)
            return pick
        }
    }

    private fun requestMore(conn: PeerConnection, pd: PieceDownload) {
        while (pd.nextRequest < pd.blockCount && pd.nextRequest - pd.received < REQUEST_WINDOW) {
            val blockIndex = pd.nextRequest
            val begin = blockIndex * BLOCK_SIZE
            val length = minOf(BLOCK_SIZE, pd.size - begin)
            val payload = ByteArray(12)
            writeInt(payload, 0, pd.index)
            writeInt(payload, 4, begin)
            writeInt(payload, 8, length)
            conn.send(PeerConnection.ID_REQUEST, payload)
            pd.nextRequest++
        }
    }

    private fun assemble(pd: PieceDownload): ByteArray? {
        if (pd.received != pd.blockCount) return null
        val out = ByteArray(pd.size)
        var offset = 0
        for (block in pd.blocks) {
            val bytes = block ?: return null
            bytes.copyInto(out, offset)
            offset += bytes.size
        }
        return out
    }

    private fun writePiece(meta: TorrentMeta, handles: Map<Int, TargetHandle>, index: Int, data: ByteArray) {
        val pieceStart = index.toLong() * meta.pieceLength
        val pieceEnd = pieceStart + data.size
        synchronized(writeLock) {
            for (file in meta.files) {
                val fileStart = file.offset
                val fileEnd = file.offset + file.length
                val from = maxOf(pieceStart, fileStart)
                val to = minOf(pieceEnd, fileEnd)
                if (from >= to) continue
                val handle = handles[file.index] ?: continue
                handle.target.writeAt(
                    position = from - fileStart,
                    data = data,
                    offset = (from - pieceStart).toInt(),
                    length = (to - from).toInt(),
                )
            }
        }
    }

    private fun markPiece(taskId: String, meta: TorrentMeta, done: BooleanArray, index: Int) {
        synchronized(stateLock) {
            if (done[index]) return
            done[index] = true
            val current = _tasks.value.firstOrNull { it.id == taskId } ?: return
            if (current.status != TorrentStatus.DOWNLOADING) return
            val downloaded = bytesDone(meta, done)
            val now = System.currentTimeMillis()
            val mark = speedMarks[taskId]
            val speed = if (mark == null) {
                speedMarks[taskId] = longArrayOf(downloaded, now)
                0L
            } else if (now - mark[1] >= 500) {
                val bps = ((downloaded - mark[0]).coerceAtLeast(0) * 1000L) / (now - mark[1])
                mark[0] = downloaded
                mark[1] = now
                bps
            } else {
                current.speedBps
            }
            updateLocked(
                current.copy(
                    doneHex = encodeBits(done),
                    downloaded = downloaded,
                    speedBps = speed,
                ),
            )
        }
    }

    private suspend fun announceAll(
        meta: TorrentMeta,
        done: BooleanArray,
        event: String?,
    ): Pair<List<PeerAddress>, Int> {
        val trackers = if (meta.isPrivate) {
            meta.flatTrackers()
        } else {
            (meta.flatTrackers() + DEFAULT_TRACKERS).distinct()
        }
        if (trackers.isEmpty()) return emptyList<PeerAddress>() to 15
        val left = (meta.totalLength - bytesDone(meta, done)).coerceAtLeast(0)
        val downloaded = bytesDone(meta, done)
        val results = coroutineScope {
            trackers.take(12).map { tracker ->
                async(Dispatchers.IO) {
                    runCatching {
                        TrackerClient.announce(
                            client = clients.get(),
                            tracker = tracker,
                            infoHash = meta.infoHash,
                            peerId = peerId,
                            left = left,
                            downloaded = downloaded,
                            uploaded = 0,
                            event = event,
                        )
                    }.getOrNull()
                }
            }.awaitAll()
        }
        val peers = LinkedHashMap<String, PeerAddress>()
        var interval = 900
        results.filterNotNull().forEach { result ->
            result.peers.forEach { peer -> peers.putIfAbsent(peer.key, peer) }
            interval = minOf(interval, result.intervalSeconds)
        }
        return peers.values.toList() to interval.coerceIn(15, 1800)
    }

    private fun complete(taskId: String, meta: TorrentMeta) {
        synchronized(stateLock) {
            val current = _tasks.value.firstOrNull { it.id == taskId } ?: return
            speedMarks.remove(taskId)
            updateLocked(
                current.copy(
                    status = TorrentStatus.DONE,
                    doneHex = encodeBits(BooleanArray(meta.pieceCount) { true }),
                    downloaded = meta.totalLength,
                    speedBps = 0,
                    error = null,
                ),
            )
        }
    }

    // ---- helpers ----

    private fun find(id: String): TorrentTask? = _tasks.value.firstOrNull { it.id == id }

    private fun updateTask(task: TorrentTask) {
        synchronized(stateLock) { updateLocked(task) }
    }

    private fun updateLocked(task: TorrentTask) {
        _tasks.value = _tasks.value.map { if (it.id == task.id) task else it }
        persist()
    }

    private fun bytesDone(meta: TorrentMeta, done: BooleanArray): Long {
        var total = 0L
        for (i in done.indices) {
            if (done[i]) total += meta.pieceSize(i)
        }
        return total
    }

    private fun decodeBits(hex: String, count: Int): BooleanArray {
        val out = BooleanArray(count)
        if (hex.isEmpty() || count <= 0) return out
        val bytes = Bencode.fromHex(hex) ?: return out
        for (i in 0 until count) {
            val byteIndex = i / 8
            if (byteIndex < bytes.size) {
                out[i] = (bytes[byteIndex].toInt() and (0x80 ushr (i % 8))) != 0
            }
        }
        return out
    }

    private fun encodeBits(bits: BooleanArray): String {
        val bytes = ByteArray((bits.size + 7) / 8)
        for (i in bits.indices) {
            if (bits[i]) {
                bytes[i / 8] = (bytes[i / 8].toInt() or (0x80 ushr (i % 8))).toByte()
            }
        }
        return Bencode.hex(bytes)
    }

    private fun mergeTrackers(original: List<List<String>>): List<List<String>> {
        if (original.isEmpty()) return listOf(DEFAULT_TRACKERS)
        return original + listOf(DEFAULT_TRACKERS)
    }

    private fun readInt(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)

    private fun writeInt(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value ushr 24).toByte()
        data[offset + 1] = (value ushr 16).toByte()
        data[offset + 2] = (value ushr 8).toByte()
        data[offset + 3] = value.toByte()
    }

    private class PieceDownload(val index: Int, val size: Int) {
        val blockCount = (size + BLOCK_SIZE - 1) / BLOCK_SIZE
        val blocks = arrayOfNulls<ByteArray>(blockCount)
        var received = 0
        var nextRequest = 0
    }

    companion object {
        private const val BLOCK_SIZE = 16 * 1024
        private const val REQUEST_WINDOW = 16
        private const val MAX_PEERS_PER_ROUND = 6
        private const val SEED_PEERS_PER_ROUND = 8
        private const val SEED_PEER_MS = 120_000L
        private const val PEER_MAX_MS = 180_000L

        val DEFAULT_TRACKERS = listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.stealth.si:80/announce",
            "udp://tracker.torrent.eu.org:451/announce",
            "udp://exodus.desync.com:6969/announce",
            "udp://tracker.openbittorrent.com:6969/announce",
            "https://tracker.bt4g.com:443/announce",
        )
    }
}
