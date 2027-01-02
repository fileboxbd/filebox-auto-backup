package shop.fileboxbd.autobackup.feature.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import shop.fileboxbd.autobackup.core.AppPrefs
import shop.fileboxbd.autobackup.core.crypto.LockState
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.Tint
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.engine.BatteryGuide
import shop.fileboxbd.autobackup.engine.DataBudget
import shop.fileboxbd.autobackup.feature.home.gb
import shop.fileboxbd.autobackup.feature.home.nf

@Composable
fun SettingsScreen(onBack: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val ctx = LocalContext.current
    val used by vm.usedToday.collectAsState()
    val sd by vm.sdCount.collectAsState()
    var battery by remember { mutableStateOf(true) }
    var newPin by remember { mutableStateOf(false) }
    OnResume { vm.refresh(); battery = BatteryGuide.ignoringOptimizations(ctx) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { battery = BatteryGuide.ignoringOptimizations(ctx) }
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) vm.pickedSd(uri) }
    if (newPin) { NewPin(vm) { newPin = false }; return }
    FbScreen("সেটিংস", onBack, "নিজের মতো করে নিন") {
        vm.message?.let { Note(it) { vm.message = null } }
        FbCard(gap = 10) { Title("থিম"); Segments(listOf("আলো", "অন্ধকার", "ফোনের মতো"), AppPrefs.theme) { vm.changeTheme(it) } }
        RowsCard { ToggleRow(FbIcons.Globe, Tint.BLUE, "বাংলা সংখ্যা", "১২৩ দেখাবে, 123 নয়", AppPrefs.banglaDigits, last = true) { vm.changeDigits(it) } }
        FbCard(gap = 10) {
            ToggleRow(FbIcons.Signal, Tint.RED, "মোবাইল ডেটাতেও উঠুক", if (vm.mobileOn) "ছোট ফাইল আগে যাবে" else "শুধু Wi-Fi পেলে উঠবে", vm.mobileOn, last = true, onChange = vm::changeMobile)
            if (vm.mobileOn) {
                Body("দিনে সর্বোচ্চ")
                val l = listOf(50, 100, 500, 1000, DataBudget.UNLIMITED)
                ChipWrap(l.map(::label), l.indexOf(vm.limitMb)) { vm.setLimit(l[it]) }
                Muted("আজ গেছে ${gb(used?.meteredBytes ?: 0)}। সীমা শেষ হলে বাকিটা Wi-Fi পেলে বা পরের দিন উঠবে।")
            }
        }
        RowsCard {
            ToggleRow(FbIcons.Battery, Tint.GREEN, "রাতের বড় ব্যাকআপ শুধু চার্জে", "রাত ২টার পর চলে", vm.nightCharging, onChange = vm::changeNightCharging)
            ToggleRow(FbIcons.Bell, Tint.AMBER, "আটকে গেলে জানাও", "ব্যাকআপ ২ দিন না হলে খবর দেবে", vm.alerts, onChange = vm::changeAlerts)
            ToggleRow(FbIcons.Finger, Tint.GREY, "অ্যাপ লক", "খুলতে PIN বা আঙুলের ছাপ লাগবে", vm.appLock, last = true) { if (it && !vm.pinSet) newPin = true else vm.changeAppLock(it) }
        }
        FbCard(gap = 10) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Badge(FbIcons.Bolt, if (battery) Tint.GREEN else Tint.AMBER)
                Column(Modifier.weight(1f)) { T("স্ক্রিন বন্ধেও ব্যাকআপ চলা", 15, Semi); Muted(if (battery) "অনুমতি দেওয়া আছে" else "অনুমতি দিতে হবে, না হলে মাঝপথে থামবে") }
            }
            if (!battery) Btn("অনুমতি দিন", small = true) { LockState.expectReturn(); ask.launch(BatteryGuide.requestExemption(ctx)) }
            val (brand, steps) = BatteryGuide.steps()
            Muted("$brand ফোনে আরও যা করলে ভালো:")
            steps.forEachIndexed { i, s -> Muted("${nf(i + 1)}. $s") }
            QuietButton("ফোনের সেটিংস খুলুন") {
                LockState.expectReturn()
                val i: Intent? = BatteryGuide.autostartIntent()
                if (i == null || runCatching { ctx.startActivity(i) }.isFailure) ctx.startActivity(BatteryGuide.appInfo(ctx))
            }
        }
        FbCard(gap = 10) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Badge(FbIcons.Sd, Tint.VIOLET)
                Column(Modifier.weight(1f)) { T("SD কার্ডে আরেকটা কপি", 15, Semi); Muted(if (vm.sdSet) "${nf(sd)}টা ফাইল আছে" else "চাইলে দুই জায়গায় কপি থাকবে") }
                Toggle(vm.sdSet, "SD কার্ডে কপি") { if (it) { LockState.expectReturn(); tree.launch(null) } else vm.stopSd() }
            }
        }
    }
}

private fun label(mb: Int) = when {
    mb == DataBudget.UNLIMITED -> "সীমা নেই"
    mb >= 1000 -> BanglaFormat.number(mb / 1000L) + " GB"
    else -> BanglaFormat.number(mb.toLong()) + " MB"
}

/** Twice the same six digits, then the app lock is on. */
@Composable
private fun NewPin(vm: SettingsViewModel, onDone: () -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var wrong by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler { onDone() }
    FbScreen("অ্যাপ লক", onDone, "৬ সংখ্যার PIN") {
        PinPad(if (first == null) "নতুন PIN দিন" else "আবার একই PIN দিন", "জরুরি কাগজেও এই PIN লাগবে।", if (wrong) "দুবার একই PIN দিন।" else null, {
            val f = first
            when {
                f == null -> { first = it; wrong = false }
                f == it -> { vm.setPin(it); onDone() }
                else -> { first = null; wrong = true }
            }
        })
    }
}
