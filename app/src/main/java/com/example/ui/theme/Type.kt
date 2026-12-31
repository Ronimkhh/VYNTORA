package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.example.R

/** Single UI typeface for the whole app. */
val InterFontFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
    Font(R.font.inter, FontWeight.Bold)
)

/** Timecodes and numeric readouts use the platform monospace face with tabular figures. */
val MonoFontFamily = FontFamily.Monospace

/**
 * Legacy alias kept for source compatibility with earlier screens. It intentionally points
 * at the single UI typeface so no editorial serif survives in the UI.
 */
val EditorialFontFamily: FontFamily = InterFontFamily

private fun ui(
    weight: FontWeight,
    size: TextUnit,
    lineHeight: TextUnit,
    letterSpacing: TextUnit = 0.sp
) = TextStyle(
    fontFamily = InterFontFamily,
    fontWeight = weight,
    fontSize = size,
    lineHeight = lineHeight,
    letterSpacing = letterSpacing
)

private fun mono(size: TextUnit, lineHeight: TextUnit, weight: FontWeight = FontWeight.Medium) = TextStyle(
    fontFamily = MonoFontFamily,
    fontWeight = weight,
    fontSize = size,
    lineHeight = lineHeight,
    fontFeatureSettings = "tnum"
)

/** The mandated typographic scale. */
object AppText {
    /** Screen title — 20/26 SemiBold. */
    val ScreenTitle = ui(FontWeight.SemiBold, 20.sp, 26.sp, (-0.1).sp)

    /** Section title — 15/20 SemiBold. */
    val SectionTitle = ui(FontWeight.SemiBold, 15.sp, 20.sp)

    /** Body — 14/20 Regular. */
    val Body = ui(FontWeight.Normal, 14.sp, 20.sp)

    /** Emphasised body — 14/20 Medium. */
    val BodyMedium = ui(FontWeight.Medium, 14.sp, 20.sp)

    /** Secondary — 12/16 Regular. */
    val Secondary = ui(FontWeight.Normal, 12.sp, 16.sp)

    /** Label — 11/14 Medium. */
    val Label = ui(FontWeight.Medium, 11.sp, 14.sp, 0.1.sp)

    /** Metadata — 10/12 Regular/Medium. */
    val Metadata = ui(FontWeight.Medium, 10.sp, 12.sp, 0.2.sp)

    /** Timecode — 12sp tabular monospace. */
    val Timecode = mono(12.sp, 16.sp)

    /** Larger timecode — 13sp tabular monospace. */
    val TimecodeLarge = mono(13.sp, 18.sp)
}

val Typography = Typography(
    displayLarge = AppText.ScreenTitle,
    displayMedium = AppText.ScreenTitle,
    displaySmall = AppText.ScreenTitle,
    headlineLarge = AppText.ScreenTitle,
    headlineMedium = AppText.ScreenTitle,
    headlineSmall = AppText.ScreenTitle,
    titleLarge = AppText.ScreenTitle,
    titleMedium = AppText.SectionTitle,
    titleSmall = AppText.BodyMedium,
    bodyLarge = AppText.Body,
    bodyMedium = AppText.Body,
    bodySmall = AppText.Secondary,
    labelLarge = AppText.BodyMedium,
    labelMedium = AppText.Label,
    labelSmall = AppText.Metadata
)

/** Tabular monospace style for timecodes and numeric readouts. */
val TabularNumberStyle: TextStyle = AppText.Timecode
