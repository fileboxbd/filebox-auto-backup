package shop.fileboxbd.autobackup.feature.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.Item

fun routeFor(i: Item) = when (i.type) {
    MediaType.PHOTO -> "viewer"
    MediaType.VIDEO, MediaType.AUDIO -> "player"
    else -> "doc"
}

@Composable
fun RowScope.BarButton(icon: ImageVector, text: String, tint: Color = Color.White, enabled: Boolean = true, onClick: () -> Unit) = Column(
    Modifier.weight(1f).heightIn(min = 54.dp).clip(RoundedCornerShape(14.dp)).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
) {
    val col = if (enabled) tint else tint.copy(alpha = 0.4f)
    Icon(icon, null, tint = col, modifier = Modifier.size(22.dp))
    T(text, 12, Semi, col, lines = 1)
}

/** Sits above the menu: what was done, what is being done, and the buttons for chosen files. */
@Composable
fun ActionBar(shelf: Shelf, extra: (@Composable () -> Unit)? = null) {
    val c = LocalFileBoxColors.current
    var ask by remember { mutableStateOf<List<Item>?>(null) }
    var move by remember { mutableStateOf<List<Item>?>(null) }
    var zip by remember { mutableStateOf<List<Item>?>(null) }
    BackHandler(shelf.choosing) { shelf.clear() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shelf.doing?.let { d ->
            FbCard(pad = PaddingValues(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 10.dp), gap = 4) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Body(d + (shelf.part?.let { " " + BanglaFormat.percent((it * 100).toInt()) } ?: ""), Modifier.weight(1f))
                    LinkText("থামান") { shelf.stop() }
                }
                Box(Modifier.padding(end = 10.dp)) { shelf.part?.let { Bar(it) } ?: BusyBar() }
            }
        }
        shelf.said?.takeIf { it.isNotEmpty() }?.let { s ->
            Note(s, if ("শেষ হয়নি" in s) Tone.WARN else Tone.SAFE) { shelf.said = null }
            LaunchedEffect(s) { kotlinx.coroutines.delay(6000); if (shelf.said == s) shelf.said = null }
        }
        extra?.invoke()
        if (shelf.choosing) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if (c.dark) Color(0xFF2A2C33) else Ink).padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 6.dp)) {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                T("${BanglaFormat.count(shelf.chosen.size.toLong())} বাছা হয়েছে", 15, Bold, Color.White, Modifier.weight(1f))
                T("বাদ দিন", 14, Semi, Color(0xFFFFB3BD), Modifier.clip(RoundedCornerShape(10.dp)).clickable { shelf.clear() }.padding(10.dp))
            }
            val sent = shelf.chosen.filter { it.remote != null }
            Row {
                BarButton(FbIcons.Down, "নামান", enabled = sent.isNotEmpty()) { shelf.download(sent) }
                BarButton(FbIcons.Zip, "ZIP") { zip = shelf.chosen.toList() }
                BarButton(FbIcons.Share, "শেয়ার") { shelf.share(shelf.chosen) }
                BarButton(FbIcons.Folder, "ফোল্ডারে", enabled = sent.isNotEmpty()) { move = sent }
                BarButton(FbIcons.Trash, "মুছুন", enabled = sent.isNotEmpty()) { ask = sent }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
    ask?.let { l -> DeleteAsk(l, onNo = { ask = null }) { shelf.delete(l); ask = null } }
    move?.let { l -> MoveDialog(shelf, l) { move = null } }
    zip?.let { l -> ZipDialog(l, onNo = { zip = null }) { shelf.zip(l, it); zip = null } }
}

@Composable
fun DeleteAsk(l: List<Item>, onNo: () -> Unit, onYes: () -> Unit) = Ask(
    if (l.size == 1) "এটা মুছবেন?" else "${BanglaFormat.count(l.size.toLong())} ফাইল মুছবেন?",
    "Telegram-এর কপি রিসাইকেল বিনে যাবে, ৩০ দিন পর্যন্ত ফেরত আনা যাবে। ফোনে থাকলে ফোনেরটা যেমন আছে তেমনই থাকবে।", "মুছুন", onNo = onNo, onYes = onYes,
)

@Composable
private fun Sheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Dialog(onDismissRequest = onDismiss) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(LocalFileBoxColors.current.card).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
private fun ZipDialog(l: List<Item>, onNo: () -> Unit, onYes: (String) -> Unit) {
    var name by remember { mutableStateOf("FileBox " + BanglaFormat.date(System.currentTimeMillis())) }
    Sheet(onNo) {
        T("ZIP-এর নাম দিন", 19, Bold)
        Field(null, name, "নাম") { name = it.take(60) }
        Muted("${BanglaFormat.count(l.size.toLong())} ফাইল এক ZIP-এ, ফোনের Download ফোল্ডারে থাকবে।")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn("বাতিল", Kind.SOFT, Modifier.weight(1f), small = true, onClick = onNo)
            Btn("ZIP বানান", modifier = Modifier.weight(1f), small = true, enabled = name.isNotBlank()) { onYes(name) }
        }
    }
}

@Composable
fun MoveDialog(shelf: Shelf, l: List<Item>, onDone: () -> Unit) {
    val folders by shelf.folders.collectAsState()
    var fresh by remember { mutableStateOf("") }
    Sheet(onDone) {
        T("কোন ফোল্ডারে রাখবেন?", 19, Bold)
        Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
            folders.forEach { f ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { shelf.move(l, f); onDone() }.padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(FOLDER_COLORS[f.color.coerceIn(0, 7)].second), contentAlignment = Alignment.Center) { Icon(FbIcons.Folder, null, tint = if (f.color == 0) Color.White else Ink, modifier = Modifier.size(21.dp)) }
                    Body(f.name, Modifier.weight(1f))
                }
            }
            if (l.any { it.remote?.folderId != null }) LinkText("ফোল্ডার থেকে বের করুন") { shelf.move(l, null); onDone() }
        }
        Field(null, fresh, "অথবা নতুন ফোল্ডারের নাম") { fresh = it.take(30) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn("বাতিল", Kind.SOFT, Modifier.weight(1f), small = true, onClick = onDone)
            Btn("বানিয়ে রাখুন", modifier = Modifier.weight(1f), small = true, enabled = fresh.isNotBlank()) { shelf.makeFolder(fresh, (folders.size + 1) % 8, false, l); shelf.clear(); onDone() }
        }
    }
}
