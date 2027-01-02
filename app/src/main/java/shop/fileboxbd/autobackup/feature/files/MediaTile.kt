package shop.fileboxbd.autobackup.feature.files

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.media.MediaType
import shop.fileboxbd.autobackup.core.theme.*
import shop.fileboxbd.autobackup.core.ui.*
import shop.fileboxbd.autobackup.data.Item
import shop.fileboxbd.autobackup.data.Library
import shop.fileboxbd.autobackup.feature.home.gb

/** One square in the gallery. Long press starts choosing. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaTile(i: Item, lib: Library, modifier: Modifier, chosen: Boolean, choosing: Boolean, radius: Dp = 12.dp, onOpen: () -> Unit, onChoose: () -> Unit) {
    val shape = RoundedCornerShape(radius)
    Box(
        modifier.aspectRatio(1f).clip(shape).then(if (chosen) Modifier.border(4.dp, BrandRed, shape) else Modifier)
            .combinedClickable(onClick = { if (choosing) onChoose() else onOpen() }, onLongClick = onChoose),
    ) {
        ThumbBox(i.key, i.path, Modifier.fillMaxSize(), i.name) { lib.thumb(i) }
        if (i.waiting && !choosing) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(21.dp).clip(CircleShape).background(Amber), contentAlignment = Alignment.Center) {
            Icon(FbIcons.Clock, "এখনো ওঠেনি", tint = Ink, modifier = Modifier.size(15.dp))
        }
        if (choosing) Box(
            Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape).background(if (chosen) BrandRed else Color(0x99000000)).border(2.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (chosen) Icon(FbIcons.Tick, null, tint = Color.White, modifier = Modifier.size(13.dp)) }
        if (i.type == MediaType.AUDIO) T(i.name, 11, Semi, modifier = Modifier.align(Alignment.BottomStart).padding(6.dp), lines = 2, height = 1.25)
    }
}

/** A file as a row: coloured mark with its ending, name, size and day. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRow(i: Item, lib: Library, last: Boolean, chosen: Boolean, choosing: Boolean, onOpen: () -> Unit, onChoose: () -> Unit, onStar: (() -> Unit)? = null) {
    val c = LocalFileBoxColors.current
    Column(Modifier.fillMaxWidth().combinedClickable(onClick = { if (choosing) onChoose() else onOpen() }, onLongClick = onChoose)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (i.isPicture) ThumbBox(i.key, i.path, Modifier.size(44.dp)) { lib.thumb(i) } else ExtMark(i.name)
            Column(Modifier.weight(1f)) {
                T(i.name, 15, Semi, lines = 1)
                T(gb(i.size) + (if (i.time > 0) ", " + BanglaFormat.date(i.time) else "") + if (i.waiting) ", এখনো ওঠেনি" else "", 13, color = if (i.waiting) c.amber else c.textMuted, lines = 1)
            }
            when {
                choosing -> TickBox(chosen)
                onStar != null && i.remote != null -> SquareButton(if (i.remote.star) FbIcons.StarSolid else FbIcons.Star, if (i.remote.star) "স্টার তুলুন" else "স্টার দিন", back = Color.Transparent, tint = if (i.remote.star) Color(0xFFD08A00) else c.textMuted, onClick = onStar)
            }
        }
        if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
    }
}

@Composable
fun ExtMark(name: String, size: Dp = 44.dp) {
    val e = name.substringAfterLast('.', "").uppercase()
    val tint = when (e) {
        "PDF" -> Tint.RED
        "DOC", "DOCX", "RTF", "ODT", "TXT" -> Tint.BLUE
        "XLS", "XLSX", "CSV", "ODS" -> Tint.GREEN
        "PPT", "PPTX", "ODP", "MP3", "M4A", "OPUS", "OGG", "AAC", "WAV", "AMR" -> Tint.AMBER
        "APK", "APKS", "ZIP", "RAR" -> Tint.VIOLET
        else -> Tint.GREY
    }
    Box(Modifier.size(size).clip(RoundedCornerShape(13.dp)).background(tint.back), contentAlignment = Alignment.Center) {
        if (e.isEmpty() || e.length > 4) Icon(FbIcons.Doc, null, tint = tint.front, modifier = Modifier.size(22.dp)) else T(e, 12, Bold, tint.front)
    }
}
