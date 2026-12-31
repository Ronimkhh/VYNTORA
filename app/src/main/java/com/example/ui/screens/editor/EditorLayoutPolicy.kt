package com.example.ui.screens.editor

import kotlin.math.min

/**
 * Pure layout decisions for the editor stage, adapted from AbsentMotion's editor width
 * thresholds (tablet smallest width 600 dp, tablet editor 768 dp, wide/rail editor 840 dp).
 * Keeping them outside Compose makes the adaptive branch unit-testable without an emulator.
 */
object EditorLayoutPolicy {
    const val TABLET_MIN_SMALLEST_WIDTH_DP = 600f
    const val TABLET_EDITOR_MIN_WIDTH_DP = 768f
    const val WIDE_EDITOR_MIN_WIDTH_DP = 840f
    const val LANDSCAPE_FALLBACK_MIN_WIDTH_DP = 600f

    fun isWide(widthDp: Float, heightDp: Float): Boolean {
        if (widthDp <= heightDp) return false
        val smallest = min(widthDp, heightDp)
        val isTablet = smallest >= TABLET_MIN_SMALLEST_WIDTH_DP
        val tabletEditor = isTablet && widthDp >= TABLET_EDITOR_MIN_WIDTH_DP
        val railEditor = widthDp >= WIDE_EDITOR_MIN_WIDTH_DP
        return railEditor || tabletEditor || widthDp >= LANDSCAPE_FALLBACK_MIN_WIDTH_DP
    }

    fun phonePreviewHeightDp(maxHeightDp: Float, toolOpen: Boolean, hasSelection: Boolean): Float {
        val fraction = when {
            toolOpen -> 0.30f
            hasSelection -> 0.34f
            else -> 0.42f
        }
        return (maxHeightDp * fraction).coerceIn(156f, 292f)
    }
}
