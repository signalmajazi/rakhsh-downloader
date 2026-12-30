package ir.rakhsh.dl.data.backup

import android.content.Context
import android.net.Uri
import ir.rakhsh.dl.data.db.DownloadDao
import ir.rakhsh.dl.data.model.Category
import ir.rakhsh.dl.data.model.DownloadRequest
import ir.rakhsh.dl.data.prefs.AppSettings
import ir.rakhsh.dl.data.prefs.SettingsRepository
import ir.rakhsh.dl.engine.DownloadManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** The file is password-protected and no (or a wrong) password was supplied. */
class BackupLockedException : IllegalStateException("This backup needs a password")

data class BackupSummary(
    val settingsRestored: Boolean = false,
    val queued: Int = 0,
    val skipped: Int = 0,
)

/**
 * A small, readable JSON backup: preferences plus the list of links.
 *
 * Files themselves are never copied; the point is to move a setup between phones quickly.
 */
class BackupManager(
    private val context: Context,
    private val settings: SettingsRepository,
    private val dao: DownloadDao,
    private val manager: DownloadManager,
    private val webDav: WebDavBackup? = null,
    private val drive: DriveBackup? = null,
) {

    /** Uploads the same JSON the file export writes, to the configured WebDAV folder. */
    suspend fun uploadToWebDav(password: String? = null): Int {
        val client = webDav ?: throw IllegalStateException("WebDAV is not available")
        val current = settings.settings.first()
        val target = webDavTarget(current)
        val (plain, count) = buildJson()
        val json = password?.takeIf { it.isNotBlank() }
            ?.let { BackupCipher.encrypt(plain, it) }
            ?: plain
        client.ensureFolder(target)
        client.upload(target, json)
        return count
    }

    /** Pulls the backup from WebDAV and restores it exactly like a local file. */
    suspend fun restoreFromWebDav(password: String? = null): BackupSummary {
        val client = webDav ?: throw IllegalStateException("WebDAV is not available")
        val current = settings.settings.first()
        return importJson(client.download(webDavTarget(current)), password)
    }

    /** Uploads the encrypted JSON to the hidden Google Drive app folder. */
    suspend fun uploadToDrive(password: String? = null): Int {
        val client = drive ?: throw IllegalStateException("Google Drive is not available")
        val (plain, count) = buildJson()
        val json = password?.takeIf { it.isNotBlank() }
            ?.let { BackupCipher.encrypt(plain, it) }
            ?: plain
        client.upload(json)
        return count
    }

    /** Pulls the backup from Google Drive and restores it like a local file. */
    suspend fun restoreFromDrive(password: String? = null): BackupSummary {
        val client = drive ?: throw IllegalStateException("Google Drive is not available")
        val text = client.download() ?: throw IllegalStateException("No backup on Google Drive yet")
        return importJson(text, password)
    }

    /** Tests a WebDAV address and credentials without uploading anything. */
    suspend fun testWebDav(
        url: String? = null,
        user: String? = null,
        password: String? = null,
    ): Boolean {
        val client = webDav ?: throw IllegalStateException("WebDAV is not available")
        val target = if (!url.isNullOrBlank()) {
            WebDavTarget(url.trim(), user.orEmpty(), password.orEmpty())
        } else {
            webDavTarget(settings.settings.first())
        }
        return client.check(target)
    }

    /**
     * Daily automatic backup. Runs once when a day has passed since the last one and writes
     * to every configured destination: WebDAV when an address is set, Google Drive when
     * connected. Returns true when at least one upload succeeded.
     */
    suspend fun autoBackupIfDue(): Boolean {
        val current = settings.settings.first()
        if (!current.autoBackupEnabled) return false
        val now = System.currentTimeMillis()
        if (now - current.autoBackupAt < AUTO_BACKUP_INTERVAL_MS) return false
        val hasWebDav = current.webDavUrl.isNotBlank()
        val hasDrive = drive?.connected(current) == true
        if (!hasWebDav && !hasDrive) return false
        var success = false
        if (hasWebDav) {
            runCatching { uploadToWebDav() }.onSuccess { success = true }
        }
        if (hasDrive) {
            runCatching { uploadToDrive() }.onSuccess { success = true }
        }
        if (success) settings.setAutoBackupAt(now)
        return success
    }

    private fun webDavTarget(current: AppSettings): WebDavTarget {
        if (current.webDavUrl.isBlank()) {
            throw IllegalStateException("No WebDAV address configured")
        }
        return WebDavTarget(
            baseUrl = current.webDavUrl,
            username = current.webDavUser,
            password = current.webDavPassword,
        )
    }

    suspend fun exportTo(uri: Uri, password: String? = null): Int = withContext(Dispatchers.IO) {
        val (plain, count) = buildJson()
        val json = password?.takeIf { it.isNotBlank() }
            ?.let { BackupCipher.encrypt(plain, it) }
            ?: plain
        context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(json.toByteArray())
        } ?: throw IllegalStateException("Could not open the target file")
        count
    }

    /** The same payload WebDAV uploads, exposed so both paths stay identical. */
    suspend fun buildJson(): Pair<String, Int> = withContext(Dispatchers.IO) {
        val current = settings.settings.first()
        val downloads = dao.all()

        val root = JSONObject().apply {
            put("format", FORMAT)
            put("version", VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("settings", settingsJson(current))

            val list = JSONArray()
            downloads.forEach { entity ->
                list.put(
                    JSONObject().apply {
                        put("url", entity.url)
                        put("fileName", entity.fileName)
                        put("category", entity.category.name)
                        entity.mimeType?.let { put("mimeType", it) }
                    },
                )
            }
            put("downloads", list)
        }

        root.toString(2) to downloads.size
    }

    suspend fun importFrom(uri: Uri): String = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            readBounded(stream, MAX_BYTES)
        } ?: throw IllegalStateException("Could not open the backup file")
    }

    /** True when the file is password-protected and still needs it. */
    fun isLocked(text: String): Boolean = BackupCipher.isEncrypted(text)

    /** Restores from already-loaded JSON, used by WebDAV and by file import alike. */
    suspend fun importJson(text: String, password: String? = null): BackupSummary =
        withContext(Dispatchers.IO) {
        val plain = if (BackupCipher.isEncrypted(text)) {
            val pass = password?.takeIf { it.isNotBlank() }
                ?: throw BackupLockedException()
            BackupCipher.decrypt(text, pass)
        } else {
            text
        }

        val current = settings.settings.first()
        val root = JSONObject(plain)
        if (root.optString("format") != FORMAT) {
            throw IllegalArgumentException("Not a Rakhsh backup")
        }

        val restored = root.optJSONObject("settings")?.let { json ->
            runCatching {
                // A backup file can come from anywhere. It restores preferences, but never
                // the WebDAV password, and it cannot switch off a lock the user turned on:
                // otherwise an imported file could hand the phone's contents to a stranger.
                val restored = settingsFromJson(json)
                settings.applyAll(
                    restored.copy(
                        webDavPassword = current.webDavPassword,
                        driveClientId = current.driveClientId,
                        driveRefreshToken = current.driveRefreshToken,
                        driveEmail = current.driveEmail,
                    ),
                )
                true
            }.getOrDefault(false)
        } ?: false

        var queued = 0
        var skipped = 0
        val list = root.optJSONArray("downloads") ?: JSONArray()
        for (index in 0 until list.length()) {
            val item = list.optJSONObject(index) ?: continue
            val url = item.optString("url").takeIf { it.startsWith("http") } ?: continue

            if (dao.countByUrl(url) > 0) {
                skipped++
                continue
            }

            runCatching {
                manager.enqueue(
                    DownloadRequest(
                        url = url,
                        fileName = item.optString("fileName").takeIf { it.isNotBlank() },
                        category = runCatching {
                            Category.valueOf(item.optString("category"))
                        }.getOrDefault(Category.OTHER),
                        mimeType = item.optString("mimeType").takeIf { it.isNotBlank() },
                    ),
                )
            }.onSuccess { queued++ }.onFailure { skipped++ }
        }

        BackupSummary(settingsRestored = restored, queued = queued, skipped = skipped)
    }

    /**
     * The password is deliberately left out: a backup file is a plain-text document that
     * people share, mail to themselves, or upload to a server. It is restored locally on the
     * same device only, because it lives outside this payload.
     */
    private fun settingsJson(value: AppSettings): JSONObject = JSONObject().apply {
        put("maxConcurrent", value.maxConcurrent)
        put("connections", value.connectionsPerDownload)
        put("retries", value.retryAttempts)
        put("bufferKb", value.bufferSizeKb)
        put("wifiOnly", value.wifiOnly)
        put("speedLimitKbps", value.speedLimitKbps)
        put("backgroundSpeedLimitKbps", value.backgroundSpeedLimitKbps)
        put("partSizeKb", value.partSizeKb)
        put("smartSplit", value.smartSplit)
        put("autoResume", value.autoResume)
        put("userAgentMode", value.userAgentMode.name)
        put("customUserAgent", value.customUserAgent)
        put("sortOrder", value.sortOrder.name)
        put("compactList", value.compactList)
        put("confirmDelete", value.confirmDelete)
        put("theme", value.themeMode.name)
        put("accent", value.accent.name)
        put("dynamicColor", value.dynamicColor)
        put("amoled", value.amoled)
        put("notifyProgress", value.notifyProgress)
        put("vibrate", value.vibrate)
        put("sound", value.sound)
        put("openAfterComplete", value.openAfterComplete)
        put("clipboardPrompt", value.clipboardPrompt)
        put("scheduleEnabled", value.scheduleEnabled)
        put("scheduleStartHour", value.scheduleStartHour)
        put("scheduleEndHour", value.scheduleEndHour)
        put("chargeOnly", value.chargeOnly)
        put("dynamicSplit", value.dynamicSplit)
        put("hlsMaxHeight", value.hlsMaxHeight)
        put("removeAfterComplete", value.removeAfterComplete)
        put("notifyOnComplete", value.notifyOnComplete)
        put("fontScale", value.fontScale.toDouble())
        put("proxyBypass", value.proxyBypass)
        put("siteConnections", value.siteConnections)
        put("siteHeaders", value.siteHeaders)
    }

    private fun settingsFromJson(json: JSONObject): AppSettings {
        val defaults = AppSettings()
        fun enumOf(name: String): String = json.optString(name, "")

        return AppSettings(
            maxConcurrent = json.optInt("maxConcurrent", defaults.maxConcurrent).coerceIn(1, 5),
            connectionsPerDownload = json.optInt("connections", defaults.connectionsPerDownload)
                .coerceIn(1, 32),
            retryAttempts = json.optInt("retries", defaults.retryAttempts).coerceIn(0, 8),
            bufferSizeKb = json.optInt("bufferKb", defaults.bufferSizeKb).coerceIn(16, 512),
            wifiOnly = json.optBoolean("wifiOnly", defaults.wifiOnly),
            speedLimitKbps = json.optInt("speedLimitKbps", defaults.speedLimitKbps)
                .coerceIn(0, 50_000),
            backgroundSpeedLimitKbps =
                json.optInt("backgroundSpeedLimitKbps", defaults.backgroundSpeedLimitKbps)
                    .coerceIn(0, 50_000),
            partSizeKb = json.optInt("partSizeKb", defaults.partSizeKb).coerceIn(256, 8192),
            smartSplit = json.optBoolean("smartSplit", defaults.smartSplit),
            autoResume = json.optBoolean("autoResume", defaults.autoResume),
            userAgentMode = parseEnum(enumOf("userAgentMode"), defaults.userAgentMode),
            customUserAgent = json.optString("customUserAgent", defaults.customUserAgent),
            sortOrder = parseEnum(enumOf("sortOrder"), defaults.sortOrder),
            compactList = json.optBoolean("compactList", defaults.compactList),
            confirmDelete = json.optBoolean("confirmDelete", defaults.confirmDelete),
            themeMode = parseEnum(enumOf("theme"), defaults.themeMode),
            accent = parseEnum(enumOf("accent"), defaults.accent),
            dynamicColor = json.optBoolean("dynamicColor", defaults.dynamicColor),
            amoled = json.optBoolean("amoled", defaults.amoled),
            notifyProgress = json.optBoolean("notifyProgress", defaults.notifyProgress),
            vibrate = json.optBoolean("vibrate", defaults.vibrate),
            sound = json.optBoolean("sound", defaults.sound),
            openAfterComplete = json.optBoolean("openAfterComplete", defaults.openAfterComplete),
            clipboardPrompt = json.optBoolean("clipboardPrompt", defaults.clipboardPrompt),
            scheduleEnabled = json.optBoolean("scheduleEnabled", defaults.scheduleEnabled),
            scheduleStartHour = json.optInt("scheduleStartHour", defaults.scheduleStartHour)
                .coerceIn(0, 23),
            scheduleEndHour = json.optInt("scheduleEndHour", defaults.scheduleEndHour)
                .coerceIn(0, 23),
            chargeOnly = json.optBoolean("chargeOnly", defaults.chargeOnly),
            dynamicSplit = json.optBoolean("dynamicSplit", defaults.dynamicSplit),
            hlsMaxHeight = json.optInt("hlsMaxHeight", defaults.hlsMaxHeight),
            removeAfterComplete = json.optBoolean("removeAfterComplete", defaults.removeAfterComplete),
            notifyOnComplete = json.optBoolean("notifyOnComplete", defaults.notifyOnComplete),
            fontScale = json.optDouble("fontScale", defaults.fontScale.toDouble())
                .toFloat().coerceIn(0.85f, 1.3f).let { if (it.isNaN()) defaults.fontScale else it },
            proxyBypass = json.optString("proxyBypass", defaults.proxyBypass).take(2000),
            siteConnections = json.optString("siteConnections", defaults.siteConnections).take(4000),
            siteHeaders = json.optString("siteHeaders", defaults.siteHeaders).take(20000),
        )
    }

    /** Reads at most [limit] bytes; a malformed backup must not exhaust memory. */
    private fun readBounded(stream: java.io.InputStream, limit: Int): String {
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(32 * 1024)
        var total = 0
        while (true) {
            val read = stream.read(chunk)
            if (read <= 0) break
            total += read
            if (total > limit) throw IllegalArgumentException("Backup file is too large")
            buffer.write(chunk, 0, read)
        }
        return buffer.toString("UTF-8")
    }

    private inline fun <reified T : Enum<T>> parseEnum(name: String, fallback: T): T =
        runCatching { enumValueOf<T>(name) }.getOrDefault(fallback)

    private companion object {
        const val AUTO_BACKUP_INTERVAL_MS = 24L * 60L * 60L * 1000L
        const val FORMAT = "rakhsh-backup"
        const val VERSION = 1
        const val MAX_BYTES = 4 * 1024 * 1024
    }
}
