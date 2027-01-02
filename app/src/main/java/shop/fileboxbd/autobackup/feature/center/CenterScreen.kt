package shop.fileboxbd.autobackup.feature.center

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.core.media.GALLERY_KINDS
import shop.fileboxbd.autobackup.core.media.Source
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.Coverage
import shop.fileboxbd.autobackup.data.Stats
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.FolderDao
import shop.fileboxbd.autobackup.data.db.SourceFolder
import shop.fileboxbd.autobackup.engine.Progress
import shop.fileboxbd.autobackup.engine.Scheduler
import shop.fileboxbd.autobackup.engine.Schedules
import shop.fileboxbd.autobackup.feature.home.nf
import shop.fileboxbd.autobackup.feature.home.setPaused
import shop.fileboxbd.autobackup.whatsapp.WaRepo
import java.io.File
import javax.inject.Inject

@HiltViewModel
class CenterViewModel @Inject constructor(
    private val files: FileDao,
    folders: FolderDao,
    private val stats: Stats,
    private val scheduler: Scheduler,
    private val kv: KeyValueStore,
    private val wa: WaRepo,
) : ViewModel() {
    val cover = stats.bySource
    val folders = folders.watch().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val per = files.watchFolders().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val paused = Progress.paused
    var copies by mutableStateOf<List<Long>>(emptyList()); private set
    var why by mutableStateOf<String?>(null); private set

    fun refresh() = viewModelScope.launch {
        copies = withContext(Dispatchers.IO) { wa.snapshots().map { it.takenAt } }
        why = stats.why()
        stats.refresh(false)
    }.let { }

    fun runAll() = viewModelScope.launch {
        setPaused(kv, false)
        files.retryProblems()
        if (!scheduler.isOn()) scheduler.enableAll()
        scheduler.runNow()
        why = stats.why()
    }.let { }

    fun pause() = viewModelScope.launch { setPaused(kv, true) }.let { }
}

/** "নতুন কিছু এলেই", "প্রতি শুক্রবার রাত ১০টা" ... */
fun whenText(s: String): String = when (s) {
    "hourly" -> "প্রতি ঘণ্টায়"
    "daily" -> "প্রতিদিন একবার"
    else -> Schedules.weekly(s)?.let { w ->
        val t = BanglaFormat.clock(w.hour)
        when (w.days.size) {
            7 -> "প্রতিদিন $t"
            1 -> "প্রতি ${Schedules.DAY_LONG[w.days.first()]} $t"
            else -> w.days.sorted().joinToString(", ") { Schedules.DAY_NAMES[it] } + ", $t"
        }
    } ?: "নতুন কিছু এলেই"
}

fun nameOf(f: SourceFolder) = f.name.ifEmpty { File(f.path).name }

private data class Job(val key: String, val icon: ImageVector, val tint: Tint, val title: String, val time: String, val up: String, val end: String, val on: Boolean, val late: Boolean)

@Composable
fun CenterScreen(go: (String) -> Unit, onBack: () -> Unit, vm: CenterViewModel = hiltViewModel()) {
    OnResume { vm.refresh() }
    val cover by vm.cover.collectAsState()
    val folders by vm.folders.collectAsState()
    val per by vm.per.collectAsState()
    val paused by vm.paused.collectAsState()
    val l = folders
    fun row(c: Coverage) = "${nf(c.up)}টা উঠেছে" to if (c.left > 0) "${nf(c.left)}টা বাকি" else "কিছু বাকি নেই"
    val jobs = if (l == null) emptyList() else buildList {
        fun first(kinds: Set<String>) = l.firstOrNull { it.kind in kinds && it.enabled } ?: l.firstOrNull { it.kind in kinds }
        first(GALLERY_KINDS)?.let { f -> val (u, e) = row(cover[Source.GALLERY] ?: Coverage()); add(Job("gallery", FbIcons.Image, Tint.RED, "গ্যালারি", whenText(f.schedule), u, e, f.enabled, e.endsWith("বাকি"))) }
        first(setOf("wa_chat"))?.let { f ->
            val last = vm.copies.maxOrNull()
            add(Job("whatsapp", FbIcons.Chat, Tint.GREEN, "WhatsApp চ্যাট", "প্রতি রাতে", "${nf(vm.copies.size)}টা কপি আছে", if (last == null) "এখনো কপি নেই" else "শেষ কপি " + BanglaFormat.ago(last), f.enabled, last == null))
        }
        first(setOf("wa_media"))?.let { f -> val (u, e) = row(cover[Source.WHATSAPP] ?: Coverage()); add(Job("whatsapp", FbIcons.Film, Tint.GREEN, "WhatsApp-এর ছবি-ভিডিও", "নতুন কিছু এলেই", u, e, f.enabled, e.endsWith("বাকি"))) }
        first(setOf("alldocs", "document"))?.let { f -> val (u, e) = row(cover[Source.DOCUMENT] ?: Coverage()); add(Job("docs", FbIcons.Doc, Tint.BLUE, "ডকুমেন্ট", whenText(f.schedule), u, e, f.enabled, e.endsWith("বাকি"))) }
        l.filter { it.kind == "custom" }.forEach { f ->
            val s = per.firstOrNull { it.folderId == f.id }
            val next = Schedules.weekly(f.schedule)?.let { "পরেরটা " + BanglaFormat.date(Schedules.next(it, System.currentTimeMillis()).first()) }
            val left = (s?.total ?: 0) - (s?.up ?: 0)
            add(Job("${f.id}", FbIcons.Folder, Tint.AMBER, nameOf(f) + " ফোল্ডার", whenText(f.schedule), "${nf(s?.up ?: 0)}টা উঠেছে", next ?: if (left > 0) "${nf(left)}টা বাকি" else "কিছু বাকি নেই", f.enabled, next == null && left > 0))
        }
    }
    FbScreen("ব্যাকআপ সেন্টার", onBack, "সব ব্যাকআপ এক জায়গায়") {
        if (l == null) { BusyBar(); return@FbScreen }
        val all = cover.values.fold(Coverage()) { a, b -> a + b }
        val on = jobs.count { it.on }
        FbCard(background = if (paused) Warning else DeepGreen, gap = 10) {
            T(if (paused) "ব্যাকআপ থামানো আছে" else if (on == jobs.size) "${nf(on)}টা ব্যাকআপ চালু" else "${nf(on)}টা চালু, ${nf(jobs.size - on)}টা বন্ধ", 20, Bold, Color.White)
            T("${nf(all.up)}টা উঠেছে, " + if (all.left > 0) "${nf(all.left)}টা বাকি" else "কিছু বাকি নেই", 15, color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn(if (paused) "আবার চালান" else "এখনই সব চালান", modifier = Modifier.weight(1f), icon = FbIcons.Play, small = true, colors = Color.White to if (paused) Warning else DeepGreen) { vm.runAll() }
                if (!paused) Btn("থামান", modifier = Modifier.weight(0.6f), icon = FbIcons.PauseSolid, small = true, colors = Color(0xFF1B5A41) to Color.White) { vm.pause() }
            }
        }
        vm.why?.takeIf { !paused && all.left > 0 }?.let { Note(it) }
        jobs.forEach { j ->
            FbCard(onClick = { go("backup?id=${j.key}") }, pad = PaddingValues(13.dp), gap = 10) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Badge(j.icon, if (j.on) j.tint else Tint.GREY, 46.dp)
                    Column(Modifier.weight(1f)) { T(j.title, 16, Bold); Muted(if (j.on) j.time else "বন্ধ রাখা আছে") }
                    Icon(FbIcons.Next, null, tint = LocalFileBoxColors.current.textMuted, modifier = Modifier.size(18.dp))
                }
                if (j.on) Row {
                    T(j.up, 14, modifier = Modifier.weight(1f))
                    T(j.end, 14, Semi, if (j.late) LocalFileBoxColors.current.amber else LocalFileBoxColors.current.green)
                }
            }
        }
        Btn("নতুন ব্যাকআপ যোগ করুন", icon = FbIcons.Plus) { go("backup") }
    }
}
