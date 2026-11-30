package com.tucambio.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

var FontDisplay: FontFamily = FontFamily.SansSerif
    internal set
var FontBody: FontFamily = FontFamily.SansSerif
    internal set
var FontMono: FontFamily = FontFamily.Monospace
    internal set

/** Material slots retained for compatibility; values follow the productive type scale. */
fun createTypography(
    displayFont: FontFamily = FontDisplay,
    bodyFont: FontFamily = FontBody,
    monoFont: FontFamily = FontMono,
): Typography = Typography(
    displayLarge = TextStyle(fontFamily = displayFont, fontWeight = FontWeight.Light, fontSize = 42.sp, lineHeight = 50.sp, letterSpacing = 0.sp),
    displayMedium = TextStyle(fontFamily = displayFont, fontWeight = FontWeight.Light, fontSize = 32.sp, lineHeight = 40.sp, letterSpacing = 0.sp),
    displaySmall = TextStyle(fontFamily = displayFont, fontWeight = FontWeight.Light, fontSize = 28.sp, lineHeight = 36.sp, letterSpacing = 0.sp),
    headlineLarge = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.Light, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = 0.sp),
    headlineMedium = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = 0.sp),
    headlineSmall = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = 0.sp),
    titleLarge = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = 0.sp),
    titleMedium = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.sp),
    titleSmall = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.16.sp),
    bodyLarge = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.sp),
    bodyMedium = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.16.sp),
    bodySmall = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.32.sp),
    labelLarge = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.16.sp),
    labelMedium = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.32.sp),
    labelSmall = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.32.sp),
)

var tcTypography: Typography = createTypography()
    internal set

object TcTypography {
    val Material: Typography get() = tcTypography
    val DisplayLarge get() = tcTypography.displayLarge
    val DisplayMedium get() = tcTypography.displayMedium
    val DisplaySmall get() = tcTypography.displaySmall
    val HeadlineLarge get() = tcTypography.headlineLarge
    val HeadlineMedium get() = tcTypography.headlineMedium
    val HeadlineSmall get() = tcTypography.headlineSmall
    val TitleLarge get() = tcTypography.titleLarge
    val TitleMedium get() = tcTypography.titleMedium
    val TitleSmall get() = tcTypography.titleSmall
    val BodyLarge get() = tcTypography.bodyLarge
    val BodyMedium get() = tcTypography.bodyMedium
    val BodySmall get() = tcTypography.bodySmall
    val LabelLarge get() = tcTypography.labelLarge
    val LabelMedium get() = tcTypography.labelMedium
    val LabelSmall get() = tcTypography.labelSmall

    val MoneyDisplay get() = TcType.Heading05.copy(fontFamily = FontMono, fontFeatureSettings = "tnum")
    val MoneyLarge get() = TcType.Heading03.copy(fontFamily = FontMono, fontFeatureSettings = "tnum")
    val MoneyMedium get() = TcType.Body02.copy(fontFamily = FontMono, fontFeatureSettings = "tnum")
    val MoneySmall get() = TcType.Body01.copy(fontFamily = FontMono, fontFeatureSettings = "tnum")
    val MoneyCaption get() = TcType.Label01.copy(fontFamily = FontMono, fontFeatureSettings = "tnum")
    val Rate get() = TcType.Label02.copy(fontFamily = FontMono, fontFeatureSettings = "tnum")
    val MoneyInline get() = TcType.Label02.copy(fontFamily = FontMono, fontFeatureSettings = "tnum")
    val Small: TextStyle @Composable get() = MaterialTheme.typography.labelSmall
    val ButtonLabel: TextStyle @Composable get() = MaterialTheme.typography.labelLarge
    val Metadata get() = TcType.Label01
}

/** Productive roles used by operational screens. Keep screen code role-based. */
object TcType {
    val Label01 get() = TextStyle(fontFamily = FontBody, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.32.sp)
    val Label02 get() = TextStyle(fontFamily = FontBody, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.16.sp)
    val HelperText01 get() = Label01
    val HelperText02 get() = Label02
    val BodyCompact01 get() = TextStyle(fontFamily = FontBody, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.16.sp)
    val BodyCompact02 get() = TextStyle(fontFamily = FontBody, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 20.sp, letterSpacing = 0.sp)
    val Body01 get() = TextStyle(fontFamily = FontBody, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.16.sp)
    val Body02 get() = TextStyle(fontFamily = FontBody, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.sp)
    val HeadingCompact01 get() = TextStyle(fontFamily = FontBody, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.sp)
    val HeadingCompact02 get() = TextStyle(fontFamily = FontBody, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = 0.sp)
    val Heading01 get() = TextStyle(fontFamily = FontBody, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.16.sp)
    val Heading02 get() = TextStyle(fontFamily = FontBody, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.sp)
    val Heading03 get() = TextStyle(fontFamily = FontBody, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = 0.sp)
    val Heading04 get() = TextStyle(fontFamily = FontBody, fontWeight = FontWeight.Light, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = 0.sp)
    val Heading05 get() = TextStyle(fontFamily = FontBody, fontWeight = FontWeight.Light, fontSize = 32.sp, lineHeight = 40.sp, letterSpacing = 0.sp)
    val Heading06 get() = TextStyle(fontFamily = FontBody, fontWeight = FontWeight.Light, fontSize = 42.sp, lineHeight = 50.sp, letterSpacing = 0.sp)
    val Code01 get() = TextStyle(fontFamily = FontMono, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.32.sp)
    val Code02 get() = TextStyle(fontFamily = FontMono, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.16.sp)
}
