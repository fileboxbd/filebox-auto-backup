package shop.fileboxbd.autobackup.feature.vault

import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import shop.fileboxbd.autobackup.BuildConfig
import shop.fileboxbd.autobackup.core.crypto.LockState
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.index.VaultItem
import shop.fileboxbd.autobackup.feature.gallery.Night
import shop.fileboxbd.autobackup.feature.gallery.NightMuted
import shop.fileboxbd.autobackup.feature.gallery.NightSoft
import shop.fileboxbd.autobackup.feature.home.gb
import shop.fileboxbd.autobackup.feature.home.nf
import shop.fileboxbd.autobackup.vault.VAULT_CATEGORIES
import shop.fileboxbd.autobackup.vault.categoryLabel
import java.time.LocalDate
import java.time.ZoneId

/** Locked papers. No screenshots here, and it locks as soon as the app is left. */
@Composable
fun VaultScreen(onBack: () -> Unit, vm: VaultViewModel = hiltViewModel()) {
    val act = activity()
    DisposableEffect(act) {
        if (!(BuildConfig.DEBUG && BuildConfig.FAKE_TELEGRAM)) act?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE) // the test run needs its pictures
        onDispose {
            act?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            LockState.lockPapers()
        }
    }
    when (vm.stage) {
        VaultStage.LOADING -> Dark("জরুরি কাগজ", "খোলা হচ্ছে", onBack) { }
        VaultStage.START -> Start(vm, onBack)
        VaultStage.NEW_PIN -> Dark("জরুরি কাগজ", "নতুন PIN", vm::backToStart) {
            PinPad(if (vm.confirmingPin) "আবার একই PIN দিন" else "৬ সংখ্যার PIN বানান", "এই PIN শুধু এই ফোনে কাগজ খোলে।", vm.error, vm::pinEntered, dark = true)
        }
        VaultStage.SHOW_KEY -> ShowKey(vm)
        VaultStage.CONFIRM_KEY -> ConfirmKey(vm)
        VaultStage.RECOVER -> Recover(vm)
        VaultStage.LOCKED -> Dark("জরুরি কাগজ", "তালা দেওয়া আছে", onBack) {
            PinPad("PIN দিন", null, vm.error, vm::unlock, dark = true) {
                if (vm.biometric) BiometricButton("জরুরি কাগজ খুলুন") { vm.unlockedByBiometric() }
                T("PIN ভুলে গেছেন?", 15, Semi, Color(0xFFFFB3BD), Modifier.clip(RoundedCornerShape(12.dp)).clickableText { vm.startRecover() }.padding(12.dp))
            }
        }
        VaultStage.OPEN -> if (vm.viewing != null) Paper(vm) else OpenList(vm, onBack)
    }
}

private fun Modifier.clickableText(f: () -> Unit) = clickable(onClick = f)

@Composable
private fun Dark(title: String, sub: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    NightPages.Here()
    Column(
    Modifier.fillMaxSize().background(Night).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SquareButton(FbIcons.Back, "পেছনে যান", NightSoft, Color.White, onBack)
        Column { T(title, 22, Bold, Color.White, height = 1.35); T(sub, 13, color = NightMuted) }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(24.dp)).background(BrandRed), contentAlignment = Alignment.Center) { Icon(FbIcons.Lock, null, tint = Color.White, modifier = Modifier.size(34.dp)) }
        content()
    }
}
}

@Composable
private fun Start(vm: VaultViewModel, onBack: () -> Unit) = FbScreen("জরুরি কাগজ", onBack, "PIN দিয়ে তালা দেওয়া ফোল্ডার") {
    FbCard(gap = 2) {
        VAULT_CATEGORIES.take(4).forEachIndexed { i, (k, l) -> RowItem(iconOf(k), tintOf(k), l, null, last = i == 3) }
    }
    SmallLine(FbIcons.Shield, "প্রতিটা কাগজ আগে ফোনেই তালা দেওয়া হয়, তারপর Telegram-এ যায়। Telegram-এ ঢুকেও কেউ পড়তে পারবে না।")
    if (vm.waitingInTelegram > 0) {
        Note("আগের ফোনের ${nf(vm.waitingInTelegram)}টা কাগজ Telegram-এ আছে। খাতায় লেখা রিকভারি কি দিলেই খুলবে।", Tone.SAFE)
        Btn("রিকভারি কি দিয়ে খুলুন", icon = FbIcons.Key) { vm.startRecover() }
        QuietButton("কি নেই, নতুন করে শুরু করুন") { vm.startNew() }
    } else {
        Btn("PIN বানিয়ে শুরু করুন", icon = FbIcons.Lock) { vm.startNew() }
        QuietButton("আমার কাছে রিকভারি কি আছে") { vm.startRecover() }
    }
}

@Composable
private fun ShowKey(vm: VaultViewModel) {
    var wrote by remember { mutableStateOf(false) }
    FbScreen("রিকভারি কি", vm::backToStart, "এটা একবারই দেখাবে", bottom = { Btn("এরপর", enabled = wrote) { vm.toConfirm() } }) {
        Note("খাতায় লিখে রাখুন। এটা আর PIN দুটোই হারালে ভেতরের ফাইল আমরাও খুলতে পারব না।")
        FbCard(gap = 8) {
            vm.recoveryCode.split('-').chunked(2).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEachIndexed { k, g ->
                        Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(LocalFileBoxColors.current.soft).padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            T(nf(r * 2 + k + 1), 13, color = LocalFileBoxColors.current.textMuted)
                            Code(g)
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable { wrote = !wrote }.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TickBox(wrote)
            Body("আমি খাতায় লিখে রেখেছি", Modifier.weight(1f))
        }
    }
}

@Composable
private fun Code(s: String) = androidx.compose.material3.Text(s, color = LocalFileBoxColors.current.text, fontSize = 18.sp, fontWeight = Bold, fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)

@Composable
private fun ConfirmKey(vm: VaultViewModel) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    FbScreen("ঠিক লিখেছেন তো?", vm::backToStart, "খাতা দেখে দুটো ঘর লিখুন") {
        Field("৩ নম্বর ঘর", a, "৫টা অক্ষর") { a = it.uppercase().take(5) }
        Field("৯ নম্বর ঘর", b, "৫টা অক্ষর") { b = it.uppercase().take(5) }
        vm.error?.let { Note(it) }
        Btn("মিলিয়ে দেখুন", enabled = a.length == 5 && b.length == 5) { vm.confirmKey(a, b) }
    }
}

@Composable
private fun Recover(vm: VaultViewModel) {
    var code by remember { mutableStateOf("") }
    BackHandler { vm.backToStart() }
    FbScreen("রিকভারি কি দিন", vm::backToStart, "এটা দিয়ে নতুন PIN বানানো যাবে") {
        Muted("PIN বানানোর সময় খাতায় যে ১১ ঘরের কি লিখেছিলেন, সেটা লিখুন। ড্যাশ বা ফাঁকা না দিলেও চলবে।")
        Field("রিকভারি কি", code, "7KQ4M XW2PD", lines = 3) { code = it.uppercase().take(90) }
        vm.error?.let { Note(it) }
        Btn(if (vm.busy) "দেখা হচ্ছে" else "নতুন PIN বানান", enabled = !vm.busy && code.count { it.isLetterOrDigit() } >= 55) { vm.recover(code) }
        Muted("কি না থাকলে ভেতরের কাগজ আর খোলা যাবে না। বাকি ব্যাকআপ ঠিকই থাকবে।")
    }
}

private fun iconOf(k: String) = when (k) { "nid" -> FbIcons.Papers; "passport" -> FbIcons.Globe; "certificate" -> FbIcons.Star; "deed" -> FbIcons.Doc; else -> FbIcons.Folder }
private fun tintOf(k: String) = when (k) { "nid" -> Tint.RED; "passport" -> Tint.BLUE; "certificate" -> Tint.AMBER; "deed" -> Tint.GREEN; else -> Tint.GREY }
private fun dayOf(epoch: Long) = LocalDate.ofEpochDay(epoch).let { BanglaFormat.date(it.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()) + " " + BanglaFormat.digits(it.year.toString()) }
private fun left(i: VaultItem) = i.expiresOn?.let { it - LocalDate.now().toEpochDay() }

@Composable
private fun OpenList(vm: VaultViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val items by vm.items.collectAsState()
    var cat by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<Uri?>(null) }
    var date by remember { mutableStateOf<VaultItem?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) { picked = uri; vm.adding = true } }
    BackHandler(cat != null) { cat = null }
    FbScreen(cat?.let(::categoryLabel) ?: "জরুরি কাগজ", { if (cat != null) cat = null else onBack() }, "${nf(items.size)}টা, শুধু আপনি খুলতে পারেন",
        action = { SquareButton(FbIcons.Lock, "তালা দিন") { LockState.lockPapers() } },
        bottom = {
            Btn(if (vm.busy) "অপেক্ষা করুন" else "কাগজ যোগ করুন", icon = FbIcons.Plus, enabled = !vm.busy) {
                LockState.expectReturn()
                picker.launch(arrayOf("image/*", "application/pdf"))
            }
        }) {
        vm.error?.let { Note(it) { vm.error = null } }
        if (vm.busy) BusyBar()
        val soon = items.filter { left(it)?.let { d -> d <= 60 } == true }.minByOrNull { it.expiresOn!! }
        if (soon != null && cat == null) FbCard(background = Tint.AMBER.back) {
            val d = left(soon)!!
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(soon.title + "-এর মেয়াদ", 16, Bold, Tint.AMBER.front, Modifier.weight(1f))
                T(if (d < 0) "শেষ" else "${nf(d)} দিন বাকি", 15, Bold, Tint.AMBER.front)
            }
            Body(if (d < 0) "${dayOf(soon.expiresOn!!)} তারিখে শেষ হয়ে গেছে।" else "${dayOf(soon.expiresOn!!)} তারিখে শেষ। আগে আগেই মনে করিয়ে দেব।")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("দেখুন", modifier = Modifier.weight(1f), small = true) { vm.open(soon) }
                Btn("তারিখ বদলান", Kind.WHITE, Modifier.weight(1f), small = true) { date = soon }
            }
        }
        if (cat == null) RowsCard {
            VAULT_CATEGORIES.forEachIndexed { i, (k, l) -> RowItem(iconOf(k), tintOf(k), l, "${nf(items.count { it.category == k })}টা", last = i == VAULT_CATEGORIES.lastIndex, onClick = { cat = k }) }
        } else {
            val l = items.filter { it.category == cat }
            if (l.isEmpty()) Empty(FbIcons.Papers, "এখানে কিছু নেই", "নিচের বাটন দিয়ে ছবি বা PDF যোগ করুন।")
            else RowsCard {
                l.forEachIndexed { i, x ->
                    RowItem(iconOf(x.category), tintOf(x.category), x.title, gb(x.size) + (x.expiresOn?.let { ", মেয়াদ " + dayOf(it) } ?: "") + if (x.localPath == null) ", খুললে নামবে" else "", last = i == l.lastIndex, onClick = { vm.open(x) })
                }
            }
        }
        if (cat == null && biometricAvailable(ctx)) RowsCard { ToggleRow(FbIcons.Finger, Tint.GREY, "আঙুলের ছাপ", "PIN না লিখেও খোলা যাবে", vm.biometric, last = true) { vm.changeBiometric(it) } }
        SmallLine(FbIcons.Shield, "ফোনেই তালা দিয়ে তারপর Telegram-এ যায়। এখানে স্ক্রিনশট বন্ধ, অ্যাপ থেকে বের হলেই আবার তালা।")
    }
    val uri = picked
    if (vm.adding && uri != null) AddPaper(vm, uri, cat) { vm.adding = false; picked = null }
    date?.let { x -> PickDate({ date = null }) { vm.setExpiry(x, it); date = null } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickDate(onNo: () -> Unit, onDay: (Long) -> Unit) {
    val state = rememberDatePickerState()
    DatePickerDialog(onDismissRequest = onNo, confirmButton = { LinkText("ঠিক আছে") { state.selectedDateMillis?.let { onDay(it / 86_400_000L) } ?: onNo() } }) { DatePicker(state) }
}

@Composable
private fun AddPaper(vm: VaultViewModel, uri: Uri, start: String?, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf(start ?: "nid") }
    var expiry by remember { mutableStateOf<Long?>(null) }
    var pick by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = { if (!vm.busy) onDismiss() }) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(LocalFileBoxColors.current.card).verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            T("কাগজ যোগ করুন", 19, Bold)
            Field(null, title, "নাম, যেমন আমার NID") { title = it.take(60) }
            ChipWrap(VAULT_CATEGORIES.map { it.second }, VAULT_CATEGORIES.indexOfFirst { it.first == cat }) { cat = VAULT_CATEGORIES[it].first }
            LinkText(expiry?.let { "মেয়াদ " + dayOf(it) } ?: "মেয়াদ থাকলে তারিখ দিন") { pick = true }
            vm.error?.let { Note(it) }
            if (vm.busy) BusyBar()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("বাতিল", Kind.SOFT, Modifier.weight(1f), small = true, enabled = !vm.busy, onClick = onDismiss)
                Btn(if (vm.busy) "উঠছে" else "রাখুন", modifier = Modifier.weight(1f), small = true, enabled = !vm.busy) { vm.add(uri, title, cat, expiry) }
            }
        }
    }
    if (pick) PickDate({ pick = false }) { expiry = it; pick = false }
}

@Composable
private fun Paper(vm: VaultViewModel) {
    val item = vm.viewing ?: return
    var ask by remember { mutableStateOf(false) }
    BackHandler { vm.close() }
    FbScreen(item.title, vm::close, categoryLabel(item.category), action = { SquareButton(FbIcons.Trash, "মুছুন") { ask = true } }) {
        vm.error?.let { Note(it) }
        vm.pages.forEach { Image(it.asImageBitmap(), item.title, Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.FillWidth) }
    }
    if (ask) Ask("এই কাগজ মুছবেন?", "এই ফোন আর আপনার Telegram, দুই জায়গা থেকেই মুছে যাবে। এটা রিসাইকেল বিনে থাকে না, আর ফেরানো যাবে না।", "মুছুন", onNo = { ask = false }) { ask = false; vm.delete(item) }
}
