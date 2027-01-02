package shop.fileboxbd.autobackup.feature.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.data.Library
import shop.fileboxbd.autobackup.data.Stats
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.UsageDao
import shop.fileboxbd.autobackup.data.index.RemoteFileDao
import shop.fileboxbd.autobackup.engine.BackupRunner
import shop.fileboxbd.autobackup.engine.BackupWorker
import shop.fileboxbd.autobackup.engine.Progress
import shop.fileboxbd.autobackup.engine.Scheduler
import shop.fileboxbd.autobackup.telegram.AccountRepo
import shop.fileboxbd.autobackup.telegram.IndexSync
import shop.fileboxbd.autobackup.whatsapp.RestoreMachine
import shop.fileboxbd.autobackup.whatsapp.WaDevice
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val stats: Stats,
    private val lib: Library,
    private val files: FileDao,
    private val scheduler: Scheduler,
    private val kv: KeyValueStore,
    private val runner: BackupRunner,
    private val account: AccountRepo,
    private val device: WaDevice,
    private val sync: IndexSync,
    private val remoteFiles: RemoteFileDao,
    private val machine: RestoreMachine,
    usage: UsageDao,
) : ViewModel() {
    val cover = stats.bySource
    val ready = stats.ready
    val space = stats.space
    val types = lib.types
    val current = Progress.current
    val speed = Progress.speed
    val paused = Progress.paused
    val searching = sync.running
    val freeable = files.watchSafeOnPhone().stateIn(viewModelScope, SharingStarted.Eagerly, 0L)
    val week = usage.watchFrom(LocalDate.now().minusDays(6).toString()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    var name by mutableStateOf(""); private set
    var why by mutableStateOf<String?>(null); private set
    var access by mutableStateOf(true); private set
    var lastRun by mutableStateOf<Long?>(null); private set
    var otherPhone by mutableStateOf(false); private set
    var chatRestoreOpen by mutableStateOf(false); private set
    var autoOn by mutableStateOf(true); private set

    init {
        viewModelScope.launch { name = runCatching { account.me().first }.getOrDefault("") }
        viewModelScope.launch {
            // Home is only shown while Telegram is logged in, so an old "logged out" is over: go on.
            if (kv.getString(BackupWorker.KEY_LAST_OUTCOME) == "LOGGED_OUT") {
                kv.putString(BackupWorker.KEY_LAST_OUTCOME, "DONE")
                if (scheduler.isOn()) scheduler.continueSoon(false)
            }
        }
    }

    suspend fun watch() {
        refresh(scan = true)
        while (true) {
            delay(12_000)
            refresh(scan = false)
        }
    }

    private suspend fun refresh(scan: Boolean) {
        access = device.hasFolderAccess()
        autoOn = scheduler.isOn()
        stats.refresh(scan)
        why = stats.why()
        lastRun = runner.lastRun()
        chatRestoreOpen = machine.current() != null
        otherPhone = kv.getLong(KEY_NEWPHONE_SEEN) == null && remoteFiles.anyFromOther(kv.getString("device_id") ?: "") != null
    }

    fun again() {
        viewModelScope.launch { refresh(scan = true) }
    }

    fun newPhoneSeen() {
        otherPhone = false
        viewModelScope.launch { kv.putLong(KEY_NEWPHONE_SEEN, 1) }
    }

    fun pause() = viewModelScope.launch { setPaused(kv, true) }.let { }

    fun runNow() {
        viewModelScope.launch {
            setPaused(kv, false)
            files.retryProblems()
            if (!scheduler.isOn()) scheduler.enableAll()
            scheduler.runNow()
            why = stats.why()
        }
    }

    private companion object {
        const val KEY_NEWPHONE_SEEN = "newphone_offer_seen"
    }
}

/** "সব থামান" is remembered, so the phone does not start again on its own. */
suspend fun setPaused(kv: KeyValueStore, on: Boolean) {
    kv.putLong(BackupWorker.KEY_PAUSED, if (on) 1 else 0)
    Progress.setPaused(on)
}
