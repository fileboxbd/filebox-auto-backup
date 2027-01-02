package shop.fileboxbd.autobackup.feature.proof

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.RemoteDao
import shop.fileboxbd.autobackup.data.db.Totals
import shop.fileboxbd.autobackup.feature.home.gb
import shop.fileboxbd.autobackup.feature.home.nf
import shop.fileboxbd.autobackup.restore.CellState
import shop.fileboxbd.autobackup.restore.ProofRunner
import shop.fileboxbd.autobackup.restore.ProofSummary
import shop.fileboxbd.autobackup.restore.SecondCopy
import javax.inject.Inject

@HiltViewModel
class ProofViewModel @Inject constructor(
    private val proof: ProofRunner,
    private val second: SecondCopy,
    files: FileDao,
    remote: RemoteDao,
) : ViewModel() {
    val cells = proof.cells
    val running = proof.running
    val safe = files.watchSafe().stateIn(viewModelScope, SharingStarted.Eagerly, Totals(0, 0))
    val onTelegram = remote.watchCount("tg_main").stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val onSd = remote.watchCount("sd").stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    var last by mutableStateOf<ProofSummary?>(null); private set
    var sdSet by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set

    init {
        viewModelScope.launch {
            last = proof.last()
            sdSet = second.tree() != null
        }
    }

    fun runNow() {
        viewModelScope.launch {
            failed = false
            last = runCatching { proof.run(20) }.onFailure { failed = true }.getOrNull() ?: last
        }
    }
}

/** Random files are fetched from Telegram and compared with what was sent. The boxes turn green one by one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProofScreen(onBack: () -> Unit, vm: ProofViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val cells by vm.cells.collectAsState()
    val running by vm.running.collectAsState()
    val safe by vm.safe.collectAsState()
    val tg by vm.onTelegram.collectAsState()
    val sd by vm.onSd.collectAsState()
    FbScreen("ব্যাকআপ মিলিয়ে দেখুন", onBack, "কপি ঠিকঠাক আছে কি না") {
        val l = vm.last
        FbCard(gap = 10) {
            T(
                when {
                    running -> "মিলিয়ে দেখা হচ্ছে"
                    l == null -> "এখনো মিলিয়ে দেখা হয়নি"
                    l.bad > 0 -> "${nf(l.bad)}টা ফাইল মেলেনি, আবার উঠছে"
                    l.ok > 0 -> "${nf(l.ok)}টা ফাইল হুবহু মিলেছে"
                    else -> "মিলিয়ে দেখার মতো ফাইল পাওয়া যায়নি"
                }, 20, Bold,
            )
            if (l != null && !running) Muted("শেষবার ${BanglaFormat.dateTime(l.at)}। সপ্তাহে একবার Wi-Fi-তে নিজেও চলে।")
            if (cells.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                cells.forEach { cell ->
                    val (bg, label) = when (cell.state) {
                        CellState.OK -> Safe to "মিলেছে"
                        CellState.BAD -> BrandRed to "মেলেনি"
                        CellState.CHECKING -> Amber to "দেখা হচ্ছে"
                        CellState.SKIPPED -> c.textMuted to "দেখা যায়নি"
                        CellState.WAITING -> c.track to "অপেক্ষায়"
                    }
                    Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(bg).semantics { contentDescription = "${cell.name}: $label" })
                }
            }
            Btn(if (running) "চলছে" else "এখনই ২০টা ফাইল মিলিয়ে দেখুন", enabled = !running) { vm.runNow() }
        }
        if (vm.failed) Note("মিলিয়ে দেখা শেষ করা গেল না। নেট দেখে আবার চেষ্টা করুন।")
        Muted("প্রতিটা ফাইল Telegram থেকে নামিয়ে আসলটার সঙ্গে মেলানো হয়, তারপর নামানো কপি মুছে ফেলা হয়। Wi-Fi-তে করা ভালো।")
        SectionHead("কপি কোথায় আছে")
        RowsCard {
            RowItem(FbIcons.Plane, Tint.BLUE, "আপনার Telegram", "${nf(tg)}টা ফাইল, ${gb(safe.bytes)}")
            RowItem(FbIcons.Sd, if (vm.sdSet) Tint.GREEN else Tint.GREY, "SD কার্ড", if (vm.sdSet) "${nf(sd)}টা ফাইল" else "চালু নেই, সেটিংস থেকে চালু করা যায়", last = true)
        }
    }
}
