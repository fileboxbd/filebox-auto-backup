package shop.fileboxbd.autobackup.feature.newphone

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.core.media.Source
import shop.fileboxbd.autobackup.core.media.sourceOfPath
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.index.RemoteFile
import shop.fileboxbd.autobackup.data.index.RemoteFileDao
import shop.fileboxbd.autobackup.engine.Scheduler
import shop.fileboxbd.autobackup.feature.home.gb
import shop.fileboxbd.autobackup.feature.home.nf
import shop.fileboxbd.autobackup.restore.RestoreAll
import shop.fileboxbd.autobackup.telegram.IndexSync
import shop.fileboxbd.autobackup.whatsapp.WaDevice
import shop.fileboxbd.autobackup.whatsapp.WaRepo
import javax.inject.Inject

data class Found(val files: Int = 0, val bytes: Long = 0, val missing: Int = 0, val missingBytes: Long = 0)

@HiltViewModel
class NewPhoneViewModel @Inject constructor(
    private val dao: RemoteFileDao,
    private val sync: IndexSync,
    private val wa: WaRepo,
    private val restore: RestoreAll,
    private val scheduler: Scheduler,
    private val device: WaDevice,
    private val kv: KeyValueStore,
) : ViewModel() {
    var loading by mutableStateOf(true); private set
    var failed by mutableStateOf(false); private set
    var gallery by mutableStateOf(Found()); private set
    var docs by mutableStateOf(Found()); private set
    var chats by mutableStateOf(0); private set
    var waFiles by mutableStateOf(Found()); private set
    var papers by mutableStateOf(0); private set
    var newest by mutableStateOf(0L); private set
    var free by mutableStateOf(0L); private set
    var access by mutableStateOf(true); private set
    var started by mutableStateOf(false); private set
    val step = restore.status

    init { look(first = true) }

    fun look(first: Boolean = false) = viewModelScope.launch {
        access = device.hasFolderAccess()
        if (first || failed) {
            loading = true
            failed = runCatching { sync.sync() }.isFailure
            runCatching { wa.syncFromTelegram { _, _ -> } }
        }
        withContext(Dispatchers.IO) {
            val all = dao.ofKind("file").filter { it.trashedAt == 0L && it.complete && !it.path.startsWith("Apps/") }
            fun count(l: List<RemoteFile>): Found {
                val miss = l.filter { restore.target(it)?.exists() == false }
                return Found(l.size, l.sumOf { it.size }, miss.size, miss.sumOf { it.size })
            }
            val (d, g) = all.partition { sourceOfPath(it.path) == Source.DOCUMENT }
            docs = count(d)
            gallery = count(g)
            val w = dao.ofKind("wa_media").filter { it.trashedAt == 0L }
            waFiles = Found(w.size, w.sumOf { it.size })
            chats = wa.snapshots().size
            papers = dao.ofKind("vault").size
            newest = all.maxOfOrNull { it.seenAt } ?: 0
            free = device.freeBytes()
        }
        loading = false
    }.let { }

    fun start(urgentFirst: Boolean, g: Boolean, d: Boolean, mobile: Boolean) = viewModelScope.launch {
        restore.choose(g, d)
        kv.putLong(Scheduler.KEY_RESTORE_MOBILE, if (mobile) 1 else 0)
        scheduler.restoreAll(urgentFirst)
        kv.putLong("newphone_offer_seen", 1)
        started = true
    }.let { }
}

/** Everything back on a new or reset phone. WhatsApp chats have their own page, because their order matters. */
@Composable
fun NewPhoneScreen(go: (String) -> Unit, onBack: () -> Unit, vm: NewPhoneViewModel = hiltViewModel()) {
    val step by vm.step.collectAsState()
    var mode by remember { mutableIntStateOf(0) }
    var g by remember { mutableStateOf(true) }
    var d by remember { mutableStateOf(true) }
    var mobile by remember { mutableStateOf(false) }
    OnResume { if (!vm.loading) vm.look() }
    LaunchedEffect(step == null) { if (!vm.loading) vm.look() }
    val s = step
    val miss = (if (g) vm.gallery.missing else 0) + (if (d) vm.docs.missing else 0)
    val bytes = (if (g) vm.gallery.missingBytes else 0L) + (if (d) vm.docs.missingBytes else 0L)
    FbScreen("সব ফেরত আনুন", onBack, "নতুন ফোন বা রিসেটের পর", bottom = if (vm.loading || s != null || vm.gallery.files + vm.docs.files == 0) null else ({
        Btn(if (miss == 0) "ফোনে সবই আছে" else "${nf(miss)}টা ফাইল আনা শুরু করুন", icon = FbIcons.Down, enabled = miss > 0 && vm.access && !vm.started) { vm.start(mode == 0, g, d, mobile) }
    })) {
        if (vm.loading) { BusyBar(); Muted("Telegram-এ কী কী আছে দেখা হচ্ছে"); return@FbScreen }
        if (vm.failed) Note("Telegram-এর তালিকা আনা গেল না। আবার চেষ্টা করতে চাপুন।") { vm.look() }
        if (!vm.access) Note("ফোনে ফাইল রাখতে অনুমতি লাগবে। দিতে এখানে চাপুন।") { go("setup") }
        val total = vm.gallery.files + vm.docs.files + vm.waFiles.files
        if (total == 0 && vm.chats == 0) { Empty(FbIcons.Cloud, "কোনো ব্যাকআপ পাওয়া যায়নি", "যে Telegram অ্যাকাউন্টে আগের ফোনের ব্যাকআপ ছিল, সেটা দিয়ে ঢুকেছেন কি না দেখুন।"); return@FbScreen }
        FbCard(background = DeepGreen, gap = 2) {
            T("আপনার ব্যাকআপ পাওয়া গেছে", 15, color = Color.White)
            T("${nf(total)}টা ফাইল", 29, Bold, Color.White, height = 1.35)
            T(gb(vm.gallery.bytes + vm.docs.bytes + vm.waFiles.bytes) + if (vm.newest > 0) ", শেষ ব্যাকআপ " + BanglaFormat.ago(vm.newest) else "", 15, color = Color.White)
        }
        if (s != null) FbCard { Body("ফাইল আসছে, ${nf(s.at + 1)}/${nf(s.total)}"); Bar((s.at + 1f) / s.total); T(s.name, 13, color = LocalFileBoxColors.current.textMuted, lines = 1) }
        else if (vm.started) Note("আনা শুরু হচ্ছে। অ্যাপ বন্ধ করলেও চলবে।", Tone.SAFE)
        if (vm.chats > 0) FbCard(gap = 10) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Badge(FbIcons.Chat, Tint.GREEN, 46.dp)
                Column(Modifier.weight(1f)) { T("WhatsApp চ্যাট", 16, Bold); Muted("${nf(vm.chats)}টা কপি" + if (vm.waFiles.files > 0) ", সঙ্গে ${nf(vm.waFiles.files)}টা ছবি-ভিডিও" else "") }
            }
            Body("WhatsApp খোলার আগে চ্যাট আনুন। অ্যাপ ধাপে ধাপে দেখিয়ে দেবে।")
            Btn("চ্যাট ফেরত আনুন", Kind.GREEN, icon = FbIcons.Undo, small = true) { go("restore") }
        }
        if (vm.gallery.files + vm.docs.files > 0) {
            SectionHead("ছবি, ভিডিও আর ফাইল")
            Segments(listOf("আগে দরকারিটা", "সব একবারে"), mode) { mode = it }
            if (mode == 0) Muted("গত ৩০ দিনের ফাইল আর সব ডকুমেন্ট আগে নামবে, বাকিগুলো পরে নিজে নিজে।")
            RowsCard {
                ToggleRow(FbIcons.Image, Tint.RED, "গ্যালারি", "${nf(vm.gallery.files)}টা, ${gb(vm.gallery.bytes)}", g) { g = it }
                ToggleRow(FbIcons.Doc, Tint.BLUE, "ডকুমেন্ট", "${nf(vm.docs.files)}টা, ${gb(vm.docs.bytes)}", d) { d = it }
                ToggleRow(FbIcons.Signal, Tint.GREY, "মোবাইল ডেটাতেও নামুক", if (mobile) "ডেটা প্যাক দেখে নিন" else "বড় অংশটা Wi-Fi পেলে নামবে", mobile, last = true) { mobile = it }
            }
            if (bytes > vm.free) Note("ফোনে ${gb(vm.free)} খালি আছে, লাগবে ${gb(bytes)}। যতটুকু ধরে ততটুকু নামবে।")
            SmallLine(FbIcons.Shield, "ফোনে আগে থেকে থাকা কোনো ফাইল বদলায় না। সব আগের জায়গাতেই ফিরবে।")
        }
        if (vm.papers > 0) RowsCard { RowItem(FbIcons.Papers, Tint.AMBER, "জরুরি কাগজ", "${nf(vm.papers)}টা আছে, রিকভারি কি দিলে খুলবে", last = true, onClick = { go("vault") }) }
    }
}
