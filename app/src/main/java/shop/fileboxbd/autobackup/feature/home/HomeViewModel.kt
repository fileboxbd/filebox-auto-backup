package shop.fileboxbd.autobackup.feature.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.KindCount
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
) : ViewModel() {
    val safe = files.watchSafe().stateIn(viewModelScope, SharingStarted.Eagerly, Totals(0, 0))
    val pending = files.watchPending().stateIn(viewModelScope, SharingStarted.Eagerly, Totals(0, 0))
    val byKind = files.watchByKind().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList<KindCount>())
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
            lastRun = runner.lastRun()
        }
    }

    fun runNow() {
        scheduler.runNow()
        started = true
    }
}
