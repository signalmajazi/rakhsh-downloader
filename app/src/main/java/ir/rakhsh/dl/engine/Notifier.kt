package ir.rakhsh.dl.engine

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ir.rakhsh.dl.MainActivity
import ir.rakhsh.dl.R
import ir.rakhsh.dl.data.db.DownloadEntity
import ir.rakhsh.dl.data.model.LiveProgress
import ir.rakhsh.dl.storage.FileActions
import ir.rakhsh.dl.storage.buildOpenFileIntent
import ir.rakhsh.dl.security.LockStore
import ir.rakhsh.dl.util.formatBytes
import ir.rakhsh.dl.util.formatResource
import ir.rakhsh.dl.util.formatSpeed
import ir.rakhsh.dl.util.ltr
import java.util.Locale

class Notifier(private val context: Context, private val lock: LockStore? = null) {

    private val manager = NotificationManagerCompat.from(context)

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val system = context.getSystemService(NotificationManager::class.java) ?: return

        val progress = NotificationChannel(
            CHANNEL_PROGRESS,
            context.getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notif_channel_desc)
            setShowBadge(false)
        }

        val done = NotificationChannel(
            CHANNEL_DONE,
            context.getString(R.string.notif_done_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notif_done_channel_desc)
        }

        system.createNotificationChannel(progress)
        system.createNotificationChannel(done)
    }

    fun buildProgress(
        activeCount: Int,
        totalDownloaded: Long,
        totalBytes: Long,
        speedBps: Long,
        title: String?,
        paused: Boolean,
        showProgress: Boolean = true,
    ): Notification {
        val safeTitle = if (lock?.settings?.hideNames == true) null else title
        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val pauseAll = PendingIntent.getService(
            context,
            1,
            Intent(context, DownloadService::class.java).setAction(DownloadService.ACTION_PAUSE_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val resumeAll = PendingIntent.getService(
            context,
            2,
            Intent(context, DownloadService::class.java).setAction(DownloadService.ACTION_RESUME_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val cancelAll = PendingIntent.getService(
            context,
            6,
            Intent(context, DownloadService::class.java).setAction(DownloadService.ACTION_CANCEL_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val content = buildString {
            if (paused) {
                append(context.getString(R.string.notif_paused))
            } else if (!showProgress) {
                append(context.getString(R.string.status_downloading))
            } else {
                append(ltr(formatSpeed(speedBps)))
                if (totalBytes > 0) {
                    append(" · ")
                    append(
                        String.format(
                            Locale.US,
                            "%d%%",
                            (totalDownloaded * 100 / totalBytes).coerceIn(0, 100),
                        ),
                    )
                }
            }
            if (activeCount > 1) {
                append(" · ")
                append(formatResource(context, R.string.notif_summary_title, activeCount))
            }
        }

        return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_rakhsh)
            .setContentTitle(safeTitle ?: context.getString(R.string.app_name))
            .setContentText(content)
            .setContentIntent(openApp)
            .setOngoing(!paused)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .apply {
                if (!paused && totalBytes > 0 && showProgress) {
                    setProgress(100, (totalDownloaded * 100 / totalBytes).toInt().coerceIn(0, 100), false)
                }
                if (paused) {
                    addAction(R.drawable.ic_stat_rakhsh, context.getString(R.string.action_resume_all), resumeAll)
                } else {
                    addAction(R.drawable.ic_stat_rakhsh, context.getString(R.string.action_pause_all), pauseAll)
                    addAction(R.drawable.ic_stat_rakhsh, context.getString(R.string.action_cancel_all), cancelAll)
                }
            }
            .build()
    }

    @SuppressLint("MissingPermission")
    fun notifyCompleted(
        fileName: String,
        size: Long,
        sound: Boolean,
        vibrate: Boolean,
        location: String? = null,
        mimeType: String? = null,
        openFile: Boolean = true,
        downloadId: Long = 0,
        locked: Boolean = false,
    ) {
        if (!canNotify()) return

        // A locked row never opens the file straight from the shade; the app PIN is asked
        // first, so the tap only brings the app to the front.
        val openTarget = if (openFile && !locked) {
            location?.let { viewIntent(it, mimeType, downloadId) }
        } else {
            null
        } ?: Intent(context, MainActivity::class.java)

        val open = PendingIntent.getActivity(
            context,
            3,
            openTarget,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // A second action reveals the folder without opening the file, which is what people
        // usually want after a big download they are about to move somewhere else.
        val showInFolder = PendingIntent.getActivity(
            context,
            4,
            Intent(context, MainActivity::class.java).apply {
                action = MainActivity.ACTION_SHOW_IN_FOLDER
                putExtra(MainActivity.EXTRA_DOWNLOAD_ID, downloadId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        // Third action: hand the finished file to the share sheet without opening the app.
        val shareFile = PendingIntent.getActivity(
            context,
            5,
            Intent(context, MainActivity::class.java).apply {
                action = MainActivity.ACTION_SHARE_FILE
                putExtra(MainActivity.EXTRA_DOWNLOAD_ID, downloadId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_rakhsh)
            .setContentTitle(
                if (locked || lock?.settings?.hideNames == true) {
                    context.getString(R.string.notif_complete_generic)
                } else {
                    context.getString(R.string.notif_complete_title, fileName)
                },
            )
            .setContentText(ltr(formatBytes(size)))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setSilent(!sound)
            .setVibrate(if (vibrate) longArrayOf(0, 180) else null)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .apply {
                if (downloadId > 0 && !locked) {
                    addAction(
                        R.drawable.ic_stat_rakhsh,
                        context.getString(R.string.action_show_in_folder),
                        showInFolder,
                    )
                }
                if (downloadId > 0 && location != null && !locked) {
                    addAction(
                        R.drawable.ic_stat_rakhsh,
                        context.getString(R.string.action_share_file),
                        shareFile,
                    )
                }
            }
            .build()
        runCatching { manager.notify(fileName.hashCode(), notification) }
    }

    /**
     * Opens the finished file instead of the app, when the notification is tapped. The URI
     * rules live in one place so a file opens the same way from every entry point.
     */
    private fun viewIntent(location: String, mimeType: String?, downloadId: Long): Intent? {
        // An APK cannot be handed to the installer by this app (no REQUEST_INSTALL_PACKAGES),
        // so the tap opens the app and shows the file's folder, same as the button below.
        val entity = DownloadEntity(
            url = "",
            fileName = location.substringAfterLast('/'),
            mimeType = mimeType,
            localPath = location,
        )
        if (FileActions.needsFileManager(entity)) {
            return if (downloadId > 0) {
                Intent(context, MainActivity::class.java).apply {
                    action = MainActivity.ACTION_SHOW_IN_FOLDER
                    putExtra(MainActivity.EXTRA_DOWNLOAD_ID, downloadId)
                }
            } else {
                Intent(context, MainActivity::class.java)
            }
        }
        return buildOpenFileIntent(context, location, mimeType, openFile = true)
    }

    @SuppressLint("MissingPermission")
    fun update(notification: Notification) {
        if (!canNotify()) return
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    fun cancel() {
        runCatching { manager.cancel(NOTIFICATION_ID) }
    }

    fun canNotify(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    companion object {
        const val CHANNEL_PROGRESS = "progress"
        const val CHANNEL_DONE = "completed"
        const val NOTIFICATION_ID = 1001
    }
}
