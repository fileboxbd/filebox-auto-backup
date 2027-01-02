package shop.fileboxbd.autobackup.feature.gallery

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.media.Source
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.Coverage
import shop.fileboxbd.autobackup.data.Item
import shop.fileboxbd.autobackup.data.Stats
import shop.fileboxbd.autobackup.feature.files.ActionBar
import shop.fileboxbd.autobackup.feature.files.MediaTile
import shop.fileboxbd.autobackup.feature.files.Shelf
import shop.fileboxbd.autobackup.feature.files.routeFor
import shop.fileboxbd.autobackup.feature.home.nf
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

@HiltViewModel
class GalleryViewModel @Inject constructor(val shelf: Shelf, stats: Stats) : ViewModel() {
    val all = shelf.lib.all
    val cover = stats.bySource
}

/** A day, a month or a year of pictures. */
data class Shot(val title: String, val items: List<Item>)

fun groupShots(all: List<Item>, mode: Int, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone)): List<Shot> {
    fun day(i: Item) = Instant.ofEpochMilli(i.time).atZone(zone).toLocalDate()
    return when (mode) {
        0 -> all.groupBy { day(it) }.toSortedMap(reverseOrder()).map { (d, l) ->
            val t = when (d) {
                today -> "আজ"
                today.minusDays(1) -> "গতকাল"
                else -> BanglaFormat.date(l.first().time) + if (d.year == today.year) "" else " " + BanglaFormat.digits(d.year.toString())
            }
            Shot(t, l)
        }
        1 -> all.groupBy { day(it).withDayOfMonth(1) }.toSortedMap(reverseOrder()).map { (d, l) -> Shot(BanglaFormat.date(l.first().time).substringAfter(' ') + " " + BanglaFormat.digits(d.year.toString()), l) }
        else -> all.groupBy { day(it).year }.toSortedMap(reverseOrder()).map { (y, l) -> Shot(BanglaFormat.digits(y.toString()), l) }
    }
}

private val filters = listOf("সব", "ছবি", "ভিডিও", "স্ক্রিনশট", "অডিও")

@Composable
fun GalleryScreen(filter: Int, go: (String) -> Unit, vm: GalleryViewModel = hiltViewModel()) {
    val c = LocalFileBoxColors.current
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var f by rememberSaveable { mutableIntStateOf(filter.coerceIn(0, 4)) }
    var year by rememberSaveable { mutableStateOf<String?>(null) }
    val all by vm.all.collectAsState()
    val cover by vm.cover.collectAsState()
    val groups by produceState<List<Shot>?>(null, all, f, mode, year) {
        val a = all
        value = if (a == null) null else withContext(Dispatchers.Default) {
            val l = a.filter { i ->
                i.source == Source.GALLERY && when (f) {
                    0 -> i.type != MediaType.AUDIO
                    1 -> i.type == MediaType.PHOTO
                    2 -> i.type == MediaType.VIDEO
                    3 -> i.isPicture && i.path.contains("screenshot", ignoreCase = true)
                    else -> i.type == MediaType.AUDIO
                }
            }
            groupShots(l, mode)
        }
    }
    val shelf = vm.shelf
    DisposableEffect(Unit) { onDispose { shelf.clear() } }
    val flat = remember(groups) { groups.orEmpty().flatMap { it.items } }
    val open = { i: Item -> shelf.show(flat, i); go(routeFor(i)) }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            item {
                val g = cover[Source.GALLERY] ?: Coverage()
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PageHead("গ্যালারি", "${nf(g.up)}টা উঠেছে, " + if (g.left == 0) "কিছু বাকি নেই" else "${nf(g.left)}টা বাকি") { SquareButton(FbIcons.Search, "ছবি খুঁজুন") { go("files") } }
                    Segments(listOf("দিন", "মাস", "বছর"), mode) { mode = it; year = null }
                    ChipRow(filters, f) { f = it }
                    Spacer(Modifier.height(1.dp))
                }
            }
            val g = groups
            when {
                g == null -> item { BusyBar() }
                g.isEmpty() -> item { Empty(FbIcons.Image, "এখানে এখনো কিছু নেই", "ফোনের ছবি আর ভিডিও উঠতে শুরু করলে এখানে দেখা যাবে।") }
                mode == 2 && year == null -> items(g, key = { it.title }) { y ->
                    FbCard(onClick = { year = y.title }, pad = PaddingValues(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Row(Modifier.width(150.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                y.items.take(3).forEach { i -> ThumbBox(i.key, i.path, Modifier.weight(1f).aspectRatio(1f)) { shelf.lib.thumb(i) } }
                                repeat(3 - y.items.size.coerceAtMost(3)) { Spacer(Modifier.weight(1f)) }
                            }
                            Column(Modifier.weight(1f)) { T(y.title, 23, Bold); T("${nf(y.items.size)}টা", 14, color = c.textMuted) }
                            Icon(FbIcons.Next, null, tint = c.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                else -> g.filter { mode != 2 || it.title == year }.forEach { s -> shots(s, if (mode == 0) 4 else 5, big = mode == 0, shelf, open, if (mode == 2) ({ year = null }) else null) }
            }
        }
        ActionBar(shelf)
    }
}

/** Title, then rows. On the day view the newest picture is shown large beside four small ones. */
private fun LazyListScope.shots(s: Shot, cols: Int, big: Boolean, shelf: Shelf, open: (Item) -> Unit, back: (() -> Unit)?) {
    item(key = "h" + s.title) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            T(s.title, 16, Bold, modifier = Modifier.weight(1f))
            if (back != null) LinkText("সব বছর", onClick = back) else T("${nf(s.items.size)}টা", 13, color = LocalFileBoxColors.current.textMuted)
        }
    }
    var rest = s.items
    if (big && rest.size >= 5) {
        val first = rest.take(5)
        rest = rest.drop(5)
        item(key = "b" + first[0].key) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Tile(first[0], shelf, Modifier.weight(1f), open)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    first.drop(1).chunked(2).forEach { two -> Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { two.forEach { Tile(it, shelf, Modifier.weight(1f), open) } } }
                }
            }
        }
    }
    items(rest.chunked(cols), key = { it[0].key }) { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            row.forEach { Tile(it, shelf, Modifier.weight(1f), open) }
            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Tile(i: Item, shelf: Shelf, m: Modifier, open: (Item) -> Unit) =
    MediaTile(i, shelf.lib, m, shelf.isChosen(i), shelf.choosing, onOpen = { open(i) }, onChoose = { shelf.flip(i) })
