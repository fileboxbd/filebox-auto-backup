package shop.fileboxbd.autobackup.feature.phone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.media.Thumbs
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.Stats
import shop.fileboxbd.autobackup.feature.files.ExtMark
import shop.fileboxbd.autobackup.feature.home.gb
import shop.fileboxbd.autobackup.feature.home.nf
import shop.fileboxbd.autobackup.restore.Junk
import shop.fileboxbd.autobackup.restore.JunkFile
import shop.fileboxbd.autobackup.restore.PhoneCleaner
import javax.inject.Inject

@HiltViewModel
class CleanViewModel @Inject constructor(private val cleaner: PhoneCleaner, private val stats: Stats) : ViewModel() {
    var found by mutableStateOf<Map<Junk, List<JunkFile>>?>(null); private set
    var types by mutableStateOf<Map<MediaType, Long>>(emptyMap()); private set
    var step by mutableStateOf<Pair<Int, Int>?>(null); private set
    var said by mutableStateOf<String?>(null)
    var good by mutableStateOf(true); private set
    private var job: Job? = null

    init { look() }

    fun look() = viewModelScope.launch { types = cleaner.byType(); found = cleaner.find() }.let { }

    fun clean(l: List<JunkFile>) {
        if (step != null || l.isEmpty()) return
        job = viewModelScope.launch {
            step = 0 to l.size
            try {
                val r = cleaner.delete(l) { step = it to l.size }
                good = r.deleted > 0
                said = when {
                    r.deleted == 0 -> "কিছু মোছা হয়নি। Telegram-এর কপি এখন মিলিয়ে দেখা যায়নি। নেট দেখে আবার চেষ্টা করুন।"
                    r.kept > 0 -> "${gb(r.bytes)} খালি হয়েছে। ${nf(r.kept)}টা মোছা হয়নি, কারণ Telegram-এর কপি মেলানো যায়নি।"
                    else -> "${gb(r.bytes)} খালি হয়েছে, ${nf(r.deleted)}টা ফাইল মুছেছে।"
                }
            } catch (e: CancellationException) {
                said = "থামানো হয়েছে।"
            }
            step = null
            types = cleaner.byType()
            found = cleaner.find()
            stats.refresh(false)
        }
    }

    fun stop() { job?.cancel() }
}

private fun size(l: List<JunkFile>) = l.sumOf { it.size }
private fun union(l: List<List<JunkFile>>) = l.flatten().distinctBy { it.file.path }

@Composable
private fun Working(vm: CleanViewModel) {
    vm.step?.let { (n, all) ->
        FbCard(gap = 6) {
            Row(verticalAlignment = Alignment.CenterVertically) { Body("Telegram-এর কপি মিলিয়ে মোছা হচ্ছে, ${nf(n)}/${nf(all)}", Modifier.weight(1f)); LinkText("থামান") { vm.stop() } }
            Bar(n.toFloat() / all)
        }
    }
    vm.said?.let { Note(it, if (vm.good) Tone.SAFE else Tone.WARN) { vm.said = null } }
}

@Composable
private fun AskClean(l: List<JunkFile>, onNo: () -> Unit, onYes: () -> Unit) = Ask(
    "ফোন থেকে ${nf(l.size)}টা ফাইল মুছবেন?",
    "${gb(size(l))} জায়গা খালি হবে। " + if (l.all { it.sha == null }) "এগুলো ইনস্টল করা অ্যাপের পুরোনো APK, Telegram-এ কপি নেই।" else "মোছার আগে প্রতিটার কপি Telegram-এ আছে কি না মিলিয়ে দেখা হবে। পরে এই অ্যাপ থেকেই দেখতে আর নামাতে পারবেন।",
    "মুছুন", onNo = onNo, onYes = onYes,
)

// ---- storage ----

private val COLORS = listOf(Color(0xFFB90019), Color(0xFF2458B8), Color(0xFFF0A31C), Color(0xFF0B7A4B), Color(0xFF8A8F9B))

@Composable
fun StorageScreen(go: (String) -> Unit, onBack: () -> Unit, vm: CleanViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    var on by remember { mutableStateOf(setOf(Junk.OLD_VIDEO)) }
    var ask by remember { mutableStateOf(false) }
    val f = vm.found
    val chosen = remember(f, on) { union(on.mapNotNull { f?.get(it) }) }
    FbScreen("জায়গা খালি", onBack, "কোনটা কত জায়গা নিচ্ছে", bottom = {
        Btn(if (chosen.isEmpty()) "কী মুছবেন বাছুন" else "${gb(size(chosen))} খালি করুন", icon = FbIcons.Trash, enabled = chosen.isNotEmpty() && vm.step == null) { ask = true }
    }) {
        val rows = listOf("ভিডিও" to MediaType.VIDEO, "ছবি" to MediaType.PHOTO, "অডিও" to MediaType.AUDIO, "ডকুমেন্ট" to MediaType.DOC, "অন্যান্য" to MediaType.OTHER)
        val total = vm.types.values.sum()
        FbCard(gap = 10) {
            Row(verticalAlignment = Alignment.CenterVertically) { T("আপনার ফাইল", 16, Bold, modifier = Modifier.weight(1f)); T(gb(total), 20, Bold) }
            Row(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(8.dp)).background(c.track)) {
                rows.forEachIndexed { i, (_, t) -> val p = (vm.types[t] ?: 0L).toFloat() / total.coerceAtLeast(1); if (p > 0.004f) Box(Modifier.weight(p).fillMaxHeight().background(COLORS[i])) }
            }
            rows.forEachIndexed { i, (l, t) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(12.dp).clip(RoundedCornerShape(4.dp)).background(COLORS[i]))
                    Body(l, Modifier.weight(1f))
                    T(gb(vm.types[t] ?: 0L), 15, Semi)
                }
            }
        }
        Working(vm)
        SectionHead("যা মুছলে ক্ষতি নেই", "বেছে মুছুন") { go("optimize") }
        if (f == null) { BusyBar(); return@FbScreen }
        RowsCard {
            val l = listOf(
                Triple(Junk.OLD_VIDEO, "পুরোনো ভিডিও", "৯০ দিনের আগের"),
                Triple(Junk.SCREENSHOT, "পুরোনো স্ক্রিনশট", "৯০ দিনের আগের"),
                Triple(Junk.DUPLICATE, "একই ফাইল একাধিক বার", "একটা রেখে বাকিগুলো"),
                Triple(Junk.ALL_SAFE, "Telegram-এ ওঠা সব ফাইল", "ফোনে আর থাকবে না, এখানে দেখা যাবে"),
            )
            l.forEachIndexed { i, (k, t, s) ->
                val x = f[k].orEmpty()
                Column(Modifier.clickable(enabled = x.isNotEmpty()) { on = if (k in on) on - k else on + k }) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TickBox(k in on && x.isNotEmpty())
                        Column(Modifier.weight(1f)) { T(t, 15, Semi); Muted("${nf(x.size)}টা, $s") }
                        T(gb(size(x)), 15, Bold)
                    }
                    if (i < l.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                }
            }
        }
        SmallLine(FbIcons.Shield, "মোছার আগে প্রতিটা ফাইলের কপি Telegram-এ আছে কি না আবার মিলিয়ে দেখা হয়। WhatsApp-এর চ্যাট কখনো মোছা হয় না।")
    }
    if (ask) AskClean(chosen, { ask = false }) { ask = false; vm.clean(chosen) }
}

// ---- clean up ----

private data class Group(val junk: Junk, val icon: ImageVector, val tint: Tint, val title: String, val sub: (Int) -> String)

private val groups = listOf(
    Group(Junk.DUPLICATE, FbIcons.Copy, Tint.RED, "একই ফাইল একাধিক বার") { "${nf(it)}টা বাড়তি কপি" },
    Group(Junk.BIG, FbIcons.Film, Tint.BLUE, "বড় ফাইল") { "${nf(it)}টা, ১০০ MB-র বেশি" },
    Group(Junk.APK, FbIcons.Apps, Tint.VIOLET, "পুরোনো APK ফাইল") { "${nf(it)}টা, অ্যাপ ইনস্টল করাই আছে" },
    Group(Junk.SCREENSHOT, FbIcons.Screenshot, Tint.AMBER, "পুরোনো স্ক্রিনশট") { "${nf(it)}টা, ৯০ দিনের আগের" },
)

@Composable
fun OptimizeScreen(onBack: () -> Unit, vm: CleanViewModel = hiltViewModel()) {
    var pick by remember { mutableStateOf<Junk?>(null) }
    var ask by remember { mutableStateOf<List<JunkFile>?>(null) }
    val f = vm.found
    pick?.let { j -> PickList(groups.first { it.junk == j }.title, f?.get(j).orEmpty(), { pick = null }) { pick = null; ask = it }; return }
    FbScreen("ফোন পরিষ্কার", onBack, "বাড়তি জিনিস সরিয়ে জায়গা বাড়ান") {
        if (f == null) { BusyBar(); Muted("ফোনের ফাইল দেখা হচ্ছে"); return@FbScreen }
        val all = remember(f) { union(groups.map { f[it.junk].orEmpty() }) }
        FbCard(background = DeepGreen, gap = 10) {
            T("এখনই খালি করা যায়", 15, color = Color.White)
            T(gb(size(all)), 34, Bold, Color.White, height = 1.3)
            Btn(if (all.isEmpty()) "বাড়তি কিছু নেই" else "সব খালি করুন", enabled = all.isNotEmpty() && vm.step == null, colors = Color.White to DeepGreen) { ask = all }
        }
        Working(vm)
        groups.forEach { g ->
            val l = f[g.junk].orEmpty()
            FbCard(pad = PaddingValues(13.dp), gap = 11) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Badge(g.icon, if (l.isEmpty()) Tint.GREY else g.tint, 46.dp)
                    Column(Modifier.weight(1f)) { T(g.title, 16, Bold); Muted(if (l.isEmpty()) "কিছু নেই" else g.sub(l.size)) }
                    if (l.isNotEmpty()) T(gb(size(l)), 17, Bold)
                }
                if (l.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Btn("দেখে বাছুন", Kind.SOFT, Modifier.weight(1f), small = true) { pick = g.junk }
                    Btn("খালি করুন", Kind.ROSE, Modifier.weight(1f), small = true, enabled = vm.step == null) { ask = l }
                }
            }
        }
        SmallLine(FbIcons.Shield, "যার কপি Telegram-এ আছে শুধু সেটাই মোছা হয়। APK শুধু তখনই, যখন অ্যাপটা ফোনে ইনস্টল করা আছে।")
    }
    ask?.let { l -> AskClean(l, { ask = null }) { ask = null; vm.clean(l) } }
}

@Composable
private fun PickList(title: String, all: List<JunkFile>, onBack: () -> Unit, onDone: (List<JunkFile>) -> Unit) {
    val c = LocalFileBoxColors.current
    val off = remember { mutableStateMapOf<String, Unit>() }
    val chosen = all.filter { it.file.path !in off }
    BackHandler { onBack() }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { PageHead(title, "${nf(chosen.size)}টা বাছা, ${gb(size(chosen))}", onBack) { LinkText(if (chosen.isEmpty()) "সব বাছুন" else "সব বাদ") { if (chosen.isEmpty()) off.clear() else all.forEach { off[it.file.path] = Unit } } } }
            items(all, key = { it.file.path }) { x ->
                val on = x.file.path !in off
                FbCard(pad = PaddingValues(10.dp), onClick = { if (on) off[x.file.path] = Unit else off.remove(x.file.path) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (Thumbs.canMake(x.file.name)) ThumbBox("c" + x.file.path, x.file.name, Modifier.size(52.dp)) { Thumbs.local(x.file) } else ExtMark(x.file.name, 52.dp)
                        Column(Modifier.weight(1f)) { T(x.file.name, 15, Semi, lines = 1); Muted(gb(x.size) + ", " + BanglaFormat.date(x.mtime)) }
                        TickBox(on)
                    }
                }
            }
        }
        Box(Modifier.background(c.background).padding(horizontal = 16.dp, vertical = 10.dp)) { Btn(if (chosen.isEmpty()) "কিছু বাছা হয়নি" else "${gb(size(chosen))} খালি করুন", icon = FbIcons.Trash, enabled = chosen.isNotEmpty()) { onDone(chosen) } }
    }
}
