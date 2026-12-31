package ir.rakhsh.dl.engine.dash

import android.content.Context
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import ir.rakhsh.dl.engine.ClientHolder
import ir.rakhsh.dl.engine.executeCancellable
import okhttp3.Request

data class DashProgress(
    val segmentsDone: Int,
    val segmentsTotal: Int,
    val bytes: Long,
)

/**
 * Downloads a DASH stream the same way HLS is handled: fetch every piece, join in order.
 *
 * Audio is deliberately ignored for now; mixing tracks into one container needs a muxer,
 * and shipping a half-muxed file would be worse than a clear video-only result.
 */
class DashDownloader(
    private val context: Context,
    private val clients: ClientHolder,
) {

    suspend fun download(
        url: String,
        userAgent: String?,
        connections: Int,
        onProgress: (DashProgress) -> Unit,
    ): Pair<File, String> = withContext(Dispatchers.IO) {
        val manifest = fetchText(url, userAgent)
        val stream = DashManifest.parse(manifest, url)

        val workDir = File(context.cacheDir, "dash-${System.currentTimeMillis()}").apply { mkdirs() }
        val counter = Mutex()
        var done = 0
        var bytes = 0L

        try {
            coroutineScope {
                val gate = Semaphore(connections.coerceIn(1, 8))
                val jobs = stream.segments.mapIndexed { index, segment ->
                    async(Dispatchers.IO) {
                        gate.withPermit {
                            val data = fetchSegment(segment, userAgent)
                            File(workDir, String.format(java.util.Locale.US, "%05d.part", index)).writeBytes(data)
                            counter.withLock {
                                done++
                                bytes += data.size
                                onProgress(DashProgress(done, stream.segments.size, bytes))
                            }
                        }
                    }
                }
                jobs.forEach { it.await() }
            }

            val extension = when {
                stream.mimeType?.contains("webm", ignoreCase = true) == true -> "webm"
                stream.mimeType?.contains("mp4", ignoreCase = true) == true -> "mp4"
                else -> "mp4"
            }
            val merged = File(workDir, "merged.$extension")
            merged.outputStream().buffered().use { out ->
                (0 until stream.segments.size).forEach { index ->
                    File(workDir, String.format(java.util.Locale.US, "%05d.part", index)).inputStream().use { it.copyTo(out) }
                }
            }
            merged to extension
        } catch (error: Exception) {
            workDir.deleteRecursively()
            throw error
        }
    }

    private suspend fun fetchText(url: String, userAgent: String?): String =
        executeCancellable(clients, build(url, userAgent).build()) { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body?.string() ?: throw IOException("Empty manifest")
        }

    private suspend fun fetchSegment(segment: DashSegment, userAgent: String?): ByteArray {
        val builder = build(segment.url, userAgent)
        if (segment.rangeStart >= 0) {
            val end = if (segment.rangeEnd >= 0) segment.rangeEnd.toString() else ""
            builder.header("Range", "bytes=${segment.rangeStart}-$end")
        }
        return executeCancellable(clients, builder.build()) { response ->
            if (!response.isSuccessful && response.code != 206) {
                throw IOException("HTTP ${response.code} for segment ${segment.index}")
            }
            response.body?.bytes() ?: ByteArray(0)
        }
    }

    private fun build(url: String, userAgent: String?): Request.Builder {
        val builder = Request.Builder().url(url)
        if (userAgent != null) builder.header("User-Agent", userAgent)
        builder.header("Accept-Encoding", "identity")
        return builder
    }
}
