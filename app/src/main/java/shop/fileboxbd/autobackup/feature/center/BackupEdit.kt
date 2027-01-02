package shop.fileboxbd.autobackup.feature.center

import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.media.GALLERY_KINDS
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.db.FolderDao
import shop.fileboxbd.autobackup.data.db.SourceFolder
import shop.fileboxbd.autobackup.engine.Scheduler
import shop.fileboxbd.autobackup.engine.Schedules
import shop.fileboxbd.autobackup.feature.files.Shelf
import shop.fileboxbd.autobackup.feature.start.Choices
import shop.fileboxbd.autobackup.feature.start.DOC_KINDS
import java.io.File
import javax.inject.Inject

private val KEYS = listOf("gallery", "whatsapp", "docs", "own")

@HiltViewModel
class BackupEditViewModel @Inject constructor(
    private val folders: FolderDao,
    private val scheduler: Scheduler,
    private val choices: Choices,
    val shelf: Shelf,
    s: SavedStateHandle,
) : ViewModel() {
    private val id: String? = s["id"]
    val isNew = id == null
    var what by mutableIntStateOf(KEYS.indexOf(id).takeIf { it >= 0 } ?: 3); private set
    private var old: SourceFolder? = null
    val saved: Boolean get() = old != null
    var on by mutableStateOf(true)
    var chat by mutableStateOf(true)
    var media by mutableStateOf(true)
    var path by mutableStateOf<String?>(null)
    /** Folder in Telegram: null none, "" a new one named like the phone's folder, else its id. */
    var dest by mutableStateOf<String?>("")
    var schedule by mutableStateOf("auto")
    var wifi by mutableStateOf(false)
    var charging by mutableStateOf(false)
    var catchUp by mutableStateOf(true)
    var error by mutableStateOf<String?>(null); private set

    init { load() }

    fun pick(i: Int) { if (isNew) { what = i; load() } }

    private fun load() = viewModelScope.launch {
        val now = choices.read()
        chat = now["wa_chat"] == true
        media = now["wa_media"] == true
        val all = folders.all()
        val f = when (KEYS[what]) {
            "gallery" -> all.firstOrNull { it.kind == "gallery" }
            "docs" -> all.firstOrNull { it.kind == "alldocs" }
            "own" -> id?.toLongOrNull()?.let { n -> all.firstOrNull { it.id == n } }
            else -> null
        }
        if (KEYS[what] == "own") old = f
        if (f != null) {
            on = when (KEYS[what]) { "gallery" -> now["gallery"] == true; "docs" -> now["docs"] == true; else -> f.enabled }
            schedule = f.schedule
            wifi = f.rule == "wifi"
            charging = f.charging
            catchUp = f.catchUp
            if (KEYS[what] == "own") { path = f.path; dest = f.dest.ifEmpty { null } }
        }
    }.let { }

    fun save(done: () -> Unit) = viewModelScope.launch {
        error = null
        when (KEYS[what]) {
            "whatsapp" -> { choices.set("wa_chat", chat); choices.set("wa_media", media) }
            "own" -> {
                val p = path ?: return@launch
                val all = folders.all()
                val same = all.firstOrNull { it.path == p && it.id != old?.id }
                if (same != null && same.kind == "custom") { error = "এই ফোল্ডারের ব্যাকআপ আগেই আছে।"; return@launch }
                val to = when (val d = dest) {
                    null -> ""
                    "" -> (shelf.folders.value.firstOrNull { it.name.equals(File(p).name, true) } ?: shelf.makeFolder(File(p).name, 2, false)).id
                    else -> d
                }
                // A folder that already belongs to the gallery or documents becomes the person's own job.
                val base = old ?: same ?: SourceFolder(kind = "custom", path = p, enabled = true, rule = "any")
                val f = base.copy(kind = "custom", path = p, name = File(p).name, enabled = on, rule = if (wifi) "wifi" else "any", dest = to, schedule = schedule, charging = charging, catchUp = catchUp, lastRun = firstRun(base))
                if (base.id == 0L) folders.insert(f) else {
                    if (base.path != p) folders.forgetFiles(base.id)
                    folders.update(f)
                }
            }
            else -> {
                val kinds = if (KEYS[what] == "gallery") GALLERY_KINDS else DOC_KINDS
                folders.all().filter { it.kind in kinds }.forEach {
                    folders.update(it.copy(enabled = on, rule = if (wifi) "wifi" else "any", schedule = schedule, charging = charging, catchUp = catchUp, lastRun = firstRun(it)))
                }
            }
        }
        scheduler.timed()
        if (scheduler.isOn()) scheduler.runNow()
        done()
    }.let { }

    /** With a day and hour just chosen, the first run is at that time and not at once. */
    private fun firstRun(f: SourceFolder) = if (f.schedule != schedule && Schedules.weekly(schedule) != null) System.currentTimeMillis() else f.lastRun

    /** The copies in Telegram stay; only the job goes. */
    fun remove(done: () -> Unit) = viewModelScope.launch {
        old?.let { folders.delete(it.id); folders.forgetFiles(it.id) }
        scheduler.timed()
        done()
    }.let { }
}

@Composable
fun BackupEditScreen(onBack: () -> Unit, vm: BackupEditViewModel = hiltViewModel()) {
    var timing by remember { mutableStateOf(false) }
    if (timing) { ScheduleScreen(vm) { timing = false }; return }
    var pickFolder by remember { mutableStateOf(false) }
    var pickDest by remember { mutableStateOf(false) }
    var drop by remember { mutableStateOf(false) }
    val cloud by vm.shelf.folders.collectAsState()
    val own = vm.what == 3
    val title = if (vm.isNew) "নতুন ব্যাকআপ" else when (vm.what) { 0 -> "গ্যালারির ব্যাকআপ"; 1 -> "WhatsApp ব্যাকআপ"; 2 -> "ডকুমেন্টের ব্যাকআপ"; else -> (vm.path?.let { File(it).name } ?: "") + " ফোল্ডার" }
    FbScreen(title, onBack, "কী, কোথায়, কখন", bottom = {
        vm.error?.let { Note(it) }
        Btn("সেভ করুন", enabled = !own || vm.path != null) { vm.save(onBack) }
    }) {
        if (vm.isNew) FbCard(gap = 10) {
            Title("কী উঠবে")
            ChipWrap(listOf("গ্যালারি", "WhatsApp", "ডকুমেন্ট", "নিজের ফোল্ডার"), vm.what, vm::pick)
        } else if (vm.what != 1) RowsCard { ToggleRow(FbIcons.Sync, Tint.GREEN, "ব্যাকআপ চালু", if (vm.on) "নিজে নিজে উঠবে" else "এখন কিছু উঠবে না", vm.on, last = true) { vm.on = it } }
        if (vm.what == 1) {
            RowsCard {
                ToggleRow(FbIcons.Chat, Tint.GREEN, "চ্যাট", "প্রতি রাতে একটা কপি, ৩০ দিনের রাখা হয়", vm.chat) { vm.chat = it }
                ToggleRow(FbIcons.Film, Tint.GREEN, "ছবি, ভিডিও, ভয়েস, ডকুমেন্ট", "নতুন কিছু এলেই", vm.media, last = true) { vm.media = it }
            }
            SmallLine(FbIcons.Info, "WhatsApp রাত ২টার দিকে নিজের কপি বানায়। তার একটু পর আমরা সেটা Telegram-এ তুলি।")
            return@FbScreen
        }
        if (own) RowsCard {
            RowItem(FbIcons.Phone, Tint.AMBER, "ফোনের যে ফোল্ডার থেকে", vm.path?.let(::shortPath) ?: "এখনো বাছা হয়নি", onClick = { pickFolder = true }) { T("বাছুন", 14, Semi, LocalFileBoxColors.current.red) }
            RowItem(FbIcons.Plane, Tint.BLUE, "Telegram-এর যে ফোল্ডারে", when (val d = vm.dest) {
                null -> "কোনো ফোল্ডারে নয়"
                "" -> vm.path?.let { "নতুন ফোল্ডার: " + File(it).name } ?: "একই নামের নতুন ফোল্ডার"
                else -> cloud.firstOrNull { it.id == d }?.name ?: "ফোল্ডার"
            }, last = true, onClick = { pickDest = true }) { T("বদলান", 14, Semi, LocalFileBoxColors.current.red) }
        }
        FbCard(gap = 10) {
            Title("কখন উঠবে")
            val w = Schedules.weekly(vm.schedule)
            ChipWrap(listOf("নতুন এলেই", "প্রতি ঘণ্টায়", "প্রতিদিন", "নিজের সময়"), when { vm.schedule == "hourly" -> 1; vm.schedule == "daily" -> 2; w != null -> 3; else -> 0 }) {
                when (it) { 0 -> vm.schedule = "auto"; 1 -> vm.schedule = "hourly"; 2 -> vm.schedule = "daily"; else -> timing = true }
            }
            if (w != null) Row(verticalAlignment = Alignment.CenterVertically) { Body(whenText(vm.schedule), Modifier.weight(1f)); LinkText("বদলান") { timing = true } }
        }
        RowsCard {
            ToggleRow(FbIcons.Wifi, Tint.GREY, "শুধু Wi-Fi-তে", "মোবাইল ডেটা খরচ হবে না", vm.wifi) { vm.wifi = it }
            ToggleRow(FbIcons.Battery, Tint.GREY, "শুধু চার্জে থাকলে", "চার্জার লাগালে শুরু হবে", vm.charging, last = true) { vm.charging = it }
        }
        SmallLine(FbIcons.Shield, "ব্যাকআপ শুধু কপি করে। ফোনের কোনো ফাইল নিজে থেকে মোছে না।")
        if (own && vm.saved) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { LinkText("এই ব্যাকআপ বাদ দিন") { drop = true } }
    }
    if (pickFolder) FolderPick({ pickFolder = false }) { vm.path = it; pickFolder = false }
    if (pickDest) Dialog({ pickDest = false }) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(LocalFileBoxColors.current.card).padding(18.dp).verticalScroll(rememberScrollState())) {
            T("Telegram-এর কোন ফোল্ডারে?", 19, Bold)
            val rows = listOf<Pair<String?, String>>("" to "একই নামের নতুন ফোল্ডার", null to "কোনো ফোল্ডারে নয়") + cloud.map { it.id to it.name }
            rows.forEach { (k, l) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { vm.dest = k; pickDest = false }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) { Body(l, Modifier.weight(1f)); TickBox(vm.dest == k) }
            }
        }
    }
    if (drop) Ask("এই ব্যাকআপ বাদ দেবেন?", "এই ফোল্ডার থেকে আর নিজের নিয়মে উঠবে না। Telegram-এ যা উঠেছে সব থাকবে।", "বাদ দিন", onNo = { drop = false }) { drop = false; vm.remove(onBack) }
}

private val root: File get() = Environment.getExternalStorageDirectory()
private fun shortPath(p: String) = if (p == root.path) "ফোনের সব" else p.removePrefix(root.path + "/")

/** The phone's folders, one tap deeper each time. */
@Composable
private fun FolderPick(onNo: () -> Unit, onPick: (String) -> Unit) {
    var at by remember { mutableStateOf(root) }
    val subs by produceState<List<File>?>(null, at) {
        value = withContext(Dispatchers.IO) { at.listFiles { f -> f.isDirectory && !f.name.startsWith(".") && f.name != "Android" }?.sortedBy { it.name.lowercase() }.orEmpty() }
    }
    val c = LocalFileBoxColors.current
    Dialog(onNo) {
        BackHandler(at != root) { at = at.parentFile ?: root }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(c.card).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (at != root) SquareButton(FbIcons.Back, "আগের ফোল্ডার", c.soft) { at = at.parentFile ?: root }
                Column(Modifier.weight(1f)) { T(if (at == root) "ফোল্ডার বাছুন" else at.name, 19, Bold, lines = 1); if (at != root) T(shortPath(at.path), 13, color = c.textMuted, lines = 1) }
            }
            LazyColumn(Modifier.heightIn(min = 120.dp, max = 340.dp)) {
                items(subs.orEmpty(), key = { it.path }) { f ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { at = f }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Badge(FbIcons.Folder, Tint.AMBER, 38.dp)
                        Body(f.name, Modifier.weight(1f))
                        Icon(FbIcons.Next, null, tint = c.textMuted, modifier = Modifier.size(16.dp))
                    }
                }
                if (subs?.isEmpty() == true) item { Muted("ভেতরে আর কোনো ফোল্ডার নেই।") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("বাতিল", Kind.SOFT, Modifier.weight(1f), small = true, onClick = onNo)
                Btn("এটাই নিন", modifier = Modifier.weight(1f), small = true, enabled = at != root) { onPick(at.path) }
            }
        }
    }
}

@Composable
private fun ScheduleScreen(vm: BackupEditViewModel, onDone: () -> Unit) {
    val was = Schedules.weekly(vm.schedule)
    var days by remember { mutableStateOf(was?.days ?: setOf(6)) }
    var hour by remember { mutableIntStateOf(was?.hour ?: 22) }
    var late by remember { mutableStateOf(vm.catchUp) }
    val c = LocalFileBoxColors.current
    BackHandler { onDone() }
    FbScreen("নিজের সময়", onDone, "কোন দিন, কয়টায়", bottom = {
        Btn("ঠিক আছে", enabled = days.isNotEmpty()) { vm.schedule = Schedules.Weekly(days, hour).toString(); vm.catchUp = late; onDone() }
    }) {
        FbCard(gap = 12) {
            Title("কোন কোন দিন")
            Schedules.DAY_NAMES.indices.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { d ->
                        val on = d in days
                        Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(if (on) BrandRed else c.soft).clickable { days = if (on) days - d else days + d }, contentAlignment = Alignment.Center) { T(Schedules.DAY_NAMES[d], 15, Semi, if (on) Color.White else c.text) }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        FbCard(gap = 12) {
            Title("কয়টায়")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SquareButton(FbIcons.Minus, "এক ঘণ্টা আগে", c.soft) { hour = (hour + 23) % 24 }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { T(BanglaFormat.clock(hour), 26, Bold) }
                SquareButton(FbIcons.Plus, "এক ঘণ্টা পরে", c.soft) { hour = (hour + 1) % 24 }
            }
        }
        RowsCard { ToggleRow(FbIcons.Undo, Tint.GREY, "বাদ পড়লে পরে চালান", "ফোন বন্ধ থাকলে চালু হলেই উঠবে", late, last = true) { late = it } }
        FbCard {
            Title("পরের ব্যাকআপগুলো")
            if (days.isEmpty()) Muted("অন্তত একটা দিন বাছুন।")
            else Schedules.next(Schedules.Weekly(days, hour), System.currentTimeMillis(), 3).forEach {
                Row { Body(BanglaFormat.date(it), Modifier.weight(1f)); T(BanglaFormat.clock(hour), 15, color = c.textMuted) }
            }
            Muted("Android কয়েক মিনিট আগে-পরে চালাতে পারে।")
        }
    }
}
