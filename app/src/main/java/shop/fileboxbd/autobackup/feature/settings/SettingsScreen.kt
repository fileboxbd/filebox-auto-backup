package shop.fileboxbd.autobackup.feature.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import shop.fileboxbd.autobackup.core.crypto.LockState
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.Safe
import shop.fileboxbd.autobackup.core.ui.Body
import shop.fileboxbd.autobackup.core.ui.Choice
import shop.fileboxbd.autobackup.core.ui.FbCard
import shop.fileboxbd.autobackup.core.ui.FbScreen
import shop.fileboxbd.autobackup.core.ui.Muted
import shop.fileboxbd.autobackup.core.ui.Note
import shop.fileboxbd.autobackup.core.ui.OnResume
import shop.fileboxbd.autobackup.core.ui.PrimaryButton
import shop.fileboxbd.autobackup.core.ui.QuietButton
import shop.fileboxbd.autobackup.core.ui.Title
import shop.fileboxbd.autobackup.engine.BatteryGuide
import shop.fileboxbd.autobackup.engine.DataBudget

/** Screen 03, "ডেটা আর সময়", plus folders, second copy, app lock and log out. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onFolders: () -> Unit,
    onTelegramTest: () -> Unit,
    onFreeSpace: () -> Unit = {},
    vm: SettingsViewModel = hiltViewModel(),
) {
    val c = LocalFileBoxColors.current
    val ctx = LocalContext.current
    val used by vm.usedToday.collectAsState()
    val sdCount by vm.sdCount.collectAsState()
    val refresh = remember { mutableIntStateOf(0) }
    var askLogout by remember { mutableStateOf(false) }
    OnResume { vm.refresh(); refresh.intValue++ }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh.intValue++ }
    val battery = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh.intValue++ }
    val sdPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) vm.pickedSd(uri) }

    FbScreen("ডেটা আর সময়", onBack = onBack) {
        vm.message?.let { Note(it) { vm.message = null } }

        FbCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Title("মোবাইল ডেটাতেও ব্যাকআপ")
                    Muted(if (vm.mobileOn) "Wi-Fi না থাকলে মোবাইল ডেটায় উঠবে, নিচের দৈনিক সীমার মধ্যে।" else "শুধু Wi-Fi পেলে উঠবে।")
                }
                Switch(checked = vm.mobileOn, onCheckedChange = vm::changeMobile)
            }
        }

        if (vm.mobileOn) FbCard {
            Muted("মোবাইল ডেটায় দিনে সর্বোচ্চ")
            Text(
                limitLabel(vm.limitMb),
                style = MaterialTheme.typography.displaySmall, color = c.text, fontWeight = FontWeight.Bold,
            )
            Muted("আজ গেছে ${BanglaFormat.size(used?.meteredBytes ?: 0)}। সীমা বদলালে সঙ্গে সঙ্গে কার্যকর। সীমা শেষ হলে বাকিটা Wi-Fi-তে বা পরের দিন উঠবে।")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DataBudget.CHOICES.filter { it != 0 }.forEach { mb -> Choice(limitLabel(mb), vm.limitMb == mb) { vm.setLimit(mb) } }
            }
            if (vm.limitMb == DataBudget.UNLIMITED) Muted("সীমা নেই মানে বড় ভিডিওও মোবাইল ডেটায় উঠবে। আপনার ডেটা প্যাক দেখে নিন।")
        }

        FbCard {
            Title("MB কম থাকলে আগে যাবে")
            PriorityRow("১", "ডকুমেন্ট", "সবচেয়ে হালকা")
            PriorityRow("২", "নতুন ছবি", "সীমা শেষ হওয়া পর্যন্ত")
            PriorityRow("৩", "ভিডিও", "সবার শেষে, সীমায় জায়গা থাকলে")
        }

        FbCard {
            Title("Wi-Fi-তে বড় ব্যাকআপ")
            Body("রাত ২টা থেকে ৫টা")
            Muted("Android নিজে ঠিক সময়টা বাছে, তাই কয়েক মিনিট আগে-পরে হতে পারে।")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Body("শুধু চার্জে থাকলে")
                    Muted("ব্যাটারি ২০%-এর নিচে নামলে থামবে")
                }
                Switch(checked = vm.nightCharging, onCheckedChange = vm::changeNightCharging)
            }
        }

        FbCard {
            Title(if (vm.autoOn) "অটো ব্যাকআপ চালু" else "অটো ব্যাকআপ বন্ধ")
            Muted("নতুন ছবি এলে কয়েক মিনিটের মধ্যে, প্রতি ৬ ঘণ্টায় সব ফোল্ডার, আর রাতে বড় ফাইল।")
            if (!vm.autoOn) PrimaryButton("অটো ব্যাকআপ চালু করুন") {
                if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                vm.turnOnAuto()
            }
            QuietButton("কোন ফোল্ডার রাখা হবে") { onFolders() }
        }

        FbCard {
            refresh.intValue
            val exempt = BatteryGuide.ignoringOptimizations(ctx)
            Title("স্ক্রিন বন্ধ থাকলেও চলবে")
            if (exempt) {
                Text("ব্যাটারির ছাড় দেওয়া আছে।", color = Safe, style = MaterialTheme.typography.bodyLarge)
            } else {
                Muted("স্ক্রিন বন্ধ থাকলেও ব্যাকআপ চলতে দিতে ব্যাটারি অপ্টিমাইজেশন থেকে ছাড় লাগে।")
                PrimaryButton("ছাড় দিন") { LockState.expectReturn(); battery.launch(BatteryGuide.requestExemption(ctx)) }
            }
            val (brand, steps) = BatteryGuide.steps()
            Body("$brand ফোনে আরও যা করবেন:")
            steps.forEachIndexed { i, s -> Muted("${BanglaFormat.number((i + 1).toLong())}. $s") }
            TextButton(onClick = {
                LockState.expectReturn()
                val intent = BatteryGuide.autostartIntent()
                val ok = intent != null && runCatching { ctx.startActivity(intent) }.isSuccess
                if (!ok) ctx.startActivity(BatteryGuide.appInfo(ctx))
            }) { Text("সেটিংসের পাতা খুলুন", color = BrandRed) }
        }

        FbCard {
            Title("দ্বিতীয় কপি: SD কার্ড")
            if (vm.sdSet) {
                Muted("${BanglaFormat.count(sdCount.toLong())} ফাইলের কপি SD কার্ডে আছে, প্রতিটি লেখার পর মিলিয়ে দেখা।")
                QuietButton("SD কার্ডে কপি বন্ধ করুন") { vm.stopSd() }
            } else {
                Muted("SD কার্ডে একটা ফোল্ডার বাছলে প্রতিটি ফাইলের আরেকটা কপি সেখানে থাকবে। তখন পুরোনো ফাইল মুছে জায়গা খালি করা নিরাপদ।")
                PrimaryButton("SD কার্ডের ফোল্ডার বাছুন") { LockState.expectReturn(); sdPicker.launch(null) }
            }
        }

        FbCard {
            Title("ফোনের জায়গা খালি করা")
            Muted("৩০ দিনের পুরোনো যেসব ছবি-ভিডিওর কপি Telegram-এ নিশ্চিতভাবে আছে, চাইলে সেগুলো ফোন থেকে মুছে জায়গা খালি করতে পারেন। আপনি না চাইলে কিছুই মোছা হয় না।")
            QuietButton("কতটা খালি করা যায় দেখুন") { onFreeSpace() }
        }

        FbCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Title("অ্যাপ লক")
                    Muted(if (vm.pinSet) "অ্যাপ খুলতে আপনার ৬ সংখ্যার PIN বা আঙুলের ছাপ লাগবে।" else "আগে কাগজ পাতায় PIN ঠিক করুন।")
                }
                Switch(checked = vm.appLock, onCheckedChange = vm::changeAppLock)
            }
        }

        FbCard {
            Title("Telegram")
            QuietButton("একটা ফাইল তুলে মিলিয়ে দেখুন") { onTelegramTest() }
            QuietButton("লগআউট") { askLogout = true }
        }
    }

    if (askLogout) {
        AlertDialog(
            onDismissRequest = { askLogout = false },
            title = { Text("লগআউট করবেন?") },
            text = { Text("Telegram-এর ব্যাকআপ যেমন আছে তেমনই থাকবে। ফোনে থাকা ফাইলের তালিকাও মুছবেন কি?") },
            confirmButton = {
                TextButton(onClick = { askLogout = false; vm.logOut(clearList = false) }) { Text("শুধু লগআউট", color = BrandRed) }
            },
            dismissButton = {
                TextButton(onClick = { askLogout = false; vm.logOut(clearList = true) }) { Text("তালিকাও মুছুন", color = c.text) }
            },
        )
    }
}

private fun limitLabel(mb: Int): String = when {
    mb == DataBudget.UNLIMITED -> "সীমা নেই"
    mb >= 1000 -> BanglaFormat.number((mb / 1000).toLong()) + " GB"
    else -> BanglaFormat.number(mb.toLong()) + " MB"
}

@Composable
private fun PriorityRow(n: String, title: String, sub: String) {
    val c = LocalFileBoxColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(c.background), contentAlignment = Alignment.Center) {
            Text(n, style = MaterialTheme.typography.labelLarge, color = c.text)
        }
        Column {
            Body(title)
            Muted(sub)
        }
    }
}
