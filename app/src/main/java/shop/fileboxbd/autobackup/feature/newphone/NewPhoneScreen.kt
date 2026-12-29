package shop.fileboxbd.autobackup.feature.newphone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.Warning
import shop.fileboxbd.autobackup.core.theme.WarningLight
import shop.fileboxbd.autobackup.core.ui.Body
import shop.fileboxbd.autobackup.core.ui.FbCard
import shop.fileboxbd.autobackup.core.ui.FbScreen
import shop.fileboxbd.autobackup.core.ui.Muted
import shop.fileboxbd.autobackup.core.ui.Pill
import shop.fileboxbd.autobackup.core.ui.PrimaryButton
import shop.fileboxbd.autobackup.core.ui.QuietButton
import shop.fileboxbd.autobackup.core.ui.Title
import shop.fileboxbd.autobackup.core.ui.Tone
import shop.fileboxbd.autobackup.data.index.RemoteFileDao
import shop.fileboxbd.autobackup.engine.Scheduler
import shop.fileboxbd.autobackup.restore.RestoreAll
import shop.fileboxbd.autobackup.whatsapp.WaRepo
import javax.inject.Inject

@HiltViewModel
class NewPhoneViewModel @Inject constructor(
    private val dao: RemoteFileDao,
    private val wa: WaRepo,
    private val restore: RestoreAll,
    private val scheduler: Scheduler,
) : ViewModel() {
    var chats by mutableStateOf(0); private set
    var papers by mutableStateOf(0); private set
    var firstFiles by mutableStateOf(0); private set
    var firstBytes by mutableStateOf(0L); private set
    var restFiles by mutableStateOf(0); private set
    var restBytes by mutableStateOf(0L); private set
    var started by mutableStateOf(false); private set
    var loading by mutableStateOf(true); private set
    val status = restore.status

    init {
        viewModelScope.launch {
            runCatching { wa.syncFromTelegram { _, _ -> } }
            chats = wa.snapshots().size
            papers = dao.ofKind("vault").size
            val first = restore.pending(true)
            val all = restore.pending(false)
            firstFiles = first.size
            firstBytes = first.sumOf { it.size }
            restFiles = all.size - first.size
            restBytes = all.sumOf { it.size } - firstBytes
            loading = false
        }
    }

    fun startFiles() {
        scheduler.restoreAll(true)
        started = true
    }
}

/** Screen 12. The WhatsApp chat comes first, before WhatsApp is opened. */
@Composable
fun NewPhoneScreen(onWhatsApp: () -> Unit, onPapers: () -> Unit, onNext: () -> Unit, vm: NewPhoneViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val status by vm.status.collectAsState()
    FbScreen("নতুন ফোনে আনা") {
        Text("আগের ব্যাকআপ পাওয়া গেছে", style = MaterialTheme.typography.headlineMedium, color = c.text)
        Muted("এই ক্রমে আনলে কিছু হারাবে না।")
        if (vm.loading) {
            Muted("Telegram-এ কী কী আছে দেখা হচ্ছে…")
            return@FbScreen
        }
        if (vm.chats > 0) {
            FbCard(background = WarningLight) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("আগে এটা", Tone.WARN) }
                Text("১. WhatsApp চ্যাট", style = MaterialTheme.typography.titleMedium, color = Warning)
                Text("WhatsApp খোলার বা নম্বর যাচাইয়ের আগে চ্যাট ফেরত আনুন। ${BanglaFormat.count(vm.chats.toLong())} দিনের কপি আছে।", color = Warning)
                PrimaryButton("চ্যাট ফেরত আনুন") { onWhatsApp() }
            }
        }
        FbCard {
            Title((if (vm.chats > 0) "২. " else "১. ") + "জরুরি কাগজ ও গত ৩০ দিনের ছবি")
            Muted("${BanglaFormat.count(vm.firstFiles.toLong())} ফাইল, ${BanglaFormat.size(vm.firstBytes)}" + if (vm.papers > 0) " · ${BanglaFormat.count(vm.papers.toLong())} কাগজ" else "")
            if (vm.papers > 0) QuietButton("কাগজ খুলতে রিকভারি কি দিন") { onPapers() }
        }
        FbCard {
            Title((if (vm.chats > 0) "৩. " else "২. ") + "বাকি সব, Wi-Fi-তে")
            Muted("${BanglaFormat.count(vm.restFiles.toLong())} ফাইল, ${BanglaFormat.size(vm.restBytes)}। ফোনে আগে থেকে থাকা কোনো ফাইলের ওপর লেখা হবে না।")
        }
        if (vm.started) {
            Body(status ?: "ফাইল আনা শুরু হয়েছে। বাকিটা Wi-Fi-তে নিজে চলবে।")
            PrimaryButton("পরের ধাপ") { onNext() }
        } else {
            PrimaryButton("ফাইল আনা শুরু করুন", enabled = vm.firstFiles + vm.restFiles > 0) { vm.startFiles() }
            QuietButton("এখন না, পরের ধাপ") { onNext() }
        }
    }
}
