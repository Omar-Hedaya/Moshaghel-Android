package dev.anilbeesetti.nextplayer.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import dev.anilbeesetti.nextplayer.core.ui.R

val NotoSansArabicFontFamily = FontFamily(
    Font(
        resId = R.font.noto_sans_arabic_regular,
        weight = FontWeight.Normal,
    ),
    Font(
        resId = R.font.noto_sans_arabic_medium,
        weight = FontWeight.Medium,
    ),
    Font(
        resId = R.font.noto_sans_arabic_bold,
        weight = FontWeight.Bold,
    ),
)

private val DefaultTypography = Typography()

fun appTypography(fontFamily: FontFamily): Typography = Typography(
    displayLarge = DefaultTypography.displayLarge.copy(fontFamily = fontFamily),
    displayMedium = DefaultTypography.displayMedium.copy(fontFamily = fontFamily),
    displaySmall = DefaultTypography.displaySmall.copy(fontFamily = fontFamily),
    headlineLarge = DefaultTypography.headlineLarge.copy(fontFamily = fontFamily),
    headlineMedium = DefaultTypography.headlineMedium.copy(fontFamily = fontFamily),
    headlineSmall = DefaultTypography.headlineSmall.copy(fontFamily = fontFamily),
    titleLarge = DefaultTypography.titleLarge.copy(fontFamily = fontFamily),
    titleMedium = DefaultTypography.titleMedium.copy(fontFamily = fontFamily),
    titleSmall = DefaultTypography.titleSmall.copy(fontFamily = fontFamily),
    bodyLarge = DefaultTypography.bodyLarge.copy(fontFamily = fontFamily),
    bodyMedium = DefaultTypography.bodyMedium.copy(fontFamily = fontFamily),
    bodySmall = DefaultTypography.bodySmall.copy(fontFamily = fontFamily),
    labelLarge = DefaultTypography.labelLarge.copy(fontFamily = fontFamily),
    labelMedium = DefaultTypography.labelMedium.copy(fontFamily = fontFamily),
    labelSmall = DefaultTypography.labelSmall.copy(fontFamily = fontFamily),
)

val Typography = appTypography(fontFamily = NotoSansArabicFontFamily)
val SystemTypography = appTypography(fontFamily = FontFamily.Default)
