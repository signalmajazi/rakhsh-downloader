package ir.rakhsh.dl.cloud

import ir.rakhsh.dl.engine.ClientHolder
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONObject

enum class CloudFailure {
    NO_HOST,
    MISSING_FILE,
    UNAUTHORIZED,
    TOO_LARGE,
    SERVER,
    NETWORK,
}

sealed interface CloudUploadResult {
    data class LinkReady(val url: String, val expiresAt: Long) : CloudUploadResult
    data class Failed(val reason: CloudFailure) : CloudUploadResult
}

/**
 * Talks to the self-hosted Rakhsh host (see server/rakhsh_host.py):
 *   POST /api/v1/files  (raw body + X-File-Name)
 *   POST /api/v1/links  (fileId, ttlHours, maxDownloads)
 *   GET  /api/v1/health
 *
 * The server is the user's own deployment, so the base URL and token come from settings.
 */
class CloudClient(private val clients: ClientHolder) {

    private val uploadClient: OkHttpClient by lazy {
        clients.get().newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            // A large upload may take many minutes; progress is reported while it runs.
            .writeTimeout(0, TimeUnit.MILLISECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    suspend fun checkConnection(baseUrl: String, token: String): Boolean = withContext(Dispatchers.IO) {
        val base = normalize(baseUrl) ?: return@withContext false
        val request = Request.Builder()
            .url("$base/api/v1/health")
            .apply { if (token.isNotBlank()) header("Authorization", "Bearer ${token.trim()}") }
            .get()
            .build()
        runCatching { uploadClient.newCall(request).execute().use { it.isSuccessful } }
            .getOrDefault(false)
    }

    /**
     * Uploads the file through [open], then asks the host for a one-time link that lives for
     * [ttlHours] (24 by default). Blocking I/O runs on the IO dispatcher.
     */
    suspend fun uploadAndCreateLink(
        baseUrl: String,
        token: String,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        ttlHours: Int = 24,
        maxDownloads: Int = 1,
        open: () -> InputStream?,
        onProgress: (Float) -> Unit,
    ): CloudUploadResult = withContext(Dispatchers.IO) {
        val base = normalize(baseUrl) ?: return@withContext CloudUploadResult.Failed(CloudFailure.NO_HOST)
        val probe = runCatching { open() }.getOrNull()
            ?: return@withContext CloudUploadResult.Failed(CloudFailure.MISSING_FILE)
        runCatching { probe.close() }

        try {
            val encodedName = URLEncoder.encode(fileName, "UTF-8")
            val media = mimeType.takeIf { it.isNotBlank() }?.toMediaTypeOrNull()
                ?: "application/octet-stream".toMediaTypeOrNull()
            val body = ProgressBody(
                contentType = media,
                length = sizeBytes.takeIf { it > 0 },
                open = open,
                onProgress = { sent ->
                    if (sizeBytes > 0) onProgress((sent.toFloat() / sizeBytes).coerceIn(0f, 1f))
                },
            )
            val uploadRequest = Request.Builder()
                .url("$base/api/v1/files")
                .header("Authorization", "Bearer ${token.trim()}")
                .header("X-File-Name", encodedName)
                .post(body)
                .build()

            val fileId: String
            uploadClient.newCall(uploadRequest).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext CloudUploadResult.Failed(failureFor(response.code))
                }
                fileId = JSONObject(text).optString("id").takeIf { it.isNotBlank() }
                    ?: return@withContext CloudUploadResult.Failed(CloudFailure.SERVER)
            }
            onProgress(1f)

            val linkBody = JSONObject()
                .put("fileId", fileId)
                .put("ttlHours", ttlHours.coerceIn(1, 168))
                .put("maxDownloads", maxDownloads.coerceIn(1, 100))
                .toString()
                .toRequestBody("application/json".toMediaTypeOrNull())
            val linkRequest = Request.Builder()
                .url("$base/api/v1/links")
                .header("Authorization", "Bearer ${token.trim()}")
                .post(linkBody)
                .build()

            uploadClient.newCall(linkRequest).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext CloudUploadResult.Failed(failureFor(response.code))
                }
                val json = JSONObject(text)
                val rawUrl = json.optString("url")
                if (rawUrl.isBlank()) return@withContext CloudUploadResult.Failed(CloudFailure.SERVER)
                val url = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
                    rawUrl
                } else {
                    "$base/${rawUrl.trimStart('/')}"
                }
                CloudUploadResult.LinkReady(url = url, expiresAt = json.optLong("expiresAt", 0L))
            }
        } catch (_: IOException) {
            CloudUploadResult.Failed(CloudFailure.NETWORK)
        } catch (_: Exception) {
            CloudUploadResult.Failed(CloudFailure.SERVER)
        }
    }

    private fun normalize(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return null
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    private fun failureFor(code: Int): CloudFailure = when (code) {
        401, 403 -> CloudFailure.UNAUTHORIZED
        413 -> CloudFailure.TOO_LARGE
        else -> CloudFailure.SERVER
    }

    /** Streams the file to OkHttp while reporting how many bytes went out. */
    private class ProgressBody(
        private val contentType: okhttp3.MediaType?,
        private val length: Long?,
        private val open: () -> InputStream?,
        private val onProgress: (Long) -> Unit,
    ) : RequestBody() {

        override fun contentType() = contentType

        override fun contentLength(): Long = length ?: -1L

        override fun writeTo(sink: BufferedSink) {
            val input = open() ?: throw IOException("file is no longer readable")
            input.use { stream ->
                val buffer = ByteArray(64 * 1024)
                var sent = 0L
                while (true) {
                    val read = stream.read(buffer)
                    if (read == -1) break
                    sink.write(buffer, 0, read)
                    sent += read
                    onProgress(sent)
                }
            }
        }
    }
}
