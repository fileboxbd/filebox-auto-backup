package shop.fileboxbd.autobackup.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.feature.home.gb
import shop.fileboxbd.autobackup.feature.home.nf
import shop.fileboxbd.autobackup.restore.FileActions
import shop.fileboxbd.autobackup.telegram.ChatFile
import shop.fileboxbd.autobackup.telegram.LinkedChat
import shop.fileboxbd.autobackup.telegram.LinkedChats
import java.io.File
import javax.inject.Inject

@HiltViewModel
class LinkedViewModel @Inject constructor(private val repo: LinkedChats) : ViewModel() {
    var chats by mutableStateOf<List<LinkedChat>?>(null); private set
    var linked by mutableStateOf<Set<Long>>(emptySet()); private set
    val counts = mutableStateMapOf<Long, Int>()
    var failed by mutableStateOf(false); private set

    init { load() }

    fun load() = viewModelScope.launch {
        failed = false
        linked = repo.linked()
        val l = runCatching { repo.chats() }.getOrElse { failed = true; emptyList() }
        chats = l
        val gate = Semaphore(3)
        l.sortedByDescending { it.id in linked }.take(40).forEach { launch { gate.withPermit { counts[it.id] = repo.count(it.id) } } }
    }.let { }

    fun link(id: Long, on: Boolean) = viewModelScope.launch { repo.link(id, on); linked = repo.linked() }.let { }
}

@Composable
fun LinkedScreen(go: (String) -> Unit, onBack: () -> Unit, vm: LinkedViewModel = hiltViewModel()) {
    FbScreen("Telegram গ্রুপের ফাইল", onBack, "গ্রুপ আর চ্যানেলের ফাইল এখানেই দেখুন") {
        val all = vm.chats
        if (all == null) { BusyBar(); return@FbScreen }
        if (vm.failed) Note("তালিকা আনা গেল না। আবার চেষ্টা করতে চাপুন।") { vm.load() }
        val (mine, rest) = all.partition { it.id in vm.linked }
        if (mine.isNotEmpty()) {
            SectionHead("যোগ করা আছে")
            mine.forEach { x -> ChatCard(x, vm.counts[x.id], "খুলুন", true, { go("chat?id=${x.id}&title=${android.net.Uri.encode(x.title)}") }) { vm.link(x.id, false) } }
        }
        if (rest.isNotEmpty()) {
            SectionHead("যোগ করতে পারেন")
            RowsCard {
                rest.forEachIndexed { n, x ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Letter(x)
                        Column(Modifier.weight(1f)) { T(x.title, 15, Semi, lines = 1); Muted(about(x, vm.counts[x.id])) }
                        Btn("যোগ করুন", Kind.SOFT, Modifier, small = true) { vm.link(x.id, true) }
                    }
                    if (n < rest.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(LocalFileBoxColors.current.line))
                }
            }
        }
        if (all.isEmpty() && !vm.failed) Empty(FbIcons.Link, "কোনো গ্রুপ বা চ্যানেল নেই", "আপনার Telegram-এ গ্রুপ থাকলে এখানে দেখা যাবে।")
        SmallLine(FbIcons.Shield, "এখান থেকে শুধু দেখা আর নামানো যায়। গ্রুপের কিছু বদলায় বা মোছে না।")
    }
}

private fun about(x: LinkedChat, n: Int?) = (if (x.channel) "চ্যানেল" else "গ্রুপ") + if (n == null) "" else ", ${nf(n)}টা ফাইল"

@Composable
private fun Letter(x: LinkedChat) {
    val tint = Tint.entries[(x.id % 5).toInt().let { if (it < 0) -it else it }]
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(tint.back), contentAlignment = Alignment.Center) { T(x.title.take(1), 17, Bold, tint.front) }
}

@Composable
private fun ChatCard(x: LinkedChat, n: Int?, open: String, on: Boolean, onOpen: () -> Unit, onDrop: () -> Unit) = FbCard(onClick = onOpen, pad = PaddingValues(12.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Letter(x)
        Column(Modifier.weight(1f)) { T(x.title, 16, Semi, lines = 1); Muted(about(x, n)) }
        SquareButton(FbIcons.Close, "তালিকা থেকে সরান", LocalFileBoxColors.current.soft, LocalFileBoxColors.current.textMuted, onDrop)
        Btn(open, modifier = Modifier, small = true, onClick = onOpen)
    }
}

@HiltViewModel
class ChatFilesViewModel @Inject constructor(private val repo: LinkedChats, private val actions: FileActions, s: SavedStateHandle) : ViewModel() {
    private val id = s.get<String>("id")!!.toLong()
    val title: String = s["title"] ?: ""
    var kind by mutableIntStateOf(0); private set
    val files = mutableStateListOf<ChatFile>()
    var busy by mutableStateOf(false); private set
    var more by mutableStateOf(true); private set
    var said by mutableStateOf<String?>(null)
    val down = mutableStateMapOf<Long, File?>()
    private var from = 0L

    init { next() }

    fun pick(k: Int) { kind = k; files.clear(); from = 0; more = true; busy = false; next() }

    fun next() {
        if (busy || !more) return
        busy = true
        val k = kind
        viewModelScope.launch {
            val r = runCatching { repo.files(id, k, from) }
            if (k != kind) return@launch
            r.onSuccess { (l, n) -> files += l.filter { x -> files.none { it.messageId == x.messageId } }; from = n; more = n != 0L }
                .onFailure { said = "আনা গেল না। নেট দেখে আবার চেষ্টা করুন।"; more = false }
            busy = false
        }
    }

    fun tap(f: ChatFile) {
        down[f.messageId]?.let { if (!actions.open(it)) said = "এই ফাইল খোলার মতো অ্যাপ ফোনে নেই।"; return }
        if (f.messageId in down) return
        down[f.messageId] = null
        viewModelScope.launch {
            runCatching { repo.download(f) }.onSuccess { down[f.messageId] = it; said = "নেমেছে, Download > FileBox Restore ফোল্ডারে।" }
                .onFailure { down.remove(f.messageId); said = "নামানো গেল না। নেট আর ফোনের জায়গা দেখুন।" }
        }
    }
}

@Composable
fun ChatFilesScreen(onBack: () -> Unit, vm: ChatFilesViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PageHead(vm.title, "দেখা আর নামানো যায়", onBack)
                ChipRow(listOf("ডকুমেন্ট", "ভিডিও", "ছবি", "অডিও"), vm.kind, vm::pick)
                vm.said?.let { Note(it, if ("নেমেছে" in it) Tone.SAFE else Tone.WARN) { vm.said = null } }
            }
        }
        itemsIndexed(vm.files, key = { _, f -> f.messageId }) { n, f ->
            if (n >= vm.files.size - 10) LaunchedEffect(vm.files.size) { vm.next() }
            FbCard(pad = PaddingValues(12.dp), onClick = { vm.tap(f) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ExtMark(f.name)
                    Column(Modifier.weight(1f)) { T(f.name, 15, Semi, lines = 1); Muted(gb(f.size) + ", " + BanglaFormat.date(f.time)) }
                    val got = vm.down[f.messageId]
                    when {
                        got != null -> T("খুলুন", 14, Semi, c.green)
                        f.messageId in vm.down -> androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp), BrandRed, 3.dp)
                        else -> androidx.compose.material3.Icon(FbIcons.Down, "নামান", tint = c.textMuted, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
        if (vm.busy) item { BusyBar() }
        else if (vm.files.isEmpty()) item { Empty(FbIcons.Folder, "এই ধরনের ফাইল নেই") }
    }
}
