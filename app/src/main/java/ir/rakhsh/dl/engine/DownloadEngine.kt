package ir.rakhsh.dl.engine

import ir.rakhsh.dl.data.db.DownloadEntity
import ir.rakhsh.dl.data.db.DownloadPartEntity
import ir.rakhsh.dl.data.model.DownloadStatus
import ir.rakhsh.dl.data.model.LiveProgress
import ir.rakhsh.dl.storage.DownloadTarget
import ir.rakhsh.dl.storage.StorageManager
import ir.rakhsh.dl.util.SpeedEstimator
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.Response

data class EngineConfig(
    val connections: Int,
    val smartSplit: Boolean,
    val speedLimitBps: Long,
    val retryAttempts: Int = 4,
    val bufferSize: Int = 64 * 1024,
    val userAgent: String? = null,
    /** Per-site fallback used when the download itself has no profile. */
    val siteUserAgent: String? = null,
    val siteReferer: String? = null,
    /** Smallest slice a range-capable file is cut into. */
    val partSizeBytes: Long = PartPlanner.MIN_CHUNK_BYTES,
    /** Lower cap applied while the app is in the background; 0 means "same as foreground". */
    val backgroundSpeedLimitBps: Long = 0,
    /** Let an idle connection take half of the largest remaining slice while running. */
    val dynamicSplit: Boolean = false,
    val isForeground: () -> Boolean = { true },
)

/** Foreground wins; otherwise the smaller of the two caps applies. */
internal fun effectiveSpeedLimit(
    foregroundBps: Long,
    backgroundBps: Long,
    foreground: Boolean,
): Long = when {
    foreground -> foregroundBps
    backgroundBps <= 0 -> foregroundBps
    foregroundBps <= 0 -> backgroundBps
    else -> minOf(foregroundBps, backgroundBps)
}

data class EngineMetadata(
    val fileName: String,
    val mimeType: String?,
    val totalBytes: Long,
    val etag: String?,
    val lastModified: String?,
    val supportsRanges: Boolean,
    val location: String,
)

interface EngineCallbacks {
    suspend fun onStatus(status: DownloadStatus)
    suspend fun onMetadata(metadata: EngineMetadata)
    suspend fun onPlan(parts: List<DownloadPartEntity>)
    suspend fun onProgress(progress: LiveProgress)
    suspend fun onParts(parts: List<DownloadPartEntity>)
    /** The slice plan changed while running (dynamic split); replaces the stored parts. */
    suspend fun onReplan(parts: List<DownloadPartEntity>) {}
}

data class EngineResult(
    val totalBytes: Long,
    val location: String,
    val parts: List<DownloadPartEntity>,
)

/**
 * Splits a file into chunks and moves them in parallel.
 *
 * Chunks are pulled from a shared cursor, so a fast connection never sits idle while a slow
 * one still has work: the balancing is a property of the design rather than a special case.
 * Every byte written is tracked per chunk, which is what makes resume after a kill exact.
 */
class DownloadEngine(
    private val clients: ClientHolder,
    private val probe: HttpProbe,
    private val storage: StorageManager,
) {

    suspend fun run(
        entity: DownloadEntity,
        savedParts: List<DownloadPartEntity>,
        config: EngineConfig,
        callbacks: EngineCallbacks,
    ): EngineResult {
        callbacks.onStatus(DownloadStatus.CONNECTING)

        // A fresh row that the add form already measured needs no second round trip; a
        // resume always asks again so a changed file is caught before appending to it.
        val reuseKnown = savedParts.isEmpty() && entity.totalBytes > 0 && entity.localPath == null
        val probed = if (reuseKnown) {
            ProbeResult(
                length = entity.totalBytes,
                ranges = entity.supportsRanges,
                etag = entity.etag,
                lastModified = entity.lastModified,
                mimeType = entity.mimeType,
                fileName = entity.fileName,
            )
        } else {
            probeWithRetry(entity.url, config.userAgent)
        }
        val total = probed.length.takeIf { it > 0 } ?: entity.totalBytes
        if (total <= 0) throw IOException("The server did not report a file size")

        val name = probed.fileName ?: entity.fileName
        val mime = probed.mimeType ?: entity.mimeType ?: storage.suggestedMime(name)

        // Only a file that was really reopened may resume its old offsets. When opening the
        // saved path fails, a new file is created and the download must start from zero;
        // keeping saved progress against a new empty file would leave zero-filled holes.
        val existing = entity.localPath?.let { storage.openExisting(it, mime) }
        val handle = existing ?: storage.openNew(
            name,
            mime,
            entity.category,
            entity.treeUri,
            host = runCatching { java.net.URI(entity.url).host }.getOrNull(),
        )

        callbacks.onMetadata(
            EngineMetadata(
                fileName = handle.fileName,
                mimeType = mime,
                totalBytes = total,
                etag = probed.etag,
                lastModified = probed.lastModified,
                supportsRanges = probed.ranges,
                location = handle.location,
            ),
        )

        val canResume = existing != null &&
            canResume(savedParts, total, probed.ranges, entity, probed, existing.target)
        var activeParts: MutableList<MutablePart> = if (canResume) {
            savedParts.map { MutablePart(entity.id, it.idx, it.start, it.end, it.downloaded, it.done) }.toMutableList()
        } else {
            planParts(total, probed.ranges, config, entity.id).toMutableList()
        }
        var activeRanges = probed.ranges

        try {
            if (canResume) {
                handle.target.preallocate(total)
            } else {
                // A fresh plan writes every byte again; clear stale bytes from an earlier attempt
                // before the first write so nothing old can survive in the final file.
                handle.target.reset(total)
                callbacks.onPlan(activeParts.map { it.snapshot() })
            }
        } catch (error: Throwable) {
            // Disk-full or a revoked destination must not leak the open file.
            runCatching { handle.target.close() }
            throw error
        }

        callbacks.onStatus(DownloadStatus.DOWNLOADING)

        val moved = AtomicLong(activeParts.sumOf { it.downloaded })
        val limiter = RateLimiter {
            effectiveSpeedLimit(
                foregroundBps = config.speedLimitBps,
                backgroundBps = config.backgroundSpeedLimitBps,
                foreground = config.isForeground(),
            )
        }
        var finished = false

        try {
            try {
                runTransfer(
                    entity = entity,
                    target = handle.target,
                    parts = activeParts,
                    ranges = activeRanges,
                    total = total,
                    config = config,
                    moved = moved,
                    limiter = limiter,
                    callbacks = callbacks,
                )
            } catch (rejected: RangeRejectedException) {
                if (!activeRanges) throw IOException("HTTP 416")
                // The server advertised byte ranges but refuses to honour them. Fall back to
                // one plain stream from zero instead of trusting a partial or 416 answer.
                activeRanges = false
                val single = mutableListOf(MutablePart(entity.id, 0, 0L, total - 1, 0L, false))
                activeParts = single
                moved.set(0)
                handle.target.reset(total)
                callbacks.onPlan(single.map { it.snapshot() })
                try {
                    runTransfer(
                        entity = entity,
                        target = handle.target,
                        parts = single,
                        ranges = false,
                        total = total,
                        config = config,
                        moved = moved,
                        limiter = limiter,
                        callbacks = callbacks,
                    )
                } catch (second: RangeRejectedException) {
                    throw IOException("HTTP 416")
                }
            }

            val unfinished = activeParts.count { !it.done || it.downloaded != it.size }
            if (unfinished > 0) {
                throw IOException("The connection dropped before the file was complete")
            }
            if (activeParts.sumOf { it.size } != total) {
                throw IOException("The download plan was not the expected file size")
            }
            if (handle.target.size() < total) {
                throw IOException("The file is shorter than expected")
            }

            handle.target.finish()
            finished = true
            val finalParts = activeParts.map { it.snapshot() }
            callbacks.onParts(finalParts)
            callbacks.onProgress(LiveProgress(total, total, 0, activeParts.size, activeParts.size))

            return EngineResult(total, handle.location, finalParts)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } finally {
            if (!finished) {
                runCatching { handle.target.close() }
                // Save the exact point every part reached even when the coroutine was cancelled.
                withContext(NonCancellable) {
                    runCatching { callbacks.onParts(activeParts.map { it.snapshot() }) }
                }
            }
        }
    }

    private suspend fun runTransfer(
        entity: DownloadEntity,
        target: DownloadTarget,
        parts: MutableList<MutablePart>,
        ranges: Boolean,
        total: Long,
        config: EngineConfig,
        moved: AtomicLong,
        limiter: RateLimiter,
        callbacks: EngineCallbacks,
    ) {
        coroutineScope {
            val lock = Any()
            val queue = ArrayDeque<MutablePart>(parts.filter { !it.done })
            val connections = config.connections.coerceAtLeast(1)
            // With dynamic split, idle workers stay around so they can take half of a long
            // slice once the initial parts are handed out.
            val workers = if (config.dynamicSplit && ranges) {
                connections.coerceAtMost(PartPlanner.MAX_CHUNKS)
            } else {
                min(connections, parts.size.coerceAtLeast(1))
            }
            val jobs = (0 until workers).map {
                launch(Dispatchers.IO) {
                    while (isActive) {
                        var split = false
                        val part: MutablePart? = synchronized(lock) {
                            val queued = queue.removeFirstOrNull()
                            if (queued != null) {
                                queued
                            } else {
                                if (ranges) trySplitLocked(parts, config)?.also { split = true } else null
                            }
                        }
                        if (part == null) break
                        if (split) {
                            val updated = synchronized(lock) { parts.sortedBy { it.start }.map { it.snapshot() } }
                            runCatching { callbacks.onReplan(updated) }
                        }
                        if (part.done) continue
                        try {
                            downloadPart(
                                entity = entity,
                                target = target,
                                part = part,
                                ranges = ranges,
                                total = total,
                                limiter = limiter,
                                config = config,
                            ) { bytes ->
                                moved.addAndGet(bytes)
                            }
                        } finally {
                            synchronized(lock) {
                                part.done = part.downloaded >= part.size
                            }
                        }
                    }
                }
            }

            val ticker = launch(Dispatchers.Default) {
                // Speed comes from the byte counter the workers bump, never from the part
                // snapshots: a dynamic split or a stream reset can make the sum of parts dip
                // for one tick, which used to surface as a permanent zero speed ("—").
                val estimator = SpeedEstimator()
                estimator.update(moved.get(), System.currentTimeMillis())
                while (isActive) {
                    delay(PROGRESS_INTERVAL_MS)
                    val smoothed = estimator.update(moved.get(), System.currentTimeMillis())
                    var snapshot: List<DownloadPartEntity>
                    var now: Long
                    var done: Int
                    var totalParts: Int
                    synchronized(lock) {
                        // Cheap in-memory snapshot: the row draws one cell per connection.
                        snapshot = parts.sortedBy { it.start }.map { it.snapshot() }
                        now = snapshot.sumOf { it.downloaded }
                        done = snapshot.count { it.done }
                        totalParts = snapshot.size
                    }
                    callbacks.onProgress(
                        LiveProgress(
                            downloaded = now,
                            total = total,
                            speedBps = smoothed,
                            partsDone = done,
                            partsTotal = totalParts,
                        ),
                    )
                    callbacks.onParts(snapshot)
                }
            }

            try {
                jobs.forEach { it.join() }
            } finally {
                ticker.cancelAndJoin()
            }
        }
    }

    /**
     * Gives an idle worker half of the largest unfinished slice. The old slice keeps its start
     * and its bytes already on disk, but ends at the midpoint; the new slice covers the rest.
     * Called with [lock] held. Returns the fresh slice (the worker takes it right away), or
     * null when splitting is off or there is nothing worth splitting.
     */
    private fun trySplitLocked(
        parts: MutableList<MutablePart>,
        config: EngineConfig,
    ): MutablePart? {
        if (!config.dynamicSplit) return null
        if (parts.size >= PartPlanner.MAX_CHUNKS) return null
        if (parts.count { !it.done } >= config.connections.coerceAtLeast(1)) return null
        val floor = maxOf(config.partSizeBytes, PartPlanner.SMALLEST_CHUNK_BYTES) * 2
        val candidate = parts.filter { !it.done }
            .maxByOrNull { it.size - it.downloaded } ?: return null
        val remaining = candidate.size - candidate.downloaded
        if (remaining <= floor) return null
        val splitPoint = candidate.start + candidate.downloaded + remaining / 2
        if (splitPoint <= candidate.start + candidate.downloaded || splitPoint > candidate.end) return null
        val oldEnd = candidate.end
        candidate.end = splitPoint - 1
        val fresh = MutablePart(candidate.downloadId, 0, splitPoint, oldEnd, 0, false)
        parts += fresh
        parts.sortedBy { it.start }.forEachIndexed { index, p -> p.idx = index }
        return fresh
    }

    private fun canResume(
        saved: List<DownloadPartEntity>,
        total: Long,
        ranges: Boolean,
        entity: DownloadEntity,
        probed: ProbeResult,
        target: DownloadTarget,
    ): Boolean {
        if (saved.isEmpty()) return false
        if (!ranges) return false
        // Without a known destination we cannot trust the saved offsets.
        if (entity.localPath == null) return false
        if (saved.first().start != 0L || saved.last().end != total - 1) return false
        if (saved.any { it.downloaded !in 0..it.size || it.end < it.start }) return false
        if (saved.zipWithNext().any { (a, b) -> a.end + 1 != b.start }) return false
        // A file that is shorter than the plan is missing bytes the saved parts count as done.
        if (target.size() < total) return false

        val etagChanged = entity.etag != null && probed.etag != null && entity.etag != probed.etag
        val modifiedChanged = entity.lastModified != null &&
            probed.lastModified != null &&
            entity.lastModified != probed.lastModified
        if (etagChanged || modifiedChanged) return false
        // If the first attempt had a validator and the server no longer sends one, the file
        // cannot be verified; starting clean is safer than appending to something else.
        val hadValidator = entity.etag != null || entity.lastModified != null
        val hasValidator = probed.etag != null || probed.lastModified != null
        if (hadValidator && !hasValidator) return false
        return true
    }

    private fun planParts(
        total: Long,
        ranges: Boolean,
        config: EngineConfig,
        downloadId: Long,
    ): List<MutablePart> =
        PartPlanner.plan(
            total = total,
            connections = config.connections,
            smartSplit = config.smartSplit,
            rangesSupported = ranges,
            minChunkBytes = config.partSizeBytes,
        ).mapIndexed { index, range ->
            MutablePart(downloadId, index, range.first, range.last, 0, false)
        }

    private suspend fun downloadPart(
        entity: DownloadEntity,
        target: DownloadTarget,
        part: MutablePart,
        ranges: Boolean,
        total: Long,
        limiter: RateLimiter,
        config: EngineConfig,
        onBytes: (Long) -> Unit,
    ) {
        var position = part.start + part.downloaded
        var failures = 0
        val buffer = ByteArray(config.bufferSize.coerceIn(MIN_BUFFER, MAX_BUFFER))
        val maxAttempts = config.retryAttempts.coerceAtLeast(0)

        while (position <= part.end) {
            // A failed attempt may have saved some bytes; always continue from what is on disk.
            position = part.start + part.downloaded
            if (position > part.end) break
            currentCoroutineContext().ensureActive()
            val attemptStart = position

            val builder = Request.Builder().url(entity.url)
            // A per-download profile wins over the global one; that is what lets a link from a
            // logged-in page keep working.
            (entity.userAgent?.takeIf { it.isNotBlank() }
                ?: config.siteUserAgent?.takeIf { it.isNotBlank() }
                ?: config.userAgent)
                ?.let { builder.header("User-Agent", it) }
            (entity.referer?.takeIf { it.isNotBlank() } ?: config.siteReferer?.takeIf { it.isNotBlank() })
                ?.let { builder.header("Referer", it) }
            entity.cookies?.takeIf { it.isNotBlank() }?.let { builder.header("Cookie", it) }
            // Range offsets refer to the raw bytes; a compressed body would shift every offset.
            builder.header("Accept-Encoding", "identity")
            if (ranges) {
                builder.header("Range", "bytes=$position-${part.end}")
                ifRangeValidator(entity)?.let { builder.header("If-Range", it) }
            }

            try {
                val next = fetchRange(
                    request = builder.build(),
                    target = target,
                    part = part,
                    startPosition = position,
                    expectedTotal = total,
                    ranged = ranges,
                    buffer = buffer,
                    limiter = limiter,
                    onBytes = onBytes,
                )
                position = next
                failures = 0
            } catch (write: TargetWriteException) {
                throw write.cause ?: IOException(write.message)
            } catch (rejected: RangeRejectedException) {
                throw rejected
            } catch (io: IOException) {
                if (!currentCoroutineContext().isActive) throw CancellationException("Download cancelled")
                val reached = part.start + part.downloaded

                // A plain stream always starts at byte zero. Resuming it in the middle would
                // write the head of the file over the middle of the file; when the server has
                // no ranges the only safe retry is a clean start.
                if (!ranges && reached > part.start) {
                    target.reset(total)
                    onBytes(-(reached - part.start))
                    part.downloaded = 0
                    position = part.start
                }

                // Progress since the last failure means the link is alive even if it keeps
                // cutting: a flaky server that drops every few megabytes can still finish a
                // large file. Only consecutive failures with no bytes count toward the limit.
                val progressed = ranges && reached > attemptStart
                if (progressed) {
                    failures = 0
                    delay(RECONNECT_GRACE_MS)
                } else {
                    if (++failures > maxAttempts) throw io
                    delay(backoffMs(failures))
                }
            }
        }
    }

    /** The first probe can hit a DNS hiccup right after a network switch; try a few times. */
    private suspend fun probeWithRetry(url: String, userAgent: String?): ProbeResult {
        var attempt = 0
        while (true) {
            try {
                return probe.probe(url, userAgent)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (io: IOException) {
                if (++attempt >= PROBE_ATTEMPTS) throw io
                delay(backoffMs(attempt).coerceAtMost(4_000L))
            }
        }
    }

    /**
     * If-Range only accepts a strong validator. A weak ETag (W/"...") makes servers send the
     * whole file instead of the requested slice, so fall back to Last-Modified.
     */
    private fun ifRangeValidator(entity: DownloadEntity): String? {
        val etag = entity.etag?.trim().orEmpty()
        if (etag.isNotEmpty() && !etag.startsWith("W/", ignoreCase = true)) return etag
        return entity.lastModified?.trim()?.takeIf { it.isNotEmpty() }
    }

    private suspend fun fetchRange(
        request: Request,
        target: DownloadTarget,
        part: MutablePart,
        startPosition: Long,
        expectedTotal: Long,
        ranged: Boolean,
        buffer: ByteArray,
        limiter: RateLimiter,
        onBytes: (Long) -> Unit,
    ): Long {
        val call = clients.forUrl(request.url.host).newCall(request)
        // Cancelling the coroutine must close the socket too, otherwise a paused download
        // keeps a connection open until its read timeout.
        return runCancellable(call) {
            call.execute().use { res ->
                readResponse(
                    res = res,
                    target = target,
                    part = part,
                    startPosition = startPosition,
                    expectedTotal = expectedTotal,
                    ranged = ranged,
                    buffer = buffer,
                    limiter = limiter,
                    onBytes = onBytes,
                )
            }
        }
    }

    private suspend fun readResponse(
        res: Response,
        target: DownloadTarget,
        part: MutablePart,
        startPosition: Long,
        expectedTotal: Long,
        ranged: Boolean,
        buffer: ByteArray,
        limiter: RateLimiter,
        onBytes: (Long) -> Unit,
    ): Long {
        if (res.code == 416) {
            if (ranged) throw RangeRejectedException("HTTP 416")
            throw IOException("HTTP 416")
        }
        if (!res.isSuccessful) throw IOException("HTTP ${res.code}")

        var limitEnd = part.end
        if (ranged) {
            if (res.code != 206) throw RangeRejectedException("The server ignored the range request")
            val header = res.header("Content-Range")
                ?: throw RangeRejectedException("The server did not say which byte range it sent")
            val parsed = parseContentRange(header)
                ?: throw IOException("The server sent an unreadable Content-Range")
            if (parsed.first != startPosition) {
                throw IOException("The server sent bytes from ${parsed.first} instead of $startPosition")
            }
            if (parsed.second < parsed.first) {
                throw IOException("The server sent an invalid range")
            }
            val headerTotal: Long? = parsed.third
            if (headerTotal != null && parsed.second + 1 > headerTotal) {
                throw IOException("The server sent an invalid range")
            }
            if (headerTotal != null && headerTotal != expectedTotal) {
                throw IOException("The remote file size changed")
            }
            // Some servers cap a range to a smaller slice than asked. Ending this response at
            // the byte the server really sent lets the loop open the next slice right away
            // instead of treating the short body as a dropped connection.
            limitEnd = min(part.end, parsed.second)
        } else {
            if (res.code != 200) throw IOException("HTTP ${res.code}")
            val declared = res.header("Content-Length")?.toLongOrNull()
            if (declared != null && declared != expectedTotal) {
                throw IOException("The remote file size changed")
            }
        }

        val body = res.body ?: throw IOException("Empty response")
        val source = body.source()
        var position = startPosition
        // part.end can shrink while reading (dynamic split), so read it fresh on every pass.
        while (position <= minOf(limitEnd, part.end)) {
            val liveEnd = minOf(limitEnd, part.end)
            // The socket is closed on cancellation; stop before writing a partial read.
            if (!currentCoroutineContext().isActive) {
                part.downloaded = minOf(position - part.start, part.size)
                throw CancellationException("Download cancelled")
            }
            val want = min(buffer.size.toLong(), liveEnd - position + 1).coerceAtLeast(1).toInt()
            val read = try {
                source.read(buffer, 0, want)
            } catch (io: IOException) {
                part.downloaded = minOf(position - part.start, part.size)
                if (!currentCoroutineContext().isActive) throw CancellationException("Download cancelled")
                throw io
            }
            if (read <= 0) {
                part.downloaded = minOf(position - part.start, part.size)
                throw IOException("The connection dropped before the part was complete")
            }
            limiter.acquire(read)
            try {
                target.writeAt(position, buffer, 0, read)
            } catch (io: IOException) {
                throw TargetWriteException(io)
            }
            position += read
            part.downloaded = minOf(position - part.start, part.size)
            onBytes(read.toLong())
        }
        return position
    }

    /** Parses "bytes 0-99/1000" into (start, end, total-or-null). */
    private fun parseContentRange(header: String): Triple<Long, Long, Long?>? {
        val value = header.trim()
        if (!value.startsWith("bytes ", ignoreCase = true)) return null
        val spec = value.substringAfter(' ', "").trim()
        val range = spec.substringBefore('/').trim()
        val totalPart = spec.substringAfter('/', "").trim()
        val start = range.substringBefore('-').trim().toLongOrNull() ?: return null
        val end = range.substringAfter('-', "").trim().toLongOrNull() ?: return null
        if (start < 0 || end < start) return null
        val total = if (totalPart == "*") null else totalPart.toLongOrNull()
        return Triple(start, end, total)
    }

    private fun backoffMs(attempt: Int): Long = (1000L shl (attempt - 1).coerceIn(0, 4)).coerceAtMost(15_000)

    private class MutablePart(
        val downloadId: Long,
        @Volatile var idx: Int,
        val start: Long,
        @Volatile var end: Long,
        @Volatile var downloaded: Long,
        @Volatile var done: Boolean,
    ) {
        val size: Long get() = end - start + 1

        fun snapshot() = DownloadPartEntity(
            downloadId = downloadId,
            idx = idx,
            start = start,
            end = end,
            downloaded = downloaded,
            done = done,
        )
    }

    private companion object {
        const val MIN_BUFFER = 16 * 1024
        const val MAX_BUFFER = 512 * 1024
        const val PROGRESS_INTERVAL_MS = 300L
        const val RECONNECT_GRACE_MS = 250L
        const val PROBE_ATTEMPTS = 3
    }
}

/** The server advertised byte ranges but refused or ignored a ranged request. */
private class RangeRejectedException(message: String) : IOException(message)

/** Wraps a disk write failure so it is never retried as a dropped connection. */
private class TargetWriteException(cause: IOException) : IOException(cause.message, cause)
