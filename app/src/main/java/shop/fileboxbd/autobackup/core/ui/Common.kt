package shop.fileboxbd.autobackup.core.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import shop.fileboxbd.autobackup.core.theme.*

/** All text goes through here: one font, no letter spacing, Bangla-friendly line height. */
@Composable
fun T(
    text: String,
    size: Int = 15,
    weight: FontWeight = FontWeight.Normal,
    color: Color = LocalFileBoxColors.current.text,
    modifier: Modifier = Modifier,
    align: TextAlign? = null,
    lines: Int = Int.MAX_VALUE,
    height: Double = 1.45,
) = Text(
    text, modifier = modifier, color = color, fontSize = size.sp, fontWeight = weight, fontFamily = HindSiliguri,
    lineHeight = height.em, letterSpacing = 0.sp, textAlign = align, maxLines = lines, overflow = TextOverflow.Ellipsis,
)

val Semi = FontWeight.SemiBold
val Bold = FontWeight.Bold

/** A page: title, short line under it, optional back button and action, and scrolling content. */
@Composable
fun FbScreen(
    title: String,
    onBack: (() -> Unit)? = null,
    sub: String? = null,
    scroll: Boolean = true,
    action: (@Composable RowScope.() -> Unit)? = null,
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalFileBoxColors.current
    Column(Modifier.fillMaxSize().background(c.background)) {
        var m = Modifier.weight(1f).fillMaxWidth()
        if (scroll) m = m.verticalScroll(rememberScrollState())
        Column(
            m.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = if (scroll) 20.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PageHead(title, sub, onBack, action)
            content()
        }
        if (bottom != null) {
            Column(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp), content = bottom,
            )
        }
    }
}

@Composable
fun PageHead(title: String, sub: String? = null, onBack: (() -> Unit)? = null, action: (@Composable RowScope.() -> Unit)? = null) {
    val c = LocalFileBoxColors.current
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (onBack != null) SquareButton(FbIcons.Back, "পেছনে যান", onClick = onBack)
        Column(Modifier.weight(1f)) {
            T(title, 22, Bold, height = 1.35)
            if (sub != null) T(sub, 13, color = c.textMuted)
        }
        action?.invoke(this)
    }
}

@Composable
fun SquareButton(icon: ImageVector, label: String, back: Color = LocalFileBoxColors.current.card, tint: Color = LocalFileBoxColors.current.text, onClick: () -> Unit) {
    Box(
        Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(back).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp)) }
}

/** White rounded card with a light shadow. */
@Composable
fun FbCard(
    modifier: Modifier = Modifier,
    background: Color? = null,
    onClick: (() -> Unit)? = null,
    pad: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    gap: Int = 8,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalFileBoxColors.current
    val shape = RoundedCornerShape(22.dp)
    var m = modifier.fillMaxWidth()
    if (background == null && !c.dark) m = m.shadow(3.dp, shape, ambientColor = Color(0x22000000), spotColor = Color(0x22000000))
    m = m.clip(shape).background(background ?: c.card)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m.padding(pad), verticalArrangement = Arrangement.spacedBy(gap.dp), content = content)
}

/** A card that holds rows, with less space above and below. */
@Composable
fun RowsCard(content: @Composable ColumnScope.() -> Unit) = FbCard(pad = PaddingValues(horizontal = 16.dp, vertical = 4.dp), gap = 0, content = content)

@Composable
fun Title(text: String, modifier: Modifier = Modifier) = T(text, 16, Bold, modifier = modifier)

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) = T(text, 14, color = LocalFileBoxColors.current.textMuted, modifier = modifier, height = 1.5)

@Composable
fun Body(text: String, modifier: Modifier = Modifier) = T(text, 15, Semi, modifier = modifier, height = 1.5)

enum class Kind { RED, WHITE, SOFT, GREEN, DEEP, ROSE, DARKRED, AMBER }

@Composable
private fun Kind.colors(): Pair<Color, Color> {
    val c = LocalFileBoxColors.current
    return when (this) {
        Kind.RED -> BrandRed to Color.White
        Kind.WHITE -> c.card to c.text
        Kind.SOFT -> c.soft to c.text
        Kind.GREEN -> Safe to Color.White
        Kind.DEEP -> DeepGreen to Color.White
        Kind.ROSE -> Tint.RED.back to Tint.RED.front
        Kind.DARKRED -> BrandRedDark to Color.White
        Kind.AMBER -> Warning to Color.White
    }
}

@Composable
fun Btn(
    text: String,
    kind: Kind = Kind.RED,
    modifier: Modifier = Modifier.fillMaxWidth(),
    icon: ImageVector? = null,
    enabled: Boolean = true,
    small: Boolean = false,
    colors: Pair<Color, Color>? = null,
    onClick: () -> Unit,
) {
    val c = LocalFileBoxColors.current
    val (bg, fg) = colors ?: kind.colors()
    val on = if (enabled) fg else c.textMuted
    Row(
        modifier.heightIn(min = if (small) 46.dp else 54.dp).clip(RoundedCornerShape(if (small) 14.dp else 17.dp))
            .background(if (enabled) bg else c.track)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (small) 14.dp else 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = on, modifier = Modifier.size(if (small) 18.dp else 20.dp))
        T(text, if (small) 14 else 16, Bold, on, align = TextAlign.Center, height = 1.35)
    }
}

@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) =
    Btn(text, Kind.RED, modifier, enabled = enabled, onClick = onClick)

@Composable
fun QuietButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) =
    Btn(text, Kind.SOFT, modifier, enabled = enabled, small = true, onClick = onClick)

@Composable
fun LinkText(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    T(text, 15, Semi, LocalFileBoxColors.current.red, modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 12.dp))

enum class Tone { SAFE, WARN, NEUTRAL, BRAND }

@Composable
fun Pill(text: String, tone: Tone) {
    val c = LocalFileBoxColors.current
    val (fg, bg) = when (tone) {
        Tone.SAFE -> Tint.GREEN.front to Tint.GREEN.back
        Tone.WARN -> Tint.AMBER.front to Tint.AMBER.back
        Tone.BRAND -> Color.White to BrandRed
        Tone.NEUTRAL -> c.textMuted to c.soft
    }
    T(text, 13, Semi, fg, Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 11.dp, vertical = 4.dp))
}

/** A yellow note (something to know) or a green one (all good). */
@Composable
fun Note(text: String, tone: Tone = Tone.WARN, onClick: (() -> Unit)? = null) {
    val tint = if (tone == Tone.SAFE) Tint.GREEN else Tint.AMBER
    var m = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(tint.back)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Row(m.padding(horizontal = 15.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Icon(if (tone == Tone.SAFE) FbIcons.CheckCircle else FbIcons.Warn, contentDescription = null, tint = tint.front, modifier = Modifier.size(23.dp))
        T(text, 14, Semi, LocalFileBoxColors.current.text, Modifier.weight(1f), height = 1.5)
    }
}

/** Runs [onResume] each time the screen comes back to the front. */
@Composable
fun OnResume(onResume: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val run = androidx.compose.runtime.rememberUpdatedState(onResume)
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) run.value() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
}

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

@Composable
fun activity(): Activity? = LocalContext.current.findActivity()
