package ir.rakhsh.dl.engine.hls

import android.content.Context
import java.io.File
import java.io.IOException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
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

data class HlsProgress(
    val segmentsDone: Int,
    val segmentsTotal: Int,
    val bytes: Long,
)

/**
 * Downloads an HLS stream by fetching every segment, then joining them in order.
 *
 * Segments are pulled in parallel into small temp files: unlike a range download we do not
 * know the size of each piece in advance, so writing straight to offsets is not possible.
 */
class HlsDownloader(
    private val context: Context,
    private val clients: ClientHolder,
    /** Highest rendition the user allows, read once per download; 0 keeps the best. */
    private val maxHeight: suspend () -> Int = { 0 },
) {

    suspend fun download(
        url: String,
        userAgent: String?,
        connections: Int,
        onProgress: (HlsProgress) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val playlistUrl = resolveMaster(url, userAgent)
        val media = fetchText(playlistUrl, userAgent)
        val parsed = HlsManifest.parse(media, playlistUrl)

        val workDir = File(context.cacheDir, "hls-${System.currentTimeMillis()}").apply { mkdirs() }
        val keys = HashMap<String, ByteArray>()
        val keyMutex = Mutex()

        try {
            val gate = Semaphore(connections.coerceIn(1, 8))
            var done = 0
            var bytes = 0L

            coroutineScope {
                val jobs = parsed.segments.mapIndexed { index, segment ->
                    async(Dispatchers.IO) {
                        gate.withPermit {
                            val data = fetchSegment(segment, userAgent, keys, keyMutex)
                            File(workDir, String.format(java.util.Locale.US, "%05d.part", index)).writeBytes(data)
                            keyMutex.withLock {
                                done++
                                bytes += data.size
                                onProgress(HlsProgress(done, parsed.segments.size, bytes))
                            }
                        }
                    }
                }
                jobs.forEach { it.await() }
            }

            val merged = File(workDir, "merged.ts")
            merged.outputStream().buffered().use { out ->
                (0 until parsed.segments.size).forEach { index ->
                    File(workDir, String.format(java.util.Locale.US, "%05d.part", index)).inputStream().use { it.copyTo(out) }
                }
            }
            merged
        } catch (error: Exception) {
            workDir.deleteRecursively()
            throw error
        }
    }

    /** Master playlists point at a media playlist; follow one level. */
    private suspend fun resolveMaster(url: String, userAgent: String?): String {
        val text = fetchText(url, userAgent)
        val playlist = HlsManifest.parse(text, url, maxHeight())
        return playlist.variantUrl ?: url
    }

    private suspend fun fetchText(url: String, userAgent: String?): String =
        executeCancellable(clients, build(url, userAgent).build()) { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body?.string() ?: throw IOException("Empty playlist")
        }

    private suspend fun fetchSegment(
        segment: HlsSegment,
        userAgent: String?,
        keys: MutableMap<String, ByteArray>,
        keyMutex: Mutex,
    ): ByteArray {
        val raw = withContext(Dispatchers.IO) {
            executeCancellable(clients, build(segment.url, userAgent).build()) { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code} for segment ${segment.sequence}")
                }
                response.body?.bytes() ?: ByteArray(0)
            }
        }

        val key = segment.key ?: return raw
        if (key.method != "AES-128") return raw

        // Keys are shared across segments; fetch each once.
        val keyBytes = keyMutex.withLock { keys[key.uri] } ?: withContext(Dispatchers.IO) {
            executeCancellable(clients, build(key.uri, userAgent).build()) { response ->
                if (!response.isSuccessful) throw IOException("Could not fetch the segment key")
                response.body?.bytes() ?: ByteArray(0)
            }
        }.also { fetched -> keyMutex.withLock { keys[key.uri] = fetched } }

        val iv = key.iv ?: ByteArray(16).also { buffer ->
            // Default IV is the segment sequence number, big-endian.
            var value = segment.sequence.toLong()
            for (index in 15 downTo 8) {
                buffer[index] = (value and 0xFF).toByte()
                value = value shr 8
            }
        }

        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            IvParameterSpec(iv),
        )
        return cipher.doFinal(raw)
    }

    private fun build(url: String, userAgent: String?): Request.Builder {
        val builder = Request.Builder().url(url)
        if (userAgent != null) builder.header("User-Agent", userAgent)
        return builder
    }
}
