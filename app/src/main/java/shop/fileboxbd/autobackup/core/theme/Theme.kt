package shop.fileboxbd.autobackup.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightScheme = lightColorScheme(
    primary = BrandRed,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFBE3E6),
    onPrimaryContainer = BrandRedDark,
    secondary = Safe,
    onSecondary = Color.White,
    background = LightFileBoxColors.background,
    onBackground = LightFileBoxColors.text,
    surface = LightFileBoxColors.card,
    onSurface = LightFileBoxColors.text,
    surfaceVariant = LightFileBoxColors.background,
    onSurfaceVariant = LightFileBoxColors.textMuted,
    surfaceContainerHigh = Color.White,
    surfaceContainer = Color.White,
    error = BrandRedDark,
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFD8203A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF4A1820),
    onPrimaryContainer = Color(0xFFF7F2F2),
    secondary = Color(0xFF7FD3A8),
    onSecondary = Color(0xFF00391F),
    background = DarkFileBoxColors.background,
    onBackground = DarkFileBoxColors.text,
    surface = DarkFileBoxColors.card,
    onSurface = DarkFileBoxColors.text,
    surfaceVariant = DarkFileBoxColors.card,
    onSurfaceVariant = DarkFileBoxColors.textMuted,
    surfaceContainerHigh = DarkFileBoxColors.card,
    surfaceContainer = DarkFileBoxColors.card,
    error = Color(0xFFFFB3B8),
)

val FileBoxShapes = Shapes(
    small = RoundedCornerShape(15.dp),  // buttons
    medium = RoundedCornerShape(20.dp), // cards
    large = RoundedCornerShape(24.dp),
)

/** Pages that are dark whatever the theme is (photo, player, PIN) say so while they are open. */
object NightPages {
    private var open by androidx.compose.runtime.mutableIntStateOf(0)
    val on: Boolean get() = open > 0

    @Composable
    fun Here() = androidx.compose.runtime.DisposableEffect(Unit) { open++; onDispose { open-- } }
}

/** Own theme, no dynamic colour. Follows the phone's dark mode setting. */
@Composable
fun FileBoxTheme(dark: Boolean = shop.fileboxbd.autobackup.core.AppPrefs.isDark(isSystemInDarkTheme()), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFileBoxColors provides if (dark) DarkFileBoxColors else LightFileBoxColors) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = FileBoxTypography,
            shapes = FileBoxShapes,
            content = content,
        )
    }
}
