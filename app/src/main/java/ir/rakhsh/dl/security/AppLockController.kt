package ir.rakhsh.dl.security

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Decides whether the app is currently locked. The rule is deliberately simple: leave the
 * app for longer than the chosen delay and the next look needs the PIN again.
 */
class AppLockController(context: Context) {

    val store = LockStore(context)

    private val _locked = MutableStateFlow(store.settings.lockEnabled)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private var leftAt = 0L
    private var wasPaused = false
    /** Set while the app itself opens a system screen (permission prompt, settings). */
    private var internalRoundTripUntil = 0L

    /**
     * The permission prompt and system settings are the app's own detour, not the user
     * leaving. Without this, returning from them could slam the lock screen in their face.
     */
    fun armInternalRoundTrip() {
        if (!_locked.value) {
            internalRoundTripUntil = SystemClock.elapsedRealtime() + 30_000L
        }
    }

    fun lock() {
        if (store.settings.lockEnabled) _locked.value = true
    }

    fun unlock() {
        _locked.value = false
    }

    /** Called when the activity stops; the clock only counts real time away from the app. */
    fun onBackground() {
        leftAt = SystemClock.elapsedRealtime()
        wasPaused = true
    }

    fun onForeground() {
        if (!store.settings.lockEnabled) {
            _locked.value = false
            wasPaused = false
            return
        }
        if (_locked.value) {
            wasPaused = false
            internalRoundTripUntil = 0L
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (internalRoundTripUntil > 0L) {
            val stillTheDetour = now <= internalRoundTripUntil
            internalRoundTripUntil = 0L
            if (stillTheDetour) {
                wasPaused = false
                return
            }
        }
        if (!wasPaused) {
            // First entry after a cold start: the app must open locked.
            _locked.value = true
            return
        }
        val away = SystemClock.elapsedRealtime() - leftAt
        if (away >= store.settings.autoLockMs) {
            _locked.value = true
        }
        wasPaused = false
    }

    /** Turning the lock off while unlocked must not leave a dead overlay behind. */
    fun onSettingsChanged() {
        if (!store.settings.lockEnabled) _locked.value = false
    }
}
