package shop.fileboxbd.autobackup.feature.whatsapp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.Coverage
import shop.fileboxbd.autobackup.feature.home.gb
import shop.fileboxbd.autobackup.feature.home.nf
import shop.fileboxbd.autobackup.whatsapp.Manifest
import shop.fileboxbd.autobackup.whatsapp.WaApp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
fun WhatsAppScreen(go: (String) -> Unit, vm: WhatsAppViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    val view = LocalView.current
    DisposableEffect(vm.busy) { view.keepScreenOn = vm.busy; onDispose { view.keepScreenOn = false } }
    OnResume { vm.refresh() }
    var ask by remember { mutableStateOf<Manifest?>(null) }
    FbScreen("WhatsApp", sub = "চ্যাট, ছবি, ভিডিও আর ভয়েস", action = { SquareButton(FbIcons.Tune, "ব্যাকআপ সেন্টার") { go("center") } }) {
        if (!vm.loaded) { BusyBar(); return@FbScreen }
        val present = vm.apps.filter { a -> a.installed || a.info != null || vm.snapshots.any { it.pkg == a.app.pkg } }
        if (present.size > 1) Segments(present.map { it.app.label }, present.indexOfFirst { it.app == vm.chosen }.coerceAtLeast(0)) { vm.chosen = present[it].app }
        if (vm.restoring) Note("চ্যাট ফেরত আনা মাঝপথে আছে। চালিয়ে যেতে চাপুন।") { go("restore") }
        if (!vm.access) Note("WhatsApp-এর ব্যাকআপ ফাইল পড়তে অনুমতি লাগবে। দিতে এখানে চাপুন।") { go("setup") }
        val copies = vm.copies()
        ChatCard(copies, vm.busy, onRestore = { go("restore") }, onCopy = vm::takeCopy)
        vm.status?.let { s ->
            FbCard {
                Body(s + (vm.percent?.let { " " + BanglaFormat.percent((it * 100).toInt()) } ?: ""))
                vm.percent?.let { Bar(it, Safe) } ?: BusyBar()
                Muted("কাজ চলার সময় এই পাতা খোলা রাখুন।")
            }
        }
        vm.message?.let { Note(it, if (vm.good) Tone.SAFE else Tone.WARN) { vm.message = null } }
        val now = vm.now
        when {
            now == null || !vm.access -> Unit
            !now.installed && now.info?.newest == null -> if (copies.isEmpty()) Note("এই ফোনে WhatsApp পাওয়া যায়নি। নতুন ফোন হলে নিচের \"আগের কপি খুঁজুন\" চাপুন।")
            now.info?.newest == null -> HowToBackup(vm.chosen)
            System.currentTimeMillis() - now.info.newest.mtime > 48L * 3600 * 1000 -> HowToBackup(vm.chosen, BanglaFormat.date(now.info.newest.mtime))
        }
        if (now?.info?.encrypted == true) Note("আপনার WhatsApp ব্যাকআপে পাসওয়ার্ড দেওয়া আছে। চ্যাট ফেরত আনতে সেই পাসওয়ার্ড বা ৬৪ অঙ্কের কি লাগবে, লিখে রাখুন।")
        if (now != null && now.media.isNotEmpty()) MediaCard(now.media) { go("files?f=5") }
        if (now != null && now.media.values.any { it.left > 0 }) Btn("বাকিগুলো এখনই তুলুন", Kind.WHITE, icon = FbIcons.Up, small = true) { vm.sendMedia() }
        FbCard {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(FbIcons.Lock, null, tint = c.textMuted, modifier = Modifier.size(22.dp))
                Muted("আপনার WhatsApp-এ আমরা ঢুকি না, চ্যাটও পড়ি না। শুধু ফোনে থাকা ব্যাকআপ ফাইলের কপি রাখি। তাই মেসেজ এখানে পড়া যায় না, ফেরত আনলে WhatsApp-এর ভেতরেই দেখবেন।", Modifier.weight(1f))
            }
        }
        if (copies.isNotEmpty()) {
            SectionHead("চ্যাটের সব কপি")
            RowsCard {
                val list = copies.take(30)
                list.forEachIndexed { i, m ->
                    RowItem(FbIcons.Chat, Tint.GREEN, BanglaFormat.date(m.takenAt) + ", " + BanglaFormat.time(m.takenAt), gb(m.totalSize), last = i == list.lastIndex, onClick = { go("restore?key=${m.pkg}_${m.id}") }) {
                        SquareButton(FbIcons.Trash, "এই কপি মুছুন", back = c.soft) { ask = m }
                    }
                }
            }
        }
        Btn("Telegram-এ আগের কপি খুঁজুন", Kind.WHITE, icon = FbIcons.Search, small = true, enabled = !vm.busy) { vm.findInTelegram() }
    }
    ask?.let { m ->
        Ask("এই দিনের চ্যাটের কপি মুছবেন?", BanglaFormat.date(m.takenAt) + "-এর কপিটা Telegram থেকে মুছে যাবে, আর ফেরানো যাবে না। অন্য দিনের কপি যেমন আছে তেমনই থাকবে।", "মুছুন", onNo = { ask = null }) { vm.deleteCopy(m); ask = null }
    }
}

@Composable
private fun ChatCard(copies: List<Manifest>, busy: Boolean, onRestore: () -> Unit, onCopy: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(DeepGreen).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val last = copies.firstOrNull()
        Column {
            T("চ্যাটের শেষ কপি", 15, color = Color.White)
            T(if (last == null) "এখনো নেই" else BanglaFormat.ago(last.takenAt), 31, Bold, Color.White, height = 1.35)
        }
        val days = copies.map { dayOf(it.takenAt) }.toSet()
        val n = (0L..29L).count { LocalDate.now().minusDays(it) in days }
        Column(Modifier.semantics { contentDescription = "গত ৩০ দিনের মধ্যে ${nf(n)} দিনের কপি আছে" }, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            (29 downTo 0).chunked(15).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    row.forEach { back ->
                        val has = LocalDate.now().minusDays(back.toLong()) in days
                        Box(Modifier.weight(1f).height(22.dp).clip(RoundedCornerShape(5.dp)).background(if (!has) Color(0xFF1B5A41) else if (back == 0) Color.White else Color(0xFF2FA876)))
                    }
                }
            }
        }
        T(if (last == null) "WhatsApp-এর চ্যাটের কপি প্রতিদিন নিজে নিজে উঠবে। এখনই একটা নিতে পারেন।" else "গত ৩০ দিনের মধ্যে ${nf(n)} দিনের কপি আছে। যেকোনো দিনের চ্যাট ফেরত আনতে পারবেন।", 14, color = Color.White, height = 1.5)
        if (last != null) Btn("চ্যাট ফেরত আনুন", icon = FbIcons.Undo, enabled = !busy, colors = Color.White to DeepGreen, onClick = onRestore)
        Btn(if (busy) "কাজ চলছে…" else "এখনই চ্যাটের কপি নিন", icon = FbIcons.Sync, small = true, enabled = !busy, colors = Color(0xFF1B5A41) to Color.White, onClick = onCopy)
    }
}

@Composable
private fun HowToBackup(app: WaApp, last: String? = null) {
    val ctx = LocalContext.current
    FbCard {
        Title(if (last == null) "আগে WhatsApp-এ একবার ব্যাকআপ নিন" else "WhatsApp ব্যাকআপ বানানো বন্ধ আছে")
        if (last != null) Muted("WhatsApp শেষ কপি বানিয়েছে $last। চ্যাট নতুন রাখতে এটা চালু থাকতে হবে।")
        listOf("WhatsApp খুলে Settings > Chats > Chat backup-এ যান", "Back up বোতাম চাপুন", "কয়েক মিনিট পর এখানে ফিরে \"এখনই চ্যাটের কপি নিন\" চাপুন").forEachIndexed { i, t -> Muted("${BanglaFormat.number(i + 1L)}. $t") }
        Btn("${app.label} খুলুন", Kind.GREEN, small = true) { ctx.packageManager.getLaunchIntentForPackage(app.pkg)?.let { ctx.startActivity(it) } }
    }
}

@Composable
private fun MediaCard(m: Map<WaKind, Coverage>, onOpen: () -> Unit) = RowsCard {
    val rows = listOf(Triple(WaKind.PHOTO, "ছবি", FbIcons.Image), Triple(WaKind.VIDEO, "ভিডিও", FbIcons.Film), Triple(WaKind.VOICE, "ভয়েস মেসেজ", FbIcons.Mic), Triple(WaKind.DOC, "ডকুমেন্ট ও অন্যান্য", FbIcons.Doc))
    rows.forEachIndexed { i, (k, label, icon) ->
        val x = m[k] ?: Coverage()
        RowItem(icon, Tint.GREEN, label, "${nf(x.up)}টা উঠেছে, ${gb(x.bytesUp)}", last = i == rows.lastIndex, onClick = onOpen) {
            if (x.left > 0) T("${nf(x.left)}টা বাকি", 14, Semi, Tint.AMBER.front)
            else Icon(FbIcons.CheckCircle, "সব উঠেছে", tint = Tint.GREEN.front, modifier = Modifier.size(22.dp))
        }
    }
}
