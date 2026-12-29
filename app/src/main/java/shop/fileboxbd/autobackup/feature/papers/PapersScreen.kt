package shop.fileboxbd.autobackup.feature.papers

import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import shop.fileboxbd.autobackup.core.crypto.LockState
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.Safe
import shop.fileboxbd.autobackup.core.theme.Warning
import shop.fileboxbd.autobackup.core.ui.BiometricButton
import shop.fileboxbd.autobackup.core.ui.Body
import shop.fileboxbd.autobackup.core.ui.Choice
import shop.fileboxbd.autobackup.core.ui.FbCard
import shop.fileboxbd.autobackup.core.ui.FbScreen
import shop.fileboxbd.autobackup.core.ui.Muted
import shop.fileboxbd.autobackup.core.ui.Note
import shop.fileboxbd.autobackup.core.ui.PinPad
import shop.fileboxbd.autobackup.core.ui.PrimaryButton
import shop.fileboxbd.autobackup.core.ui.QuietButton
import shop.fileboxbd.autobackup.core.ui.Title
import shop.fileboxbd.autobackup.core.ui.activity
import shop.fileboxbd.autobackup.core.ui.biometricAvailable
import shop.fileboxbd.autobackup.data.index.VaultItem
import shop.fileboxbd.autobackup.vault.VAULT_CATEGORIES
import shop.fileboxbd.autobackup.vault.categoryLabel
import java.time.LocalDate

/** Screen 05. No screenshots (FLAG_SECURE), and it locks as soon as the app is left. */
@Composable
fun PapersScreen(vm: PapersViewModel = hiltViewModel()) {
    val act = activity()
    DisposableEffect(act) {
        act?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            act?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            LockState.lockPapers()
        }
    }
    when (vm.stage) {
        PapersStage.LOADING -> FbScreen("জরুরি কাগজ") { Muted("খোলা হচ্ছে…") }
        PapersStage.START -> Start(vm)
        PapersStage.NEW_PIN -> FbScreen("জরুরি কাগজ") {
            PinPad(
                if (vm.confirmingPin) "আবার একই PIN দিন" else "৬ সংখ্যার PIN ঠিক করুন",
                "এই PIN শুধু এই ফোনে কাগজ খোলে।", vm.error, vm::pinEntered,
            )
        }
        PapersStage.SHOW_KEY -> ShowKey(vm)
        PapersStage.CONFIRM_KEY -> ConfirmKey(vm)
        PapersStage.RECOVER -> Recover(vm)
        PapersStage.LOCKED -> FbScreen("জরুরি কাগজ") {
            PinPad("PIN দিন", "কাগজগুলো তালা দেওয়া আছে।", vm.error, vm::unlock) {
                if (vm.biometric) BiometricButton("জরুরি কাগজ খুলুন") { vm.unlockedByBiometric() }
            }
        }
        PapersStage.OPEN -> if (vm.viewing != null) Viewer(vm) else OpenList(vm)
    }
}

@Composable
private fun Start(vm: PapersViewModel) {
    FbScreen("জরুরি কাগজ") {
        FbCard {
            Title("NID, পাসপোর্ট, দলিল, সার্টিফিকেট")
            Muted("প্রতিটি ফাইল ফোনেই তালা দিয়ে (AES-256) তারপর আপনার Telegram-এ ওঠে। তালার চাবি শুধু আপনার কাছে।")
        }
        PrimaryButton("শুরু করুন") { vm.startNew() }
        QuietButton("নতুন ফোন: রিকভারি কি আছে") { vm.startRecover() }
    }
}

@Composable
private fun ShowKey(vm: PapersViewModel) {
    val c = LocalFileBoxColors.current
    FbScreen("রিকভারি কি") {
        Note("নতুন ফোনে কাগজ খুলতে এটা লাগবে। হারালে কেউ, আমরাও, কাগজ খুলতে পারবে না।")
        FbCard {
            vm.recoveryCode.split('-').chunked(3).forEach { row ->
                Text(
                    row.joinToString("  "),
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace),
                    color = c.text,
                )
            }
        }
        Muted("কাগজে লিখে নিরাপদ জায়গায় রাখুন। স্ক্রিনশট নেওয়া যাবে না।")
        PrimaryButton("লিখে রেখেছি") { vm.toConfirm() }
    }
}

@Composable
private fun ConfirmKey(vm: PapersViewModel) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    FbScreen("লিখেছেন কি না দেখি") {
        Muted("লিখে রাখা রিকভারি কি দেখে দুটো ঘর দিন।")
        OutlinedTextField(a, { a = it.take(5) }, label = { Text("৩ নম্বর ঘর") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(b, { b = it.take(5) }, label = { Text("৯ নম্বর ঘর") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        vm.error?.let { Note(it) }
        PrimaryButton("মিলিয়ে দেখুন", enabled = a.length == 5 && b.length == 5) { vm.confirmKey(a, b) }
    }
}

@Composable
private fun Recover(vm: PapersViewModel) {
    var code by remember { mutableStateOf("") }
    FbScreen("রিকভারি কি দিন") {
        Muted("আগের ফোনে যে ১১ ঘরের কি লিখে রেখেছিলেন, সেটা দিন। ড্যাশ না দিলেও চলবে।")
        OutlinedTextField(code, { code = it.uppercase().take(80) }, minLines = 3, modifier = Modifier.fillMaxWidth())
        vm.error?.let { Note(it) }
        PrimaryButton(if (vm.busy) "খোলা হচ্ছে…" else "কাগজ খুলুন", enabled = !vm.busy && code.count { it.isLetterOrDigit() } >= 55) { vm.recover(code) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OpenList(vm: PapersViewModel) {
    val c = LocalFileBoxColors.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val items by vm.items.collectAsState()
    var filter by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) { picked = uri; vm.adding = true } }
    FbScreen("জরুরি কাগজ", action = {
        TextButton(onClick = { LockState.lockPapers() }) { Text("তালা দিন", color = BrandRed) }
    }) {
        vm.error?.let { Note(it) { vm.error = null } }
        val soon = items.filter { it.expiresOn != null && it.expiresOn - LocalDate.now().toEpochDay() in 0..60 }
        soon.firstOrNull()?.let { Note("${it.title}: মেয়াদ শেষ হতে ${BanglaFormat.number(it.expiresOn!! - LocalDate.now().toEpochDay())} দিন বাকি") }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("সব", filter == null) { filter = null }
            VAULT_CATEGORIES.forEach { (k, label) -> Choice(label, filter == k) { filter = k } }
        }
        val shown = items.filter { filter == null || it.category == filter }
        if (shown.isEmpty()) FbCard { Body("এখনো কোনো কাগজ নেই।") }
        shown.forEach { item -> PaperRow(item) { vm.open(item) } }
        PrimaryButton(if (vm.busy) "অপেক্ষা করুন…" else "কাগজ যোগ করুন", enabled = !vm.busy) {
            LockState.expectReturn()
            picker.launch(arrayOf("image/*", "application/pdf"))
        }
        if (biometricAvailable(ctx)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Body("আঙুলের ছাপ দিয়েও খোলা যাবে", Modifier.weight(1f))
                Switch(checked = vm.biometric, onCheckedChange = vm::changeBiometric)
            }
        }
        Muted("কাগজ খুললে স্ক্রিনশট বন্ধ থাকে। অ্যাপ থেকে বের হলেই আবার তালা।")
    }
    val uri = picked
    if (vm.adding && uri != null) AddDialog(vm, uri) { vm.adding = false; picked = null }
}

@Composable
private fun PaperRow(item: VaultItem, onClick: () -> Unit) {
    val c = LocalFileBoxColors.current
    val left = item.expiresOn?.let { it - LocalDate.now().toEpochDay() }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card).clickable(onClick = onClick)
            .heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Body(item.title)
        Text(
            categoryLabel(item.category) + " · " + BanglaFormat.size(item.size) + when {
                left == null -> ""
                left < 0 -> " · মেয়াদ শেষ"
                left <= 60 -> " · মেয়াদ শেষ হতে ${BanglaFormat.number(left)} দিন"
                else -> " · মেয়াদ " + BanglaFormat.date(LocalDate.ofEpochDay(item.expiresOn!!).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (left != null && left <= 60) Warning else c.textMuted,
        )
        if (item.localPath == null) Text("Telegram-এ আছে, খুললে নামবে", style = MaterialTheme.typography.bodySmall, color = Safe)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddDialog(vm: PapersViewModel, uri: Uri, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("nid") }
    var expiry by remember { mutableStateOf<Long?>(null) }
    var pickDate by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("কাগজ যোগ করুন") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(title, { title = it.take(60) }, label = { Text("নাম, যেমন আমার NID") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    VAULT_CATEGORIES.forEach { (k, label) -> Choice(label, cat == k) { cat = k } }
                }
                TextButton(onClick = { pickDate = true }) {
                    Text(
                        expiry?.let { "মেয়াদ: " + BanglaFormat.date(LocalDate.ofEpochDay(it).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()) }
                            ?: "মেয়াদ থাকলে তারিখ দিন",
                        color = BrandRed,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.add(uri, title, cat, expiry) }, enabled = !vm.busy) { Text(if (vm.busy) "তোলা হচ্ছে…" else "রাখুন", color = BrandRed) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("বাতিল") } },
    )
    if (pickDate) {
        val state = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    expiry = state.selectedDateMillis?.let { it / 86_400_000L }
                    pickDate = false
                }) { Text("ঠিক আছে") }
            },
        ) { DatePicker(state) }
    }
}

@Composable
private fun Viewer(vm: PapersViewModel) {
    val item = vm.viewing ?: return
    var askDelete by remember { mutableStateOf(false) }
    FbScreen(item.title, onBack = vm::close) {
        vm.error?.let { Note(it) }
        vm.pages.forEach { bmp ->
            Image(
                bmp.asImageBitmap(), contentDescription = item.title, contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
            )
        }
        QuietButton("মুছে ফেলুন") { askDelete = true }
    }
    if (askDelete) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text("এই কাগজ মুছবেন?") },
            text = { Text("এই ফোন আর আপনার Telegram, দুই জায়গা থেকেই মুছে যাবে। এটা ফেরানো যাবে না।") },
            confirmButton = { TextButton(onClick = { askDelete = false; vm.delete(item) }) { Text("মুছুন", color = BrandRed) } },
            dismissButton = { TextButton(onClick = { askDelete = false }) { Text("না") } },
        )
    }
}
