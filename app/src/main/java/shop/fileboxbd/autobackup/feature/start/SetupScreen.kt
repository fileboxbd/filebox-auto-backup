package shop.fileboxbd.autobackup.feature.start

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.R
import shop.fileboxbd.autobackup.core.crypto.LockState
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.core.license.LicenseAnswer
import shop.fileboxbd.autobackup.core.license.LicenseGate
import shop.fileboxbd.autobackup.core.media.GALLERY_KINDS
import shop.fileboxbd.autobackup.core.theme.Tint
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.db.FolderDao
import shop.fileboxbd.autobackup.engine.BatteryGuide
import shop.fileboxbd.autobackup.engine.Scheduler
import shop.fileboxbd.autobackup.scan.FolderScanner
import shop.fileboxbd.autobackup.whatsapp.WaApp
import shop.fileboxbd.autobackup.whatsapp.WaDevice
import javax.inject.Inject

const val KEY_ONBOARDED = "onboarded"
val DOC_KINDS = setOf("document", "alldocs")

/** What goes up, as four plain switches over the folder table. Used here and in the backup centre. */
class Choices @Inject constructor(private val folders: FolderDao, private val scanner: FolderScanner, private val scheduler: Scheduler) {
    suspend fun read(): Map<String, Boolean> {
        scanner.ensureDefaults()
        val all = folders.all()
        fun on(kinds: Set<String>) = all.any { it.kind in kinds && it.enabled }
        return mapOf("gallery" to on(GALLERY_KINDS), "wa_chat" to on(setOf("wa_chat")), "wa_media" to on(setOf("wa_media")), "docs" to on(DOC_KINDS))
    }

    suspend fun set(what: String, on: Boolean) {
        val kinds = when (what) { "gallery" -> GALLERY_KINDS; "docs" -> DOC_KINDS; else -> setOf(what) }
        folders.all().filter { it.kind in kinds }.forEach { folders.update(it.copy(enabled = on)) }
        if (what.startsWith("wa_")) {
            val now = read()
            scheduler.setWhatsApp(chat = now["wa_chat"] == true, media = now["wa_media"] == true)
        }
    }
}

@HiltViewModel
class SetupViewModel @Inject constructor(
    private val choices: Choices,
    private val device: WaDevice,
    private val scheduler: Scheduler,
    private val kv: KeyValueStore,
    val gate: LicenseGate,
) : ViewModel() {
    var on by mutableStateOf<Map<String, Boolean>>(emptyMap()); private set
    var access by mutableStateOf(false); private set
    var battery by mutableStateOf(false); private set
    var whatsApp by mutableStateOf(true); private set

    init { viewModelScope.launch { on = choices.read() } }

    fun look(ctx: Context) {
        access = device.hasFolderAccess()
        battery = BatteryGuide.ignoringOptimizations(ctx)
        whatsApp = WaApp.entries.any { device.installed(it) }
    }

    fun accessIntent() = device.allFilesIntent()

    fun flip(what: String, v: Boolean) {
        viewModelScope.launch {
            choices.set(what, v)
            on = choices.read()
        }
    }

    fun start(done: () -> Unit) {
        viewModelScope.launch {
            scheduler.setWhatsApp(chat = on["wa_chat"] != false, media = on["wa_media"] != false)
            scheduler.enableAll()
            scheduler.runNow()
            kv.putLong(KEY_ONBOARDED, 1)
            done()
        }
    }

    // ---- licence page ----
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null)

    fun activate(email: String, done: () -> Unit) {
        viewModelScope.launch {
            busy = true
            error = when (gate.activate(email)) {
                LicenseAnswer.OK -> { done(); null }
                LicenseAnswer.UNKNOWN_EMAIL -> "এই ইমেইলে কোনো অর্ডার পাওয়া যায়নি। অর্ডারের সময় যেটা দিয়েছিলেন, ঠিক সেটাই লিখুন।"
                LicenseAnswer.TOO_MANY_PHONES -> "এই লাইসেন্স আগেই অন্য ফোনে চালু আছে। ফোন বদলালে আমাদের জানান।"
                LicenseAnswer.BLOCKED -> "এই লাইসেন্স বন্ধ আছে। আমাদের সঙ্গে যোগাযোগ করুন।"
                LicenseAnswer.NO_NETWORK -> "যাচাই করা গেল না। নেট দেখে আবার চেষ্টা করুন।"
            }
            busy = false
        }
    }
}

/** One page: what goes up, and the two permissions it needs. */
@Composable
fun SetupScreen(onDone: () -> Unit, vm: SetupViewModel = hiltViewModel()) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { vm.look(ctx) }
    OnResume { vm.look(ctx) }
    val page = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.look(ctx) }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.look(ctx) }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.start(onDone) }
    val of = steps(vm.gate)
    StartPage(of, of) {
        StartHead("কী কী উঠবে?", "একবার ঠিক করলেই হবে, এরপর সব নিজে নিজে।")
        RowsCard {
            val on = vm.on
            ToggleRow(FbIcons.Image, Tint.RED, "গ্যালারি", "সব ছবি, ভিডিও, স্ক্রিনশট, অডিও", on["gallery"] != false) { vm.flip("gallery", it) }
            ToggleRow(FbIcons.Chat, Tint.GREEN, "WhatsApp চ্যাট", "প্রতিদিন একটা কপি", on["wa_chat"] != false) { vm.flip("wa_chat", it) }
            ToggleRow(FbIcons.Film, Tint.GREEN, "WhatsApp-এর ছবি-ভিডিও", "ভয়েস আর ডকুমেন্টও", on["wa_media"] != false) { vm.flip("wa_media", it) }
            ToggleRow(FbIcons.Doc, Tint.BLUE, "ডকুমেন্ট", "PDF, Word, Excel যেখানেই থাকুক", on["docs"] != false, last = true) { vm.flip("docs", it) }
        }
        FbCard(gap = 2) {
            Title("দুটো অনুমতি লাগবে")
            RowItem(FbIcons.Folder, Tint.GREY, "ফাইল পড়ার অনুমতি", "না দিলে কিছুই উঠবে না") {
                Given(vm.access) {
                    LockState.expectReturn()
                    val i = vm.accessIntent()
                    if (i != null) runCatching { page.launch(i) }.onFailure { page.launch(android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                    else legacy.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
                }
            }
            RowItem(FbIcons.Battery, Tint.GREY, "স্ক্রিন বন্ধেও চলা", "ফোন যেন মাঝপথে না থামায়", last = true) {
                Given(vm.battery) {
                    LockState.expectReturn()
                    page.launch(BatteryGuide.requestExemption(ctx))
                }
            }
        }
        SmallLine(FbIcons.Shield, "প্রথমবার Wi-Fi আর চার্জে রেখে দিন, তাড়াতাড়ি উঠবে।")
        Btn("ব্যাকআপ শুরু করুন", enabled = vm.access) {
            if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.start(onDone)
        }
        if (!vm.access) Muted("শুরু করতে আগে ফাইল পড়ার অনুমতি দিন।")
    }
}

@Composable
private fun Given(ok: Boolean, ask: () -> Unit) {
    if (!ok) { Btn("অনুমতি দিন", modifier = Modifier, small = true, onClick = ask); return }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(FbIcons.CheckCircle, null, tint = Tint.GREEN.front, modifier = Modifier.size(20.dp))
        T("দেওয়া", 14, Semi, Tint.GREEN.front)
    }
}

@Composable
fun LicenseScreen(onDone: () -> Unit, vm: SetupViewModel = hiltViewModel()) {
    var email by rememberSaveable { mutableStateOf("") }
    StartPage(1, 4) {
        Image(painterResource(R.drawable.fb_logo), "FileBox", Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(Color.White))
        StartHead("লাইসেন্স চালু করুন", "যে ইমেইল দিয়ে অ্যাপটা অর্ডার করেছেন, সেটাই লিখুন।")
        Field("অর্ডারের ইমেইল", email, "you@example.com", icon = FbIcons.Mail, keyboard = KeyboardType.Email) { email = it.trim().take(120); vm.error = null }
        vm.error?.let { Note(it) }
        Btn(if (vm.busy) "দেখা হচ্ছে…" else "চালু করুন", icon = FbIcons.Key, enabled = !vm.busy && '@' in email) { vm.activate(email, onDone) }
        FbCard {
            Title("এরপর যা করবেন")
            listOf("নিজের Telegram নম্বর দিয়ে ঢুকবেন", "কী কী উঠবে বেছে দেবেন", "বাকিটা অ্যাপ নিজেই করবে").forEachIndexed { i, t ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(Tint.RED.back), contentAlignment = Alignment.Center) { T(BanglaFormat.number(i + 1L), 14, Bold, Tint.RED.front) }
                    T(t, 15)
                }
            }
        }
    }
}
