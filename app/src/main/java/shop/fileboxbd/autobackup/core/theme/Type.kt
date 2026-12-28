package shop.fileboxbd.autobackup.core.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import shop.fileboxbd.autobackup.R

/** Bangla text. The bundled file also carries Latin letters, so mixed text stays in one font. */
val HindSiliguri = FontFamily(
    Font(R.font.hind_siliguri_400, FontWeight.Normal),
    Font(R.font.hind_siliguri_500, FontWeight.Medium),
    Font(R.font.hind_siliguri_600, FontWeight.SemiBold),
    Font(R.font.hind_siliguri_700, FontWeight.Bold),
)

/** English-only labels such as "Auto Backup". */
val Inter = FontFamily(
    Font(R.font.inter_400, FontWeight.Normal),
    Font(R.font.inter_500, FontWeight.Medium),
    Font(R.font.inter_600, FontWeight.SemiBold),
    Font(R.font.inter_700, FontWeight.Bold),
)

// Bangla needs no letter spacing and a line height of at least 1.35.
private fun bn(size: Int, weight: FontWeight, line: Double = 1.45) = TextStyle(
    fontFamily = HindSiliguri,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.em,
    letterSpacing = 0.sp,
)

val FileBoxTypography = Typography(
    displayLarge = bn(44, FontWeight.Bold, 1.35),
    displayMedium = bn(36, FontWeight.Bold, 1.35),
    headlineMedium = bn(26, FontWeight.Bold, 1.35),
    titleLarge = bn(18, FontWeight.Bold, 1.4),
    titleMedium = bn(16, FontWeight.Bold),
    titleSmall = bn(14, FontWeight.SemiBold),
    bodyLarge = bn(17, FontWeight.Medium, 1.5),
    bodyMedium = bn(14, FontWeight.Normal, 1.5),
    bodySmall = bn(13, FontWeight.Normal, 1.5),
    labelLarge = bn(15, FontWeight.SemiBold),
    labelMedium = bn(13, FontWeight.SemiBold, 1.4),
    labelSmall = bn(12, FontWeight.Medium, 1.4),
)
