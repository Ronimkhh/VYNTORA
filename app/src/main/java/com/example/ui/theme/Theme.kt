package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import com.example.model.AnimationSpeed
import com.example.ui.transplant.motion.DefaultMotionTokens
import com.example.ui.transplant.motion.LocalMotionTokens
import com.example.ui.transplant.tokens.LocalSourcePalette
import com.example.ui.transplant.tokens.SourcePalettes

val LocalAiMotionColors = staticCompositionLocalOf { StrictThemeColors }
val LocalAnimationSpeed = staticCompositionLocalOf { AnimationSpeed.NORMAL }

/** When true, UI transitions are skipped or collapsed to near-instant (Settings → Appearance). */
val LocalReduceMotion = staticCompositionLocalOf { false }

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

private val StrictColorScheme = darkColorScheme(
    primary = StudioPalette.Accent,
    onPrimary = StudioPalette.OnAccent,
    primaryContainer = StudioPalette.AccentSubtleBg,
    onPrimaryContainer = StudioPalette.TextPrimary,
    secondary = StudioPalette.TextSecondary,
    onSecondary = StudioPalette.MainBg,
    secondaryContainer = StudioPalette.SecondaryPanel,
    onSecondaryContainer = StudioPalette.TextPrimary,
    tertiary = StudioPalette.Warning,
    onTertiary = StudioPalette.MainBg,
    background = StudioPalette.MainBg,
    onBackground = StudioPalette.TextPrimary,
    surface = StudioPalette.CardPanel,
    onSurface = StudioPalette.TextPrimary,
    surfaceVariant = StudioPalette.SecondaryPanel,
    onSurfaceVariant = StudioPalette.TextSecondary,
    surfaceContainer = StudioPalette.CardPanel,
    surfaceContainerHigh = StudioPalette.Elevated,
    surfaceContainerHighest = StudioPalette.Elevated,
    surfaceContainerLow = StudioPalette.SecondaryPanel,
    surfaceContainerLowest = StudioPalette.MainBg,
    outline = StudioPalette.Border,
    outlineVariant = StudioPalette.Divider,
    error = StudioPalette.Error,
    onError = StudioPalette.MainBg
)

/**
 * Applies the fixed strict palette and typography. [themeId] is accepted for call-site
 * compatibility only and is ignored — the strict palette never changes.
 */
@Composable
fun AiMotionTheme(
    @Suppress("UNUSED_PARAMETER") themeId: String = StrictThemeColors.id,
    animationSpeed: AnimationSpeed = AnimationSpeed.NORMAL,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalAiMotionColors provides StrictThemeColors,
        LocalAnimationSpeed provides animationSpeed,
        LocalReduceMotion provides reduceMotion,
        LocalMotionTokens provides DefaultMotionTokens,
        LocalSourcePalette provides SourcePalettes.AbsentMotion
    ) {
        MaterialTheme(
            colorScheme = StrictColorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content
        )
    }
}
