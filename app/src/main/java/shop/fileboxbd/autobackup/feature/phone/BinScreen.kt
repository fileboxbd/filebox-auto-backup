package shop.fileboxbd.autobackup.feature.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.Library
import shop.fileboxbd.autobackup.data.index.RemoteFile
import shop.fileboxbd.autobackup.data.toItem
import shop.fileboxbd.autobackup.feature.files.ExtMark
import shop.fileboxbd.autobackup.feature.home.gb
import shop.fileboxbd.autobackup.feature.home.nf
import shop.fileboxbd.autobackup.restore.Bin
import javax.inject.Inject

@HiltViewModel
class BinViewModel @Inject constructor(private val bin: Bin, val lib: Library) : ViewModel() {
    val items = bin.items.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    var busy by mutableStateOf(false); private set
    var said by mutableStateOf<String?>(null)
    var good by mutableStateOf(true); private set

    fun back(r: RemoteFile) = viewModelScope.launch { bin.takeOut(listOf(r)); good = true; said = "\"${r.name}\" আগের জায়গায় ফিরেছে।" }.let { }

    fun empty(l: List<RemoteFile>) = viewModelScope.launch {
        busy = true
        val n = runCatching { bin.empty(l) }.getOrDefault(0)
        good = n == l.size
        said = if (good) "বিন খালি হয়েছে।" else "${nf(l.size - n)}টা মোছা গেল না। নেট দেখে আবার চেষ্টা করুন।"
        busy = false
    }.let { }
}

@Composable
fun BinScreen(onBack: () -> Unit, vm: BinViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val items by vm.items.collectAsState()
    var ask by remember { mutableStateOf(false) }
    val l = remember(items) { items?.distinctBy { it.sha256 + it.path } }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PageHead("রিসাইকেল বিন", "মোছা ফাইল ৩০ দিন এখানে থাকে", onBack)
                    vm.said?.let { Note(it, if (vm.good) Tone.SAFE else Tone.WARN) { vm.said = null } }
                }
            }
            when {
                l == null -> item { BusyBar() }
                l.isEmpty() -> item { Empty(FbIcons.Trash, "বিনে কিছু নেই", "কিছু মুছলে ৩০ দিন পর্যন্ত এখান থেকে ফেরত আনা যাবে।") }
                else -> items(l, key = { it.id }) { r ->
                    FbCard(pad = PaddingValues(11.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val i = remember(r.id) { r.toItem() }
                            if (i.isPicture) ThumbBox(i.key, i.path, Modifier.size(46.dp)) { vm.lib.thumb(i) } else ExtMark(i.name, 46.dp)
                            Column(Modifier.weight(1f)) { T(r.name, 15, Semi, lines = 1); Muted(gb(r.size) + ", আর ${nf(Bin.daysLeft(r.trashedAt))} দিন আছে") }
                            Btn("ফেরত", Kind.SOFT, Modifier, icon = FbIcons.Undo, small = true) { vm.back(r) }
                        }
                    }
                }
            }
        }
        if (!l.isNullOrEmpty()) Column(Modifier.background(c.background).padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Muted("৩০ দিন পার হলে Telegram থেকেও একেবারে মুছে যাবে, তখন আর ফেরত আসবে না।")
            Btn(if (vm.busy) "খালি হচ্ছে" else "এখনই বিন খালি করুন", Kind.ROSE, icon = FbIcons.Trash, small = true, enabled = !vm.busy) { ask = true }
        }
    }
    if (ask && l != null) Ask("${nf(l.size)}টা ফাইল একেবারে মুছবেন?", "Telegram থেকেও চলে যাবে, আর ফেরত আনা যাবে না। ফোনে থাকা ফাইল যেমন আছে তেমনই থাকবে।", "একেবারে মুছুন", onNo = { ask = false }) { ask = false; vm.empty(items.orEmpty()) }
}
