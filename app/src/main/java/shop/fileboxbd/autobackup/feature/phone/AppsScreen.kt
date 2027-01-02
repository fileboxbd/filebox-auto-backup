package shop.fileboxbd.autobackup.feature.phone

import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.apps.AppBackup
import shop.fileboxbd.autobackup.apps.PhoneApp
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.feature.home.gb
import shop.fileboxbd.autobackup.feature.home.nf
import javax.inject.Inject

@HiltViewModel
class AppsViewModel @Inject constructor(private val repo: AppBackup) : ViewModel() {
    var apps by mutableStateOf<List<PhoneApp>?>(null); private set
    var saved by mutableStateOf<Set<String>>(emptySet()); private set
    val chosen = mutableStateMapOf<String, Unit>()
    var now by mutableStateOf<String?>(null); private set
    var part by mutableFloatStateOf(0f); private set
    var said by mutableStateOf<String?>(null)
    var good by mutableStateOf(true); private set

    init { viewModelScope.launch { saved = repo.saved(); apps = repo.apps() } }

    fun isSaved(a: PhoneApp) = repo.pathOf(a) in saved
    fun icon(a: PhoneApp) = repo.icon(a.pkg)
    fun flip(a: PhoneApp) { if (a.pkg in chosen) chosen.remove(a.pkg) else chosen[a.pkg] = Unit }

    fun send() {
        val l = apps.orEmpty().filter { it.pkg in chosen }
        if (l.isEmpty() || now != null) return
        viewModelScope.launch {
            var ok = 0
            for (a in l) {
                now = a.label
                part = 0f
                try {
                    repo.upload(a) { part = it }
                    ok++
                    chosen.remove(a.pkg)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Stays ticked, so it can be tried again.
                }
            }
            now = null
            saved = repo.saved()
            good = ok == l.size
            said = if (good) "${nf(ok)}টা অ্যাপ উঠেছে। ফাইল পাতার \"অন্যান্য\" থেকে আবার ইনস্টল করা যাবে।" else "${nf(l.size - ok)}টা অ্যাপ তোলা গেল না। নেট আর ফোনের জায়গা দেখে আবার চেষ্টা করুন।"
        }
    }
}

@Composable
fun AppsScreen(onBack: () -> Unit, vm: AppsViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val l = vm.apps
    val chosen = l.orEmpty().filter { it.pkg in vm.chosen }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PageHead("অ্যাপ ব্যাকআপ", "ইনস্টল করা অ্যাপ Telegram-এ রাখুন", onBack)
                    SmallLine(FbIcons.Info, "এখানে শুধু অ্যাপটা থাকে। অ্যাপের ভেতরের লগইন বা ডেটা Android নিতে দেয় না।")
                    vm.said?.let { Note(it, if (vm.good) Tone.SAFE else Tone.WARN) { vm.said = null } }
                }
            }
            if (l == null) item { BusyBar() }
            else if (l.isEmpty()) item { Empty(FbIcons.Apps, "আলাদা কোনো অ্যাপ নেই") }
            else items(l, key = { it.pkg }) { a ->
                FbCard(pad = PaddingValues(11.dp), onClick = { if (vm.now == null) vm.flip(a) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val icon by produceState<ImageBitmap?>(null, a.pkg) { value = withContext(Dispatchers.IO) { runCatching { vm.icon(a)?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull() } }
                        Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(c.soft)) { icon?.let { Image(it, null, Modifier.fillMaxSize()) } }
                        Column(Modifier.weight(1f)) {
                            T(a.label, 15, Semi, lines = 1)
                            T((if (a.version.isEmpty()) "" else "ভার্সন " + BanglaFormat.digits(a.version.take(14)) + ", ") + gb(a.size) + if (vm.isSaved(a)) ", উঠেছে" else "", 13, color = if (vm.isSaved(a)) c.green else c.textMuted, lines = 1)
                        }
                        TickBox(a.pkg in vm.chosen)
                    }
                }
            }
        }
        Column(Modifier.background(c.background).padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            vm.now?.let { Body("$it উঠছে ${BanglaFormat.percent((vm.part * 100).toInt())}"); Bar(vm.part) }
            Btn(if (chosen.isEmpty()) "অ্যাপ বাছুন" else "${nf(chosen.size)}টা তুলুন, ${gb(chosen.sumOf { it.size })}", icon = FbIcons.Up, enabled = chosen.isNotEmpty() && vm.now == null) { vm.send() }
        }
    }
}
