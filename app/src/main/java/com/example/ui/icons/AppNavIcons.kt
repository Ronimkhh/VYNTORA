/*
 * Additional line icons for the single-shell navigation and settings categories.
 * Authored in the same 24 dp / 1.8 dp rounded-stroke family as the adapted AbsentMotion icons
 * (see THIRD_PARTY_NOTICES.md).
 */
package com.example.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

internal object AppNavIcons {
    val Home = icon("NavHome", "M3 10.5L12 3L21 10.5M5 9.5V19A1 1 0 0 0 6 20H10V14H14V20H18A1 1 0 0 0 19 19V9.5")
    val Projects = icon("NavProjects", "M3 7A2 2 0 0 1 5 5H9.5L11.5 7H19A2 2 0 0 1 21 9V18A2 2 0 0 1 19 20H5A2 2 0 0 1 3 18ZM3 10H21")
    val AiStudio = icon(
        "NavAiStudio",
        "M12 3L13.8 8.2L19 10L13.8 11.8L12 17L10.2 11.8L5 10L10.2 8.2ZM19 15L19.8 17.2L22 18L19.8 18.8L19 21L18.2 18.8L16 18L18.2 17.2ZM5 3L5.7 4.8L7.5 5.5L5.7 6.2L5 8L4.3 6.2L2.5 5.5L4.3 4.8Z"
    )
    val Assets = icon(
        "NavAssets",
        "M8 4H19A1 1 0 0 1 20 5V16M4 8H15A1 1 0 0 1 16 9V19A1 1 0 0 1 15 20H4A1 1 0 0 1 3 19V9A1 1 0 0 1 4 8ZM3 16L6.5 12.5L9.5 15.5L11.5 13.5L16 18M11.5 11.5A1 1 0 1 0 13.5 11.5A1 1 0 1 0 11.5 11.5Z"
    )
    val Appearance = icon(
        "SettingsAppearance",
        "M12 3V5M12 19V21M3 12H5M19 12H21M5.6 5.6L7 7M17 17L18.4 18.4M18.4 5.6L17 7M7 17L5.6 18.4M8 12A4 4 0 1 0 16 12A4 4 0 1 0 8 12Z"
    )
    val Provider = icon(
        "SettingsProvider",
        "M14.5 9.5A5 5 0 1 0 7.5 10.7L3 15.2V20H7.8V16.5L9.8 14.5A5 5 0 0 0 14.5 9.5ZM13 7L14.5 8.5"
    )
    val Editor = icon("SettingsEditor", "M4 6H20V18H4ZM8 6V18M12 10L16 12L12 14Z")
    val Storage = icon(
        "SettingsStorage",
        "M4 6A8 3 0 1 0 20 6A8 3 0 1 0 4 6M4 6V18A8 3 0 0 0 20 18V6M4 12A8 3 0 0 0 20 12"
    )
    val Privacy = icon(
        "SettingsPrivacy",
        "M12 3L20 6V12C20 16.5 16.6 20.3 12 21.5C7.4 20.3 4 16.5 4 12V6ZM9 12L11.2 14.2L15.2 10.2"
    )
    val Capabilities = icon(
        "SettingsCapabilities",
        "M6 6H18V18H6ZM9 9H15V15H9ZM9 2V6M15 2V6M9 18V22M15 18V22M2 9H6M2 15H6M18 9H22M18 15H22"
    )
    val Integrations = icon(
        "SettingsIntegrations",
        "M9 17H7A5 5 0 0 1 7 7H9M15 7H17A5 5 0 0 1 17 17H15M8 12H16"
    )
    val About = icon(
        "SettingsAbout",
        "M2 12A10 10 0 1 0 22 12A10 10 0 1 0 2 12ZM12 16V12M12 8H12.01"
    )
    val ReduceMotion = icon("ReduceMotion", "M4 12H10M14 12H20M7 7L10 12L7 17M17 7L14 12L17 17")
    val Cloud = icon(
        "SettingsCloud",
        "M6.5 19H17.5A4.5 4.5 0 0 0 18 10.03A6 6 0 0 0 6.35 11.2A4 4 0 0 0 6.5 19Z"
    )
    val Shield = Privacy
    val Check = icon("SettingsCheck", "M20 6L9 17L4 12")
    val ChevronRight = icon("SettingsChevronRight", "M9 18L15 12L9 6")
    val Spark = AiStudio
    val Info = About
    val Send = icon("NavSend", "M4 12L20 4L14 20L11 13ZM11 13L20 4")
}

private fun icon(name: String, stroke: String, width: Float = 1.8f, w: Float = 24f, h: Float = 24f): ImageVector =
    ImageVector.Builder(name, w.dp, h.dp, w, h)
        .addPath(
            addPathNodes(stroke),
            stroke = SolidColor(Color.White),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
        .build()
