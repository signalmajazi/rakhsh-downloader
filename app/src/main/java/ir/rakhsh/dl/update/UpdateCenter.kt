package ir.rakhsh.dl.update

import ir.rakhsh.dl.BuildConfig
import ir.rakhsh.dl.data.prefs.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What the About screen shows for the update check. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val current: String, val latest: String) : UpdateState
    data class Available(val current: String, val latest: String) : UpdateState
    data class Failed(val current: String) : UpdateState
}

/**
 * Decides when to ask Cafe Bazaar for the published version and keeps the one-shot
 * "new version" prompt in sync with what the user has already been shown.
 */
class UpdateCenter(
    private val checker: UpdateChecker,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {
    private val mutex = Mutex()

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** A newer version that has not been announced in this app version yet. */
    private val _prompt = MutableStateFlow<UpdateResult.Available?>(null)
    val prompt: StateFlow<UpdateResult.Available?> = _prompt.asStateFlow()

    /**
     * Called on app start. Re-checks the store page when the last check is old enough, and
     * re-shows a stored newer version that the user has not dismissed yet.
     */
    fun checkOnStartup() {
        scope.launch {
            val meta = runCatching { settings.updateCheckMeta() }.getOrNull() ?: return@launch
            val now = System.currentTimeMillis()
            val age = now - meta.lastCheckedAt
            val fresh = meta.lastCheckedAt > 0L && age in 0 until CHECK_INTERVAL_MS
            if (fresh) {
                val current = BuildConfig.VERSION_NAME
                if (meta.latestVersion.isNotEmpty()) {
                    val diff = Version.compare(meta.latestVersion, current)
                    if (diff > 0) {
                        _state.value = UpdateState.Available(current, meta.latestVersion)
                        if (meta.notifiedVersion != meta.latestVersion) {
                            _prompt.value = UpdateResult.Available(current, meta.latestVersion)
                        }
                    } else {
                        _state.value = UpdateState.UpToDate(current, meta.latestVersion)
                    }
                }
                return@launch
            }
            runCheck()
        }
    }

    /** Manual check from the About screen; always asks the store page. */
    fun checkNow() {
        scope.launch { runCheck() }
    }

    /**
     * Keeps asking the store page while the app process stays alive, so a version published
     * after the app was opened is still announced without requiring a restart.
     */
    fun startPeriodicChecks() {
        scope.launch {
            while (isActive) {
                delay(CHECK_INTERVAL_MS)
                runCheck()
            }
        }
    }

    private suspend fun runCheck(): UpdateState = mutex.withLock {
        _state.value = UpdateState.Checking
        val result = checker.check()
        val next = when (result) {
            is UpdateResult.Available -> UpdateState.Available(result.current, result.latest)
            is UpdateResult.UpToDate -> UpdateState.UpToDate(result.current, result.latest)
            is UpdateResult.Failed -> UpdateState.Failed(result.current)
        }
        _state.value = next

        withContext(NonCancellable) {
            val stored = runCatching { settings.updateCheckMeta() }.getOrNull()
            val latest = when (result) {
                is UpdateResult.Available -> result.latest
                is UpdateResult.UpToDate -> result.latest
                is UpdateResult.Failed -> null
            }
            if (latest != null) {
                runCatching { settings.setUpdateChecked(System.currentTimeMillis(), latest) }
            }
            if (result is UpdateResult.Available) {
                if (stored?.notifiedVersion != result.latest) {
                    _prompt.value = result
                }
            } else {
                _prompt.value = null
            }
        }
        next
    }

    /** Hides the dialog and remembers this version, so it is announced only once. */
    fun dismissPrompt() {
        val current = _prompt.value ?: return
        _prompt.value = null
        scope.launch {
            runCatching { settings.setUpdateNotified(current.latest) }
        }
    }

    companion object {
        /** How often the app checks the store page by itself. */
        const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
    }
}
