package shop.fileboxbd.autobackup.feature.whatsapp

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.Safe
import shop.fileboxbd.autobackup.core.theme.SafeLight
import shop.fileboxbd.autobackup.feature.login.Notice
import shop.fileboxbd.autobackup.whatsapp.Manifest as Snap

/** Stage 2: WhatsApp set-up (15) and the snapshot list (13), plain on purpose. */
@Composable
fun WhatsAppScreen(onRestore: (Snap) -> Unit, onPapers: () -> Unit = {}, vm: WhatsAppViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val view = LocalView.current
    DisposableEffect(vm.busy) {
        view.keepScreenOn = vm.busy
        onDispose { view.keepScreenOn = false }
    }
    // Coming back from the system settings page: read the permission again.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) vm.refresh() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.refresh() }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.refresh() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("WhatsApp", style = MaterialTheme.typography.headlineMedium, color = c.text)
        Text(
            "WhatsApp-এ লগইন করা হয় না। WhatsApp নিজে ফোনে যে চ্যাটের কপি বানায়, সেটাই হুবহু আপনার Telegram-এ রাখা হয়।",
            style = MaterialTheme.typography.bodyMedium, color = c.textMuted,
        )

        var toDelete by remember { mutableStateOf<Snap?>(null) }
        WaTop(vm.snapshots, vm.autoOn, vm.busy, onRestore = { onRestore(it) }, onPapers = onPapers, onDelete = { toDelete = it })
        toDelete?.let { d ->
            AlertDialog(
                onDismissRequest = { toDelete = null },
                title = { Text("এই দিনের চ্যাটের কপি মুছবেন?") },
                text = { Text(BanglaFormat.dateTime(d.takenAt) + "-এর কপিটা আপনার Telegram থেকে মুছে যাবে, আর ফেরানো যাবে না। অন্য দিনের কপি যেমন আছে তেমনই থাকবে।") },
                confirmButton = { TextButton(onClick = { vm.deleteSnapshot(d); toDelete = null }) { Text("মুছুন", color = BrandRed) } },
                dismissButton = { TextButton(onClick = { toDelete = null }) { Text("না") } },
            )
        }

        vm.ongoingRestore?.let { key ->
            val snap = vm.snapshots.firstOrNull { "${it.pkg}_${it.id}" == key }
            if (snap != null) {
                Notice("চ্যাট ফেরত আনা মাঝপথে আছে", "যেখানে থেমেছিল সেখান থেকে চালিয়ে যান।")
                RedButton("চালিয়ে যান", !vm.busy) { onRestore(snap) }
            }
        }

        if (!vm.access) {
            Box2 {
                Text("ফোল্ডার পড়ার অনুমতি দরকার", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(
                    "WhatsApp-এর ব্যাকআপ ফোল্ডার পড়তে আর ফেরত বসাতে এই অনুমতি লাগে। পরের পাতায় অনুমতিটা চালু করে ফিরে আসুন।",
                    style = MaterialTheme.typography.bodyMedium, color = c.textMuted,
                )
                RedButton("অনুমতি দিন", enabled = true) {
                    val i = vm.allFilesIntent
                    if (i != null) settings.launch(i)
                    else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                        legacy.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
                    }
                }
            }
        }

        vm.apps.filter { it.installed || it.info != null }.forEach { a -> AppCard(vm, a) }
        if (vm.apps.isNotEmpty() && vm.apps.none { it.installed || it.info != null }) {
            Notice("এই ফোনে WhatsApp পাওয়া যায়নি", "নতুন ফোন হলে নিচের \"Telegram থেকে আনুন\" চেপে আগের চ্যাটের কপি খুঁজুন।")
        }

        vm.status?.let { s ->
            Box2 {
                Text(s + (vm.percent?.let { " " + BanglaFormat.percent((it * 100).toInt()) } ?: ""), color = c.text)
                val p = vm.percent
                if (p != null) LinearProgressIndicator(progress = { p }, color = BrandRed, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(color = BrandRed, modifier = Modifier.fillMaxWidth())
                Text("কাজ চলার সময় এই পাতা খোলা রাখুন।", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            }
        }
        vm.message?.let { m ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(if (vm.good) SafeLight else Color(0xFFFFE9C7)).padding(14.dp),
            ) { Text(m, style = MaterialTheme.typography.titleSmall, color = if (vm.good) Safe else Color(0xFF7A4200)) }
        }

        Text("চ্যাট ব্যাকআপ (মেসেজ)", style = MaterialTheme.typography.titleLarge, color = c.text)
        Text(
            "নিচের প্রতিটা কার্ড এক দিনের সব মেসেজের কপি। এগুলো WhatsApp-এর তালা দেওয়া ফাইল, তাই এখানে মেসেজ পড়া যায় না। ফেরত আনলে WhatsApp-এর ভেতরেই দেখা যাবে। ছবি আর ভিডিও দেখতে হোম থেকে WhatsApp ফোল্ডারে যান।",
            style = MaterialTheme.typography.bodyMedium, color = c.textMuted,
        )
        if (vm.snapshots.isEmpty()) {
            Text("এখনো কোনো কপি নেই।", style = MaterialTheme.typography.bodyMedium, color = c.textMuted)
        }
        vm.snapshots.forEach { s ->
            Box2 {
                Text(
                    labelOf(s.pkg) + " চ্যাট, " + BanglaFormat.dateTime(s.takenAt),
                    style = MaterialTheme.typography.titleMedium, color = c.text,
                )
                Text(
                    "${BanglaFormat.count(s.files.size.toLong())} ফাইল, ${BanglaFormat.size(s.totalSize)}" +
                        if (s.verified) ", যাচাই করা" else ", যাচাই বাকি",
                    style = MaterialTheme.typography.bodyMedium, color = if (s.verified) Safe else c.textMuted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!s.verified) TextButton(onClick = { vm.verify(s) }, enabled = !vm.busy) { Text("যাচাই করুন", color = BrandRed) }
                    TextButton(onClick = { onRestore(s) }, enabled = !vm.busy) { Text("এটা ফেরত আনুন", color = BrandRed) }
                    TextButton(onClick = { toDelete = s }, enabled = !vm.busy) { Text("মুছুন", color = c.textMuted) }
                }
            }
        }
        TextButton(onClick = vm::syncFromTelegram, enabled = !vm.busy) { Text("Telegram থেকে আগের কপির তালিকা আনুন", color = BrandRed) }
    }
}


@Composable
private fun AppCard(vm: WhatsAppViewModel, a: AppStatus) {
    val c = LocalFileBoxColors.current
    var phone by rememberSaveable(a.app.pkg) { mutableStateOf(a.phone ?: "") }
    Box2 {
        Text(a.app.label + if (a.installed) " আছে" else " ইনস্টল নেই", style = MaterialTheme.typography.titleMedium, color = c.text)
        val info = a.info
        val newest = info?.newest
        if (newest == null) {
            Text(
                "চ্যাটের ব্যাকআপ ফাইল পাওয়া যায়নি। ${a.app.label}-এর Settings > Chats > Chat backup-এ গিয়ে একবার Back up চাপুন।",
                style = MaterialTheme.typography.bodyMedium, color = c.textMuted,
            )
        } else {
            Text(
                "শেষ ব্যাকআপ ফাইল: ${BanglaFormat.dateTime(newest.mtime)}, ${BanglaFormat.size(newest.size)}",
                style = MaterialTheme.typography.bodyMedium, color = c.text,
            )
            if (System.currentTimeMillis() - newest.mtime > 48L * 3600 * 1000) {
                Notice("WhatsApp দুই দিন ধরে চ্যাটের কপি বানায়নি", "WhatsApp-এর Chat backup একবার দেখে নিন।")
            }
            if (info.encrypted) {
                Notice(
                    "আপনার WhatsApp ব্যাকআপ এনক্রিপ্টেড (crypt15)",
                    "ফেরত আনার সময় WhatsApp-এর সেই পাসওয়ার্ড বা ৬৪ অঙ্কের কি লাগবে। সেটা লিখে রেখেছেন তো? এই অ্যাপ সেটা চায় না, রাখেও না।",
                )
            }
        }
        OutlinedTextField(
            value = phone, onValueChange = { phone = it.take(20) }, singleLine = true,
            label = { Text("${a.app.label} নম্বর (শুধু এই ফোনে থাকে)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(),
        )
        if (phone.isNotBlank() && phone != a.phone) {
            TextButton(onClick = { vm.savePhone(a.app, phone) }) { Text("নম্বর রাখুন", color = BrandRed) }
        }
        val ready = vm.access && newest != null && !a.phone.isNullOrBlank()
        RedButton("এখনই চ্যাটের কপি নিন", enabled = ready && !vm.busy) { vm.takeSnapshot(a.app) }
        if (!ready) {
            Text(
                "বোতাম চালু হবে অনুমতি, ব্যাকআপ ফাইল আর নম্বর তিনটাই থাকলে।",
                style = MaterialTheme.typography.bodySmall, color = c.textMuted,
            )
        }
        if (a.pendingMedia > 0) {
            TextButton(onClick = { vm.uploadMedia(a.app) }, enabled = !vm.busy && vm.access) {
                Text("মিডিয়া তুলুন (${BanglaFormat.count(a.pendingMedia.toLong())} বাকি)", color = BrandRed)
            }
        } else if (newest != null) {
            Text("সব মিডিয়া উঠে আছে।", style = MaterialTheme.typography.bodySmall, color = Safe)
        }
    }
}

@Composable
fun Box2(content: @Composable () -> Unit) {
    val c = LocalFileBoxColors.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

@Composable
fun RedButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = BrandRed, contentColor = Color.White),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

private fun labelOf(pkg: String) = shop.fileboxbd.autobackup.whatsapp.WaApp.of(pkg)?.label ?: pkg
