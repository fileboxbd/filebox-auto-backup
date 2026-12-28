package shop.fileboxbd.autobackup.core.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val BrandRed = Color(0xFFC8021C)
val BrandRedDark = Color(0xFF8E0114)
val Safe = Color(0xFF006A42)
val SafeLight = Color(0xFFE2F0E9)
val Warning = Color(0xFF7A4200)
val WarningLight = Color(0xFFFFE9C7)

/** Colours the Material scheme has no slot for. Values come from section 10 of the brief. */
@Immutable
data class FileBoxColors(
    val background: Color,
    val card: Color,
    val text: Color,
    val textMuted: Color,
    val folders: List<Color>,
    val folderText: Color,
    val pendingFolder: Color,
    val dark: Boolean,
)

val LightFileBoxColors = FileBoxColors(
    background = Color(0xFFF4F3F3),
    card = Color(0xFFFFFFFF),
    text = Color(0xFF1A1A1A),
    textMuted = Color(0xFF5F5A5B),
    folders = listOf(Color(0xFFFFFFFF), Color(0xFFFBE6E9), Color(0xFFF3C2C9), Color(0xFFE88E9A)),
    folderText = Color(0xFF1A1A1A),
    pendingFolder = WarningLight,
    dark = false,
)

val DarkFileBoxColors = FileBoxColors(
    background = Color(0xFF161314),
    card = Color(0xFF241F20),
    text = Color(0xFFF7F2F2),
    textMuted = Color(0xFFBDB2B4),
    folders = listOf(Color(0xFF362E30), Color(0xFF4A3E41), Color(0xFF6B3A42), Color(0xFF8C2F3C)),
    folderText = Color(0xFFF7F2F2),
    pendingFolder = Color(0xFFF7B84B),
    dark = true,
)

val LocalFileBoxColors = staticCompositionLocalOf { LightFileBoxColors }
