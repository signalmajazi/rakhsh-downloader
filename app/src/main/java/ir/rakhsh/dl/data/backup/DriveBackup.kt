package ir.rakhsh.dl.data.backup

import android.content.Context
import android.util.Base64
import ir.rakhsh.dl.BuildConfig
import ir.rakhsh.dl.data.prefs.AppSettings
import ir.rakhsh.dl.data.prefs.SettingsRepository
import ir.rakhsh.dl.engine.ClientHolder
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Google Drive backup into the hidden `appDataFolder` space (the only place an app may use
 * without asking for access to the user's real files).
 *
 * Authorization follows RFC 8252 for installed apps: Authorization Code + PKCE with a
 * reverse-DNS custom scheme redirect back into MainActivity. The user brings their own
 * OAuth client id (Android type, package + release SHA-1); the refresh token stays in the
 * app's private settings and never leaves the device except to Google's token endpoint.
 */
class DriveBackup(
    private val context: Context,
    private val clients: ClientHolder,
    private val settings: SettingsRepository,
) {

    private val random = SecureRandom()
    private var pendingVerifier: String? = null
    private var pendingClientId: String? = null
    private var accessToken: String? = null
    private var accessExpiresAt: Long = 0L

    /** Client id stored in settings, falling back to the build-time default. */
    fun clientId(current: AppSettings): String =
        current.driveClientId.trim().ifBlank { BuildConfig.DRIVE_CLIENT_ID }

    /**
     * Google's Android redirect scheme is the reversed client id:
     * `123-abc.apps.googleusercontent.com` → `com.googleusercontent.apps.123-abc`.
     * Without a client id the generic `ir.rakhsh.dl` scheme is used, which is also in the
     * manifest so a user-entered client id can register it as a custom redirect.
     */
    fun redirectScheme(clientId: String): String {
        val suffix = ".apps.googleusercontent.com"
        val clean = clientId.trim()
        return if (clean.endsWith(suffix)) {
            "com.googleusercontent.apps." + clean.removeSuffix(suffix)
        } else {
            "ir.rakhsh.dl"
        }
    }

    fun redirectUri(clientId: String): String = redirectScheme(clientId) + ":/oauth2redirect"

    fun connected(current: AppSettings): Boolean =
        current.driveRefreshToken.isNotBlank() && clientId(current).isNotBlank()

    /** Builds the consent URL and remembers the PKCE verifier until the redirect returns. */
    suspend fun beginAuthorization(): String {
        val current = settings.settings.first()
        val client = clientId(current)
        if (client.isBlank()) throw IllegalStateException("No Google client id configured")
        val verifier = randomVerifier()
        pendingVerifier = verifier
        pendingClientId = client
        val challenge = codeChallenge(verifier)
        return "https://accounts.google.com/o/oauth2/v2/auth?" +
            "client_id=" + urlEncode(client) +
            "&redirect_uri=" + urlEncode(redirectUri(client)) +
            "&response_type=code" +
            "&scope=" + urlEncode(SCOPE) +
            "&code_challenge=" + urlEncode(challenge) +
            "&code_challenge_method=S256" +
            "&access_type=offline" +
            "&prompt=consent" +
            "&include_granted_scopes=true"
    }

    /** True when [uri] is an OAuth redirect aimed at this app. */
    fun isRedirect(uri: String): Boolean = uri.startsWith("ir.rakhsh.dl:/oauth2redirect") ||
        (uri.contains(":/oauth2redirect") && uri.contains("com.googleusercontent.apps."))

    /**
     * Completes the flow with the `code` query parameter of the redirect. Returns the
     * connected Google account email when it can be read from the id_token.
     */
    suspend fun completeAuthorization(redirectUrl: String): Result<String> = runCatching {
        val uri = android.net.Uri.parse(redirectUrl)
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) throw IOException(error)
        val code = uri.getQueryParameter("code")?.takeIf { it.isNotBlank() }
            ?: throw IOException("Missing authorization code")
        val verifier = pendingVerifier ?: throw IOException("Authorization was restarted")
        val client = pendingClientId ?: throw IOException("Missing client id")
        pendingVerifier = null
        pendingClientId = null

        val form = "client_id=" + urlEncode(client) +
            "&code=" + urlEncode(code) +
            "&code_verifier=" + urlEncode(verifier) +
            "&grant_type=authorization_code" +
            "&redirect_uri=" + urlEncode(redirectUri(client))
        val json = tokenRequest(form)
        val refresh = json.optString("refresh_token").takeIf { it.isNotBlank() }
            ?: throw IOException("Google did not return a refresh token")
        accessToken = json.optString("access_token").takeIf { it.isNotBlank() }
        accessExpiresAt = System.currentTimeMillis() +
            json.optLong("expires_in", 3500L) * 1000L - 60_000L
        val email = emailFromIdToken(json.optString("id_token"))
        settings.setDriveToken(refresh, email)
        email
    }

    suspend fun disconnect() {
        accessToken = null
        accessExpiresAt = 0L
        settings.clearDriveToken()
    }

    /** Uploads the backup JSON, replacing yesterday's copy in place. */
    suspend fun upload(json: String) = withContext(Dispatchers.IO) {
        val token = token(force = false)
        val existing = findBackupId(token)
        if (existing != null) {
            val request = Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files/$existing?uploadType=media")
                .header("Authorization", "Bearer $token")
                .patch(json.toRequestBody(JSON_TYPE))
                .build()
            execute(request)
        } else {
            val boundary = "rakhsh-" + UUID.randomUUID().toString().replace("-", "")
            val metadata = JSONObject().apply {
                put("name", FILE_NAME)
                put("parents", org.json.JSONArray().put("appDataFolder"))
            }.toString()
            val body = buildString {
                append("--").append(boundary).append("\r\n")
                append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                append(metadata).append("\r\n")
                append("--").append(boundary).append("\r\n")
                append("Content-Type: application/json\r\n\r\n")
                append(json).append("\r\n")
                append("--").append(boundary).append("--\r\n")
            }
            val request = Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
                .build()
            execute(request)
        }
        Unit
    }

    /** Returns the stored backup JSON, or null when no backup exists yet. */
    suspend fun download(): String? = withContext(Dispatchers.IO) {
        val token = token(force = false)
        val id = findBackupId(token) ?: return@withContext null
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$id?alt=media")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        execute(request)
    }

    private fun findBackupId(token: String): String? {
        val url = "https://www.googleapis.com/drive/v3/files".toHttpUrl().newBuilder()
            .addQueryParameter("spaces", "appDataFolder")
            .addQueryParameter("q", "name = '$FILE_NAME' and trashed = false")
            .addQueryParameter("fields", "files(id,name)")
            .addQueryParameter("pageSize", "10")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        val body = execute(request)
        val files = JSONObject(body).optJSONArray("files") ?: return null
        for (i in 0 until files.length()) {
            val item = files.optJSONObject(i) ?: continue
            if (item.optString("name") == FILE_NAME) return item.optString("id").takeIf { it.isNotBlank() }
        }
        return null
    }

    private suspend fun token(force: Boolean): String {
        val current = accessToken
        if (!force && current != null && System.currentTimeMillis() < accessExpiresAt) return current
        val stored = settings.settings.first()
        val client = clientId(stored)
        val refresh = stored.driveRefreshToken
        if (client.isBlank() || refresh.isBlank()) throw IOException("Google Drive is not connected")
        val form = "client_id=" + urlEncode(client) +
            "&refresh_token=" + urlEncode(refresh) +
            "&grant_type=refresh_token"
        val json = tokenRequest(form)
        val fresh = json.optString("access_token").takeIf { it.isNotBlank() }
            ?: throw IOException("Google did not return an access token")
        accessToken = fresh
        accessExpiresAt = System.currentTimeMillis() +
            json.optLong("expires_in", 3500L) * 1000L - 60_000L
        return fresh
    }

    private fun tokenRequest(form: String): JSONObject {
        val request = Request.Builder()
            .url("https://oauth2.googleapis.com/token")
            .post(form.toRequestBody(FORM_TYPE))
            .build()
        return JSONObject(execute(request))
    }

    private fun execute(request: Request): String {
        val client: OkHttpClient = clients.get()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching {
                    val obj = JSONObject(text)
                    obj.optString("error_description").ifBlank { obj.optString("error") }
                }.getOrDefault("")
                throw IOException(if (detail.isBlank()) "HTTP ${response.code}" else detail)
            }
            return text
        }
    }

    private fun emailFromIdToken(idToken: String): String {
        val part = idToken.split('.').getOrNull(1) ?: return ""
        return runCatching {
            val bytes = Base64.decode(part, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            JSONObject(String(bytes, Charsets.UTF_8)).optString("email")
        }.getOrDefault("")
    }

    private fun randomVerifier(): String {
        val bytes = ByteArray(48)
        random.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun codeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun urlEncode(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")

    companion object {
        /**
         * Returned in place of the account email when sign-in succeeded but the token response
         * carried no id_token (the drive.appdata scope alone does not grant an email claim).
         */
        const val CONNECTED_MARK = "\u2713"
        const val FILE_NAME = "rakhsh-backup.json"
        const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        private val JSON_TYPE = "application/json; charset=UTF-8".toMediaType()
        private val FORM_TYPE = "application/x-www-form-urlencoded".toMediaType()
    }
}
