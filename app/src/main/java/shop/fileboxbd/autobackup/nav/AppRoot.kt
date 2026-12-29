package shop.fileboxbd.autobackup.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.core.crypto.LockState
import shop.fileboxbd.autobackup.core.crypto.PinStore
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.core.ui.BiometricButton
import shop.fileboxbd.autobackup.core.ui.FbScreen
import shop.fileboxbd.autobackup.core.ui.Muted
import shop.fileboxbd.autobackup.core.ui.PinPad
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.index.RemoteFileDao
import shop.fileboxbd.autobackup.feature.login.LoginScreen
import shop.fileboxbd.autobackup.feature.newphone.NewPhoneScreen
import shop.fileboxbd.autobackup.feature.onboarding.FolderPickScreen
import shop.fileboxbd.autobackup.feature.onboarding.KEY_ONBOARDED
import shop.fileboxbd.autobackup.feature.onboarding.WhatsAppSetupScreen
import shop.fileboxbd.autobackup.telegram.AuthRepo
import shop.fileboxbd.autobackup.telegram.IndexSync
import javax.inject.Inject

enum class Setup { CHECKING, NEW_PHONE, FOLDERS, WHATSAPP, DONE }

@HiltViewModel
class RootViewModel @Inject constructor(
    auth: AuthRepo,
    private val kv: KeyValueStore,
    private val pins: PinStore,
    private val sync: IndexSync,
    private val remoteFiles: RemoteFileDao,
    private val files: FileDao,
) : ViewModel() {
    val state: StateFlow<TdApi.AuthorizationState?> = auth.state
    var setup by mutableStateOf(Setup.CHECKING); private set
    var appLockOn by mutableStateOf(false); private set
    var lockError by mutableStateOf<String?>(null); private set
    var biometric by mutableStateOf(false); private set
    var found by mutableStateOf(0); private set
    private var checked = false

    init {
        auth.start()
        viewModelScope.launch {
            appLockOn = pins.appLockOn()
            biometric = pins.biometricOn()
        }
    }

    /** After login: an earlier backup in the group means a new phone (section 10, the path). */
    fun afterLogin() {
        if (checked) return
        checked = true
        viewModelScope.launch {
            if (kv.getLong(KEY_ONBOARDED) == 1L) {
                setup = Setup.DONE
                // A reinstall keeps nothing local: bring the list back quietly.
                if (files.count() == 0) runCatching { sync.sync() }
                return@launch
            }
            runCatching { sync.sync { found = it } }
            val others = remoteFiles.count() > 0
            setup = if (others) Setup.NEW_PHONE else Setup.FOLDERS
        }
    }

    fun next(s: Setup) {
        setup = s
    }

    fun unlock(pin: String) {
        viewModelScope.launch {
            if (pins.check(pin)) {
                lockError = null
                LockState.unlockApp()
            } else {
                val w = pins.waitSeconds()
                lockError = if (w > 0) "একটু পরে আবার চেষ্টা করুন" else "PIN মেলেনি।"
            }
        }
    }
}

/** Login, then folders, then WhatsApp, then home. With an earlier backup: login, then new phone. */
@Composable
fun AppRoot(vm: RootViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    val locked by LockState.appLocked.collectAsState()
    if (s !is TdApi.AuthorizationStateReady) {
        LoginScreen()
        return
    }
    if (vm.appLockOn && locked) {
        FbScreen("FileBox Auto Backup") {
            PinPad("PIN দিন", "অ্যাপ লক চালু আছে।", vm.lockError, vm::unlock) {
                if (vm.biometric) BiometricButton("FileBox Auto Backup খুলুন") { LockState.unlockApp() }
            }
        }
        return
    }
    LaunchedEffect(Unit) { vm.afterLogin() }
    when (vm.setup) {
        Setup.CHECKING -> FbScreen("আগের ব্যাকআপ খোঁজা হচ্ছে") {
            Muted(if (vm.found > 0) "Telegram-এ ${shop.fileboxbd.autobackup.core.format.BanglaFormat.count(vm.found.toLong())} বার্তা দেখা হয়েছে…" else "আপনার Telegram-এ আগের কোনো ব্যাকআপ আছে কি না দেখা হচ্ছে…")
        }
        Setup.NEW_PHONE -> AppNav(start = "newphone", onSetupDone = { vm.next(Setup.FOLDERS) })
        Setup.FOLDERS -> FolderPickScreen(onNext = { vm.next(Setup.WHATSAPP) })
        Setup.WHATSAPP -> WhatsAppSetupScreen(onDone = { vm.next(Setup.DONE) }, onBack = { vm.next(Setup.FOLDERS) })
        Setup.DONE -> AppNav()
    }
}
