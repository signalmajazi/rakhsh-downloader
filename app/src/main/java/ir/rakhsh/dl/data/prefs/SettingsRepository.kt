package ir.rakhsh.dl.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class AccentColor { BRAND, OCEAN, AMBER, FOREST }

enum class SortOrder { NEWEST, OLDEST, NAME, SIZE }

enum class UserAgentMode { DEFAULT, DESKTOP, CUSTOM }

enum class ProxyType { OFF, HTTP, SOCKS }

/** A manual proxy, applied to every request the app makes. */
data class ProxyConfig(
    val type: ProxyType = ProxyType.OFF,
    val host: String = "",
    val port: Int = 8080,
    val user: String = "",
    val password: String = "",
) {
    val enabled: Boolean get() = type != ProxyType.OFF && host.isNotBlank() && port in 1..65535

    /** Changes whenever something that affects the socket setup changes. */
    val key: String get() = "$type|$host|$port|$user|$password"
}

/** Small bookkeeping record for the in-app update check. */
data class UpdateCheckMeta(
    val lastCheckedAt: Long = 0L,
    val notifiedVersion: String = "",
    val latestVersion: String = "",
)

/**
 * Ready-made tuning shown at the top of settings. Each one only touches the knobs that
 * decide how much of the phone a download may use.
 */
enum class SpeedPreset(val concurrent: Int, val connections: Int, val bufferKb: Int) {
    BATTERY(1, 4, 32),
    BALANCED(2, 8, 64),
    TURBO(3, 16, 128),
    ;

    fun matches(settings: AppSettings): Boolean =
        settings.maxConcurrent == concurrent &&
            settings.connectionsPerDownload == connections &&
            settings.bufferSizeKb == bufferKb
}

data class AppSettings(
    val maxConcurrent: Int = 3,
    val connectionsPerDownload: Int = 16,
    val retryAttempts: Int = 6,
    val bufferSizeKb: Int = 128,
    val wifiOnly: Boolean = false,
    val speedLimitKbps: Int = 0,
    /** Lower cap used while the app is in the background; 0 disables the extra limit. */
    val backgroundSpeedLimitKbps: Int = 0,
    /** Smallest slice of a file, in KB; bigger parts mean fewer requests per file. */
    val partSizeKb: Int = 1024,
    val smartSplit: Boolean = true,
    val autoResume: Boolean = true,
    val userAgentMode: UserAgentMode = UserAgentMode.DEFAULT,
    val customUserAgent: String = "",
    val sortOrder: SortOrder = SortOrder.NEWEST,
    val compactList: Boolean = false,
    val confirmDelete: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accent: AccentColor = AccentColor.BRAND,
    /** Off by default: the brand palette is the design, wallpaper colours are opt-in. */
    val dynamicColor: Boolean = false,
    val amoled: Boolean = false,
    val notifyProgress: Boolean = true,
    val vibrate: Boolean = true,
    val sound: Boolean = true,
    val openAfterComplete: Boolean = true,
    /** Take a finished file off the list (the file itself stays on disk). */
    val removeAfterComplete: Boolean = false,
    /** Post a "download finished" notification; separate from per-progress updates. */
    val notifyOnComplete: Boolean = true,
    /** Whole-app text scale; 1 is the default. */
    val fontScale: Float = 1f,
    /** Hosts (one per line, *.wildcards allowed) that skip the manual proxy. */
    val proxyBypass: String = "",
    /** Extra connections for heavy sites, remembered per host as JSON. */
    val siteConnections: String = "",
    /** Per-host User-Agent / Referer rules stored as JSON. */
    val siteHeaders: String = "",
    /** Split a slow slice in two while the download runs. */
    val dynamicSplit: Boolean = false,
    /** Highest rendition HLS keeps, in lines; 0 means the best one the playlist offers. */
    val hlsMaxHeight: Int = 0,
    val notificationAsked: Boolean = false,
    /** The first-run tips card has been dismissed. */
    val onboardingDone: Boolean = false,
    val clipboardPrompt: Boolean = true,
    val scheduleEnabled: Boolean = false,
    val scheduleStartHour: Int = 1,
    val scheduleEndHour: Int = 7,
    val chargeOnly: Boolean = false,
    /** Sub-folder under Downloads; restricted to letters, digits, dash and underscore. */
    val downloadFolder: String = "Rakhsh",
    /** Put each category in its own sub-folder of [downloadFolder]. */
    val categoryFolders: Boolean = false,
    /** Persisted SAF tree; empty means "use Downloads/<downloadFolder>". */
    val downloadTreeUri: String = "",
    val proxy: ProxyConfig = ProxyConfig(),
    /** A link shared from another app goes straight to the queue instead of opening the sheet. */
    val quickCapture: Boolean = true,
    /** ISO weekdays (1 = Monday … 7 = Sunday) the schedule is allowed to run. */
    val scheduleDays: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7),
    /** Rules of "this domain goes into this sub-folder", as JSON. */
    val siteFolders: String = "",
    val webDavUrl: String = "",
    val webDavUser: String = "",
    val webDavPassword: String = "",
    /** Daily automatic backup to the configured cloud (WebDAV and/or Google Drive). */
    val autoBackupEnabled: Boolean = false,
    val autoBackupAt: Long = 0L,
    /** Google Drive: the user's own OAuth client id and the saved refresh token. */
    val driveClientId: String = "",
    val driveRefreshToken: String = "",
    val driveEmail: String = "",
    /** Base URL of the self-hosted upload/link server; empty means "not configured". */
    val cloudBaseUrl: String = "",
    /** Bearer token for that server; stored on the device only. */
    val cloudToken: String = "",
) {
    /** The User-Agent sent to servers; some hosts reject unknown clients outright. */
    val userAgent: String?
        get() = when (userAgentMode) {
            UserAgentMode.DEFAULT -> null
            UserAgentMode.DESKTOP ->
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            UserAgentMode.CUSTOM -> customUserAgent.trim().takeIf { it.isNotEmpty() }
        }
}

private val Context.dataStore by preferencesDataStore(name = "rakhsh_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val MAX_CONCURRENT = intPreferencesKey("max_concurrent")
        val CONNECTIONS = intPreferencesKey("connections")
        val RETRIES = intPreferencesKey("retry_attempts")
        val BUFFER = intPreferencesKey("buffer_size_kb")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val SPEED_LIMIT = intPreferencesKey("speed_limit_kbps")
        val BG_SPEED_LIMIT = intPreferencesKey("background_speed_limit_kbps")
        val PART_SIZE = intPreferencesKey("part_size_kb")
        val SMART_SPLIT = booleanPreferencesKey("smart_split")
        val AUTO_RESUME = booleanPreferencesKey("auto_resume")
        val UA_MODE = stringPreferencesKey("ua_mode")
        val UA_CUSTOM = stringPreferencesKey("ua_custom")
        val SORT = stringPreferencesKey("sort_order")
        val COMPACT = booleanPreferencesKey("compact_list")
        val CONFIRM_DELETE = booleanPreferencesKey("confirm_delete")
        val THEME = stringPreferencesKey("theme")
        val ACCENT = stringPreferencesKey("accent")
        // v2 so a stored "true" from older builds does not keep overriding the palette.
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color_v2")
        val AMOLED = booleanPreferencesKey("amoled")
        val NOTIFY = booleanPreferencesKey("notify_progress")
        val VIBRATE = booleanPreferencesKey("vibrate")
        val SOUND = booleanPreferencesKey("sound")
        val OPEN_AFTER = booleanPreferencesKey("open_after_complete")
        val REMOVE_AFTER = booleanPreferencesKey("remove_after_complete")
        val NOTIFY_ON_COMPLETE = booleanPreferencesKey("notify_on_complete")
        val FONT_SCALE = floatPreferencesKey("font_scale")
        val PROXY_BYPASS = stringPreferencesKey("proxy_bypass")
        val SITE_CONNECTIONS = stringPreferencesKey("site_connections")
        val SITE_HEADERS = stringPreferencesKey("site_headers")
        val DYNAMIC_SPLIT = booleanPreferencesKey("dynamic_split")
        val HLS_MAX_HEIGHT = intPreferencesKey("hls_max_height")
        val NOTIF_ASKED = booleanPreferencesKey("notification_asked")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val CLIPBOARD = booleanPreferencesKey("clipboard_prompt")
        val SCHEDULE = booleanPreferencesKey("schedule_enabled")
        val SCHEDULE_START = intPreferencesKey("schedule_start_hour")
        val SCHEDULE_END = intPreferencesKey("schedule_end_hour")
        val CHARGE_ONLY = booleanPreferencesKey("charge_only")
        val FOLDER = stringPreferencesKey("download_folder")
        val CATEGORY_FOLDERS = booleanPreferencesKey("category_folders")
        val TREE_URI = stringPreferencesKey("download_tree_uri")
        val PROXY_TYPE = stringPreferencesKey("proxy_type")
        val PROXY_HOST = stringPreferencesKey("proxy_host")
        val PROXY_PORT = intPreferencesKey("proxy_port")
        val PROXY_USER = stringPreferencesKey("proxy_user")
        val PROXY_PASS = stringPreferencesKey("proxy_pass")
        val QUICK_CAPTURE = booleanPreferencesKey("quick_capture")
        val SCHEDULE_DAYS = stringPreferencesKey("schedule_days")
        val SITE_FOLDERS = stringPreferencesKey("site_folders")
        val WEBDAV_URL = stringPreferencesKey("webdav_url")
        val WEBDAV_USER = stringPreferencesKey("webdav_user")
        val WEBDAV_PASS = stringPreferencesKey("webdav_pass")
        val AUTO_BACKUP = booleanPreferencesKey("auto_backup")
        val AUTO_BACKUP_AT = longPreferencesKey("auto_backup_at")
        val DRIVE_CLIENT_ID = stringPreferencesKey("drive_client_id")
        val DRIVE_REFRESH = stringPreferencesKey("drive_refresh_token")
        val DRIVE_EMAIL = stringPreferencesKey("drive_email")
        val CLOUD_URL = stringPreferencesKey("cloud_base_url")
        val CLOUD_TOKEN = stringPreferencesKey("cloud_token")
        // Not user settings: they just remember when we last checked and what was announced.
        val UPDATE_LAST_CHECK = longPreferencesKey("update_last_check")
        val UPDATE_NOTIFIED = stringPreferencesKey("update_notified")
        val UPDATE_LATEST = stringPreferencesKey("update_latest")
    }

    val settings: Flow<AppSettings> = context.dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { p ->
            AppSettings(
                maxConcurrent = p[Keys.MAX_CONCURRENT] ?: 3,
                connectionsPerDownload = p[Keys.CONNECTIONS] ?: 16,
                retryAttempts = p[Keys.RETRIES] ?: 6,
                bufferSizeKb = p[Keys.BUFFER] ?: 128,
                wifiOnly = p[Keys.WIFI_ONLY] ?: false,
                speedLimitKbps = p[Keys.SPEED_LIMIT] ?: 0,
                backgroundSpeedLimitKbps = p[Keys.BG_SPEED_LIMIT] ?: 0,
                partSizeKb = p[Keys.PART_SIZE] ?: 1024,
                smartSplit = p[Keys.SMART_SPLIT] ?: true,
                autoResume = p[Keys.AUTO_RESUME] ?: true,
                userAgentMode = enumOf(p[Keys.UA_MODE], UserAgentMode.DEFAULT),
                customUserAgent = p[Keys.UA_CUSTOM] ?: "",
                sortOrder = enumOf(p[Keys.SORT], SortOrder.NEWEST),
                compactList = p[Keys.COMPACT] ?: false,
                confirmDelete = p[Keys.CONFIRM_DELETE] ?: true,
                themeMode = enumOf(p[Keys.THEME], ThemeMode.SYSTEM),
                accent = enumOf(p[Keys.ACCENT], AccentColor.BRAND),
                dynamicColor = p[Keys.DYNAMIC_COLOR] ?: false,
                amoled = p[Keys.AMOLED] ?: false,
                notifyProgress = p[Keys.NOTIFY] ?: true,
                vibrate = p[Keys.VIBRATE] ?: true,
                sound = p[Keys.SOUND] ?: true,
                openAfterComplete = p[Keys.OPEN_AFTER] ?: true,
                removeAfterComplete = p[Keys.REMOVE_AFTER] ?: false,
                notifyOnComplete = p[Keys.NOTIFY_ON_COMPLETE] ?: true,
                fontScale = (p[Keys.FONT_SCALE] ?: 1f).coerceIn(0.85f, 1.3f),
                proxyBypass = p[Keys.PROXY_BYPASS] ?: "",
                siteConnections = p[Keys.SITE_CONNECTIONS] ?: "",
                siteHeaders = p[Keys.SITE_HEADERS] ?: "",
                dynamicSplit = p[Keys.DYNAMIC_SPLIT] ?: false,
                hlsMaxHeight = p[Keys.HLS_MAX_HEIGHT] ?: 0,
                notificationAsked = p[Keys.NOTIF_ASKED] ?: false,
                onboardingDone = p[Keys.ONBOARDING_DONE] ?: false,
                clipboardPrompt = p[Keys.CLIPBOARD] ?: true,
                scheduleEnabled = p[Keys.SCHEDULE] ?: false,
                scheduleStartHour = p[Keys.SCHEDULE_START] ?: 1,
                scheduleEndHour = p[Keys.SCHEDULE_END] ?: 7,
                chargeOnly = p[Keys.CHARGE_ONLY] ?: false,
                downloadFolder = p[Keys.FOLDER]?.takeIf { it.isNotBlank() } ?: "Rakhsh",
                categoryFolders = p[Keys.CATEGORY_FOLDERS] ?: false,
                downloadTreeUri = p[Keys.TREE_URI] ?: "",
                proxy = ProxyConfig(
                    type = enumOf(p[Keys.PROXY_TYPE], ProxyType.OFF),
                    host = p[Keys.PROXY_HOST] ?: "",
                    port = p[Keys.PROXY_PORT] ?: 8080,
                    user = p[Keys.PROXY_USER] ?: "",
                    password = p[Keys.PROXY_PASS] ?: "",
                ),
                quickCapture = p[Keys.QUICK_CAPTURE] ?: true,
                scheduleDays = (p[Keys.SCHEDULE_DAYS] ?: "1,2,3,4,5,6,7")
                    .split(',')
                    .mapNotNull { it.trim().toIntOrNull() }
                    .filter { it in 1..7 }
                    .toSet()
                    .ifEmpty { setOf(1, 2, 3, 4, 5, 6, 7) },
                siteFolders = p[Keys.SITE_FOLDERS] ?: "",
                webDavUrl = p[Keys.WEBDAV_URL] ?: "",
                webDavUser = p[Keys.WEBDAV_USER] ?: "",
                webDavPassword = p[Keys.WEBDAV_PASS] ?: "",
                autoBackupEnabled = p[Keys.AUTO_BACKUP] ?: false,
                autoBackupAt = p[Keys.AUTO_BACKUP_AT] ?: 0L,
                driveClientId = p[Keys.DRIVE_CLIENT_ID] ?: "",
                driveRefreshToken = p[Keys.DRIVE_REFRESH] ?: "",
                driveEmail = p[Keys.DRIVE_EMAIL] ?: "",
                cloudBaseUrl = p[Keys.CLOUD_URL] ?: "",
                cloudToken = p[Keys.CLOUD_TOKEN] ?: "",
            )
        }

    suspend fun setMaxConcurrent(value: Int) = edit { it[Keys.MAX_CONCURRENT] = value.coerceIn(1, 5) }

    suspend fun setConnections(value: Int) = edit { it[Keys.CONNECTIONS] = value.coerceIn(1, 32) }

    suspend fun setRetryAttempts(value: Int) = edit { it[Keys.RETRIES] = value.coerceIn(0, 8) }

    suspend fun setBufferSizeKb(value: Int) =
        edit { it[Keys.BUFFER] = value.coerceIn(16, 512) }

    suspend fun setWifiOnly(value: Boolean) = edit { it[Keys.WIFI_ONLY] = value }

    suspend fun setSpeedLimitKbps(value: Int) = edit { it[Keys.SPEED_LIMIT] = value.coerceIn(0, 50_000) }

    suspend fun setBackgroundSpeedLimitKbps(value: Int) =
        edit { it[Keys.BG_SPEED_LIMIT] = value.coerceIn(0, 50_000) }

    suspend fun setPartSizeKb(value: Int) = edit {
        it[Keys.PART_SIZE] = value.coerceIn(256, 8192)
    }

    suspend fun setSmartSplit(value: Boolean) = edit { it[Keys.SMART_SPLIT] = value }

    suspend fun setAutoResume(value: Boolean) = edit { it[Keys.AUTO_RESUME] = value }

    suspend fun setUserAgentMode(value: UserAgentMode) = edit { it[Keys.UA_MODE] = value.name }

    suspend fun setCustomUserAgent(value: String) = edit { it[Keys.UA_CUSTOM] = value.take(300) }

    suspend fun setSortOrder(value: SortOrder) = edit { it[Keys.SORT] = value.name }

    suspend fun setCompactList(value: Boolean) = edit { it[Keys.COMPACT] = value }

    suspend fun setConfirmDelete(value: Boolean) = edit { it[Keys.CONFIRM_DELETE] = value }

    suspend fun setThemeMode(value: ThemeMode) = edit { it[Keys.THEME] = value.name }

    suspend fun setAccent(value: AccentColor) = edit { it[Keys.ACCENT] = value.name }

    suspend fun setDynamicColor(value: Boolean) = edit { it[Keys.DYNAMIC_COLOR] = value }

    suspend fun setAmoled(value: Boolean) = edit { it[Keys.AMOLED] = value }

    suspend fun setNotifyProgress(value: Boolean) = edit { it[Keys.NOTIFY] = value }

    suspend fun setVibrate(value: Boolean) = edit { it[Keys.VIBRATE] = value }

    suspend fun setSound(value: Boolean) = edit { it[Keys.SOUND] = value }

    suspend fun setOpenAfterComplete(value: Boolean) = edit { it[Keys.OPEN_AFTER] = value }

    suspend fun setRemoveAfterComplete(value: Boolean) = edit { it[Keys.REMOVE_AFTER] = value }

    suspend fun setNotifyOnComplete(value: Boolean) = edit { it[Keys.NOTIFY_ON_COMPLETE] = value }

    suspend fun setFontScale(value: Float) = edit { it[Keys.FONT_SCALE] = value.coerceIn(0.85f, 1.3f) }

    suspend fun setProxyBypass(value: String) = edit { it[Keys.PROXY_BYPASS] = value.take(2000) }

    suspend fun setSiteConnections(json: String) = edit { it[Keys.SITE_CONNECTIONS] = json.take(4000) }
    suspend fun setSiteHeaders(json: String) = edit { it[Keys.SITE_HEADERS] = json.take(20000) }

    suspend fun setDynamicSplit(value: Boolean) = edit { it[Keys.DYNAMIC_SPLIT] = value }

    suspend fun setHlsMaxHeight(value: Int) = edit { it[Keys.HLS_MAX_HEIGHT] = value.coerceIn(0, 2160) }

    suspend fun setNotificationAsked(value: Boolean) = edit { it[Keys.NOTIF_ASKED] = value }

    suspend fun setOnboardingDone(value: Boolean) = edit { it[Keys.ONBOARDING_DONE] = value }

    suspend fun setClipboardPrompt(value: Boolean) = edit { it[Keys.CLIPBOARD] = value }

    suspend fun setScheduleEnabled(value: Boolean) = edit { it[Keys.SCHEDULE] = value }

    suspend fun setScheduleStartHour(value: Int) =
        edit { it[Keys.SCHEDULE_START] = value.coerceIn(0, 23) }

    suspend fun setScheduleEndHour(value: Int) =
        edit { it[Keys.SCHEDULE_END] = value.coerceIn(0, 23) }

    suspend fun setChargeOnly(value: Boolean) = edit { it[Keys.CHARGE_ONLY] = value }

    suspend fun setDownloadFolder(value: String) = edit {
        it[Keys.FOLDER] = value.filter { ch -> ch.isLetterOrDigit() || ch == '-' || ch == '_' }
            .take(40)
            .ifBlank { "Rakhsh" }
    }

    suspend fun setCategoryFolders(value: Boolean) = edit { it[Keys.CATEGORY_FOLDERS] = value }

    suspend fun setDownloadTreeUri(value: String) = edit { it[Keys.TREE_URI] = value }

    suspend fun setProxy(config: ProxyConfig) = edit {
        it[Keys.PROXY_TYPE] = config.type.name
        it[Keys.PROXY_HOST] = config.host.trim().take(120)
        it[Keys.PROXY_PORT] = config.port.coerceIn(1, 65535)
        it[Keys.PROXY_USER] = config.user.take(120)
        it[Keys.PROXY_PASS] = config.password.take(200)
    }

    suspend fun setQuickCapture(value: Boolean) = edit { it[Keys.QUICK_CAPTURE] = value }

    suspend fun setScheduleDays(days: Set<Int>) = edit {
        val clean = days.filter { it in 1..7 }.sorted()
        it[Keys.SCHEDULE_DAYS] = (clean.ifEmpty { listOf(1, 2, 3, 4, 5, 6, 7) }).joinToString(",")
    }

    suspend fun setSiteFolders(json: String) = edit { it[Keys.SITE_FOLDERS] = json.take(4000) }

    suspend fun setWebDav(url: String, user: String, password: String) = edit {
        it[Keys.WEBDAV_URL] = url.trim()
        it[Keys.WEBDAV_USER] = user.trim()
        it[Keys.WEBDAV_PASS] = password
    }

    suspend fun setAutoBackup(enabled: Boolean) = edit { it[Keys.AUTO_BACKUP] = enabled }

    suspend fun setAutoBackupAt(at: Long) = edit { it[Keys.AUTO_BACKUP_AT] = at }

    suspend fun setDriveClientId(clientId: String) = edit {
        it[Keys.DRIVE_CLIENT_ID] = clientId.trim().take(200)
    }

    suspend fun setDriveToken(refreshToken: String, email: String) = edit {
        it[Keys.DRIVE_REFRESH] = refreshToken
        it[Keys.DRIVE_EMAIL] = email.take(200)
    }

    suspend fun clearDriveToken() = edit {
        it.remove(Keys.DRIVE_REFRESH)
        it.remove(Keys.DRIVE_EMAIL)
    }

    suspend fun setCloud(baseUrl: String, token: String) = edit {
        it[Keys.CLOUD_URL] = baseUrl.trim().trimEnd('/')
        it[Keys.CLOUD_TOKEN] = token.trim()
    }

    /** Reads the stored update-check record without touching the settings snapshot. */
    suspend fun updateCheckMeta(): UpdateCheckMeta {
        val prefs = context.dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .first()
        return UpdateCheckMeta(
            lastCheckedAt = prefs[Keys.UPDATE_LAST_CHECK] ?: 0L,
            notifiedVersion = prefs[Keys.UPDATE_NOTIFIED] ?: "",
            latestVersion = prefs[Keys.UPDATE_LATEST] ?: "",
        )
    }

    suspend fun setUpdateChecked(at: Long, latestVersion: String) = edit {
        it[Keys.UPDATE_LAST_CHECK] = at
        if (latestVersion.isNotBlank()) it[Keys.UPDATE_LATEST] = latestVersion
    }

    suspend fun setUpdateNotified(version: String) = edit {
        it[Keys.UPDATE_NOTIFIED] = version
    }

    /** Puts every preference back to its default, keeping the user's downloads untouched. */
    suspend fun resetToDefaults() = edit { it.clear() }

    /** Writes a whole snapshot at once, used when restoring a backup file. */
    suspend fun applyAll(value: AppSettings) = edit { p ->
        p[Keys.MAX_CONCURRENT] = value.maxConcurrent
        p[Keys.CONNECTIONS] = value.connectionsPerDownload
        p[Keys.RETRIES] = value.retryAttempts
        p[Keys.BUFFER] = value.bufferSizeKb
        p[Keys.WIFI_ONLY] = value.wifiOnly
        p[Keys.SPEED_LIMIT] = value.speedLimitKbps
        p[Keys.BG_SPEED_LIMIT] = value.backgroundSpeedLimitKbps
        p[Keys.PART_SIZE] = value.partSizeKb
        p[Keys.SMART_SPLIT] = value.smartSplit
        p[Keys.AUTO_RESUME] = value.autoResume
        p[Keys.UA_MODE] = value.userAgentMode.name
        p[Keys.UA_CUSTOM] = value.customUserAgent
        p[Keys.SORT] = value.sortOrder.name
        p[Keys.COMPACT] = value.compactList
        p[Keys.CONFIRM_DELETE] = value.confirmDelete
        p[Keys.THEME] = value.themeMode.name
        p[Keys.ACCENT] = value.accent.name
        p[Keys.DYNAMIC_COLOR] = value.dynamicColor
        p[Keys.AMOLED] = value.amoled
        p[Keys.NOTIFY] = value.notifyProgress
        p[Keys.VIBRATE] = value.vibrate
        p[Keys.SOUND] = value.sound
        p[Keys.OPEN_AFTER] = value.openAfterComplete
        p[Keys.REMOVE_AFTER] = value.removeAfterComplete
        p[Keys.NOTIFY_ON_COMPLETE] = value.notifyOnComplete
        p[Keys.FONT_SCALE] = value.fontScale
        p[Keys.PROXY_BYPASS] = value.proxyBypass
        p[Keys.SITE_CONNECTIONS] = value.siteConnections
        p[Keys.SITE_HEADERS] = value.siteHeaders
        p[Keys.DYNAMIC_SPLIT] = value.dynamicSplit
        p[Keys.HLS_MAX_HEIGHT] = value.hlsMaxHeight
        p[Keys.NOTIF_ASKED] = value.notificationAsked
        p[Keys.ONBOARDING_DONE] = value.onboardingDone
        p[Keys.CLIPBOARD] = value.clipboardPrompt
        p[Keys.SCHEDULE] = value.scheduleEnabled
        p[Keys.SCHEDULE_START] = value.scheduleStartHour
        p[Keys.SCHEDULE_END] = value.scheduleEndHour
        p[Keys.CHARGE_ONLY] = value.chargeOnly
        p[Keys.FOLDER] = value.downloadFolder
        p[Keys.CATEGORY_FOLDERS] = value.categoryFolders
        p[Keys.TREE_URI] = value.downloadTreeUri
        p[Keys.PROXY_TYPE] = value.proxy.type.name
        p[Keys.PROXY_HOST] = value.proxy.host
        p[Keys.PROXY_PORT] = value.proxy.port
        p[Keys.PROXY_USER] = value.proxy.user
        p[Keys.PROXY_PASS] = value.proxy.password
        p[Keys.QUICK_CAPTURE] = value.quickCapture
        p[Keys.SCHEDULE_DAYS] = value.scheduleDays.sorted().joinToString(",")
        p[Keys.SITE_FOLDERS] = value.siteFolders
        p[Keys.WEBDAV_URL] = value.webDavUrl
        p[Keys.WEBDAV_USER] = value.webDavUser
        p[Keys.WEBDAV_PASS] = value.webDavPassword
        p[Keys.AUTO_BACKUP] = value.autoBackupEnabled
        p[Keys.AUTO_BACKUP_AT] = value.autoBackupAt
        p[Keys.DRIVE_CLIENT_ID] = value.driveClientId
        p[Keys.CLOUD_URL] = value.cloudBaseUrl
        p[Keys.CLOUD_TOKEN] = value.cloudToken
    }

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        context.dataStore.edit { block(it) }
    }

    private inline fun <reified T : Enum<T>> enumOf(value: String?, fallback: T): T =
        value?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: fallback
}
