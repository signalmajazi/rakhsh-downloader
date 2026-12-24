package ir.rakhsh.dl

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ir.rakhsh.dl.data.prefs.AppSettings
import ir.rakhsh.dl.data.prefs.ThemeMode
import ir.rakhsh.dl.ui.RakhshNavHost
import ir.rakhsh.dl.ui.lock.LockScreen
import ir.rakhsh.dl.ui.theme.RakhshTheme
import ir.rakhsh.dl.util.ClipboardLink
import ir.rakhsh.dl.util.extractFirstUrl
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * A [FragmentActivity] rather than a plain one because the fingerprint prompt is a fragment
 * under the hood; everything else is ordinary Compose.
 */
class MainActivity : FragmentActivity() {

    private val container: AppContainer
        get() = (application as RakhshApp).container

    /** Stops the same clipboard link from being offered twice in a row. */
    private var lastOfferedClip: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)

        // Lock switches live outside DataStore, so the window flag is applied on every change.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.lock.store.state.collect { lock ->
                    if (lock.hidePreview) {
                        window.setFlags(
                            WindowManager.LayoutParams.FLAG_SECURE,
                            WindowManager.LayoutParams.FLAG_SECURE,
                        )
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                    container.lock.onSettingsChanged()
                }
            }
        }

        setContent {
            val settings by container.settings.settings
                .collectAsStateWithLifecycle(initialValue = AppSettings())
            val locked by container.lock.locked.collectAsStateWithLifecycle()

            val darkTheme = when (settings.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
            }

            RakhshTheme(
                darkTheme = darkTheme,
                dynamicColor = settings.dynamicColor,
                amoled = settings.amoled,
                accent = settings.accent,
            ) {
                Box(Modifier.fillMaxSize()) {
                    ir.rakhsh.dl.ui.components.GlassBackground(Modifier.matchParentSize())
                    if (locked) {
                        // Only the gate is composed while locked; nothing behind it can leak.
                        Surface(Modifier.fillMaxSize(), color = Color.Transparent) {
                            LockScreen(controller = container.lock, onUnlocked = {})
                        }
                    } else {
                        RakhshNavHost(container = container)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        container.lock.onForeground()
    }

    override fun onStop() {
        super.onStop()
        container.lock.onBackground()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /**
     * Android only lets the focused app read the clipboard, so this is the earliest safe point.
     * A link is offered once per copy; dismissing it does not nag on the next focus change.
     */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return

        lifecycleScope.launch {
            if (container.lock.locked.value) return@launch
            if (!container.settings.settings.first().clipboardPrompt) return@launch
            val clip = ClipboardLink.read(this@MainActivity) ?: return@launch
            if (clip == lastOfferedClip) return@launch
            lastOfferedClip = clip
            // Only a fresh copy opens the form by itself; a link copied hours ago stays in the
            // clipboard and is picked up the moment the user opens the form on purpose.
            val copiedAt = ClipboardLink.copiedAt(this@MainActivity)
            if (copiedAt != null && System.currentTimeMillis() - copiedAt > FRESH_CLIP_MS) {
                return@launch
            }
            // A copied link fills the form; it never starts downloading on its own.
            container.clipInbox.value = clip
        }
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
                extractFirstUrl(shared)?.let { container.shareInbox.value = it }
            }

            Intent.ACTION_VIEW -> {
                val data = intent.dataString ?: return
                when {
                    data.startsWith("rakhsh://add") -> container.shareInbox.value = ""
                    data.startsWith("magnet:", ignoreCase = true) -> container.shareInbox.value = data
                    Features.driveBackup && data.contains(":/oauth2redirect") -> {
                        // Google Drive sign-in came back: finish the PKCE exchange off the main thread.
                        lifecycleScope.launch {
                            val result = container.driveBackup.completeAuthorization(data)
                            container.driveMessage.value = result.fold(
                                onSuccess = { email ->
                                    email.ifBlank {
                                        ir.rakhsh.dl.data.backup.DriveBackup.CONNECTED_MARK
                                    }
                                },
                                onFailure = { "" },
                            )
                        }
                    }
                    else -> extractFirstUrl(data)?.let { container.shareInbox.value = it }
                }
            }

            ACTION_SHOW_IN_FOLDER -> {
                // The notification's folder action carries the row; open the folder itself
                // rather than the app, which is what the tap promised.
                val id = intent.getLongExtra(EXTRA_DOWNLOAD_ID, 0L)
                if (id <= 0L) return
                lifecycleScope.launch {
                    val entity = container.dao.getById(id) ?: return@launch
                    ir.rakhsh.dl.storage.FileActions.perform(
                        this@MainActivity,
                        entity,
                        ir.rakhsh.dl.storage.FileAction.SHOW_IN_FOLDER,
                    )
                }
            }
        }
    }

    companion object {
        /** A clipboard link older than this does not pop the form open on its own. */
        private const val FRESH_CLIP_MS = 30 * 60 * 1000L

        /** Notification action: reveal the finished file's folder. */
        const val ACTION_SHOW_IN_FOLDER = "ir.rakhsh.dl.SHOW_IN_FOLDER"
        const val EXTRA_DOWNLOAD_ID = "download_id"
    }
}
