package ir.rakhsh.dl.engine

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import ir.rakhsh.dl.RakhshApp
import ir.rakhsh.dl.data.prefs.SettingsRepository
import ir.rakhsh.dl.torrent.TorrentManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var manager: DownloadManager
    private lateinit var notifier: Notifier
    private lateinit var settings: SettingsRepository
    private lateinit var torrents: TorrentManager
    private var observer: Job? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as RakhshApp).container
        manager = container.manager
        notifier = container.notifier
        settings = container.settings
        torrents = container.torrents
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // startForeground must always be called after startForegroundService, even if
        // building the notification fails. Swallowing that failure used to leave the system
        // to kill the app a few seconds later, so a failure now stops the service cleanly.
        val promoted = runCatching { promoteToForeground() }.isSuccess
        if (!promoted) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_PAUSE_ALL -> scope.launch { manager.pauseAll() }
            ACTION_RESUME_ALL -> scope.launch { manager.resumeAll() }
            ACTION_CANCEL_ALL -> scope.launch { manager.cancelActive() }
            // ensureRunning() starts the service with an explicit Intent that has no action;
            // that is a normal foreground start, not a system restart. Only a truly null Intent
            // means the system restarted a sticky service after the process was killed.
            null -> if (intent == null) manager.restore()
        }

        observe()
        return START_STICKY
    }

    private fun promoteToForeground() {
        notifier.ensureChannels()
        val live = manager.live.value
        val torrentTasks = torrents.tasks.value.filter { it.busy }
        val notification = notifier.buildProgress(
            activeCount = live.size + torrentTasks.size,
            totalDownloaded = live.values.sumOf { it.downloaded } + torrentTasks.sumOf { it.downloaded },
            totalBytes = live.values.sumOf { it.total.coerceAtLeast(0) } + torrentTasks.sumOf { it.totalLength },
            speedBps = live.values.sumOf { it.speedBps } + torrentTasks.sumOf { it.speedBps },
            title = null,
            paused = manager.pausedAll.value,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                Notifier.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(Notifier.NOTIFICATION_ID, notification)
        }
    }

    private fun observe() {
        if (observer?.isActive == true) return
        observer = scope.launch {
            combine(manager.live, settings.settings, torrents.tasks) { live, config, tasks ->
                Triple(live, config.notifyProgress, tasks)
            }.collect { (live, showProgress, tasks) ->
                val torrentTasks = tasks.filter { it.busy }
                if (live.isEmpty() && torrentTasks.isEmpty()) {
                    delay(2500)
                    if (manager.live.value.isEmpty() && torrents.tasks.value.none { it.busy }) {
                        ServiceCompat.stopForeground(
                            this@DownloadService,
                            ServiceCompat.STOP_FOREGROUND_REMOVE,
                        )
                        stopSelf()
                        return@collect
                    }
                }

                notifier.update(
                    notifier.buildProgress(
                        activeCount = live.size + torrentTasks.size,
                        totalDownloaded = live.values.sumOf { it.downloaded } +
                            torrentTasks.sumOf { it.downloaded },
                        totalBytes = live.values.sumOf { it.total.coerceAtLeast(0) } +
                            torrentTasks.sumOf { it.totalLength },
                        speedBps = live.values.sumOf { it.speedBps } +
                            torrentTasks.sumOf { it.speedBps },
                        title = null,
                        paused = manager.pausedAll.value,
                        showProgress = showProgress,
                    ),
                )
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /**
     * Android 15+ caps data-sync foreground services at six hours. When that limit hits,
     * step out of the foreground cleanly instead of letting the system kill the process.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_PAUSE_ALL = "ir.rakhsh.dl.PAUSE_ALL"
        const val ACTION_RESUME_ALL = "ir.rakhsh.dl.RESUME_ALL"
        const val ACTION_CANCEL_ALL = "ir.rakhsh.dl.CANCEL_ALL"

        fun ensureRunning(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, DownloadService::class.java),
                )
            }
        }
    }
}
