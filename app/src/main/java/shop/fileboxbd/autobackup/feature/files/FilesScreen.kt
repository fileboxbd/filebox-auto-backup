package shop.fileboxbd.autobackup.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.media.Source
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.Item
import shop.fileboxbd.autobackup.data.index.CloudFolder
import shop.fileboxbd.autobackup.data.index.MetaSync
import shop.fileboxbd.autobackup.data.index.VaultDao
import shop.fileboxbd.autobackup.feature.home.nf
import javax.inject.Inject

@HiltViewModel
class FilesViewModel @Inject constructor(val shelf: Shelf, vault: VaultDao, private val meta: MetaSync) : ViewModel() {
    val all = shelf.lib.all
    val remote = shelf.lib.remote
    val papers = vault.watch().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    var phones by mutableStateOf<Map<String, String>>(emptyMap()); private set

    init { viewModelScope.launch { phones = meta.phones() } }
}

private val chips = listOf("সব", "ডকুমেন্ট", "স্টার", "অডিও", "অন্যান্য", "WhatsApp")

fun keep(i: Item, f: Int): Boolean = when (f) {
    1 -> i.type == MediaType.DOC
    2 -> i.remote?.star == true
    3 -> i.type == MediaType.AUDIO
    4 -> i.type == MediaType.OTHER
    5 -> i.source == Source.WHATSAPP
    else -> true
}

@Composable
fun FilesScreen(filter: Int, go: (String) -> Unit, vm: FilesViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val shelf = vm.shelf
    var f by rememberSaveable { mutableIntStateOf(filter.coerceIn(0, chips.lastIndex)) }
    var q by rememberSaveable { mutableStateOf("") }
    val all by vm.all.collectAsState()
    val remote by vm.remote.collectAsState()
    val folders by shelf.folders.collectAsState()
    val papers by vm.papers.collectAsState()
    val home = f == 0 && q.isBlank()
    val shown by produceState<List<Item>?>(null, all, remote, f, q) {
        val a = all
        val r = remote
        value = if (a == null || r == null) null else withContext(Dispatchers.Default) {
            if (f == 0 && q.isBlank()) r.sortedByDescending { it.remote!!.seenAt }.take(40)
            else a.filter { keep(it, f) && (q.isBlank() || it.path.contains(q.trim(), ignoreCase = true)) }
        }
    }
    DisposableEffect(Unit) { onDispose { shelf.clear() } }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PageHead("ফাইল", remote?.let { "Telegram-এ মোট ${nf(it.size)}টা" } ?: "তালিকা আসছে") {
                        SquareButton(FbIcons.Up, "ফাইল তুলুন") { go("upload") }
                    }
                    SearchField(q, "নাম দিয়ে খুঁজুন") { q = it }
                    ChipRow(chips, f) { f = it }
                    if (home) {
                        val docs = remember(remote) { remote.orEmpty().count { it.type == MediaType.DOC } }
                        val per = remember(remote) { remote.orEmpty().groupingBy { it.remote!!.folderId }.eachCount() }
                        val tiles = buildList<@Composable (Modifier) -> Unit> {
                            add { m -> FolderTile("জরুরি কাগজ", if (papers.isEmpty()) "PIN দিয়ে তালা" else "${nf(papers.size)}টা, PIN দিয়ে তালা", 0, m, onClick = { go("vault") }) }
                            add { m -> FolderTile("ডকুমেন্ট", "${nf(docs)}টা", 1, m, onClick = { f = 1 }) }
                            folders.forEach { d -> add { m -> FolderTile(d.name, "${nf(per[d.id] ?: 0)}টা", d.color, m, onClick = { go("folder?id=${d.id}") }, onLong = { go("newfolder?id=${d.id}") }) } }
                            add { m -> NewTile(m) { go("newfolder") } }
                        }
                        tiles.chunked(2).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { it(Modifier.weight(1f)) }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                        SectionHead("সদ্য ওঠা", "গ্রুপের ফাইল") { go("linked") }
                    }
                }
            }
            val l = shown
            when {
                l == null -> item { Box(Modifier.padding(top = 14.dp)) { BusyBar() } }
                l.isEmpty() -> item {
                    if (q.isNotBlank()) Empty(FbIcons.Search, "এই নামে কিছু নেই", "নামের একটা অংশ লিখেও খোঁজা যায়।")
                    else if (f == 2) Empty(FbIcons.Star, "স্টার দেওয়া কিছু নেই", "যে ফাইল বারবার লাগে, তার পাশের তারায় চাপুন।")
                    else Empty(FbIcons.Folder, "এখনো কিছু ওঠেনি", "ব্যাকআপ শুরু হলে ফাইলগুলো এখানে দেখা যাবে।")
                }
                else -> fileRows(l, shelf) { i -> shelf.show(l, i); go(routeFor(i)) }
            }
        }
        ActionBar(shelf)
    }
}

@Composable
private fun NewTile(m: Modifier, onClick: () -> Unit) {
    val c = LocalFileBoxColors.current
    Box(m.height(104.dp).padding(top = 14.dp).clip(RoundedCornerShape(17.dp)).background(c.track).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(FbIcons.Plus, null, tint = c.text, modifier = Modifier.size(19.dp))
            T("নতুন ফোল্ডার", 15, Semi)
        }
    }
}

/** A long list drawn as one card: only the first and last rows have round corners. */
fun LazyListScope.fileRows(l: List<Item>, shelf: Shelf, open: (Item) -> Unit) {
    item { Spacer(Modifier.height(10.dp)) }
    itemsIndexed(l, key = { _, i -> i.key }) { n, i ->
        val top = if (n == 0) 22.dp else 0.dp
        val end = if (n == l.lastIndex) 22.dp else 0.dp
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(top, top, end, end)).background(LocalFileBoxColors.current.card).padding(horizontal = 16.dp, vertical = if (n == 0 || n == l.lastIndex) 3.dp else 0.dp)) {
            FileRow(i, shelf.lib, n == l.lastIndex, shelf.isChosen(i), shelf.choosing, onOpen = { open(i) }, onChoose = { shelf.flip(i) }) { shelf.star(listOf(i), i.remote?.star != true) }
        }
    }
}

// ---- inside a folder ----

@Composable
fun FolderScreen(id: String, go: (String) -> Unit, onBack: () -> Unit, vm: FilesViewModel = hiltViewModel()) {
    val shelf = vm.shelf
    val folders by shelf.folders.collectAsState()
    val remote by vm.remote.collectAsState()
    val folder = folders.firstOrNull { it.id == id }
    val inside = remember(remote, id) { remote?.filter { it.remote!!.folderId == id } }
    val devices = remember(inside) { inside.orEmpty().map { it.remote!!.deviceId }.distinct() }
    var dev by rememberSaveable { mutableIntStateOf(0) }
    val l = inside?.filter { dev == 0 || it.remote!!.deviceId == devices.getOrNull(dev - 1) }
    var ask by remember { mutableStateOf(false) }
    val open = { i: Item -> shelf.show(l.orEmpty(), i); go(routeFor(i)) }
    DisposableEffect(Unit) { onDispose { shelf.clear() } }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PageHead(folder?.name ?: "ফোল্ডার", "${nf(l?.size ?: 0)}টা ফাইল", onBack) {
                        if (!l.isNullOrEmpty()) SquareButton(FbIcons.Zip, "সব এক ZIP-এ নামান") { shelf.zip(l, folder?.name ?: "FileBox") }
                        SquareButton(FbIcons.Tune, "নাম আর রং বদলান") { go("newfolder?id=$id") }
                    }
                    if (devices.size > 1) ChipRow(listOf("সব ডিভাইস") + devices.map { vm.phones[it] ?: "অন্য ফোন" }, dev) { dev = it }
                }
            }
            when {
                l == null -> item { BusyBar() }
                l.isEmpty() -> item { Empty(FbIcons.Folder, "ফোল্ডারটা খালি", "গ্যালারি বা ফাইলে কিছু চেপে ধরে বাছুন, তারপর \"ফোল্ডারে\" চাপুন।") }
                else -> {
                    val (pics, rest) = l.partition { it.isPicture }
                    item { Spacer(Modifier.height(12.dp)) }
                    val rows = pics.chunked(3)
                    items(rows.size, key = { rows[it][0].key }) { n ->
                        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rows[n].forEach { i -> MediaTile(i, shelf.lib, Modifier.weight(1f), shelf.isChosen(i), shelf.choosing, 14.dp, { open(i) }, { shelf.flip(i) }) }
                            repeat(3 - rows[n].size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    if (rest.isNotEmpty()) fileRows(rest, shelf, open)
                }
            }
            if (folder != null) item { Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) { LinkText("ফোল্ডারটা মুছুন") { ask = true } } }
        }
        ActionBar(shelf)
    }
    if (ask && folder != null) Ask("ফোল্ডারটা মুছবেন?", "শুধু ফোল্ডার যাবে। ভেতরের ${nf(inside?.size ?: 0)}টা ফাইল Telegram-এ যেমন আছে তেমনই থাকবে।", "মুছুন", onNo = { ask = false }) { shelf.removeFolder(folder); ask = false; onBack() }
}

/** Makes a folder, or changes one when [id] is given. */
@Composable
fun NewFolderScreen(id: String?, onBack: () -> Unit, vm: FilesViewModel = hiltViewModel()) {
    val shelf = vm.shelf
    val c = LocalFileBoxColors.current
    val folders by shelf.folders.collectAsState()
    val old = folders.firstOrNull { it.id == id }
    var name by rememberSaveable(old?.id) { mutableStateOf(old?.name ?: "") }
    var color by rememberSaveable(old?.id) { mutableIntStateOf(old?.color ?: 2) }
    var pin by rememberSaveable(old?.id) { mutableStateOf(old?.pinned ?: false) }
    val taken = folders.any { it.id != id && it.name.equals(name.trim(), ignoreCase = true) }
    FbScreen(if (id == null) "নতুন ফোল্ডার" else "ফোল্ডার বদলান", onBack, "নাম আর রং দিন", bottom = {
        Btn(if (id == null) "ফোল্ডার বানান" else "সেভ করুন", enabled = name.isNotBlank() && !taken) {
            if (old == null) shelf.makeFolder(name, color, pin) else shelf.changeFolder(old.copy(name = name.trim(), color = color, pinned = pin))
            onBack()
        }
    }) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { FolderTile(name.ifBlank { "ফোল্ডারের নাম" }, if (old == null) "০টা ফাইল" else "", color, Modifier.width(210.dp), 130.dp) }
        Field("ফোল্ডারের নাম", name, "যেমন ঈদের ছবি") { name = it.take(30) }
        if (taken) Note("এই নামে একটা ফোল্ডার আগেই আছে।")
        FbCard(gap = 12) {
            Title("রং")
            FOLDER_COLORS.indices.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { i ->
                        Box(Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(15.dp)).background(FOLDER_COLORS[i].second).clickable { color = i }, contentAlignment = Alignment.Center) {
                            if (i == color) Icon(FbIcons.Tick, "বাছা", tint = FOLDER_COLORS[i].third, modifier = Modifier.size(21.dp))
                        }
                    }
                }
            }
        }
        RowsCard { ToggleRow(FbIcons.Star, Tint.AMBER, "উপরে রাখুন", "ফাইলের পাতায় সবার আগে দেখাবে", pin, last = true) { pin = it } }
    }
}
