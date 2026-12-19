package com.gideon.buecherwelt.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.gideon.buecherwelt.R

val PlusJakartaSans = FontFamily(
    Font(R.font.plus_jakarta_sans_400, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_500, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_600, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_700, FontWeight.Bold),
    Font(R.font.plus_jakarta_sans_800, FontWeight.ExtraBold),
    Font(R.font.plus_jakarta_sans_italic_400, FontWeight.Normal, FontStyle.Italic)
)

val PlayfairDisplay = FontFamily(
    Font(R.font.playfair_display_600, FontWeight.SemiBold),
    Font(R.font.playfair_display_700, FontWeight.Bold),
    Font(R.font.playfair_display_italic_600, FontWeight.SemiBold, FontStyle.Italic)
)

val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = PlusJakartaSans, fontSize = 57.sp, lineHeight = 64.sp, letterSpacing = (-0.5).sp, fontWeight = FontWeight.Normal),
    displayMedium = TextStyle(fontFamily = PlusJakartaSans, fontSize = 45.sp, lineHeight = 52.sp, letterSpacing = (-0.25).sp, fontWeight = FontWeight.Normal),
    displaySmall = TextStyle(fontFamily = PlusJakartaSans, fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Normal),
    headlineLarge = TextStyle(fontFamily = PlusJakartaSans, fontSize = 32.sp, lineHeight = 40.sp, letterSpacing = (-0.25).sp, fontWeight = FontWeight.SemiBold),
    headlineMedium = TextStyle(fontFamily = PlusJakartaSans, fontSize = 28.sp, lineHeight = 36.sp, letterSpacing = (-0.2).sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = TextStyle(fontFamily = PlusJakartaSans, fontSize = 24.sp, lineHeight = 32.sp, letterSpacing = (-0.15).sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontFamily = PlusJakartaSans, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.1).sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontFamily = PlusJakartaSans, fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontFamily = PlusJakartaSans, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontFamily = PlusJakartaSans, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontFamily = PlusJakartaSans, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontFamily = PlusJakartaSans, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontFamily = PlusJakartaSans, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontFamily = PlusJakartaSans, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontFamily = PlusJakartaSans, fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = 0.25.sp, fontWeight = FontWeight.Medium)
)

val EditorialHeroTitleStyle = TextStyle(
    fontFamily = PlayfairDisplay,
    fontSize = 26.sp,
    lineHeight = 31.sp,
    letterSpacing = (-0.3).sp,
    fontWeight = FontWeight.Bold
)

val EditorialCardTitleStyle = TextStyle(
    fontFamily = PlayfairDisplay,
    fontSize = 15.sp,
    lineHeight = 19.sp,
    fontWeight = FontWeight.Bold
)

