package shop.fileboxbd.autobackup.feature.onboarding

import shop.fileboxbd.autobackup.core.media.GALLERY_KINDS
import shop.fileboxbd.autobackup.data.db.SourceFolder
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import shop.fileboxbd.autobackup.core.crypto.LockState
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.Safe
import shop.fileboxbd.autobackup.core.theme.SafeLight
import shop.fileboxbd.autobackup.core.theme.Warning
import shop.fileboxbd.autobackup.core.theme.WarningLight
import shop.fileboxbd.autobackup.core.ui.Body
import shop.fileboxbd.autobackup.core.ui.FbCard
import shop.fileboxbd.autobackup.core.ui.FbIcons
import shop.fileboxbd.autobackup.core.ui.FbScreen
import shop.fileboxbd.autobackup.core.ui.Muted
import shop.fileboxbd.autobackup.core.ui.Note
import shop.fileboxbd.autobackup.core.ui.OnResume
import shop.fileboxbd.autobackup.core.ui.Pill
import shop.fileboxbd.autobackup.core.ui.PrimaryButton
import shop.fileboxbd.autobackup.core.ui.QuietButton
import shop.fileboxbd.autobackup.core.ui.Tone
import shop.fileboxbd.autobackup.engine.BatteryGuide

private data class FolderGroup(val label: String, val note: String?, val rows: List<SourceFolder>)

/** Gallery, WhatsApp and documents as one line each; anything else the person added stays on its own. */
private fun folderGroups(list: List<SourceFolder>): List<FolderGroup> {
    val gallery = list.filter { it.kind in GALLERY_KINDS }
    val wa = list.filter { it.kind == "wa_chat" || it.kind == "wa_media" }
    val docs = list.filter { it.kind == "document" || it.kind == "alldocs" }
    return listOf(
        FolderGroup("গ্যালারি", "ফোনের সব ছবি, ভিডিও, স্ক্রিনশট আর রেকর্ডিং", gallery),
        FolderGroup("WhatsApp", "চ্যাট, ছবি, ভিডিও আর ভয়েস", wa),
        FolderGroup("ডকুমেন্ট", "ফোনের যেকোনো জায়গার PDF, Word, Excel", docs),
    ).filter { it.rows.isNotEmpty() } + (list - gallery.toSet() - wa.toSet() - docs.toSet()).map { FolderGroup(folderName(it), null, listOf(it)) }
}

/** Screen 08. Camera, WhatsApp chat and media, screenshots and documents come ticked. */
@Composable
fun FolderPickScreen(onNext: (() -> Unit)?, onBack: (() -> Unit)? = null, vm: FoldersViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val list by vm.list.collectAsState()
    val ctx = LocalContext.current
    val access = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.measure() }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.measure() }
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) vm.addTree(uri) }
    OnResume { vm.measure() }
    val groups = folderGroups(list)
    // The "gallery" row already counts every photo and video, so the other picture folders are not added again.
    fun sizeOf(g: FolderGroup): FolderSize? = g.rows
        .filter { g.rows.size == 1 || it.kind !in GALLERY_KINDS || it.kind == "gallery" || it.kind == "audio" }
        .mapNotNull { vm.sizes[it.id] }
        .takeIf { it.isNotEmpty() }
        ?.let { l -> FolderSize(l.sumOf { it.files }, l.sumOf { it.bytes }) }
    val chosen = list.filter { it.enabled }
    val total = groups.filter { g -> g.rows.any { it.enabled } }.mapNotNull { sizeOf(it) }
    FbScreen("ফোল্ডার বাছাই", onBack = onBack) {
        Text("কোনগুলো রাখবেন?", style = MaterialTheme.typography.headlineMedium, color = c.text)
        Muted("এই ফোল্ডারে নতুন কিছু এলেই নিজে নিজে ব্যাকআপ হবে।")
        if (!vm.hasAccess()) {
            FbCard(background = WarningLight) {
                Text("ফোল্ডার পড়ার অনুমতি দরকার", style = MaterialTheme.typography.titleMedium, color = Warning)
                Text("ফোল্ডারের ছবি, ভিডিও আর WhatsApp-এর ব্যাকআপ ফাইল পড়তে এটা লাগে। কিছুই কোথাও পাঠানো হয় না, শুধু আপনার Telegram-এ।", color = Warning)
                PrimaryButton("অনুমতি দিন") {
                    LockState.expectReturn()
                    val i = vm.accessIntent()
                    if (i != null) access.launch(i) else legacy.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
                }
            }
        }
        vm.message?.let { Note(it) { vm.message = null } }
        groups.forEach { g ->
            val on = g.rows.any { it.enabled }
            val wifi = g.rows.all { it.rule == "wifi" }
            val size = sizeOf(g)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card).clickable { vm.toggleAll(g.rows, !on) }
                    .heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = on, onCheckedChange = { vm.toggleAll(g.rows, it) }, colors = CheckboxDefaults.colors(checkedColor = BrandRed))
                Column(Modifier.weight(1f)) {
                    Body(g.label)
                    g.note?.let { Muted(it) }
                    Muted(if (size == null) "গোনা হচ্ছে…" else "${BanglaFormat.count(size.files.toLong())} ফাইল, ${BanglaFormat.size(size.bytes)}")
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Switch(checked = wifi, onCheckedChange = { vm.setWifiOnlyAll(g.rows, it) })
                    Text("শুধু Wi-Fi", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                }
            }
        }
        QuietButton("অন্য ফোল্ডার বাছুন") { LockState.expectReturn(); tree.launch(null) }
        Muted("WhatsApp শুধু WhatsApp-এর নিজের ফোল্ডার থেকে নেওয়া হয়। Telegram-এর মেসেজ এমনিতেই Telegram-এ থাকে; Telegram দিয়ে নামানো ফাইলও রাখতে চাইলে \"Telegram-এর ফাইল\" টিক দিন।")
        FbCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Muted("মোট বাছাই", Modifier.weight(1f))
                Text(
                    "${BanglaFormat.count(total.sumOf { it.files }.toLong())} ফাইল, ${BanglaFormat.size(total.sumOf { it.bytes })}",
                    style = MaterialTheme.typography.titleMedium, color = c.text,
                )
            }
        }
        if (onNext != null) {
            PrimaryButton("পরের ধাপ", enabled = chosen.isNotEmpty()) { onNext() }
            Muted("Wi-Fi না থাকলে মোবাইল ডেটায়ও উঠবে, দিনে ১০০ MB পর্যন্ত। সেটিংসে বদলানো যায়।", Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

/** Screen 15. The main button stays off until the three conditions are met. */
@Composable
fun WhatsAppSetupScreen(onDone: () -> Unit, onBack: (() -> Unit)? = null, vm: WaSetupViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val ctx = LocalContext.current
    fun reload() = vm.refresh(BatteryGuide.ignoringOptimizations(ctx))
    OnResume { reload() }
    val access = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { reload() }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { reload() }
    val battery = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { reload() }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    FbScreen("WhatsApp যুক্ত করা", onBack = onBack) {
        Text("WhatsApp যুক্ত করুন", style = MaterialTheme.typography.headlineMedium, color = c.text)
        Muted("একবার ঠিক করে দিন। এরপর চ্যাট, ছবি আর ভিডিও নিজে নিজে উঠবে।")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            vm.apps.forEach { a ->
                val sel = vm.chosen == a.app
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                        .background(if (sel) c.card else c.background)
                        .clickable(enabled = a.installed) { vm.chosen = a.app; reload() }
                        .padding(14.dp),
                ) {
                    Body(if (a.app.pkg.endsWith("w4b")) "Business" else "WhatsApp")
                    Text(if (a.installed) "এই ফোনে আছে" else "এই ফোনে নেই", style = MaterialTheme.typography.bodySmall, color = if (a.installed) Safe else c.textMuted)
                }
            }
        }
        if (vm.apps.isNotEmpty() && !vm.anyInstalled) {
            Note("এই ফোনে WhatsApp নেই। পরে ইনস্টল করলে WhatsApp পাতা থেকে যুক্ত করতে পারবেন।")
            PrimaryButton("পরের ধাপ") { vm.skip(onDone) }
            return@FbScreen
        }
        FbCard {
            Muted("এই WhatsApp-এর নম্বর")
            OutlinedTextField(
                value = vm.phone,
                onValueChange = { v -> vm.phone = v.filter { it.isDigit() }.removePrefix("880").removePrefix("0").take(10) },
                prefix = { Text("+880 ") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
            Muted("চ্যাট ফেরাতে এই নম্বরটাই লাগবে, তাই মনে রাখছি।")
        }
        Condition(
            "ফোল্ডার পড়ার অনুমতি", if (vm.access) "দেওয়া আছে" else "এখনো দেওয়া হয়নি", vm.access,
        ) {
            LockState.expectReturn()
            val i = vm.accessIntent()
            if (i != null) access.launch(i) else legacy.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
        }
        val f = vm.chatFile
        Condition(
            "চ্যাটের ফাইল পাওয়া গেছে",
            if (f != null) "${BanglaFormat.dateTime(f.mtime)}-এর, ${BanglaFormat.size(f.size)}" else "WhatsApp এখনো চ্যাটের কপি বানায়নি। WhatsApp > Settings > Chats > Chat backup > Back up চাপুন।",
            f != null,
            button = null,
        )
        Condition("স্ক্রিন বন্ধ থাকলেও চলবে", if (vm.batteryOk) "ব্যাটারির ছাড় দেওয়া আছে" else "ব্যাটারির ছাড় দিলে রাতে নিজে চলবে", vm.batteryOk) {
            LockState.expectReturn()
            battery.launch(BatteryGuide.requestExemption(ctx))
        }
        Muted("আপনার WhatsApp-এ লগইন করা হয় না। শুধু ফোনে থাকা ব্যাকআপ ফাইলের কপি রাখা হয়।")
        PrimaryButton("অটো ব্যাকআপ চালু করুন", enabled = vm.ready) {
            if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
            vm.turnOn(onDone)
        }
        TextButton(onClick = { vm.skip(onDone) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("WhatsApp পরে যুক্ত করব", color = c.textMuted)
        }
    }
}

@Composable
private fun Condition(head: String, sub: String, ok: Boolean, button: (() -> Unit)? = {}, onClick: () -> Unit = {}) {
    val c = LocalFileBoxColors.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card)
            .clickable(enabled = !ok && button != null) { onClick() }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            if (ok) FbIcons.CheckCircle else FbIcons.Info, contentDescription = if (ok) "হয়েছে" else "বাকি",
            tint = if (ok) Safe else Warning,
            modifier = Modifier.size(26.dp).clip(RoundedCornerShape(50)).background(if (ok) SafeLight else WarningLight),
        )
        Column(Modifier.weight(1f)) {
            Body(head)
            Muted(sub)
        }
        if (!ok && button != null) Pill("অনুমতি দিন", Tone.BRAND)
    }
}
