package ir.rakhsh.dl.data.backup

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class WebDavTarget(
    val baseUrl: String,
    val username: String,
    val password: String,
    val fileName: String = "rakhsh-backup.json",
)

/**
 * Minimal WebDAV client: a PUT to upload and a GET to restore.
 *
 * Only Basic auth is offered because it is what Nextcloud, ownCloud and most NAS boxes use;
 * anything that needs OAuth would need a full browser flow.
 */
class WebDavBackup(private val clients: ir.rakhsh.dl.engine.ClientHolder) {

    suspend fun upload(target: WebDavTarget, json: String): Int = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(join(target.baseUrl, target.fileName))
            .header("Authorization", Credentials.basic(target.username, target.password))
            .put(json.toRequestBody("application/json".toMediaType()))
            .build()

        clients.get().newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.code
        }
    }

    suspend fun download(target: WebDavTarget): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(join(target.baseUrl, target.fileName))
            .header("Authorization", Credentials.basic(target.username, target.password))
            .get()
            .build()

        clients.get().newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body?.string() ?: throw IOException("Empty response")
        }
    }

    /**
     * Checks that the address is reachable and the credentials are accepted. Throws an
     * [IOException] with the HTTP status when the server refuses the login.
     */
    suspend fun check(target: WebDavTarget): Boolean = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(join(target.baseUrl, ""))
            .header("Authorization", Credentials.basic(target.username, target.password))
            .method("OPTIONS", null)
            .build()
        clients.get().newCall(request).execute().use { response ->
            if (response.code == 401 || response.code == 403) throw IOException("HTTP ${response.code}")
            if (response.code >= 500) throw IOException("HTTP ${response.code}")
            true
        }
    }

    /** Creates the folder if the server does not have it yet. Missing folders return 409. */
    suspend fun ensureFolder(target: WebDavTarget): Boolean = withContext(Dispatchers.IO) {
        val url = target.baseUrl.trimEnd('/') + "/"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", Credentials.basic(target.username, target.password))
            .method("MKCOL", null)
            .build()

        clients.get().newCall(request).execute().use { response ->
            response.isSuccessful || response.code == 405
        }
    }

    private fun join(base: String, fileName: String): String =
        if (base.endsWith("/")) base + fileName else "$base/$fileName"
}
