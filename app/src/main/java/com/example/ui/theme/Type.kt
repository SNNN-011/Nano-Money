package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

// Fredoka is bundled with its SIL license. System text follows accessibility settings.
val Fredoka = FontFamily(Font(R.font.fredoka_bold, FontWeight.Bold))
val SerifFamily = Fredoka
val InterFamily = FontFamily.SansSerif
val SansFamily = FontFamily.SansSerif
val MonoFamily = FontFamily.SansSerif

private fun heading(size: Int) = TextStyle(fontFamily = Fredoka, fontWeight = FontWeight.Bold,
    fontSize = size.sp, lineHeight = (size + 5).sp)
private fun text(size: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = SansFamily, fontSize = size.sp, lineHeight = (size + 5).sp, fontWeight = weight)

val EyebrowTextStyle = text(13, FontWeight.Medium)
val TagTextStyle = text(13, FontWeight.Medium)
val StampTextStyle = text(13, FontWeight.Bold)
val Typography = Typography(
    displayLarge = heading(56), displayMedium = heading(43), displaySmall = heading(34),
    headlineLarge = heading(30), headlineMedium = heading(26), headlineSmall = heading(24),
    titleLarge = heading(21), titleMedium = text(16, FontWeight.Bold), titleSmall = text(14, FontWeight.Bold),
    bodyLarge = text(16), bodyMedium = text(15), bodySmall = text(13),
    labelLarge = text(15, FontWeight.Bold), labelMedium = text(13, FontWeight.Medium), labelSmall = text(12)
)
val EditorialTypography = Typography
internal val NanoTabTypography = Typography
