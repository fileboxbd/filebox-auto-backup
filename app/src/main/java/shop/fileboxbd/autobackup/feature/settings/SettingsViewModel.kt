package shop.fileboxbd.autobackup.feature.settings

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.core.crypto.PinStore
import shop.fileboxbd.autobackup.data.db.RemoteDao
import shop.fileboxbd.autobackup.data.db.UsageDao
import shop.fileboxbd.autobackup.engine.DataBudget
import shop.fileboxbd.autobackup.engine.Scheduler
import shop.fileboxbd.autobackup.restore.SecondCopy
import shop.fileboxbd.autobackup.scan.FolderScanner
import shop.fileboxbd.autobackup.telegram.AuthRepo
import javax.inject.Inject

/** Screen 03 (data and time) and the rest of the settings. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val budget: DataBudget,
    private val scanner: FolderScanner,
    private val scheduler: Scheduler,
    private val second: SecondCopy,
    private val pins: PinStore,
    private val auth: AuthRepo,
    private val db: shop.fileboxbd.autobackup.data.db.AppDb,
    private val index: shop.fileboxbd.autobackup.data.index.IndexDb,
    remote: RemoteDao,
    usage: UsageDao,
) : ViewModel() {
    var limitMb by mutableStateOf(DataBudget.DEFAULT_MB); private set
    var autoOn by mutableStateOf(false); private set
    var nightCharging by mutableStateOf(true); private set
    var mobileOn by mutableStateOf(true); private set
    var sdSet by mutableStateOf(false); private set
    var appLock by mutableStateOf(false); private set
    var pinSet by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    val usedToday = usage.watch(DataBudget.today()).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val sdCount = remote.watchCount("sd").stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            scanner.ensureDefaults()
            limitMb = budget.limitMb()
            autoOn = scheduler.isOn()
            nightCharging = scheduler.nightNeedsCharging()
            mobileOn = budget.mobileOn()
            if (limitMb == 0) limitMb = DataBudget.DEFAULT_MB.also { budget.setLimitMb(it) } // "off" is now the switch
            sdSet = second.tree() != null
            appLock = pins.appLockOn()
            pinSet = pins.isSet()
        }
    }

    /** Takes effect at once: the runner reads the limit before every file. */
    fun setLimit(mb: Int) {
        viewModelScope.launch {
            budget.setLimitMb(mb)
            limitMb = mb
        }
    }

    fun changeMobile(on: Boolean) {
        viewModelScope.launch {
            budget.setMobileOn(on)
            mobileOn = on
            if (scheduler.isOn()) {
                scheduler.scheduleNightBulk()
                if (on) scheduler.runNow()
            }
        }
    }

    fun changeNightCharging(on: Boolean) {
        viewModelScope.launch {
            scheduler.setNightNeedsCharging(on)
            nightCharging = on
        }
    }

    fun turnOnAuto() {
        viewModelScope.launch {
            scheduler.enableAll()
            autoOn = true
        }
    }

    fun pickedSd(uri: Uri) {
        viewModelScope.launch {
            if (!second.isRemovable(uri)) {
                message = "এটা ফোনের নিজের মেমোরি। ফোন হারালে এটাও হারাবে, তাই SD কার্ডের একটা ফোল্ডার বাছুন।"
                return@launch
            }
            second.setTree(uri)
            sdSet = true
            scheduler.secondCopyNow()
            message = "SD কার্ডে কপি শুরু হচ্ছে। প্রতিটি ফাইল লেখার পর মিলিয়ে দেখা হবে।"
        }
    }

    fun stopSd() {
        viewModelScope.launch {
            second.clear()
            sdSet = false
        }
    }

    fun changeAppLock(on: Boolean) {
        viewModelScope.launch {
            if (on && !pins.isSet()) {
                message = "আগে কাগজ পাতায় গিয়ে ৬ সংখ্যার PIN ঠিক করুন।"
                return@launch
            }
            pins.setAppLock(on)
            appLock = on
        }
    }

    /** Section 12: only log out, or also clear the list on this phone. Telegram's copy is never deleted. */
    fun logOut(clearList: Boolean) {
        viewModelScope.launch {
            runCatching { auth.logOut() }
            if (clearList) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    db.clearAllTables()
                    index.remoteFiles().clear()
                }
            }
        }
    }
}
