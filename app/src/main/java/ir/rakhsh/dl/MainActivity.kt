package ir.rakhsh.dl

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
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
import ir.rakhsh.dl.util.extractSharedLinks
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
        // A recreated activity still carries the intent that started it. Handling it again
        // would queue the same file twice; only a fresh launch consumes it.
        if (savedInstanceState == null) handleIntent(intent)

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
                fontScale = settings.fontScale,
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

    /**
     * Every place an app can put a link in an intent: the URI itself, the shared text (a
     * single string or a list), the clip data Android attaches on "open with" from some apps,
     * and the text picked through the system selection action.
     */
    private fun rawParts(intent: Intent): List<String> {
        val out = mutableListOf<String>()
        intent.dataString?.let { out += it }
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                val item = clip.getItemAt(i)
                item.uri?.toString()?.let { out += it }
                item.text?.toString()?.let { out += it }
                item.htmlText?.let { out += it }
            }
        }
        // SEND carries one string; SEND_MULTIPLE carries a list under the same key.
        when (val extra = intent.extras?.get(Intent.EXTRA_TEXT)) {
            is CharSequence -> out += extra.toString()
            is Iterable<*> -> extra.forEach { if (it is CharSequence) out += it.toString() }
        }
        intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()?.let { out += it }
        intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.let { out += it }
        return out.filter { it.isNotBlank() }
    }

    private fun linksIn(intent: Intent): List<String> =
        rawParts(intent).flatMap { extractSharedLinks(it) }.distinct()

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND,
            Intent.ACTION_SEND_MULTIPLE,
            Intent.ACTION_VIEW,
            Intent.ACTION_PROCESS_TEXT -> {
                val data = intent.dataString
                if (intent.action == Intent.ACTION_VIEW && data != null) {
                    if (data.startsWith("rakhsh://add")) {
                        // The launcher shortcut opens an empty form, never a blank download.
                        container.linkInbox.trySend("")
                        return
                    }
                    if (Features.driveBackup && data.contains(":/oauth2redirect")) {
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
                        return
                    }
                }

                val links = linksIn(intent)
                if (links.isNotEmpty()) {
                    // "Open with" from a chat or browser names one link; when the text carries
                    // several, the first is the one being opened and lands in the queue.
                    container.linkInbox.trySend(links.first())
                    return
                }

                // Text with no recognizable link still reaches the form, so nothing shared is
                // silently dropped; the user can correct the address by hand.
                if (intent.action != Intent.ACTION_VIEW) {
                    val raw = rawParts(intent).firstOrNull { it.trim().isNotEmpty() }
                    if (raw != null) container.linkInbox.trySend(raw.trim())
                }
            }

            ACTION_SHOW_IN_FOLDER -> {
                // The notification's folder action carries the row; open the folder itself
                // rather than the app, which is what the tap promised.
                runFileAction(intent, ir.rakhsh.dl.storage.FileAction.SHOW_IN_FOLDER)
            }

            ACTION_SHARE_FILE -> {
                // Same idea for the share action: the system sheet opens right away.
                runFileAction(intent, ir.rakhsh.dl.storage.FileAction.SHARE)
            }

            ACTION_CLIPBOARD_DOWNLOAD -> {
                // Launcher shortcut: the app is in the foreground now, so the clipboard can be
                // read. With no link there the form still opens so a link can be pasted.
                val link = ClipboardLink.read(this) ?: ""
                lastOfferedClip = link.ifBlank { null }
                container.linkInbox.trySend(link)
            }

            ACTION_OPEN_DOWNLOAD_FOLDER -> {
                lifecycleScope.launch {
                    val settings = container.settings.settings.first()
                    val folder = settings.downloadFolder.ifBlank { "Rakhsh" }
                    ir.rakhsh.dl.storage.DownloadsFolder.open(
                        this@MainActivity,
                        settings.downloadTreeUri,
                        folder,
                    )
                }
            }
        }
    }

    /** Resolves the row named by a notification action and runs it once the activity is up. */
    private fun runFileAction(intent: Intent, action: ir.rakhsh.dl.storage.FileAction) {
        val id = intent.getLongExtra(EXTRA_DOWNLOAD_ID, 0L)
        if (id <= 0L) return
        lifecycleScope.launch {
            val entity = container.dao.getById(id) ?: return@launch
            // A locked file never opens or shares straight from the shade; the user has to
            // confirm the PIN on the detail page first.
            if (entity.locked) {
                Toast.makeText(this@MainActivity, R.string.lock_confirm_action, Toast.LENGTH_SHORT).show()
                return@launch
            }
            ir.rakhsh.dl.storage.FileActions.perform(this@MainActivity, entity, action)
        }
    }

    companion object {
        /** A clipboard link older than this does not pop the form open on its own. */
        private const val FRESH_CLIP_MS = 30 * 60 * 1000L

        /** Notification action: reveal the finished file's folder. */
        const val ACTION_SHOW_IN_FOLDER = "ir.rakhsh.dl.SHOW_IN_FOLDER"

        /** Notification action: open the system share sheet for a finished file. */
        const val ACTION_SHARE_FILE = "ir.rakhsh.dl.SHARE_FILE"
        /** Launcher shortcut: start the add form from a link in the clipboard. */
        const val ACTION_CLIPBOARD_DOWNLOAD = "ir.rakhsh.dl.CLIPBOARD_DOWNLOAD"

        /** Launcher shortcut: jump straight to the download folder. */
        const val ACTION_OPEN_DOWNLOAD_FOLDER = "ir.rakhsh.dl.OPEN_DOWNLOAD_FOLDER"

        const val EXTRA_DOWNLOAD_ID = "download_id"
    }
}
