package shop.fileboxbd.autobackup.core.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.Safe
import shop.fileboxbd.autobackup.core.theme.SafeLight
import shop.fileboxbd.autobackup.core.theme.Warning
import shop.fileboxbd.autobackup.core.theme.WarningLight

/** A screen with a title row (and a back button when [onBack] is given) and scrolling content. */
@Composable
fun FbScreen(title: String, onBack: (() -> Unit)? = null, action: (@Composable RowScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalFileBoxColors.current
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onBack != null) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(c.card).clickable(onClick = onBack)
                        .semantics { contentDescription = "পেছনে" },
                    contentAlignment = Alignment.Center,
                ) { Icon(FbIcons.Back, contentDescription = null, tint = c.text, modifier = Modifier.size(22.dp)) }
            }
            Text(title, style = MaterialTheme.typography.headlineSmall, color = c.text, modifier = Modifier.weight(1f))
            action?.invoke(this)
        }
        content()
    }
}

@Composable
fun FbCard(modifier: Modifier = Modifier, background: Color? = null, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalFileBoxColors.current
    var m = modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(background ?: c.card)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
}

@Composable
fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, color = LocalFileBoxColors.current.text)

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = LocalFileBoxColors.current.textMuted, modifier = modifier)

@Composable
fun Body(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.bodyLarge, color = LocalFileBoxColors.current.text, modifier = modifier)

@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.heightIn(min = 52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = BrandRed, contentColor = Color.White),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

@Composable
fun DarkButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalFileBoxColors.current
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (c.dark) Color(0xFFF7F2F2) else Color(0xFF1A1A1A),
            contentColor = if (c.dark) Color(0xFF1A1A1A) else Color.White,
        ),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

@Composable
fun QuietButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    val c = LocalFileBoxColors.current
    OutlinedButton(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(14.dp), modifier = modifier.heightIn(min = 48.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) c.text else c.textMuted)
    }
}

enum class Tone { SAFE, WARN, NEUTRAL, BRAND }

@Composable
fun Pill(text: String, tone: Tone) {
    val c = LocalFileBoxColors.current
    val (fg, bg) = when (tone) {
        Tone.SAFE -> Safe to SafeLight
        Tone.WARN -> Warning to WarningLight
        Tone.BRAND -> Color.White to BrandRed
        Tone.NEUTRAL -> c.textMuted to c.background
    }
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = fg,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** A yellow note (warnings) or green note (all good). */
@Composable
fun Note(text: String, tone: Tone = Tone.WARN, onClick: (() -> Unit)? = null) {
    val (fg, bg) = when (tone) {
        Tone.SAFE -> Safe to SafeLight
        else -> Warning to WarningLight
    }
    var m = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Row(m.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = fg, modifier = Modifier.weight(1f))
        if (onClick != null) Icon(FbIcons.Next, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
    }
}

/** Selectable chip used for filters and choices. */
@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalFileBoxColors.current
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) Color.White else c.text,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) BrandRed else c.card)
            .border(1.dp, if (selected) BrandRed else c.textMuted.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 14.dp, vertical = 11.dp),
    )
}

/** Runs [onResume] each time the screen comes back to the front. */
@Composable
fun OnResume(onResume: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) onResume() }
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
