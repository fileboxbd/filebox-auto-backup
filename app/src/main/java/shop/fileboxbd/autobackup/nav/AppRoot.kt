package shop.fileboxbd.autobackup.nav

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.R
import shop.fileboxbd.autobackup.core.AppPrefs
import shop.fileboxbd.autobackup.core.crypto.LockState
import shop.fileboxbd.autobackup.core.crypto.PinStore
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.core.license.LicenseGate
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.engine.BackupWorker
import shop.fileboxbd.autobackup.engine.Progress
import shop.fileboxbd.autobackup.engine.Scheduler
import shop.fileboxbd.autobackup.feature.login.LoginScreen
import shop.fileboxbd.autobackup.feature.start.KEY_ONBOARDED
import shop.fileboxbd.autobackup.feature.start.LicenseScreen
import shop.fileboxbd.autobackup.feature.start.SetupScreen
import shop.fileboxbd.autobackup.telegram.AuthRepo
import shop.fileboxbd.autobackup.telegram.IndexSync
import shop.fileboxbd.autobackup.telegram.needsLogin
import javax.inject.Inject

enum class Gate { CHECKING, CLOSED, OPEN }

@HiltViewModel
class RootViewModel @Inject constructor(
    private val auth: AuthRepo,
    private val kv: KeyValueStore,
    private val pins: PinStore,
    private val sync: IndexSync,
    private val files: FileDao,
    private val scheduler: Scheduler,
    val gate: LicenseGate,
) : ViewModel() {
    val state = auth.state
    val setupError = auth.setupError
    var ready by mutableStateOf(false); private set
    var licence by mutableStateOf(Gate.CHECKING); private set
    var setup by mutableStateOf(Gate.CHECKING); private set
    var appLockOn by mutableStateOf(false); private set
    var lockError by mutableStateOf<String?>(null); private set
    var biometric by mutableStateOf(false); private set

    init {
        auth.start()
        viewModelScope.launch {
            AppPrefs.load(kv)
            Progress.setPaused(kv.getLong(BackupWorker.KEY_PAUSED) == 1L)
            appLockOn = pins.appLockOn()
            biometric = pins.biometricOn()
            licence = if (gate.isAllowed()) Gate.OPEN else Gate.CLOSED
            ready = true
            if (licence == Gate.OPEN) {
                gate.recheck()
                if (!gate.isAllowed()) licence = Gate.CLOSED
            }
        }
    }

    fun licensed() { licence = Gate.OPEN }

    /** Straight to the app when it was set up before. An earlier backup is looked for in the background. */
    fun afterLogin() {
        viewModelScope.launch {
            val used = kv.getLong(KEY_ONBOARDED) == 1L
            setup = if (used) Gate.OPEN else Gate.CLOSED
            if (used && scheduler.isOn()) scheduler.timed()
            if (files.count() == 0 || sync.lastSync() == null) launch { runCatching { sync.sync() } }
        }
    }

    fun setUp() { setup = Gate.OPEN }

    fun unlock(pin: String) {
        viewModelScope.launch {
            if (pins.check(pin)) {
                lockError = null
                LockState.unlockApp()
            } else {
                val w = pins.waitSeconds()
                lockError = if (w > 0) "${BanglaFormat.number(w)} সেকেন্ড পরে আবার চেষ্টা করুন।" else "PIN মেলেনি।"
            }
        }
    }

    /** Forgotten PIN: logging in to Telegram again proves who it is. The locked papers stay locked. */
    fun forgotPin() {
        viewModelScope.launch {
            if (runCatching { auth.logOut() }.isFailure) {
                lockError = "এখন করা গেল না। নেট দেখে আবার চেষ্টা করুন।"
                return@launch
            }
            pins.setAppLock(false)
            appLockOn = false
            setup = Gate.CHECKING
        }
    }
}

@Composable
private fun Page(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxSize().background(LocalFileBoxColors.current.background).systemBarsPadding().imePadding()) { content() }

@Composable
private fun Opening(text: String?) = Page {
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(18.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.fb_logo), "FileBox", Modifier.size(84.dp).clip(RoundedCornerShape(26.dp)).background(Color.White))
        if (text != null) { CircularProgressIndicator(Modifier.size(28.dp), BrandRed, 3.dp); Muted(text) }
    }
}

/** Licence, login, what to back up, then the app. */
@Composable
fun AppRoot(vm: RootViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    val locked by LockState.appLocked.collectAsState()
    val setupError by vm.setupError.collectAsState()
    when {
        !vm.ready || vm.licence == Gate.CHECKING -> Opening(null)
        vm.licence == Gate.CLOSED -> Page { LicenseScreen(vm::licensed) }
        vm.appLockOn && locked && s !is TdApi.AuthorizationStateWaitPhoneNumber -> Locked(vm)
        // Opening takes a few seconds; the login page then would look like a logout.
        s !is TdApi.AuthorizationStateReady -> if (setupError != null || needsLogin(s)) Page { LoginScreen(if (vm.gate.required) 4 else 3) } else Opening("Telegram-এর সঙ্গে যুক্ত হচ্ছে")
        else -> {
            LaunchedEffect(Unit) { vm.afterLogin() }
            when (vm.setup) {
                Gate.CHECKING -> Opening(null)
                Gate.CLOSED -> Page { SetupScreen(vm::setUp) }
                Gate.OPEN -> AppNav()
            }
        }
    }
}

@Composable
private fun Locked(vm: RootViewModel) {
    var ask by remember { mutableStateOf(false) }
    Page {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.fb_logo), "FileBox", Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(Color.White))
            PinPad("PIN দিন", "অ্যাপ লক চালু আছে।", vm.lockError, vm::unlock) {
                if (vm.biometric) BiometricButton("FileBox Auto Backup খুলুন") { LockState.unlockApp() }
                LinkText("PIN ভুলে গেছেন?") { ask = true }
            }
        }
    }
    if (ask) Ask("আবার Telegram-এ ঢুকবেন?", "এই ফোনে লগআউট হবে। নিজের Telegram নম্বর দিয়ে আবার ঢুকলে অ্যাপ লক বন্ধ হয়ে যাবে। ব্যাকআপের কিছু মুছবে না।", "ঠিক আছে", onNo = { ask = false }) { ask = false; vm.forgotPin() }
}
