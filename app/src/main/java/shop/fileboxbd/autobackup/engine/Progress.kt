package shop.fileboxbd.autobackup.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What is going up right now, for home and the transfers page. Lives only in memory. */
data class LiveTransfer(val name: String, val size: Long, val fraction: Float, val path: String = "", val kind: String = "")

object Progress {
    private val _current = MutableStateFlow<LiveTransfer?>(null)
    val current: StateFlow<LiveTransfer?> = _current.asStateFlow()

    private val _paused = MutableStateFlow(false)
    /** "সব থামান": the runner stops before the next file. Saved, so it stays stopped after a restart. */
    val paused: StateFlow<Boolean> = _paused.asStateFlow()

    private val _speed = MutableStateFlow(0L)
    /** Bytes per second, averaged over the last few seconds. */
    val speed: StateFlow<Long> = _speed.asStateFlow()

    private var markAt = 0L
    private var markBytes = 0L
    private var sent = 0L

    @Synchronized
    fun show(t: LiveTransfer?) {
        val old = _current.value
        _current.value = t
        val now = System.currentTimeMillis()
        if (t == null) {
            if (old == null) _speed.value = 0
            return
        }
        val done = (t.size * t.fraction).toLong()
        val before = if (old != null && old.path == t.path) (old.size * old.fraction).toLong() else 0L
        sent += (done - before).coerceAtLeast(0)
        if (markAt == 0L || now - markAt > 20_000) {
            markAt = now
            markBytes = sent
        } else if (now - markAt > 1_500) {
            val s = (sent - markBytes) * 1000 / (now - markAt)
            _speed.value = if (_speed.value == 0L) s else (_speed.value * 2 + s) / 3
            markAt = now
            markBytes = sent
        }
    }

    fun idle() {
        _current.value = null
        _speed.value = 0
        markAt = 0
    }

    fun setPaused(p: Boolean) {
        _paused.value = p
    }

    /** Path of a file the person took out while it was going up. */
    @Volatile var drop: String? = null
}
