package shop.fileboxbd.autobackup.core.crypto

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Papers lock as soon as the app goes to the background (section 10, screen 05).
 * The app lock does the same when it is turned on. A file picker or a system
 * dialog that we open ourselves does not count as leaving.
 */
object LockState {
    private val _papersOpen = MutableStateFlow(false)
    val papersOpen: StateFlow<Boolean> = _papersOpen.asStateFlow()
    private val _appLocked = MutableStateFlow(true)
    val appLocked: StateFlow<Boolean> = _appLocked.asStateFlow()

    @Volatile private var ownDialog = false

    /** Mirrors the app lock setting so the activity can read it without waiting. */
    @Volatile var appLockEnabled = false

    fun openPapers() { _papersOpen.value = true }
    fun lockPapers() { _papersOpen.value = false }
    fun unlockApp() { _appLocked.value = false }

    /** Call just before launching a picker or a system screen of our own. */
    fun expectReturn() { ownDialog = true }

    fun onBackground() {
        if (ownDialog) return
        _papersOpen.value = false
        if (appLockEnabled) _appLocked.value = true
    }

    fun onForeground() { ownDialog = false }
}
