package com.example.model

import java.util.UUID

enum class AiJobPhase(val label: String) {
    IDLE("Idle"),
    PREPARING("Preparing"),
    PLANNING("Planning"),
    DRAFTING("Drafting"),
    VALIDATING("Validating"),
    COMMITTING("Committing"),
    RELOADING("Reloading"),
    DONE("Done"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

enum class AnimationSpeed(val id: String, val label: String, val scale: Float) {
    FAST("fast", "Fast", 0.55f),
    NORMAL("normal", "Normal", 1.0f),
    SLOW("slow", "Slow", 1.75f)
}

enum class AgentBuildMode(val label: String) {
    BUILD("Build"),
    PLAN("Plan")
}

enum class AgentEffortLevel(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High")
}

enum class WorkedStepStatus {
    RUNNING,
    SUCCEEDED,
    FAILED
}

data class WorkedStep(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val detail: String,
    val status: WorkedStepStatus,
    val durationMs: Long = 0L,
    val exitCode: Int? = null,
    val isThought: Boolean = false,
    val isFileArtifact: Boolean = false,
    val toolName: String? = null
)

data class ChatChangeCard(
    val layerId: String,
    val layerName: String,
    val description: String
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val attachmentName: String? = null,
    val phase: AiJobPhase = AiJobPhase.DONE,
    val totalDurationMs: Long = 0L,
    val toolCallCount: Int = 0,
    val thoughtCount: Int = 0,
    val failedCount: Int = 0,
    val workedSteps: List<WorkedStep> = emptyList(),
    val changeCards: List<ChatChangeCard> = emptyList(),
    val projectId: String? = null,
    val errorMessage: String? = null
)

data class ChatSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New Chat",
    val pinned: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val projectId: String? = null,
    val messages: List<ChatMessage> = emptyList()
)

data class AiToolPermission(
    val id: String,
    val displayName: String,
    val description: String,
    val enabled: Boolean = true
)

sealed interface AiPatchOp {
    data class SetProjectProperties(
        val name: String? = null,
        val width: Int? = null,
        val height: Int? = null,
        val fps: Int? = null,
        val durationMs: Long? = null,
        val backgroundColorArgb: Long? = null
    ) : AiPatchOp

    data class AddLayer(
        val layer: LayerNode,
        val index: Int? = null
    ) : AiPatchOp

    data class UpdateLayer(
        val layerId: String,
        val name: String? = null,
        val x: Float? = null,
        val y: Float? = null,
        val z: Float? = null,
        val width: Float? = null,
        val height: Float? = null,
        val rotationX: Float? = null,
        val rotationY: Float? = null,
        val rotationZ: Float? = null,
        val scaleX: Float? = null,
        val scaleY: Float? = null,
        val skewX: Float? = null,
        val skewY: Float? = null,
        val opacity: Float? = null,
        val blendMode: BlendModeType? = null,
        val fillColorArgb: Long? = null,
        val fill: FillSpec? = null,
        val stroke: StrokeSpec? = null,
        val shadow: ShadowSpec? = null,
        val shapeType: ShapeType? = null,
        val cornerRadius: Float? = null,
        val text: String? = null,
        val fontSizeSp: Float? = null,
        val visible: Boolean? = null,
        val locked: Boolean? = null,
        val parentId: String? = null,
        val isClippingMask: Boolean? = null
    ) : AiPatchOp

    data class RemoveLayer(val layerId: String) : AiPatchOp

    data class ReorderLayers(val orderedLayerIds: List<String>) : AiPatchOp

    data class SetLayerTiming(
        val layerId: String,
        val startTimeMs: Long,
        val endTimeMs: Long
    ) : AiPatchOp

    data class UpsertKeyframe(
        val layerId: String,
        val keyframe: Keyframe
    ) : AiPatchOp

    data class RemoveKeyframe(
        val layerId: String,
        val keyframeId: String
    ) : AiPatchOp

    data class AddEffect(
        val layerId: String,
        val effect: EffectInstance
    ) : AiPatchOp

    data class UpdateEffect(
        val layerId: String,
        val effectInstanceId: String,
        val enabled: Boolean? = null,
        val params: Map<String, EffectParamValue> = emptyMap()
    ) : AiPatchOp

    data class RemoveEffect(
        val layerId: String,
        val effectInstanceId: String
    ) : AiPatchOp

    data class ReorderEffects(
        val layerId: String,
        val orderedEffectIds: List<String>
    ) : AiPatchOp

    data class SetAsset(
        val layerId: String,
        val assetId: String
    ) : AiPatchOp

    data class AddMarker(
        val marker: TimelineMarker
    ) : AiPatchOp
}

data class AiPatchDraft(
    val planSummary: String,
    val thoughts: List<String>,
    val operations: List<AiPatchOp>,
    val userSummary: String,
    val changeDescriptions: List<Pair<String, String>> = emptyList()
)

enum class BuiltInProviderType(val id: String, val displayName: String) {
    GOOGLE_BUILTIN("google_builtin", "Google Gemini (Built-in)"),
    OPENAI("openai", "OpenAI"),
    CLAUDE("claude", "Claude"),
    GOOGLE_API_KEY("google_key", "Google (API Key)"),
    CUSTOM("custom", "Custom Provider")
}

data class AiProviderConfig(
    val id: String = UUID.randomUUID().toString(),
    val type: BuiltInProviderType,
    val name: String,
    val baseUrl: String,
    val hasApiKey: Boolean = false,
    val maskedKey: String = "",
    val selectedModel: String,
    val availableModels: List<ModelInfo> = emptyList(),
    val isBuiltIn: Boolean = false
)

data class ModelInfo(
    val id: String,
    val displayName: String,
    val providerName: String,
    val supportsVision: Boolean = true,
    val supportsStructuredJson: Boolean = true,
    val supportsTools: Boolean = true,
    val supportedEfforts: List<AgentEffortLevel> = emptyList()
)

data class SkillEntry(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val source: String,
    val content: String,
    val addedAtMs: Long = System.currentTimeMillis()
)

data class McpServerConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val endpointUrl: String,
    val transport: String = "HTTP/SSE",
    val authHeaderMasked: String = "",
    val hasAuthHeader: Boolean = false,
    val connected: Boolean = false,
    val lastStatus: String = "Configured"
)
