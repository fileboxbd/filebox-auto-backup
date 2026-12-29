package shop.fileboxbd.autobackup.feature.whatsapp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.Safe
import shop.fileboxbd.autobackup.feature.login.Notice
import shop.fileboxbd.autobackup.whatsapp.RestoreStep

private val stepNames = listOf(
    RestoreStep.PREPARE to "প্রস্তুতি",
    RestoreStep.SAFETY_COPY to "এখনকার চ্যাটের নিরাপত্তা কপি",
    RestoreStep.DOWNLOAD to "বাছাই করা দিনের কপি নামানো",
    RestoreStep.UNINSTALL to "WhatsApp আনইনস্টল",
    RestoreStep.PLACE to "ফাইল জায়গামতো বসানো",
    RestoreStep.INSTALL to "WhatsApp আবার ইনস্টল",
    RestoreStep.RESTORE to "WhatsApp-এ Restore",
    RestoreStep.MEDIA to "ছবি ও ভিডিও ফেরত",
    RestoreStep.CLEANUP to "গোছানো",
)

/** Screen 14: chat restore, one thing to do at a time. */
@Composable
fun RestoreScreen(onDone: () -> Unit, vm: RestoreViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val ctx = LocalContext.current
    val view = LocalView.current
    DisposableEffect(vm.busy) {
        view.keepScreenOn = vm.busy
        onDispose { view.keepScreenOn = false }
    }
    val s = vm.state
    val m = vm.snapshot
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("চ্যাট ফেরত আনা", style = MaterialTheme.typography.headlineMedium, color = c.text)
        if (s == null || m == null) {
            Text("কোনো চ্যাটের কপি বাছাই করা নেই।", color = c.textMuted)
            TextButton(onClick = onDone) { Text("ফিরে যান", color = BrandRed) }
            return@Column
        }
        Text(
            "${vm.app?.label ?: ""}, ${BanglaFormat.dateTime(m.takenAt)}-এর কপি, ${BanglaFormat.size(m.totalSize)}",
            style = MaterialTheme.typography.titleMedium, color = c.text,
        )
        Box2 {
            stepNames.forEach { (step, name) ->
                val done = step.ordinal < s.step.ordinal
                val now = step == s.step
                Text(
                    (if (done) "✓ " else if (now) "→ " else "   ") + name,
                    style = if (now) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                    color = when { done -> Safe; now -> c.text; else -> c.textMuted },
                )
            }
        }

        when (s.step) {
            RestoreStep.PREPARE -> Box2 {
                Text("শুরুর আগে জেনে রাখুন", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("• একই নম্বর লাগবে" + (vm.phone?.let { ": $it" } ?: "") + "।", color = c.text)
                Text("• এই কপির পরের মেসেজ ফিরবে না।", color = c.text)
                Text("• পুরোনো চ্যাট বসালে এখনকার চ্যাট সরে যাবে, দুটো মেশে না।", color = c.text)
                Text("• iPhone আর Android-এর মধ্যে এভাবে চ্যাট নেওয়া যায় না।", color = c.text)
                if (m.cryptExt == "crypt15") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = vm.passwordConfirmed, onCheckedChange = { vm.passwordConfirmed = it })
                        Text("WhatsApp-এর এনক্রিপ্টেড ব্যাকআপের পাসওয়ার্ড বা কি আমার কাছে আছে", color = c.text)
                    }
                }
                RedButton("শুরু করুন", !vm.busy) { vm.checkPrepare() }
            }
            RestoreStep.SAFETY_COPY -> Box2 {
                Text("আগে ফোনে এখন যা আছে তার একটা কপি Telegram-এ রাখা হবে, মিডিয়াসহ। কিছু হারাবে না।", color = c.text)
                RedButton("নিরাপত্তা কপি নিন", !vm.busy) { vm.safetyCopy() }
            }
            RestoreStep.DOWNLOAD -> Box2 {
                Text("বাছাই করা দিনের সব ফাইল নামিয়ে মিলিয়ে দেখা হবে।", color = c.text)
                RedButton("নামান", !vm.busy) { vm.download() }
            }
            RestoreStep.UNINSTALL -> Box2 {
                Text("এখন ${vm.app?.label} আনইনস্টল করতে হবে। \"অ্যাপের ডেটা রাখুন\" দেখালে টিক তুলে দিন।", color = c.text)
                RedButton("আনইনস্টলের পাতা খুলুন", !vm.busy) { vm.uninstallIntent()?.let { ctx.startActivity(it) } }
                TextButton(onClick = vm::afterUninstall, enabled = !vm.busy) { Text("আনইনস্টল হয়ে গেছে", color = BrandRed) }
            }
            RestoreStep.PLACE -> Box2 {
                Text("চ্যাটের ফাইল ঠিক জায়গায় বসানো হবে। আগের কিছু থাকলে মুছবে না, পাশে সরিয়ে রাখা হবে।", color = c.text)
                RedButton("ফাইল বসান", !vm.busy) { vm.place() }
            }
            RestoreStep.INSTALL -> Box2 {
                Text("Play Store থেকে ${vm.app?.label} আবার ইনস্টল করুন। এখনই খুলবেন না।", color = c.text)
                RedButton("Play Store খুলুন", !vm.busy) { vm.storeIntent()?.let { ctx.startActivity(it) } }
                TextButton(onClick = vm::afterInstall, enabled = !vm.busy) { Text("ইনস্টল হয়ে গেছে", color = BrandRed) }
            }
            RestoreStep.RESTORE -> Box2 {
                Text("এখন ${vm.app?.label} খুলুন:", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("১. একই নম্বর দিন" + (vm.phone?.let { " ($it)" } ?: "") + "।", color = c.text)
                Text("২. সব অনুমতি Allow করুন।", color = c.text)
                Text("৩. Restore চাপুন।", color = c.text)
                RedButton("চ্যাট এসেছে", !vm.busy) { vm.chatsAreBack() }
                TextButton(onClick = { vm.showTroubleshoot = !vm.showTroubleshoot }) { Text("চ্যাট আসেনি", color = BrandRed) }
                if (vm.showTroubleshoot) {
                    Text("• নম্বরটা আগেরটাই কি না দেখুন।", color = c.text)
                    Text("• WhatsApp-এর App info > Permissions-এ Files বা Storage অনুমতি দিন।", color = c.text)
                    Text("• WhatsApp আবার আনইনস্টল করে \"ফাইল বসানো\" থেকে শুরু করুন।", color = c.text)
                    Text("• এক দিন আগের কপি দিয়ে চেষ্টা করুন।", color = c.text)
                    Text("• কিছুতেই না হলে WhatsApp-এর নিজের Google ব্যাকআপ বা পুরোনো ফোন থেকে Chat transfer ব্যবহার করুন।", color = c.text)
                }
            }
            RestoreStep.MEDIA -> Box2 {
                Text("যে ছবি, ভিডিও বা ভয়েস ফোনে নেই, শুধু সেগুলো ফেরত আসবে। থাকা ফাইলের ওপর লেখা হবে না।", color = c.text)
                RedButton("মিডিয়া ফেরত আনুন", !vm.busy) { vm.media() }
            }
            RestoreStep.CLEANUP -> Box2 {
                Text("অস্থায়ী ফাইল মোছা হবে। নিরাপত্তা কপি Telegram-এ থেকে যাবে।", color = c.text)
                RedButton("শেষ করুন", !vm.busy) { vm.cleanup() }
            }
            RestoreStep.DONE -> Box2 {
                Text("চ্যাট ফেরত আনা শেষ।", style = MaterialTheme.typography.titleMedium, color = Safe)
                TextButton(onClick = onDone) { Text("ফিরে যান", color = BrandRed) }
            }
        }

        vm.status?.let { st ->
            Box2 {
                Text(st + (vm.percent?.let { " " + BanglaFormat.percent((it * 100).toInt()) } ?: ""), color = c.text)
                val p = vm.percent
                if (p != null) LinearProgressIndicator(progress = { p }, color = BrandRed, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(color = BrandRed, modifier = Modifier.fillMaxWidth())
            }
        }
        vm.problem?.let { Notice("একটু থামুন", it) }
        if (s.step != RestoreStep.DONE && s.step.ordinal <= RestoreStep.DOWNLOAD.ordinal) {
            TextButton(onClick = { vm.cancelAll(); onDone() }, enabled = !vm.busy) { Text("বাতিল করুন", color = c.textMuted) }
        }
    }
}
