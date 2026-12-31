package com.example.model

/**
 * Navigation-only models shared by the single-shell app. None of these values are sent to the
 * engine, network or AI providers; they exist purely to drive the UI routes and placeholder
 * settings screens.
 */

enum class AppBottomTab(val label: String) {
    HOME("Home"),
    PROJECTS("Projects"),
    AI_STUDIO("AI Studio"),
    ASSETS("Assets"),
    SETTINGS("Settings")
}

/** Pushed views inside the immersive AI Studio route. [MAIN] is always the stack root. */
enum class AiStudioView {
    MAIN,
    PLAN,
    PROGRESS,
    CONTEXT,
    RESULT,
    SETTINGS
}

/** Focused sub-screens of the global Settings destination. */
enum class SettingsRoute {
    HOME,
    APPEARANCE,
    AI_PROVIDER,
    AI_AGENT,
    EDITOR,
    STORAGE,
    PRIVACY,
    CAPABILITIES,
    INTEGRATIONS,
    ABOUT
}

/**
 * Local placeholder state for the shared "Project access & context permissions" controls.
 * Used by both AI Studio → Project context and Settings → AI Agent / Privacy & Permissions.
 */
data class AiContextPermissions(
    val projectStructure: Boolean = true,
    val selectionPlayhead: Boolean = true,
    val previewFrames: Boolean = false,
    val mediaAnalysis: Boolean = false,
    val attachments: Boolean = true
)

/** Local placeholder state for the shared AI Agent settings screen. */
data class AiAgentPreferences(
    val defaultBuildMode: AgentBuildMode = AgentBuildMode.BUILD,
    val defaultEffortLevel: AgentEffortLevel = AgentEffortLevel.LOW,
    val askBeforeBroadChanges: Boolean = true,
    val askBeforeDestructiveActions: Boolean = true,
    val askBeforeExpensiveActions: Boolean = true,
    val minimalConfirmSmallEdits: Boolean = true,
    val cloudProcessingConsent: Boolean = false,
    val sendPreviewFrames: Boolean = false,
    val keepHistory: Boolean = true
)

/** Local placeholder state for the Editor defaults category. */
data class EditorPreferences(
    val defaultAspect: String = "9:16",
    val defaultFps: Int = 30,
    val snappingDefault: Boolean = true,
    val autosaveIntervalSec: Int = 5,
    val compactTimelineRows: Boolean = false,
    val previewQuality: String = "Auto"
)

/** Local placeholder state for preview / proxy quality selectors. */
data class PerformancePreferences(
    val previewQuality: String = "Auto",
    val proxyQuality: String = "Auto"
)
