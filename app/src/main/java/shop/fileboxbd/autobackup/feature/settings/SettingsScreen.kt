package shop.fileboxbd.autobackup.feature.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.Safe
import shop.fileboxbd.autobackup.engine.BatteryGuide
import shop.fileboxbd.autobackup.engine.DataBudget
import shop.fileboxbd.autobackup.feature.whatsapp.Box2
import shop.fileboxbd.autobackup.feature.whatsapp.RedButton
import java.io.File

private fun kindName(kind: String, path: String) = when (kind) {
    "camera" -> "ক্যামেরা"
    "wa_chat" -> "WhatsApp চ্যাট"
    "wa_media" -> "WhatsApp মিডিয়া"
    "screenshot" -> "স্ক্রিনশট (" + File(path).parentFile?.name + ")"
    "document" -> "ডকুমেন্ট"
    "download" -> "ডাউনলোড"
    else -> File(path).name
}

@Composable
fun SettingsScreen(vm: SettingsViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val ctx = LocalContext.current
    val folders by vm.folderList.collectAsState()
    val used by vm.usedToday.collectAsState()
    val refresh = remember { mutableIntStateOf(0) }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh.intValue++ }
    val battery = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh.intValue++ }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("ডেটা, সময় আর ফোল্ডার", style = MaterialTheme.typography.headlineMedium, color = c.text)

        Box2 {
            Text(if (vm.autoOn) "অটো ব্যাকআপ চালু" else "অটো ব্যাকআপ বন্ধ", style = MaterialTheme.typography.titleMedium, color = if (vm.autoOn) Safe else c.text)
            Text(
                "নতুন ছবি এলে কয়েক মিনিটের মধ্যে, প্রতি ৬ ঘণ্টায় সব ফোল্ডার, আর রাত ২টা থেকে ৫টা Wi-Fi ও চার্জে বড় ভিডিও। Android নিজে ঠিক সময়টা বাছে।",
                style = MaterialTheme.typography.bodyMedium, color = c.textMuted,
            )
            if (!vm.autoOn) RedButton("অটো ব্যাকআপ চালু করুন", true) {
                if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                vm.turnOnAuto()
            }
        }

        Box2 {
            Text("মোবাইল ডেটার দৈনিক সীমা", style = MaterialTheme.typography.titleMedium, color = c.text)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DataBudget.CHOICES.forEach { mb ->
                    FilterChip(
                        selected = vm.limitMb == mb,
                        onClick = { vm.setLimit(mb) },
                        label = { Text(if (mb == 0) "বন্ধ" else BanglaFormat.number(mb.toLong()) + " MB") },
                    )
                }
            }
            Text(
                "আজ মোবাইল ডেটায় গেছে ${BanglaFormat.size(used?.meteredBytes ?: 0)}। ভিডিও সবসময় Wi-Fi-র অপেক্ষা করে। প্রথমবারের পুরো ব্যাকআপ শুধু Wi-Fi-তে।",
                style = MaterialTheme.typography.bodyMedium, color = c.textMuted,
            )
        }

        Box2 {
            Text("কী কী রাখা হবে", style = MaterialTheme.typography.titleMedium, color = c.text)
            folders.forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = f.enabled, onCheckedChange = { vm.toggle(f, it) })
                    Column(Modifier.weight(1f)) {
                        Text(kindName(f.kind, f.path), color = c.text)
                        Text(if (f.rule == "wifi") "শুধু Wi-Fi-তে" else "Wi-Fi, আর সীমার মধ্যে মোবাইল ডেটা", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    }
                    Switch(checked = f.rule == "wifi", onCheckedChange = { vm.setWifiOnly(f, it) })
                }
            }
        }

        Box2 {
            refresh.intValue
            val exempt = BatteryGuide.ignoringOptimizations(ctx)
            Text("ব্যাটারি সেভার", style = MaterialTheme.typography.titleMedium, color = c.text)
            if (exempt) {
                Text("ব্যাটারির ছাড় দেওয়া আছে।", color = Safe)
            } else {
                Text(
                    "স্ক্রিন বন্ধ থাকলেও ব্যাকআপ চলতে দিতে ব্যাটারি অপ্টিমাইজেশন থেকে ছাড় লাগে। এতে ব্যাটারি খুব একটা বেশি খরচ হয় না, কাজ শুধু দরকারের সময় চলে।",
                    style = MaterialTheme.typography.bodyMedium, color = c.textMuted,
                )
                RedButton("ছাড় দিন", true) { battery.launch(BatteryGuide.requestExemption(ctx)) }
            }
            val (brand, steps) = BatteryGuide.steps()
            Text("$brand ফোনে আরও যা করবেন:", style = MaterialTheme.typography.titleSmall, color = c.text)
            steps.forEachIndexed { i, s -> Text("${BanglaFormat.number((i + 1).toLong())}. $s", color = c.text) }
            TextButton(onClick = {
                val intent = BatteryGuide.autostartIntent()
                val ok = intent != null && runCatching { ctx.startActivity(intent) }.isSuccess
                if (!ok) ctx.startActivity(BatteryGuide.appInfo(ctx))
            }) { Text("সেটিংসের পাতা খুলুন", color = BrandRed) }
        }
    }
}
