package shop.fileboxbd.autobackup.core.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import shop.fileboxbd.autobackup.core.theme.*

@Composable
fun Badge(icon: ImageVector, tint: Tint, size: Dp = 42.dp) = Box(
    Modifier.size(size).clip(RoundedCornerShape(size * 0.31f)).background(tint.back), contentAlignment = Alignment.Center,
) { Icon(icon, contentDescription = null, tint = tint.front, modifier = Modifier.size(size * 0.53f)) }

/** Icon, two lines of text and something at the end. */
@Composable
fun RowItem(
    icon: ImageVector, tint: Tint, title: String, sub: String?,
    last: Boolean = false, onClick: (() -> Unit)? = null, end: (@Composable () -> Unit)? = null,
) {
    val c = LocalFileBoxColors.current
    Column(if (onClick != null) Modifier.fillMaxWidth().clickable(onClick = onClick) else Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Badge(icon, tint)
            Column(Modifier.weight(1f)) {
                T(title, 15, Semi)
                if (!sub.isNullOrEmpty()) T(sub, 13, color = c.textMuted)
            }
            if (end != null) end() else if (onClick != null) Icon(FbIcons.Next, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(17.dp))
        }
        if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
    }
}

@Composable
fun Toggle(on: Boolean, label: String, onChange: (Boolean) -> Unit) {
    val c = LocalFileBoxColors.current
    val x by animateDpAsState(if (on) 26.dp else 4.dp, label = "toggle")
    Box(
        Modifier.size(54.dp, 44.dp).clickable(role = Role.Switch) { onChange(!on) }.semantics { contentDescription = label; selected = on },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.size(54.dp, 32.dp).clip(RoundedCornerShape(16.dp)).background(if (on) Safe else if (c.dark) Color(0xFF5A5F6B) else Color(0xFFB9BEC8)), contentAlignment = Alignment.CenterStart) {
            Box(Modifier.offset(x = x).size(24.dp).clip(CircleShape).background(Color.White))
        }
    }
}

@Composable
fun ToggleRow(icon: ImageVector, tint: Tint, title: String, sub: String?, on: Boolean, last: Boolean = false, onChange: (Boolean) -> Unit) =
    RowItem(icon, tint, title, sub, last) { Toggle(on, title, onChange) }

/** One of a few, side by side. */
@Composable
fun Segments(options: List<String>, chosen: Int, onPick: (Int) -> Unit) {
    val c = LocalFileBoxColors.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.track).padding(4.dp)) {
        options.forEachIndexed { i, o ->
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(13.dp))
                    .background(if (i == chosen) (if (c.dark) Color(0xFF5A5F6B) else Color.White) else Color.Transparent)
                    .clickable(role = Role.Tab) { onPick(i) }.semantics { selected = i == chosen }.padding(horizontal = 4.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) { T(o, 14, Semi, align = TextAlign.Center, height = 1.3) }
        }
    }
}

@Composable
fun Chip(text: String, on: Boolean, onCard: Boolean = false, onClick: () -> Unit) {
    val c = LocalFileBoxColors.current
    val dark = if (c.dark) Color(0xFFF4F4F6) else Ink
    Box(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(if (onCard) 14.dp else 22.dp)).background(if (on) dark else if (onCard) c.soft else c.card)
            .clickable(role = Role.Button, onClick = onClick).semantics { selected = on }.padding(horizontal = 15.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { T(text, 14, Semi, if (on) (if (c.dark) Ink else Color.White) else c.text) }
}

@Composable
fun ChipRow(options: List<String>, chosen: Int, onPick: (Int) -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, o -> Chip(o, i == chosen) { onPick(i) } }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipWrap(options: List<String>, chosen: Int, onPick: (Int) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, o -> Chip(o, i == chosen, onCard = true) { onPick(i) } }
    }

@Composable
fun Bar(part: Float, color: Color = BrandRed, height: Dp = 6.dp, track: Color = LocalFileBoxColors.current.track) =
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)).background(track)) {
        Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(height / 2)).background(color))
    }

/** Moves while the length of the job is unknown. */
@Composable
fun BusyBar() = androidx.compose.material3.LinearProgressIndicator(
    color = BrandRed, trackColor = LocalFileBoxColors.current.track, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
)

@Composable
fun SectionHead(text: String, link: String? = null, onLink: () -> Unit = {}) =
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(text, 18, Bold, modifier = Modifier.weight(1f))
        if (link != null) LinkText(link, onClick = onLink)
    }

@Composable
fun SmallLine(icon: ImageVector, text: String, tint: Color = LocalFileBoxColors.current.green) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Muted(text, Modifier.weight(1f))
    }

@Composable
fun Field(
    label: String?, value: String, hint: String, modifier: Modifier = Modifier,
    icon: ImageVector? = null, prefix: String? = null, keyboard: KeyboardType = KeyboardType.Text,
    hide: VisualTransformation = VisualTransformation.None, lines: Int = 1, onChange: (String) -> Unit,
) {
    val c = LocalFileBoxColors.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) T(label, 14, Semi)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(16.dp)).background(c.card)
                .border(2.dp, if (c.dark) Color(0xFF5A5F6B) else Color(0xFFC4C9D2), RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(21.dp))
            if (prefix != null) T(prefix, 17, Semi)
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) T(hint, 16, color = c.textMuted, lines = 1)
                BasicTextField(
                    value, onChange, singleLine = lines == 1, minLines = lines,
                    textStyle = TextStyle(color = c.text, fontSize = 17.sp, fontFamily = HindSiliguri),
                    cursorBrush = SolidColor(c.red), keyboardOptions = KeyboardOptions(keyboardType = keyboard), visualTransformation = hide,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label ?: hint },
                )
            }
        }
    }
}

@Composable
fun SearchField(value: String, hint: String, onChange: (String) -> Unit) {
    val c = LocalFileBoxColors.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(16.dp)).background(c.card).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(FbIcons.Search, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) T(hint, 15, color = c.textMuted, lines = 1)
            BasicTextField(
                value, onChange, singleLine = true, textStyle = TextStyle(color = c.text, fontSize = 15.sp, fontFamily = HindSiliguri),
                cursorBrush = SolidColor(c.red), modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint },
            )
        }
        if (value.isNotEmpty()) Icon(FbIcons.Close, contentDescription = "মুছুন", tint = c.textMuted, modifier = Modifier.size(34.dp).clip(CircleShape).clickable { onChange("") }.padding(8.dp))
    }
}

/** Round mark for "chosen". */
@Composable
fun TickBox(on: Boolean, size: Dp = 27.dp) {
    val c = LocalFileBoxColors.current
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.33f)).background(if (on) BrandRed else Color.Transparent)
            .border(2.dp, if (on) BrandRed else c.textMuted, RoundedCornerShape(size * 0.33f)),
        contentAlignment = Alignment.Center,
    ) { if (on) Icon(FbIcons.Tick, contentDescription = "বাছা", tint = Color.White, modifier = Modifier.size(size * 0.6f)) }
}

@Composable
fun Empty(icon: ImageVector, title: String, sub: String? = null) = Column(
    Modifier.fillMaxWidth().padding(vertical = 44.dp, horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    Badge(icon, Tint.GREY, 68.dp)
    T(title, 17, Bold, align = TextAlign.Center)
    if (sub != null) T(sub, 14, color = LocalFileBoxColors.current.textMuted, align = TextAlign.Center, height = 1.5)
}

/** The app's own question before something that cannot be undone. */
@Composable
fun Ask(title: String, text: String, yes: String, danger: Boolean = true, onNo: () -> Unit, onYes: () -> Unit) {
    val c = LocalFileBoxColors.current
    androidx.compose.ui.window.Dialog(onDismissRequest = onNo) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(c.card).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            T(title, 19, Bold)
            T(text, 15, color = c.textMuted, height = 1.55)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                Btn("না", Kind.SOFT, Modifier.weight(1f), small = true, onClick = onNo)
                Btn(yes, if (danger) Kind.RED else Kind.GREEN, Modifier.weight(1f), small = true, onClick = onYes)
            }
        }
    }
}

/** A folder drawn as a folder. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderTile(title: String, sub: String, color: Int, modifier: Modifier = Modifier, height: Dp = 104.dp, onClick: (() -> Unit)? = null, onLong: (() -> Unit)? = null) {
    val (body, tab, ink) = FOLDER_COLORS[color.coerceIn(0, FOLDER_COLORS.lastIndex)]
    Box(modifier.height(height).then(if (onClick != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onLong) else Modifier)) {
        Box(Modifier.fillMaxWidth(0.54f).height(32.dp).clip(RoundedCornerShape(topStart = 13.dp, topEnd = 13.dp)).background(tab))
        Column(
            Modifier.padding(top = 14.dp).fillMaxSize().clip(RoundedCornerShape(6.dp, 17.dp, 17.dp, 17.dp)).background(body).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            T(title, 16, FontWeight.Bold, ink, lines = 2, height = 1.3)
            T(sub, 13, color = ink)
        }
    }
}
