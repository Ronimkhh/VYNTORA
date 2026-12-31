package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Strict studio palette. This is the ONLY colour source for the application UI.
 *
 * Rules enforced by this file:
 *  - Every surface uses one of the tokens below; no per-screen palettes exist.
 *  - Layer dots/bars may only use [LayerBlue], [LayerGreen], [LayerAmber], [LayerRed]
 *    and [LayerGray], and those colours are never used as large fills.
 */
object StudioPalette {
    // Surfaces
    val MainBg = Color(0xFF17191D)
    val CardPanel = Color(0xFF22252B)
    val SecondaryPanel = Color(0xFF282C33)
    val InputBg = Color(0xFF30343B)
    val Elevated = Color(0xFF343941)

    // Text
    val TextPrimary = Color(0xFFF3F4F6)
    val TextSecondary = Color(0xFFA1A6B0)
    val TextMuted = Color(0xFF737B87)

    // Accent
    val Accent = Color(0xFF91A9C9)
    val AccentHover = Color(0xFFA7BAD4)
    val AccentSubtleBg = Color(0xFF303B49)
    val FocusBorder = Color(0xFF91A9C9)
    val SelectedBorder = Color(0xFF91A9C9)

    // Lines
    val Border = Color(0xFF383D46)
    val Divider = Color(0xFF30343B)

    // Semantic
    val Success = Color(0xFF7FA995)
    val Warning = Color(0xFFD0AE78)
    val Error = Color(0xFFC98282)
    val Info = Color(0xFF91A9C9)

    // Layer identity colours (dots/bars only)
    val LayerBlue = Color(0xFF91A9C9)
    val LayerGreen = Color(0xFF7FA995)
    val LayerAmber = Color(0xFFD0AE78)
    val LayerRed = Color(0xFFC98282)
    val LayerGray = Color(0xFF737B87)
    val LayerColors = listOf(LayerBlue, LayerGreen, LayerAmber, LayerRed, LayerGray)

    val OnAccent = MainBg
    val Scrim = Color(0xCC0E1013)
    val Transparent = Color(0x00000000)
}

/**
 * Compatibility colour type consumed by existing screens through [LocalAiMotionColors].
 * All fields map onto [StudioPalette]; there is no light theme and no alternate theme.
 */
@Immutable
data class AiMotionColors(
    val id: String,
    val displayName: String,
    val isLight: Boolean = false,
    val topBar: Color,
    val panel: Color,
    val rail: Color,
    val gutter: Color,
    val canvasBg: Color,
    val accent: Color,
    val onAccent: Color,
    val timelineTeal: Color,
    val timelineStripe: Color,
    val rulerGreen: Color,
    val activeOrange: Color,
    val dangerRed: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val cardElevated: Color,
    val borderSubtle: Color,
    val dividerSubtle: Color,
    val controlSurface: Color,
    val timelineTrackBg: Color,
    val glassSurface: Color,
    val glassBorder: Color,
    val glassHighlight: Color,
    val userBubble: Color,
    val agentBubble: Color,
    val scrim: Color
) {
    // Explicit strict-palette aliases for new UI code.
    val mainBg: Color get() = gutter
    val cardPanel: Color get() = panel
    val secondaryPanel: Color get() = topBar
    val inputBg: Color get() = controlSurface
    val elevatedBg: Color get() = cardElevated
    val accentHover: Color get() = StudioPalette.AccentHover
    val accentSubtleBg: Color get() = userBubble
    val focusBorder: Color get() = StudioPalette.FocusBorder
    val border: Color get() = borderSubtle
    val divider: Color get() = dividerSubtle
    val selectedBorder: Color get() = StudioPalette.SelectedBorder
    val success: Color get() = StudioPalette.Success
    val warning: Color get() = activeOrange
    val error: Color get() = dangerRed
    val info: Color get() = StudioPalette.Info
}

/** The single application palette. */
val StrictThemeColors = AiMotionColors(
    id = "studio_dark",
    displayName = "Studio Dark",
    isLight = false,
    topBar = StudioPalette.SecondaryPanel,
    panel = StudioPalette.CardPanel,
    rail = StudioPalette.CardPanel,
    gutter = StudioPalette.MainBg,
    canvasBg = StudioPalette.MainBg,
    accent = StudioPalette.Accent,
    onAccent = StudioPalette.OnAccent,
    timelineTeal = StudioPalette.LayerBlue,
    timelineStripe = StudioPalette.LayerGray,
    rulerGreen = StudioPalette.LayerGreen,
    activeOrange = StudioPalette.Warning,
    dangerRed = StudioPalette.Error,
    textPrimary = StudioPalette.TextPrimary,
    textSecondary = StudioPalette.TextSecondary,
    textMuted = StudioPalette.TextMuted,
    cardElevated = StudioPalette.Elevated,
    borderSubtle = StudioPalette.Border,
    dividerSubtle = StudioPalette.Divider,
    controlSurface = StudioPalette.InputBg,
    timelineTrackBg = StudioPalette.MainBg,
    glassSurface = StudioPalette.CardPanel,
    glassBorder = StudioPalette.Border,
    glassHighlight = StudioPalette.AccentHover,
    userBubble = StudioPalette.AccentSubtleBg,
    agentBubble = StudioPalette.CardPanel,
    scrim = StudioPalette.Scrim
)

/** Backwards-compatible alias; resolves to the fixed strict palette. */
val ClaudeWarmThemeColors: AiMotionColors = StrictThemeColors

/** Only one theme is available; the old multi-palette list is kept as a one-item list for compatibility. */
val AvailableAppThemes: List<AiMotionColors> = listOf(StrictThemeColors)

fun themeById(@Suppress("UNUSED_PARAMETER") id: String): AiMotionColors = StrictThemeColors

/** Deterministic layer identity colour (dots/bars only). */
fun layerIdentityColor(index: Int): Color =
    StudioPalette.LayerColors[((index % StudioPalette.LayerColors.size) + StudioPalette.LayerColors.size) % StudioPalette.LayerColors.size]
