package ir.rakhsh.dl

import android.content.Context
import ir.rakhsh.dl.data.db.DownloadDao
import ir.rakhsh.dl.cloud.CloudClient
import ir.rakhsh.dl.data.backup.BackupManager
import ir.rakhsh.dl.data.db.RakhshDatabase
import ir.rakhsh.dl.data.prefs.SettingsRepository
import ir.rakhsh.dl.engine.ClientHolder
import ir.rakhsh.dl.engine.DownloadEngine
import ir.rakhsh.dl.engine.DownloadManager
import ir.rakhsh.dl.engine.HttpProbe
import ir.rakhsh.dl.engine.Notifier
import ir.rakhsh.dl.data.backup.WebDavBackup
import ir.rakhsh.dl.engine.dash.DashDownloader
import ir.rakhsh.dl.security.AppLockController
import ir.rakhsh.dl.engine.hls.HlsDownloader
import ir.rakhsh.dl.storage.StorageManager
import ir.rakhsh.dl.torrent.TorrentManager
import ir.rakhsh.dl.update.UpdateCenter
import ir.rakhsh.dl.update.UpdateChecker
import ir.rakhsh.dl.util.CacheCleaner
import ir.rakhsh.dl.util.ForegroundState
import ir.rakhsh.dl.util.NetworkMonitor
import ir.rakhsh.dl.util.NetworkState
import ir.rakhsh.dl.util.PowerMonitor
import ir.rakhsh.dl.util.WebDataCleaner
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient

/**
 * Small hand-wired dependency graph. No annotation processor, no reflection:
 * the whole object graph is three lazy fields deep.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    /** Application context for small helpers that need it outside a screen. */
    val context: Context get() = appContext

    val database: RakhshDatabase by lazy { RakhshDatabase.build(appContext) }
    val dao: DownloadDao by lazy { database.downloadDao() }
    val settings: SettingsRepository by lazy { SettingsRepository(appContext) }
    private val folderHolder = java.util.concurrent.atomic.AtomicReference("Rakhsh")
    private val categoryFoldersHolder = java.util.concurrent.atomic.AtomicBoolean(false)
    private val siteRulesHolder = java.util.concurrent.atomic.AtomicReference("")

    val storage: StorageManager by lazy {
        StorageManager(
            context = appContext,
            folderProvider = { folderHolder.get() },
            categoryFoldersProvider = { categoryFoldersHolder.get() },
            siteRulesProvider = { siteRulesHolder.get() },
        )
    }
    val notifier: Notifier by lazy { Notifier(appContext, lock.store) }

    /** PIN and fingerprint gate; read synchronously by the activity. */
    val lock: AppLockController by lazy { AppLockController(appContext) }
    val network: NetworkState by lazy { NetworkState(appContext) }
    val foreground: ForegroundState by lazy { ForegroundState(appContext) }

    /** Shared HTTP stack; the proxy is applied per request from the user's settings. */
    val clients: ClientHolder by lazy { ClientHolder(baseClient, settings) }

    private val baseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            // A stalled socket is noticed sooner so a dropped link resumes instead of hanging.
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            // Enough idle slots for several files running many parts each.
            .connectionPool(ConnectionPool(32, 5, TimeUnit.MINUTES))
            .build()
    }

    val probe: HttpProbe by lazy { HttpProbe(clients) }

    val engine: DownloadEngine by lazy {
        DownloadEngine(clients, probe, storage)
    }

    val manager: DownloadManager by lazy {
        DownloadManager(
            appContext, dao, settings, engine, storage, notifier, network, probe,
            HlsDownloader(appContext, clients) { settings.settings.first().hlsMaxHeight },
            DashDownloader(appContext, clients),
            foreground = foreground,
        )
    }

    val webDav: WebDavBackup by lazy { WebDavBackup(clients) }

    /** Built-in BitTorrent client; tasks persist in filesDir/torrent_tasks.json. */
    val torrents: TorrentManager by lazy {
        TorrentManager(appContext, storage, clients, scope)
    }

    /** Google Drive backup (OAuth PKCE, drive.appdata scope) for Plus users. */
    val driveBackup: ir.rakhsh.dl.data.backup.DriveBackup by lazy {
        ir.rakhsh.dl.data.backup.DriveBackup(appContext, clients, settings)
    }

    /** Self-hosted upload + one-time 24h link server client. */
    val cloud: CloudClient by lazy { CloudClient(clients) }

    /** In-app update check against the app's store page. */
    val updateChecker: UpdateChecker by lazy { UpdateChecker(clients) }

    val updater: UpdateCenter by lazy { UpdateCenter(updateChecker, settings, scope) }

    val backup: BackupManager by lazy {
        BackupManager(
            appContext,
            settings,
            dao,
            manager,
            webDav,
            if (Features.driveBackup) driveBackup else null,
        )
    }

    /** One-shot result of the Google Drive sign-in redirect (empty string means failure). */
    val driveMessage = MutableStateFlow<String?>(null)

    /**
     * Links handed over by "open with" and share intents. A buffered channel rather than a
     * state value: a link waits until the UI has really taken it (for example while the lock
     * screen is up) and a new link can never overwrite one that has not been handled yet.
     */
    val linkInbox = kotlinx.coroutines.channels.Channel<String>(
        kotlinx.coroutines.channels.Channel.UNLIMITED,
    )

    /** One-shot sentence for the downloads screen, e.g. after a link was queued in a tap. */
    val linkMessage = MutableStateFlow<Int?>(null)

    /** A link found in the clipboard; it pre-fills the form instead of starting by itself. */
    val clipInbox = MutableStateFlow<String?>(null)

    private val networkMonitor: NetworkMonitor by lazy {
        NetworkMonitor(appContext) { online ->
            clients.onNetworkChanged()
            manager.onNetworkChanged(online)
        }
    }

    /** Charger plug/unplug wake-up, so charging-only rows start or stop immediately. */
    private val powerMonitor: PowerMonitor by lazy {
        PowerMonitor(appContext) { manager.onPowerChanged() }
    }

    private val scope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default,
    )

    init {
        networkMonitor.start()
        powerMonitor.start()
        // Keep the storage folder in sync with whatever the user picked in settings.
        scope.launch {
            settings.settings.collect { current ->
                folderHolder.set(current.downloadFolder.ifBlank { "Rakhsh" })
                categoryFoldersHolder.set(current.categoryFolders)
                siteRulesHolder.set(current.siteFolders)
            }
        }
        // A settings change (Wi-Fi only, schedule window, charger-only schedule, concurrency)
        // must take effect on the running queue right away, not on the next minute's sweep.
        scope.launch {
            settings.settings.drop(1).collect { manager.pump() }
        }
        // Ask the store for the latest published version in the background at start-up,
        // then keep checking while the process is alive. Switched off by default.
        if (Features.autoUpdate) {
            updater.checkOnStartup()
            updater.startPeriodicChecks()
        }
        // Daily automatic backup: checks once at start and then hourly while the app lives.
        // The Drive half is skipped by BackupManager when Drive backup is not built in.
        scope.launch {
            while (isActive) {
                runCatching { backup.autoBackupIfDue() }
                delay(60L * 60L * 1000L)
            }
        }
        // Clear streaming temp folders left behind when a previous process was killed, and
        // trim WebView's HTTP cache once the app's own caches pass the size cap.
        scope.launch(Dispatchers.IO) {
            CacheCleaner.purgeStreamWorkDirs(appContext)
            if (CacheCleaner.cacheSize(appContext) > CacheCleaner.MAX_CACHE_BYTES) {
                withContext(Dispatchers.Main.immediate) { WebDataCleaner.clearHttpCache(appContext) }
            }
        }
    }
}
