package shop.fileboxbd.autobackup.feature.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.core.media.sourceOfPath
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.Totals
import shop.fileboxbd.autobackup.engine.BackupRunner
import shop.fileboxbd.autobackup.engine.BackupWorker
import shop.fileboxbd.autobackup.engine.Scheduler
import shop.fileboxbd.autobackup.whatsapp.WaRepo
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    files: FileDao,
    private val scheduler: Scheduler,
    private val wa: WaRepo,
    private val kv: KeyValueStore,
    private val runner: BackupRunner,
    private val fileDao: FileDao,
    remote: shop.fileboxbd.autobackup.data.db.RemoteDao,
    private val device: shop.fileboxbd.autobackup.whatsapp.WaDevice,
    private val second: shop.fileboxbd.autobackup.restore.SecondCopy,
    private val sync: shop.fileboxbd.autobackup.telegram.IndexSync,
    private val remoteFiles: shop.fileboxbd.autobackup.data.index.RemoteFileDao,
) : ViewModel() {
    val searching = sync.running
    var otherPhone by mutableStateOf(false); private set
    val onSd = remote.watchCount("sd").stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val problems = files.watchProblems().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val current = shop.fileboxbd.autobackup.engine.Progress.current
    var freeable by mutableStateOf(0L); private set
    var sdOn by mutableStateOf(false); private set
    var lowSpace by mutableStateOf(false); private set
    var access by mutableStateOf(true); private set
    val safe = files.watchSafe().stateIn(viewModelScope, SharingStarted.Eagerly, Totals(0, 0))
    val pending = files.watchPending().stateIn(viewModelScope, SharingStarted.Eagerly, Totals(0, 0))
    /** How many files each of the three folders holds in Telegram. */
    val counts = remoteFiles.watchPaths()
        .map { all -> all.groupingBy { sourceOfPath(it) }.eachCount() }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    var autoOn by mutableStateOf(false); private set
    var waSnapshots by mutableStateOf(0); private set
    var lastOutcome by mutableStateOf<String?>(null); private set
    var lastRun by mutableStateOf<Long?>(null); private set
    var started by mutableStateOf(false); private set

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            autoOn = scheduler.isOn()
            waSnapshots = wa.snapshots().size
            lastOutcome = kv.getString(BackupWorker.KEY_LAST_OUTCOME)
            // Home is only shown while Telegram is logged in, so an old "logged out" is over: go on.
            if (lastOutcome == "LOGGED_OUT") {
                lastOutcome = null
                kv.putString(BackupWorker.KEY_LAST_OUTCOME, "DONE")
                if (autoOn) scheduler.continueSoon(false)
            }
            lastRun = runner.lastRun()
            sdOn = second.tree() != null
            otherPhone = kv.getLong(KEY_NEWPHONE_SEEN) == null &&
                remoteFiles.anyFromOther(kv.getString("device_id") ?: "") != null
            access = device.hasFolderAccess()
            lowSpace = runCatching { device.freeBytes() < 500L * 1024 * 1024 }.getOrDefault(false)
            freeable = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                fileDao.freeable(System.currentTimeMillis() - 30L * 24 * 3600 * 1000).sumOf { it.size }
            }
        }
    }

    fun newPhoneSeen() {
        otherPhone = false
        viewModelScope.launch { kv.putLong(KEY_NEWPHONE_SEEN, 1) }
    }

    fun runNow() {
        scheduler.runNow()
        started = true
    }

    private companion object {
        const val KEY_NEWPHONE_SEEN = "newphone_offer_seen"
    }
}
