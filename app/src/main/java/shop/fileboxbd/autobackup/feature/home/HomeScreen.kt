package shop.fileboxbd.autobackup.feature.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.material3.TextButton
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import shop.fileboxbd.autobackup.R
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.BrandRedDark
import shop.fileboxbd.autobackup.core.theme.Inter
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.ui.FbIcons

/** Stage 0: the home screen with no backup yet. Real numbers arrive in stage 1 onward. */
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    onTelegramTest: () -> Unit = {},
    onSettings: () -> Unit = {},
    onProof: () -> Unit = {},
    onFreeSpace: () -> Unit = {},
    onTransfers: () -> Unit = {},
    onFiles: (String?) -> Unit = {},
    onNewPhone: () -> Unit = {},
    vm: HomeViewModel = hiltViewModel(),
) {
    val searching by vm.searching.collectAsState()
    val onSd by vm.onSd.collectAsState()
    val problems by vm.problems.collectAsState()
    val live by vm.current.collectAsState()
    val c = LocalFileBoxColors.current
    val safe by vm.safe.collectAsState()
    val pending by vm.pending.collectAsState()
    val byKind by vm.byKind.collectAsState()
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) vm.refresh() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    fun n(kind: String) = byKind.filter { it.kind == kind }.sumOf { it.count }.toLong()
    val counts = listOf(n("camera"), vm.waMedia.toLong(), n("screenshot"), n("document"))
    val (title, sub) = when {
        pending.files > 0 && safe.files > 0 -> "ব্যাকআপ চলছে" to "${BanglaFormat.count(pending.files.toLong())} ফাইল ওঠা বাকি, ${BanglaFormat.size(pending.bytes)}"
        pending.files > 0 -> "শুরু হচ্ছে" to "${BanglaFormat.count(pending.files.toLong())} ফাইল ওঠা বাকি"
        safe.files > 0 -> "সব নিরাপদ" to "${BanglaFormat.count(safe.files.toLong())} ফাইল, ${BanglaFormat.size(safe.bytes)}"
        else -> "Telegram যুক্ত" to "অটো ব্যাকআপ চালু করলে ফাইল উঠতে শুরু করবে"
    }
    val note = when (vm.lastOutcome) {
        "WAIT_WIFI" -> "Wi-Fi পেলে বাকিটা উঠবে"
        "BUDGET_USED" -> "আজকের MB শেষ। Wi-Fi পেলে বাকিটা উঠবে"
        "LOGGED_OUT" -> "Telegram থেকে লগআউট হয়ে গেছে, ব্যাকআপ থেমে আছে"
        "NO_PERMISSION" -> "ফোল্ডার পড়ার অনুমতি নেই"
        "FLOOD_WAIT" -> "Telegram একটু থামতে বলেছে, নিজেই আবার শুরু হবে"
        "NO_SPACE" -> "বড় ফাইল তুলতে অন্তত ৫০০ MB খালি লাগবে"
        else -> vm.lastRun?.let { "শেষ ব্যাকআপ ${BanglaFormat.dateTime(it)}" } ?: "Telegram-এ লগইন হয়েছে"
    }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TopRow(onSettings)
        FolderTiles(counts) { onFiles(it) }
        Box(Modifier.clickable { if (pending.files > 0) onTransfers() else onFiles(null) }) { StatusBox(title, sub, note) }
        HalfCard(
            if (vm.sdOn && onSd > 0) "দুই জায়গায় কপি" else "এক জায়গায় কপি আছে",
            if (vm.sdOn && onSd > 0) "Telegram ও SD কার্ড" else "শুধু আপনার Telegram-এ",
            "প্রমাণ দেখুন", Color(0xFF006A42), Modifier.fillMaxWidth(), onProof,
        )
        if (searching) Text("Telegram-এ আগের ব্যাকআপ খোঁজা হচ্ছে…", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        if (vm.otherPhone) {
            shop.fileboxbd.autobackup.core.ui.Note("আগের ফোনের ব্যাকআপ পাওয়া গেছে। এই ফোনে আনতে চাপুন") {
                vm.newPhoneSeen()
                onNewPhone()
            }
        }
        val warn = when {
            !vm.access -> "ফোল্ডার পড়ার অনুমতি নেই, ব্যাকআপ থেমে আছে"
            vm.lastOutcome == "LOGGED_OUT" -> "Telegram থেকে লগআউট হয়ে গেছে, ব্যাকআপ থেমে আছে"
            problems.isNotEmpty() -> "${BanglaFormat.count(problems.size.toLong())} ফাইল আটকে আছে"
            vm.lowSpace -> "ফোনে জায়গা কম। বড় ফাইল তুলতে অন্তত ৫০০ MB খালি লাগবে"
            vm.lastOutcome == "BUDGET_USED" -> "আজকের MB শেষ। Wi-Fi পেলে বাকিটা উঠবে"
            else -> null
        }
        if (warn != null) {
            shop.fileboxbd.autobackup.core.ui.Note(warn) {
                when {
                    !vm.access || vm.lastOutcome == "BUDGET_USED" -> onSettings()
                    vm.lowSpace && problems.isEmpty() -> onFreeSpace()
                    else -> onTransfers()
                }
            }
        }
        live?.let { t ->
            shop.fileboxbd.autobackup.core.ui.Note(
                "এখন উঠছে: ${t.name}, ${BanglaFormat.percent((t.fraction * 100).toInt())}",
                shop.fileboxbd.autobackup.core.ui.Tone.SAFE, onTransfers,
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (vm.autoOn) "পরেরটা নিজে নিজে চলবে, ফোন চার্জে আর Wi-Fi-তে থাকলে রাতে বড় ফাইল" else "অটো ব্যাকআপ এখনো চালু হয়নি",
                style = MaterialTheme.typography.bodyMedium,
                color = c.textMuted,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = { if (vm.autoOn) vm.runNow() else onSettings() },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (c.dark) Color(0xFFF7F2F2) else Color(0xFF1A1A1A),
                    contentColor = if (c.dark) Color(0xFF1A1A1A) else Color.White,
                ),
            ) {
                Text(if (vm.autoOn) (if (vm.started) "চলছে" else "এখনই করুন") else "চালু করুন", style = MaterialTheme.typography.labelLarge)
            }
        }
        TextButton(onClick = onTransfers) { Text("ট্রান্সফার দেখুন", color = c.textMuted) }
    }
}

@Composable
private fun TopRow(onSettings: () -> Unit) {
    val c = LocalFileBoxColors.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Image(
            painter = painterResource(R.drawable.fb_logo),
            contentDescription = "FileBox",
            modifier = Modifier.size(36.dp).clip(CircleShape),
        )
        Text(
            "Auto Backup",
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = Inter, fontWeight = FontWeight.Bold),
            color = c.text,
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(c.card)
                .clickable(onClick = onSettings)
                .semantics { contentDescription = "ডেটা আর সময়ের নিয়ম" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(FbIcons.Tune, contentDescription = null, tint = c.text, modifier = Modifier.size(21.dp))
        }
    }
}

/** Four folders like an app's own folders: tap one to see its files (owner's request, 29 Dec). */
@Composable
private fun FolderTiles(counts: List<Long>, onOpen: (String) -> Unit) {
    val c = LocalFileBoxColors.current
    val tiles = listOf(
        Triple("ক্যামেরা", FbIcons.Camera, "CAMERA"),
        Triple("WhatsApp", FbIcons.Chat, "WHATSAPP"),
        Triple("স্ক্রিনশট", FbIcons.Screenshot, "SCREENSHOT"),
        Triple("ডকুমেন্ট", FbIcons.Doc, "DOCUMENT"),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.forEachIndexed { i, (label, icon, key) ->
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(c.card).clickable { onOpen(key) }
                    .padding(vertical = 12.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(c.folders[minOf(i + 1, 3)]),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, contentDescription = null, tint = if (c.dark) Color.White else BrandRedDark, modifier = Modifier.size(26.dp)) }
                Text(label, style = MaterialTheme.typography.labelMedium, color = c.text, maxLines = 1)
                Text(BanglaFormat.number(counts[i]), style = MaterialTheme.typography.titleSmall, color = c.textMuted)
            }
        }
    }
}

/** The red box: is everything safe. */
@Composable
private fun StatusBox(title: String, sub: String, note: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(BrandRed)
            .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(width = 96.dp, height = 20.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(BrandRedDark),
        )
        Text(
            title,
            style = MaterialTheme.typography.displaySmall,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 14.dp),
        )
        Text(sub, style = MaterialTheme.typography.bodyLarge, color = Color.White, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(FbIcons.CheckCircle, contentDescription = null, tint = Color(0xFF006A42), modifier = Modifier.size(24.dp))
            Text(note, style = MaterialTheme.typography.titleSmall, color = Color(0xFF1A1A1A), modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun HalfCard(title: String, sub: String, action: String, actionColor: Color, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalFileBoxColors.current
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(c.card).clickable(onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = c.text)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        Text(action, style = MaterialTheme.typography.labelLarge, color = actionColor, modifier = Modifier.padding(top = 4.dp))
    }
}
