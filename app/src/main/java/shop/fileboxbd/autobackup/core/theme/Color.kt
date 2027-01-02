package shop.fileboxbd.autobackup.core.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val BrandRed = Color(0xFFB90019)
val BrandRedDark = Color(0xFF8A0012)
val Safe = Color(0xFF0B7A4B)
val SafeLight = Color(0xFFE4F2EB)
val DeepGreen = Color(0xFF07402B)
val Warning = Color(0xFF8A5200)
val WarningLight = Color(0xFFFFEFCF)
val Amber = Color(0xFFF0A31C)
val Ink = Color(0xFF17181C)

/** Colours the Material scheme has no slot for (design of 2 Jan). */
@Immutable
data class FileBoxColors(
    val background: Color,
    val card: Color,
    val text: Color,
    val textMuted: Color,
    val line: Color,
    val soft: Color,
    val track: Color,
    /** Red and green that stay readable as text on this background. */
    val red: Color,
    val green: Color,
    val amber: Color,
    val dark: Boolean,
)

val LightFileBoxColors = FileBoxColors(
    background = Color(0xFFF2F3F5), card = Color.White, text = Ink, textMuted = Color(0xFF565A63),
    line = Color(0xFFECEEF1), soft = Color(0xFFF2F3F5), track = Color(0xFFE2E5EA),
    red = BrandRed, green = Safe, amber = Warning, dark = false,
)

val DarkFileBoxColors = FileBoxColors(
    background = Color(0xFF101114), card = Color(0xFF1C1E23), text = Color(0xFFF4F4F6), textMuted = Color(0xFFB4B8C2),
    line = Color(0xFF33363E), soft = Color(0xFF2A2C33), track = Color(0xFF33363E),
    red = Color(0xFFFF8D9A), green = Color(0xFF5FD3A0), amber = Color(0xFFF5B84A), dark = true,
)

val LocalFileBoxColors = staticCompositionLocalOf { LightFileBoxColors }

/** The coloured squares behind icons. */
enum class Tint(private val bg: Long, private val fg: Long, private val darkBg: Long, private val darkFg: Long) {
    RED(0xFFFBE3E6, 0xFFB90019, 0xFF4A1820, 0xFFFF8D9A),
    GREEN(0xFFE4F2EB, 0xFF0B7A4B, 0xFF12382A, 0xFF5FD3A0),
    BLUE(0xFFE0E9FA, 0xFF2458B8, 0xFF1B2D52, 0xFF9DBDFF),
    AMBER(0xFFFFEFCF, 0xFF8A5200, 0xFF43300C, 0xFFF5B84A),
    VIOLET(0xFFEAE4F8, 0xFF5B3DA8, 0xFF33264F, 0xFFC6B4FF),
    GREY(0xFFECEEF1, 0xFF17181C, 0xFF33363E, 0xFFF4F4F6);

    val back: Color @Composable get() = Color(if (LocalFileBoxColors.current.dark) darkBg else bg)
    val front: Color @Composable get() = Color(if (LocalFileBoxColors.current.dark) darkFg else fg)
}

/** Colours a person can give to a folder: body, tab, text. */
val FOLDER_COLORS = listOf(
    Triple(Color(0xFFB90019), Color(0xFF8A0012), Color.White),
    Triple(Color(0xFFCFDDF7), Color(0xFFA9C2EE), Color(0xFF14274D)),
    Triple(Color(0xFFF7DDA6), Color(0xFFEBC26C), Color(0xFF3D2A00)),
    Triple(Color(0xFFCDE9DB), Color(0xFF9DD2B8), Color(0xFF07402B)),
    Triple(Color(0xFFDED4F4), Color(0xFFBFAEE8), Color(0xFF2E1B66)),
    Triple(Color(0xFFF8D0DA), Color(0xFFEEA7B9), Color(0xFF5C0F26)),
    Triple(Color(0xFFF9D3B8), Color(0xFFEFAF83), Color(0xFF4F2303)),
    Triple(Color(0xFFD9DDE4), Color(0xFFB7BEC9), Color(0xFF17181C)),
)
