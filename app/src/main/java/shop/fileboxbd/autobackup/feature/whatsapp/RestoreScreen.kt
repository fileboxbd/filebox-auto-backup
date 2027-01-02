package shop.fileboxbd.autobackup.feature.whatsapp

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.launch
import shop.fileboxbd.autobackup.core.crypto.LockState
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.feature.home.gb
import shop.fileboxbd.autobackup.whatsapp.RestoreStep

/** Chat restore: pick a day, then one big button at a time. */
@Composable
fun RestoreScreen(onBack: () -> Unit, vm: RestoreViewModel = hiltViewModel()) {
    val view = LocalView.current
    DisposableEffect(vm.busy) { view.keepScreenOn = vm.busy; onDispose { view.keepScreenOn = false } }
    OnResume { vm.run() }
    when {
        !vm.loaded -> FbScreen("চ্যাট ফেরত আনুন", onBack) { BusyBar() }
        vm.state == null -> Pick(vm, onBack)
        else -> Steps(vm, onBack)
    }
}

@Composable
private fun Pick(vm: RestoreViewModel, onBack: () -> Unit) {
    val c = LocalFileBoxColors.current
    FbScreen("চ্যাট ফেরত আনুন", onBack, "কোন দিনের চ্যাট চান?", bottom = {
        if (vm.all.isNotEmpty()) Btn("চ্যাট আনা শুরু করুন", Kind.DEEP, enabled = !vm.busy) { vm.begin() }
    }) {
        if (vm.all.isEmpty()) {
            Empty(FbIcons.Chat, "এখনো কোনো চ্যাটের কপি নেই", "নতুন ফোন হলে Telegram থেকে আগের কপি খুঁজে আনুন।")
            if (vm.busy) BusyBar()
            vm.problem?.let { Note(it) }
            Btn("Telegram-এ আগের কপি খুঁজুন", icon = FbIcons.Search, enabled = !vm.busy) { vm.find() }
            return@FbScreen
        }
        FbCard(gap = 10) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                vm.all.take(60).forEach { m ->
                    val on = vm.picked == m
                    val d = dayOf(m.takenAt)
                    Column(
                        Modifier.widthIn(min = 62.dp).clip(RoundedCornerShape(15.dp)).background(if (on) DeepGreen else c.soft).clickable { vm.picked = m }.padding(horizontal = 10.dp, vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        T(BanglaFormat.number(d.dayOfMonth.toLong()), 19, Bold, if (on) Color.White else c.text, height = 1.3)
                        T(BanglaFormat.date(m.takenAt).substringAfter(' '), 12, color = if (on) Color.White else c.textMuted, lines = 1)
                    }
                }
            }
            vm.picked?.let { m ->
                Body("${BanglaFormat.date(m.takenAt)}, ${BanglaFormat.time(m.takenAt)}")
                Muted("${shop.fileboxbd.autobackup.whatsapp.WaApp.of(m.pkg)?.label ?: ""} চ্যাট, ${gb(m.totalSize)}")
            }
        }
        FbCard(gap = 4) {
            Title("যেভাবে ফিরবে")
            Step("১", "একই নম্বর তৈরি রাখুন", "চ্যাট শুধু আগের WhatsApp নম্বরেই খোলে")
            Step("২", "অ্যাপ কপিটা নামিয়ে মিলিয়ে দেখবে", "এখনকার চ্যাটেরও একটা কপি আগে রেখে দেবে")
            Step("৩", "WhatsApp আনইনস্টল করুন", "ছবি আর ভয়েস আগেই সরিয়ে রাখা হবে, হারাবে না")
            Step("৪", "আবার ইনস্টল করে \"Restore\" চাপুন", "চ্যাট ফিরে আসবে", last = true)
        }
        Note("যে দিনের কপি আনবেন, তার পরের মেসেজ তাতে থাকবে না। তাই সাধারণত সবচেয়ে নতুনটাই নিন।")
        if (vm.picked?.cryptExt == "crypt15") FbCard(onClick = { vm.passwordKnown = !vm.passwordKnown }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TickBox(vm.passwordKnown)
                T("WhatsApp ব্যাকআপের পাসওয়ার্ড বা ৬৪ অঙ্কের কি আমার জানা আছে", 15, Semi, modifier = Modifier.weight(1f))
            }
        }
        vm.problem?.let { Note(it) }
    }
}

@Composable
private fun Step(n: String, title: String, sub: String, last: Boolean = false) {
    val c = LocalFileBoxColors.current
    Row(Modifier.fillMaxWidth().padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(DeepGreen), contentAlignment = Alignment.Center) { T(n, 16, Bold, Color.White) }
        Column(Modifier.weight(1f)) { T(title, 15, Bold); T(sub, 14, color = c.textMuted) }
    }
    if (!last) Box(Modifier.fillMaxWidth().padding(top = 9.dp).height(1.dp).background(c.line))
}

private val stages = listOf("কপি তৈরি", "আনইনস্টল", "ইনস্টল", "Restore")

private fun stageOf(s: RestoreStep) = when (s) {
    RestoreStep.PREPARE, RestoreStep.SAFETY_COPY, RestoreStep.DOWNLOAD -> 0
    RestoreStep.UNINSTALL -> 1
    RestoreStep.PLACE, RestoreStep.INSTALL -> 2
    else -> 3
}

@Composable
private fun Steps(vm: RestoreViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = vm.state ?: return
    val app = vm.app?.label ?: "WhatsApp"
    val uninstall = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.uninstallAnswer(it.resultCode == android.app.Activity.RESULT_CANCELED) }
    var stop by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    FbScreen("চ্যাট ফেরত আনা", onBack, vm.picked?.let { BanglaFormat.date(it.takenAt) + "-এর কপি" }) {
        val at = stageOf(s.step)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            stages.forEachIndexed { i, t ->
                val done = i < at || s.step == RestoreStep.DONE
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(if (done || i == at) Safe else LocalFileBoxColors.current.track))
                    T(t, 13, if (i == at) Bold else Semi, if (i <= at) LocalFileBoxColors.current.text else LocalFileBoxColors.current.textMuted, lines = 1)
                }
            }
        }
        FbCard(gap = 12, pad = PaddingValues(18.dp)) {
            when (s.step) {
                RestoreStep.PREPARE, RestoreStep.SAFETY_COPY, RestoreStep.DOWNLOAD -> Say(FbIcons.Down, "চ্যাটের কপি তৈরি হচ্ছে", "এখনকার চ্যাটের একটা কপি রেখে, বাছা দিনের কপিটা নামিয়ে মিলিয়ে দেখা হচ্ছে। এই পাতা খোলা রাখুন।")
                RestoreStep.UNINSTALL -> {
                    Say(FbIcons.Trash, "এখন $app আনইনস্টল করুন", "নিচের বোতাম চাপলে Android জিজ্ঞেস করবে, সেখানে OK চাপুন। \"Keep app data\" দেখালে টিক দেবেন না। ছবি-ভিডিও আগেই সরিয়ে রাখা হচ্ছে।")
                    Btn("$app আনইনস্টল করুন", enabled = !vm.busy) {
                        scope.launch {
                            if (vm.protect()) vm.uninstallIntent()?.let { LockState.expectReturn(); uninstall.launch(it) }
                        }
                    }
                }
                RestoreStep.PLACE -> Say(FbIcons.Folder, "চ্যাটের ফাইল বসানো হচ্ছে", "কয়েক সেকেন্ড লাগবে।")
                RestoreStep.INSTALL -> {
                    Say(FbIcons.Down, "এবার $app আবার ইনস্টল করুন", "চ্যাটের ফাইল জায়গামতো বসে গেছে। Play Store থেকে ইনস্টল করে এখানে ফিরে আসুন, তখনই খুলবেন না।")
                    Btn("Play Store খুলুন") { vm.storeIntent()?.let { LockState.expectReturn(); runCatching { ctx.startActivity(it) } } }
                }
                RestoreStep.RESTORE -> {
                    Say(FbIcons.Chat, "$app খুলে Restore চাপুন", "শেষ ধাপ। এই ক্রমে করুন:")
                    listOf("আগের একই নম্বর দিন", "অনুমতি চাইলে Allow দিন", "\"Restore\" বা \"পুনরুদ্ধার\" চাপুন").forEachIndexed { i, t -> Body("${BanglaFormat.number(i + 1L)}. $t") }
                    Btn("$app খুলুন", Kind.DEEP) { vm.openIntent()?.let { LockState.expectReturn(); ctx.startActivity(it) } }
                    Btn("চ্যাট এসেছে", Kind.SOFT, icon = FbIcons.Tick, small = true) { vm.chatsAreBack() }
                    LinkText("Restore দেখাচ্ছে না?") { help = !help }
                    if (help) {
                        Muted("• নম্বরটা আগেরটাই কি না দেখুন। অন্য নম্বরে এই চ্যাট খুলবে না।")
                        Muted("• ফোনের Settings > Apps > WhatsApp > Permissions-এ গিয়ে Files বা Photos অনুমতি দিন, তারপর WhatsApp আবার খুলুন।")
                        Muted("• তাতেও না হলে নিচের বোতাম চেপে আরেকবার ফাইল বসান, WhatsApp আবার আনইনস্টল করতে হবে।")
                        Btn("আবার ফাইল বসান", Kind.SOFT, small = true) { vm.placeAgain() }
                    }
                }
                RestoreStep.MEDIA -> {
                    Say(FbIcons.Image, "বাকি ছবি আর ভিডিও আসছে", "যেগুলো ফোনে নেই শুধু সেগুলো আসবে। চ্যাট এখনই ব্যবহার করতে পারেন।")
                    Btn("এখন থাক, পরে আনব", Kind.SOFT, small = true) { vm.skipMedia() }
                }
                RestoreStep.CLEANUP -> Say(FbIcons.Sync, "গুছিয়ে নেওয়া হচ্ছে", "একটু অপেক্ষা করুন।")
                RestoreStep.DONE -> {
                    Say(FbIcons.CheckCircle, "চ্যাট ফিরে এসেছে", "সব ধাপ শেষ। এখন থেকে আবার প্রতিদিন নিজে নিজে কপি উঠবে।")
                    Btn("ঠিক আছে", Kind.DEEP, onClick = onBack)
                }
            }
            if (vm.busy) {
                vm.status?.let { Muted(it + (vm.percent?.let { p -> " " + BanglaFormat.percent((p * 100).toInt()) } ?: "")) }
                vm.percent?.let { Bar(it, Safe, 8.dp) } ?: BusyBar()
            }
        }
        vm.problem?.let {
            Note(it)
            Btn("আবার চেষ্টা করুন", small = true) { vm.run() }
        }
        if (s.step.ordinal <= RestoreStep.UNINSTALL.ordinal) LinkText("বাতিল করুন") { stop = true }
    }
    if (stop) Ask("চ্যাট ফেরত আনা বাতিল করবেন?", "এখনো WhatsApp-এ কিছু বদলায়নি। পরে যেকোনো সময় আবার শুরু করতে পারবেন।", "বাতিল করুন", onNo = { stop = false }) { stop = false; vm.cancelAll(onBack) }
}

@Composable
private fun Say(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String) {
    Badge(icon, Tint.GREEN, 58.dp)
    T(title, 21, Bold, height = 1.35)
    Muted(sub)
}
