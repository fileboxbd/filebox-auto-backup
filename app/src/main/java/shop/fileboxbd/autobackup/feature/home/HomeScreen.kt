package shop.fileboxbd.autobackup.feature.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import shop.fileboxbd.autobackup.R
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.Coverage
import shop.fileboxbd.autobackup.data.PhoneSpace
import shop.fileboxbd.autobackup.data.TypeTotal
import shop.fileboxbd.autobackup.data.db.DataUsage
import shop.fileboxbd.autobackup.engine.LiveTransfer
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

fun nf(n: Int) = BanglaFormat.number(n.toLong())
fun nf(n: Long) = BanglaFormat.number(n)
fun gb(b: Long) = BanglaFormat.size(b)

@Composable
fun HomeScreen(go: (String) -> Unit, vm: HomeViewModel = hiltViewModel()) {
    val cover by vm.cover.collectAsState()
    val ready by vm.ready.collectAsState()
    val space by vm.space.collectAsState()
    val types by vm.types.collectAsState()
    val current by vm.current.collectAsState()
    val speed by vm.speed.collectAsState()
    val paused by vm.paused.collectAsState()
    val freeable by vm.freeable.collectAsState()
    val week by vm.week.collectAsState()
    val searching by vm.searching.collectAsState()
    LaunchedEffect(Unit) { vm.watch() }
    OnResume { vm.again() }
    val all = cover.values.fold(Coverage()) { a, b -> a + b }
    HomeContent(
        HomeState(vm.name, ready, all, space, types, current, speed, paused, freeable, week, searching, vm.why, vm.access, vm.lastRun, vm.otherPhone, vm.chatRestoreOpen),
        go, onPause = vm::pause, onRun = vm::runNow, onNewPhone = { vm.newPhoneSeen(); go("newphone") },
    )
}

data class HomeState(
    val name: String, val ready: Boolean, val all: Coverage, val space: PhoneSpace, val types: Map<MediaType, TypeTotal>,
    val current: LiveTransfer?, val speed: Long, val paused: Boolean, val freeable: Long, val week: List<DataUsage>,
    val searching: Boolean = false, val why: String? = null, val access: Boolean = true, val lastRun: Long? = null,
    val otherPhone: Boolean = false, val chatRestore: Boolean = false,
)

@Composable
fun HomeContent(s: HomeState, go: (String) -> Unit, onPause: () -> Unit, onRun: () -> Unit, onNewPhone: () -> Unit) {
    val c = LocalFileBoxColors.current
    Column(
        Modifier.fillMaxSize().background(c.background).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                T("শুভ " + BanglaFormat.hour(LocalTime.now().hour) + if (s.name.isEmpty()) "" else ", ${s.name}", 23, Bold, height = 1.35, lines = 1)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(Safe))
                    T(if (s.searching) "Telegram-এর তালিকা পড়া হচ্ছে…" else "Telegram যুক্ত আছে", 13, color = c.textMuted)
                }
            }
            SquareButton(FbIcons.Search, "ফাইল খুঁজুন") { go("files") }
            Image(
                painterResource(R.drawable.fb_logo), "অ্যাকাউন্ট",
                Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(Color.White).clickable(role = Role.Button) { go("devices") },
            )
        }
        if (!s.access) Note("ফাইল পড়ার অনুমতি সরে গেছে, তাই ব্যাকআপ থেমে আছে। অনুমতি দিতে এখানে চাপুন।") { go("setup") }
        if (s.chatRestore) Note("চ্যাট ফেরত আনা মাঝপথে আছে। চালিয়ে যেতে চাপুন।") { go("restore") }
        if (s.otherPhone) Note("আগের ফোনের ব্যাকআপ পাওয়া গেছে। এই ফোনে আনতে চাপুন।", Tone.SAFE, onNewPhone)
        Hero(s, onPause, onRun)
        LiveRow(s, go)
        SectionHead("স্টোরেজ", "বিস্তারিত") { go("storage") }
        StorageCard(s, go)
        SectionHead("দ্রুত কাজ", "সব দেখুন") { go("more") }
        Quick(go)
        SectionHead("Telegram-এ যা আছে")
        TypesCard(s.types, go)
    }
}

@Composable
private fun Hero(s: HomeState, onPause: () -> Unit, onRun: () -> Unit) {
    val done = s.ready && s.all.left == 0 && s.current == null
    Column(
        Modifier.fillMaxWidth().shadow(8.dp, RoundedCornerShape(26.dp), ambientColor = BrandRed, spotColor = BrandRed)
            .clip(RoundedCornerShape(26.dp)).background(BrandRed).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        if (!s.ready) {
            T("ফোনের সব ফাইল দেখা হচ্ছে", 20, Bold, Color.White)
            T("প্রথমবার একটু সময় লাগতে পারে।", 14, color = Color.White)
            Blocks(0f)
            return@Column
        }
        if (done) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(if (s.all.total == 0) "এখনো ফাইল নেই" else "সব নিরাপদ", if (s.all.total == 0) 26 else 38, Bold, Color.White, height = 1.3)
                    T("${nf(s.all.up)}টা ফাইলের কপি আছে", 15, color = Color.White)
                }
                Box(Modifier.size(58.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                    Icon(FbIcons.Tick, null, tint = Safe, modifier = Modifier.size(32.dp))
                }
            }
            Week(s.week)
            Btn("এখনই ব্যাকআপ", icon = FbIcons.Sync, small = true, colors = Color.White to BrandRed, onClick = onRun)
            return@Column
        }
        val part = if (s.all.total == 0) 0f else s.all.up.toFloat() / s.all.total
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                T(if (s.paused) "ব্যাকআপ থামানো আছে" else if (s.current != null) "ব্যাকআপ চলছে" else "ব্যাকআপ বাকি আছে", 18, Bold, Color.White, height = 1.4)
                T("${nf(s.all.total)}টার মধ্যে ${nf(s.all.up)}টা উঠেছে", 14, color = Color.White)
                val line = when {
                    s.current != null && s.speed > 0 -> "গতি ${gb(s.speed)}/সে, ${eta(s.all.bytesLeft, s.speed)}"
                    s.current != null -> "উঠছে…"
                    else -> "${gb(s.all.bytesLeft)} বাকি"
                }
                T(line, 14, color = Color.White)
            }
            // Rounded down: 100% only when nothing is left.
            T(BanglaFormat.percent((part * 100).toInt().coerceAtMost(99)), 46, Bold, Color.White, height = 1.1)
        }
        Blocks(part)
        if (!s.paused && s.current == null && s.why != null) T(s.why, 14, Semi, Color.White, height = 1.5)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!s.paused) Btn("সব থামান", Kind.DARKRED, Modifier.weight(1f), FbIcons.Pause, small = true, onClick = onPause)
            Btn(if (s.paused) "আবার চালান" else "এখনই ব্যাকআপ", modifier = Modifier.weight(1f), icon = FbIcons.Sync, small = true, colors = Color.White to BrandRed, onClick = onRun)
        }
    }
}

fun eta(bytes: Long, speed: Long): String {
    val min = bytes / speed.coerceAtLeast(1) / 60
    return when {
        min < 1 -> BanglaFormat.digits("আর 1 মিনিটের কম")
        min < 60 -> "আর ${nf(min)} মিনিট"
        min < 60 * 48 -> "আর ${nf((min + 30) / 60)} ঘণ্টা"
        else -> "আর ${nf(min / 60 / 24)} দিন"
    }
}

@Composable
private fun Blocks(part: Float) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    val on = (part * 25).toInt()
    repeat(25) { i -> Box(Modifier.weight(1f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(if (i < on) Color.White else BrandRedDark)) }
}

@Composable
private fun Week(l: List<DataUsage>) {
    val days = (6 downTo 0).map { LocalDate.now().minusDays(it.toLong()) }
    val n = days.map { d -> l.firstOrNull { it.date == d.toString() }?.files ?: 0 }
    val max = n.max().coerceAtLeast(1)
    val names = listOf("সোম", "মঙ্গল", "বুধ", "বৃহ", "শুক্র", "শনি", "রবি")
    Row(Modifier.fillMaxWidth().semantics { contentDescription = "গত ৭ দিনে উঠেছে ${nf(n.sum())}টা" }, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        days.forEachIndexed { i, d ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                T(nf(n[i]), 12, Semi, Color.White, lines = 1)
                Box(Modifier.fillMaxWidth().height((4 + 30 * n[i] / max).dp).clip(RoundedCornerShape(5.dp)).background(if (i == 6) Color.White else Color(0xFFE9A3AC)))
                T(names[d.dayOfWeek.value - 1], 12, Semi, Color.White, lines = 1)
            }
        }
    }
}

@Composable
private fun LiveRow(s: HomeState, go: (String) -> Unit) {
    val c = LocalFileBoxColors.current
    val t = s.current
    if (t == null) {
        if (s.lastRun != null) RowsCard {
            RowItem(FbIcons.Clock, Tint.GREEN, "শেষ ব্যাকআপ " + BanglaFormat.ago(s.lastRun), "নতুন কিছু এলে নিজেই উঠবে", last = true, onClick = { go("transfers") })
        }
        return
    }
    FbCard(onClick = { go("transfers") }, pad = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ThumbBox("live:" + t.path, t.name, Modifier.size(52.dp)) { shop.fileboxbd.autobackup.core.media.Thumbs.local(File(t.path)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row {
                    T(t.name, 15, Semi, modifier = Modifier.weight(1f), lines = 1)
                    T(BanglaFormat.percent((t.fraction * 100).toInt()), 15, Semi, c.red)
                }
                Bar(t.fraction)
                T("এখন উঠছে, লাইনে আরও ${nf((s.all.left - 1).coerceAtLeast(0))}টা", 13, color = c.textMuted)
            }
        }
    }
}

@Composable
private fun StorageCard(s: HomeState, go: (String) -> Unit) {
    val c = LocalFileBoxColors.current
    val safe = s.all.bytesUp
    val left = s.all.bytesLeft
    val apps = (s.space.used - safe - left).coerceAtLeast(0)
    val grey = Color(0xFF9BA1AD)
    val empty = if (c.dark) Color(0xFF4A4E58) else Color(0xFFD5D9E0)
    FbCard(gap = 14, pad = PaddingValues(16.dp)) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Column(Modifier.weight(1f)) {
                Small(FbIcons.Phone, "এই ফোনে", c.red)
                T(gb(s.space.free) + " খালি", 22, Bold, height = 1.4)
                T("${gb(s.space.total)}-র ${gb(s.space.used)} ভরা", 13, color = c.textMuted)
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(c.track))
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Small(FbIcons.Cloud, "Telegram-এ", c.green)
                T(gb(s.types.values.sumOf { it.bytes }), 22, Bold, height = 1.4)
                T("${nf(s.types.values.sumOf { it.files })}টা ফাইল", 13, color = c.textMuted)
            }
        }
        val parts = listOf(safe to Safe, left to Amber, apps to grey, s.space.free to empty).filter { it.first > 0 }
        if (parts.isNotEmpty()) Row(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(8.dp)), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            val sum = parts.sumOf { it.first }.toFloat()
            parts.forEach { (b, col) -> Box(Modifier.weight((b / sum).coerceAtLeast(0.02f)).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(col)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) { Legend(Safe, "কপি আছে", gb(safe)); Legend(grey, "অ্যাপ ও অন্যান্য", gb(apps)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) { Legend(Amber, "ওঠেনি", if (left == 0L) "কিছু নেই" else gb(left)); Legend(empty, "খালি", gb(s.space.free)) }
        }
        if (s.freeable > 10L * 1024 * 1024) Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Tint.GREEN.back).padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                T("${gb(s.freeable)} খালি করা যায়", 16, Bold, height = 1.4)
                T("এগুলোর কপি আগেই উঠেছে", 13)
            }
            Btn("খালি করুন", Kind.GREEN, Modifier, small = true) { go("storage") }
        }
    }
}

@Composable
private fun Small(icon: ImageVector, text: String, tint: Color) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
    Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp))
    T(text, 14, Semi, LocalFileBoxColors.current.textMuted)
}

@Composable
private fun Legend(color: Color, text: String, value: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
    Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
    T(text, 13, modifier = Modifier.weight(1f), lines = 1)
    T(value, 13, Semi, lines = 1)
}

private val quick = listOf(
    listOf(Quad(FbIcons.Up, Tint.RED, "ফাইল তুলুন", "upload"), Quad(FbIcons.Down, Tint.BLUE, "ফেরত আনুন", "newphone"), Quad(FbIcons.Chat, Tint.GREEN, "চ্যাট ব্যাকআপ", "whatsapp"), Quad(FbIcons.Papers, Tint.AMBER, "জরুরি কাগজ", "vault")),
    listOf(Quad(FbIcons.Pie, Tint.VIOLET, "স্টোরেজ", "storage"), Quad(FbIcons.Apps, Tint.RED, "অ্যাপ ব্যাকআপ", "apps"), Quad(FbIcons.Trash, Tint.GREY, "রিসাইকেল বিন", "bin"), Quad(FbIcons.Bolt, Tint.BLUE, "ফোন পরিষ্কার", "optimize")),
)

private data class Quad(val icon: ImageVector, val tint: Tint, val text: String, val route: String)

@Composable
private fun Quick(go: (String) -> Unit) = FbCard(pad = PaddingValues(horizontal = 6.dp, vertical = 14.dp), gap = 12) {
    quick.forEach { row ->
        Row {
            row.forEach { q ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { go(q.route) }.padding(vertical = 4.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Badge(q.icon, q.tint, 54.dp)
                    T(q.text, 13, Semi, align = TextAlign.Center, height = 1.35, lines = 2)
                }
            }
        }
    }
}

@Composable
private fun TypesCard(types: Map<MediaType, TypeTotal>, go: (String) -> Unit) {
    val c = LocalFileBoxColors.current
    val rows = listOf(
        listOf(MediaType.PHOTO, "ছবি", FbIcons.Image, Tint.RED, "gallery?f=1"), listOf(MediaType.VIDEO, "ভিডিও", FbIcons.Film, Tint.BLUE, "gallery?f=2"),
        listOf(MediaType.AUDIO, "অডিও", FbIcons.Mic, Tint.AMBER, "gallery?f=4"), listOf(MediaType.DOC, "ডকুমেন্ট", FbIcons.Doc, Tint.GREEN, "files?f=1"),
        listOf(MediaType.OTHER, "অন্যান্য", FbIcons.Box, Tint.GREY, "files?f=4"),
    )
    val max = types.values.maxOfOrNull { it.bytes }?.coerceAtLeast(1) ?: 1
    RowsCard {
        rows.forEachIndexed { i, (type, label, icon, tint, route) ->
            val t = types[type as MediaType] ?: TypeTotal(0, 0)
            Column(Modifier.fillMaxWidth().clickable { go(route as String) }) {
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Badge(icon as ImageVector, tint as Tint)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            T(label as String, 15, Bold)
                            T("  ${nf(t.files)}টা", 13, color = c.textMuted, modifier = Modifier.weight(1f))
                            T(gb(t.bytes), 15, Semi)
                        }
                        Bar(t.bytes.toFloat() / max, tint.front)
                    }
                }
                if (i < rows.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
            }
        }
    }
}
