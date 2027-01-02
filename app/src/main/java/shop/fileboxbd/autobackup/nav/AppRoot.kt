package shop.fileboxbd.autobackup.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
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
import shop.fileboxbd.autobackup.core.ui.PinPad
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.feature.login.LoginScreen
import shop.fileboxbd.autobackup.feature.onboarding.FolderPickScreen
import shop.fileboxbd.autobackup.feature.onboarding.KEY_ONBOARDED
import shop.fileboxbd.autobackup.feature.onboarding.WhatsAppSetupScreen
import shop.fileboxbd.autobackup.telegram.AuthRepo
import shop.fileboxbd.autobackup.telegram.IndexSync
import shop.fileboxbd.autobackup.telegram.needsLogin
import javax.inject.Inject

enum class Setup { CHECKING, FOLDERS, WHATSAPP, DONE }

@HiltViewModel
class RootViewModel @Inject constructor(
    auth: AuthRepo,
    private val kv: KeyValueStore,
    private val pins: PinStore,
    private val sync: IndexSync,
    private val files: FileDao,
    private val scheduler: shop.fileboxbd.autobackup.engine.Scheduler,
) : ViewModel() {
    val state: StateFlow<TdApi.AuthorizationState?> = auth.state
    val setupError: StateFlow<String?> = auth.setupError
    var setup by mutableStateOf(Setup.CHECKING); private set
    var appLockOn by mutableStateOf(false); private set
    var lockError by mutableStateOf<String?>(null); private set
    var biometric by mutableStateOf(false); private set
    private var checked = false

    init {
        auth.start()
        viewModelScope.launch {
            appLockOn = pins.appLockOn()
            biometric = pins.biometricOn()
        }
    }

    /**
     * After login straight to the app (owner, 30 Dec): the search for an earlier backup runs
     * in the background and home shows a small line while it does.
     */
    fun afterLogin() {
        if (checked) return
        checked = true
        viewModelScope.launch {
            val used = kv.getLong(KEY_ONBOARDED) == 1L || scheduler.isOn() || files.count() > 0
            if (used) kv.putLong(KEY_ONBOARDED, 1)
            setup = if (used) Setup.DONE else Setup.FOLDERS
            if (files.count() == 0 || sync.lastSync() == null) launch { runCatching { sync.sync() } }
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

@Composable
private fun Connecting() {
    val c = shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors.current
    androidx.compose.foundation.layout.Column(
        androidx.compose.ui.Modifier.fillMaxSize().background(c.background),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp, androidx.compose.ui.Alignment.CenterVertically),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
    ) {
        androidx.compose.material3.CircularProgressIndicator(color = shop.fileboxbd.autobackup.core.theme.BrandRed)
        shop.fileboxbd.autobackup.core.ui.Muted("Telegram-এর সঙ্গে যুক্ত হচ্ছে…")
    }
}

/** Login, then folders, then WhatsApp, then home. An earlier backup is offered from home. */
@Composable
fun AppRoot(vm: RootViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    val locked by LockState.appLocked.collectAsState()
    val setupError by vm.setupError.collectAsState()
    if (s !is TdApi.AuthorizationStateReady) {
        // Opening takes a few seconds; the login page then would look like a logout.
        if (setupError != null || needsLogin(s)) LoginScreen() else Connecting()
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
        Setup.CHECKING -> androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.fillMaxSize().background(shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors.current.background),
        )
        Setup.FOLDERS -> FolderPickScreen(onNext = { vm.next(Setup.WHATSAPP) })
        Setup.WHATSAPP -> WhatsAppSetupScreen(onDone = { vm.next(Setup.DONE) }, onBack = { vm.next(Setup.FOLDERS) })
        Setup.DONE -> AppNav()
    }
}
