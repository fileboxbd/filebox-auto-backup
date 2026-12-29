package shop.fileboxbd.autobackup.feature.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.data.db.FolderDao
import shop.fileboxbd.autobackup.data.db.SourceFolder
import shop.fileboxbd.autobackup.data.db.UsageDao
import shop.fileboxbd.autobackup.engine.DataBudget
import shop.fileboxbd.autobackup.engine.Scheduler
import shop.fileboxbd.autobackup.scan.FolderScanner
import javax.inject.Inject

/** Screens 03 (data and time) and 08 (folders), in their plain stage 3 form. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val budget: DataBudget,
    private val folders: FolderDao,
    private val scanner: FolderScanner,
    private val scheduler: Scheduler,
    usage: UsageDao,
) : ViewModel() {
    var limitMb by mutableStateOf(DataBudget.DEFAULT_MB); private set
    var autoOn by mutableStateOf(false); private set
    val folderList: StateFlow<List<SourceFolder>> = folders.watch().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val usedToday = usage.watch(DataBudget.today()).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch {
            scanner.ensureDefaults()
            limitMb = budget.limitMb()
            autoOn = scheduler.isOn()
        }
    }

    /** Takes effect at once: the runner reads the limit before every file. */
    fun setLimit(mb: Int) {
        viewModelScope.launch {
            budget.setLimitMb(mb)
            limitMb = mb
        }
    }

    fun toggle(f: SourceFolder, on: Boolean) {
        viewModelScope.launch {
            folders.update(f.copy(enabled = on))
            when (f.kind) {
                "wa_chat", "wa_media" -> {
                    val all = folders.all()
                    scheduler.setWhatsApp(
                        chat = all.any { it.kind == "wa_chat" && it.enabled },
                        media = all.any { it.kind == "wa_media" && it.enabled },
                    )
                }
            }
        }
    }

    fun setWifiOnly(f: SourceFolder, wifiOnly: Boolean) {
        viewModelScope.launch { folders.update(f.copy(rule = if (wifiOnly) "wifi" else "any")) }
    }

    fun turnOnAuto() {
        viewModelScope.launch {
            scheduler.enableAll()
            autoOn = true
        }
    }
}
