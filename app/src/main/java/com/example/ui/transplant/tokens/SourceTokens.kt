/*
 * Adapted from AbsentMotion 6.1.1 (Apache-2.0), shared/kotlin/app/absentmotion/ui/theme/Am.kt.
 * Only palette data and token names are reused as migration scaffolding (tokens.source); the
 * active app palette stays TARGET-owned in ui/theme/Color.kt (StudioPalette).
 * See THIRD_PARTY_NOTICES.md and docs/ui-transplant/SOURCE_PIN.md.
 */
package com.example.ui.transplant.tokens

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class SourcePalette(
    val topBar: Color,
    val previewBg: Color,
    val timelineBg: Color,
    val panel: Color,
    val panelInset: Color,
    val button: Color,
    val field: Color,
    val fieldHi: Color,
    val chosen: Color,
    val well: Color,
    val deepest: Color,
    val line: Color,
    val menuLine: Color,
    val keyDigit: Color,
    val keySymbol: Color,
    val scrim: Color,
    val pressEditor: Color,
    val onDark: Color,
    val onDarkDim: Color,
    val caption: Color,
    val faint: Color,
    val inactive: Color,
    val onScrim: Color,
    val accent: Color,
    val accentLit: Color,
    val accentGlow: Color,
    val accentDeep: Color,
    val onAccent: Color,
    val cool: Color,
    val coolDeep: Color,
    val gold: Color,
    val favorite: Color,
    val warning: Color,
    val bookmark: Color,
    val layerBar: Color,
    val layerBarStripe: Color,
    val textBar: Color,
    val textBarStripe: Color,
    val audioBar: Color,
    val audioWave: Color,
    val onBar: Color,
    val onAudioBar: Color,
    val homeBg: Color,
    val card: Color,
    val sheetBg: Color,
    val navy: Color,
    val homeAccent: Color,
    val onNavy: Color,
    val onNavyAccent: Color,
    val navyHi: Color,
    val navyLine: Color,
    val homeInk: Color,
    val homeMid: Color,
    val homeDim: Color,
    val homeFaint: Color,
    val homeLine: Color,
    val homePanel: Color,
    val homeDrawer: Color,
    val switchOff: Color,
    val thumb: Color,
    val menuScrim: Color,
    val pressHome: Color,
    val selectionBorder: Color? = null,
    val selectionHandle: Color? = null,
    val keyDiamond: Color? = null
)

/**
 * Built-in tokens.source palettes copied from AbsentMotion's `Am.kt` built-ins. These exist so
 * later `tokens.app` sampling can resolve semantic roles without renaming screens. They are not
 * applied to the live AI Motion UI, which keeps the fixed Studio Dark palette.
 */
object SourcePalettes {

    val AbsentMotion = SourcePalette(
        topBar = Color(0xFF22242A),
        previewBg = Color(0xFF14161A),
        timelineBg = Color(0xFF1C1E24),
        panel = Color(0xFF25272D),
        panelInset = Color(0xFF2A2D34),
        button = Color(0xFF2F3239),
        field = Color(0xFF353941),
        fieldHi = Color(0xFF40454F),
        chosen = Color(0xFF4A505C),
        well = Color(0xFF1A1C21),
        deepest = Color(0xFF0E0F12),
        line = Color(0xFF2A2D34),
        menuLine = Color(0xFF282B31),
        keyDigit = Color(0xFF454A55),
        keySymbol = Color(0xFF30333B),
        scrim = Color(0xF2121317),
        pressEditor = Color(0x1CFFFFFF),
        onDark = Color(0xFFF2F3F5),
        onDarkDim = Color(0xFFA6ACB8),
        caption = Color(0xFFC0C5CE),
        faint = Color(0xFF858B97),
        inactive = Color(0xFF5A5F6A),
        onScrim = Color(0xFFFFFFFF),
        accent = Color(0xFFFF8F66),
        accentLit = Color(0xFFFFB454),
        accentGlow = Color(0xFFFFC999),
        accentDeep = Color(0xFF5C3626),
        onAccent = Color(0xFF17181B),
        cool = Color(0xFF6DB8FF),
        coolDeep = Color(0xFF24466F),
        gold = Color(0xFFFFD65C),
        favorite = Color(0xFFFFD83D),
        warning = Color(0xFFFF8A94),
        bookmark = Color(0xFFF26AA8),
        layerBar = Color(0xFF5BB4A0),
        layerBarStripe = Color(0xFF52AB97),
        textBar = Color(0xFFE8B64C),
        textBarStripe = Color(0xFFDFAC40),
        audioBar = Color(0xFF6A58C8),
        audioWave = Color(0xFFD2CBF7),
        onBar = Color(0xFF121316),
        onAudioBar = Color(0xFFFFFFFF),
        homeBg = Color(0xFFF3F1EE),
        card = Color(0xFFFFFFFF),
        sheetBg = Color(0xFFE9E6E1),
        navy = Color(0xFF2B2825),
        homeAccent = Color(0xFFDB5322),
        onNavy = Color(0xFFFFFFFF),
        onNavyAccent = Color(0xFFFFA682),
        navyHi = Color(0xFF45403B),
        navyLine = Color(0xFF3A3632),
        homeInk = Color(0xFF161412),
        homeMid = Color(0xFF5B554E),
        homeDim = Color(0xFF6A645D),
        homeFaint = Color(0xFFB8B2A9),
        homeLine = Color(0xFFDAD6D0),
        homePanel = Color(0xFFEAE7E2),
        homeDrawer = Color(0xFFFBFAF8),
        switchOff = Color(0xFFB3ADA4),
        thumb = Color(0xFFF2F2F4),
        menuScrim = Color(0xCCF3F1EE),
        pressHome = Color(0x12000000)
    )

    val Dark = AbsentMotion.copy(
        homeBg = Color(0xFF111318),
        card = Color(0xFF1C1F27),
        sheetBg = Color(0xFF181B22),
        navy = Color(0xFFF2F3F5),
        homeAccent = Color(0xFFFF7A45),
        onNavy = Color(0xFF111318),
        onNavyAccent = Color(0xFFB03F14),
        navyHi = Color(0xFFDADDE3),
        navyLine = Color(0xFFC9CDD4),
        homeInk = Color(0xFFF2F3F5),
        homeMid = Color(0xFFB4B9C3),
        homeDim = Color(0xFF9AA0AB),
        homeFaint = Color(0xFF5D636E),
        homeLine = Color(0xFF2A2E37),
        homePanel = Color(0xFF1F232B),
        homeDrawer = Color(0xFF171A20),
        switchOff = Color(0xFF4A505B),
        thumb = Color(0xFF2A2E37),
        menuScrim = Color(0xCC111318),
        pressHome = Color(0x14FFFFFF)
    )

    val builtIn: List<Pair<String, SourcePalette>> = listOf(
        "AbsentMotion" to AbsentMotion,
        "Dark" to Dark
    )
}

/** Available to screens that need SOURCE token names while the live UI keeps Studio Dark. */
val LocalSourcePalette = staticCompositionLocalOf { SourcePalettes.AbsentMotion }
