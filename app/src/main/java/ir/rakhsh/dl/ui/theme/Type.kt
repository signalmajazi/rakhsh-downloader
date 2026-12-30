package ir.rakhsh.dl.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ir.rakhsh.dl.R

val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

private val base = Typography()

/**
 * Vazirmatn everywhere, plus a few deliberate touches for Persian:
 * headings sit at SemiBold (Bold was too heavy on glass cards), labels at Medium, and
 * line heights are a little roomier than Material defaults so descenders and dots never clip.
 */
private fun TextStyle.vazir(weight: FontWeight, lineHeightSp: Float, sizeSp: Float) = copy(
    fontFamily = Vazirmatn,
    fontWeight = weight,
    letterSpacing = 0.sp,
    lineHeight = lineHeightSp.sp,
    fontSize = sizeSp.sp,
)

val RakhshTypography = Typography(
    displayLarge = base.displayLarge.vazir(FontWeight.SemiBold, 72f, 52f),
    displayMedium = base.displayMedium.vazir(FontWeight.SemiBold, 60f, 42f),
    displaySmall = base.displaySmall.vazir(FontWeight.SemiBold, 50f, 34f),
    headlineLarge = base.headlineLarge.vazir(FontWeight.SemiBold, 44f, 30f),
    headlineMedium = base.headlineMedium.vazir(FontWeight.SemiBold, 40f, 26f),
    headlineSmall = base.headlineSmall.vazir(FontWeight.SemiBold, 36f, 24f),
    titleLarge = base.titleLarge.vazir(FontWeight.SemiBold, 32f, 21f),
    titleMedium = base.titleMedium.vazir(FontWeight.SemiBold, 26f, 16f),
    titleSmall = base.titleSmall.vazir(FontWeight.Medium, 22f, 14f),
    bodyLarge = base.bodyLarge.vazir(FontWeight.Normal, 26f, 16f),
    bodyMedium = base.bodyMedium.vazir(FontWeight.Normal, 23f, 14f),
    bodySmall = base.bodySmall.vazir(FontWeight.Normal, 19f, 12f),
    labelLarge = base.labelLarge.vazir(FontWeight.SemiBold, 21f, 14f),
    labelMedium = base.labelMedium.vazir(FontWeight.Medium, 18f, 12f),
    labelSmall = base.labelSmall.vazir(FontWeight.Medium, 16f, 11f),
)
