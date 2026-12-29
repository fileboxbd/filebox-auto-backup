package shop.fileboxbd.autobackup.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What is going up right now, for the transfers screen (10). Lives only in memory. */
data class LiveTransfer(val name: String, val size: Long, val fraction: Float, val path: String = "", val kind: String = "")

object Progress {
    private val _current = MutableStateFlow<LiveTransfer?>(null)
    val current: StateFlow<LiveTransfer?> = _current.asStateFlow()

    private val _paused = MutableStateFlow(false)
    /** "থামান" on the transfers screen: the runner stops before the next file. */
    val paused: StateFlow<Boolean> = _paused.asStateFlow()

    fun show(t: LiveTransfer?) {
        _current.value = t
    }

    fun setPaused(p: Boolean) {
        _paused.value = p
    }
}
