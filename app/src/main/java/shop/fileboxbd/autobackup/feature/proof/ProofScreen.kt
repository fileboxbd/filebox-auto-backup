package shop.fileboxbd.autobackup.feature.proof

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.Safe
import shop.fileboxbd.autobackup.core.theme.Warning
import shop.fileboxbd.autobackup.core.ui.Body
import shop.fileboxbd.autobackup.core.ui.FbCard
import shop.fileboxbd.autobackup.core.ui.FbScreen
import shop.fileboxbd.autobackup.core.ui.Muted
import shop.fileboxbd.autobackup.core.ui.Note
import shop.fileboxbd.autobackup.core.ui.Pill
import shop.fileboxbd.autobackup.core.ui.PrimaryButton
import shop.fileboxbd.autobackup.core.ui.QuietButton
import shop.fileboxbd.autobackup.core.ui.Title
import shop.fileboxbd.autobackup.core.ui.Tone
import shop.fileboxbd.autobackup.data.db.FileDao
import shop.fileboxbd.autobackup.data.db.RemoteDao
import shop.fileboxbd.autobackup.data.db.Totals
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

/** Screen 02: the restore test and where the copies are. The boxes turn green one by one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProofScreen(onBack: () -> Unit, onSettings: () -> Unit, vm: ProofViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val cells by vm.cells.collectAsState()
    val running by vm.running.collectAsState()
    val safe by vm.safe.collectAsState()
    val tg by vm.onTelegram.collectAsState()
    val sd by vm.onSd.collectAsState()
    FbScreen("প্রমাণ", onBack = onBack) {
        val l = vm.last
        Text(
            when {
                running -> "মিলিয়ে দেখা হচ্ছে…"
                l == null -> "এখনো মিলিয়ে দেখা হয়নি"
                l.bad == 0 && l.ok > 0 -> "${BanglaFormat.count(l.ok.toLong())} ফাইল নামিয়ে হুবহু মিলেছে"
                l.bad > 0 -> "${BanglaFormat.count(l.bad.toLong())} ফাইল মেলেনি, আবার উঠছে"
                else -> "মিলিয়ে দেখার মতো ফাইল পাওয়া যায়নি"
            },
            style = MaterialTheme.typography.headlineSmall, color = c.text,
        )
        if (l != null && !running) Muted("শেষবার ${BanglaFormat.dateTime(l.at)}। সপ্তাহে একবার Wi-Fi-তে নিজে চলে।")
        if (cells.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cells.forEach { cell ->
                    val (bg, label) = when (cell.state) {
                        CellState.OK -> Safe to "মিলেছে"
                        CellState.BAD -> BrandRed to "মেলেনি"
                        CellState.CHECKING -> Warning to "দেখা হচ্ছে"
                        CellState.SKIPPED -> c.textMuted.copy(alpha = 0.4f) to "দেখা যায়নি"
                        CellState.WAITING -> c.card to "অপেক্ষায়"
                    }
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(bg)
                            .semantics { contentDescription = "${cell.name}: $label" },
                    )
                }
            }
        }
        if (vm.failed) Note("মিলিয়ে দেখা শেষ করা গেল না। নেট দেখে আবার চেষ্টা করুন।")
        PrimaryButton(if (running) "চলছে…" else "এখনই ২০টি ফাইল মিলিয়ে দেখুন", enabled = !running) { vm.runNow() }
        Muted("প্রতিটি ফাইল Telegram থেকে নামিয়ে SHA-256 মেলানো হয়, তারপর নামানো কপি মুছে ফেলা হয়। Wi-Fi-তে করা ভালো।")

        Title("কপি কোথায় কোথায়")
        CopyRow("আপনার Telegram", "${BanglaFormat.count(tg.toLong())} ফাইল", true)
        CopyRow("SD কার্ড", if (vm.sdSet) "${BanglaFormat.count(sd.toLong())} ফাইল" else "চালু নেই", vm.sdSet)
        if (!vm.sdSet) {
            FbCard {
                Body("এক জায়গায় কপি আছে")
                Muted("SD কার্ডে দ্বিতীয় কপি রাখলে Telegram-এ কিছু হলেও ফাইল থাকবে।")
                QuietButton("SD কার্ডে কপি চালু করুন") { onSettings() }
            }
        }
        Muted("মোট নিরাপদ: ${BanglaFormat.count(safe.files.toLong())} ফাইল, ${BanglaFormat.size(safe.bytes)}")
    }
}

@Composable
private fun CopyRow(where: String, what: String, on: Boolean) {
    val c = LocalFileBoxColors.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Body(where)
            Muted(what)
        }
        Pill(if (on) "চালু" else "বন্ধ", if (on) Tone.SAFE else Tone.NEUTRAL)
    }
}
