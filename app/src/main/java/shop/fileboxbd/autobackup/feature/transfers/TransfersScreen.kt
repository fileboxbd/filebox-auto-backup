package shop.fileboxbd.autobackup.feature.transfers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.core.media.Thumbs
import shop.fileboxbd.autobackup.core.media.labelOf
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.Coverage
import shop.fileboxbd.autobackup.data.Stats
import shop.fileboxbd.autobackup.data.db.*
import shop.fileboxbd.autobackup.engine.DataBudget
import shop.fileboxbd.autobackup.engine.Progress
import shop.fileboxbd.autobackup.engine.Scheduler
import shop.fileboxbd.autobackup.feature.home.eta
import shop.fileboxbd.autobackup.feature.home.gb
import shop.fileboxbd.autobackup.feature.home.nf
import shop.fileboxbd.autobackup.feature.home.setPaused
import java.io.File
import javax.inject.Inject

@HiltViewModel
class TransfersViewModel @Inject constructor(
    private val files: FileDao,
    private val scheduler: Scheduler,
    private val kv: KeyValueStore,
    private val stats: Stats,
    usage: UsageDao,
) : ViewModel() {
    val cover = stats.bySource
    val waiting = files.watchWaiting(60).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val problems = files.watchProblems().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val today = usage.watch(DataBudget.today()).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val current = Progress.current
    val speed = Progress.speed
    val paused = Progress.paused
    var why by mutableStateOf<String?>(null); private set

    suspend fun watch() { while (true) { why = stats.why(); stats.refresh(false); delay(8_000) } }

    fun pauseOrResume() = viewModelScope.launch {
        val p = !Progress.paused.value
        setPaused(kv, p)
        if (!p) scheduler.runNow()
        why = stats.why()
    }.let { }

    fun retry() = viewModelScope.launch { files.retryProblems(); setPaused(kv, false); scheduler.runNow() }.let { }

    fun skip(f: PhoneFile) = viewModelScope.launch {
        Progress.drop = f.file.path
        files.skip(f.id)
    }.let { }
}

/** A stuck file's reason in plain words. */
fun reasonOf(f: LocalFile): String {
    val e = f.lastError?.lowercase() ?: ""
    return when {
        e == "flood" -> "Telegram একটু থামতে বলেছে"
        e == "proof" -> "মিলিয়ে দেখার সময় মেলেনি, আবার উঠবে"
        "size check" in e -> "ওঠার পর মাপ মেলেনি"
        "changed" in e -> "ওঠার সময় ফাইলটা বদলাচ্ছিল"
        "eacces" in e || "permission" in e || "busy" in e -> "অন্য অ্যাপে খোলা ছিল"
        "network" in e || "timeout" in e || "connection" in e || "socket" in e || "unreachable" in e -> "নেট কেটে গিয়েছিল"
        "space" in e || "enospc" in e -> "ফোনে জায়গা কম ছিল"
        else -> "উঠতে পারেনি, আবার চেষ্টা হবে"
    }
}

@Composable
fun TransfersScreen(onBack: () -> Unit, vm: TransfersViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    LaunchedEffect(Unit) { vm.watch() }
    val cover by vm.cover.collectAsState()
    val waiting by vm.waiting.collectAsState()
    val problems by vm.problems.collectAsState()
    val today by vm.today.collectAsState()
    val cur by vm.current.collectAsState()
    val speed by vm.speed.collectAsState()
    val paused by vm.paused.collectAsState()
    val all = cover.values.fold(Coverage()) { a, b -> a + b }
    val t = cur
    val sub = when {
        paused -> "থামানো আছে"
        t != null && speed > 0 -> "গতি ${gb(speed)}/সে, ${eta(all.bytesLeft, speed)}"
        t != null -> "উঠছে"
        all.left == 0 -> "সব উঠে গেছে"
        else -> "অপেক্ষায় আছে"
    }
    FbScreen("ট্রান্সফার", onBack, sub, action = {
        if (all.left > 0) SquareButton(if (paused) FbIcons.Play else FbIcons.PauseSolid, if (paused) "আবার চালান" else "থামান", BrandRed, Color.White) { vm.pauseOrResume() }
    }) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat(nf(today?.files ?: 0), "আজ উঠেছে", c.green, Modifier.weight(1f))
            Stat(nf(all.left), "লাইনে আছে", c.text, Modifier.weight(1f))
            Stat(nf(problems.size), "আবার চেষ্টা হবে", if (problems.isEmpty()) c.text else c.amber, Modifier.weight(1f))
        }
        if (t != null) FbCard(pad = PaddingValues(13.dp), gap = 10) {
            Title("এখন উঠছে")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ThumbBox("l:" + t.path, t.name, Modifier.size(50.dp)) { if (t.path.isEmpty()) null else Thumbs.local(File(t.path)) }
                Column(Modifier.weight(1f)) { T(t.name, 15, Semi, lines = 1); Muted(gb(t.size) + ", " + labelOf(t.kind, t.name)) }
                T(BanglaFormat.percent((t.fraction * 100).toInt()), 16, Bold)
            }
            Bar(t.fraction)
        } else if (all.left > 0) Note(vm.why ?: "একটু পরেই উঠতে শুরু করবে। অ্যাপ বন্ধ করলেও চলবে।", if (vm.why == null) Tone.SAFE else Tone.WARN)
        else FbCard { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Badge(FbIcons.CheckCircle, Tint.GREEN); Column { Title("কিছু বাকি নেই"); Muted("নতুন ছবি বা ফাইল এলে নিজেই উঠবে।") } } }
        if (problems.isNotEmpty()) {
            FbCard(gap = 10) {
                Title("${BanglaFormat.count(problems.size.toLong())} ফাইল আটকে গেছে")
                problems.take(5).forEach { f -> Column { T(f.relPath.substringAfterLast('/'), 15, Semi, lines = 1); T(reasonOf(f), 13, color = c.amber) } }
                Btn("এগুলো আবার পাঠান", small = true, icon = FbIcons.Sync) { vm.retry() }
            }
        }
        val next = waiting.filter { it.file.path != t?.path }
        if (next.isNotEmpty()) {
            SectionHead("এরপর উঠবে")
            RowsCard {
                val l = next.take(25)
                l.forEachIndexed { i, f ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ThumbBox("t:${f.id}", f.relPath, Modifier.size(44.dp)) { f.file.takeIf { it.isFile }?.let { Thumbs.local(it) } }
                        Column(Modifier.weight(1f)) { T(f.file.name, 15, Semi, lines = 1); Muted(gb(f.size) + ", " + (f.file.parentFile?.name ?: "")) }
                        SquareButton(FbIcons.Close, "এটা তুলবেন না", Color.Transparent, c.textMuted) { vm.skip(f) }
                    }
                    if (i < l.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                }
            }
        }
    }
}

@Composable
private fun Stat(n: String, label: String, color: Color, m: Modifier) = FbCard(m, pad = PaddingValues(horizontal = 6.dp, vertical = 12.dp), gap = 0) {
    T(n, 23, Bold, color, Modifier.fillMaxWidth(), TextAlign.Center)
    T(label, 13, color = LocalFileBoxColors.current.textMuted, modifier = Modifier.fillMaxWidth(), align = TextAlign.Center, height = 1.3)
}
