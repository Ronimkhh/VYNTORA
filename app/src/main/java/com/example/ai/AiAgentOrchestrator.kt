package com.example.ai

import android.util.Log
import com.example.data.DraftValidationResult
import com.example.data.ProjectRepository
import com.example.data.SettingsRepository
import com.example.effects.EffectCatalog
import com.example.model.AgentBuildMode
import com.example.model.AgentEffortLevel
import com.example.model.AiJobPhase
import com.example.model.AiPatchDraft
import com.example.model.AiPatchOp
import com.example.model.AiProviderConfig
import com.example.model.BlendModeType
import com.example.model.BuiltInProviderType
import com.example.model.ChatChangeCard
import com.example.model.EasingPreset
import com.example.model.EasingSpec
import com.example.model.EffectParamValue
import com.example.model.FillSpec
import com.example.model.FillType
import com.example.model.GradientStop
import com.example.model.GradientType
import com.example.model.Keyframe
import com.example.model.KeyframeValue
import com.example.model.LayerNode
import com.example.model.LayerType
import com.example.model.ProjectDocument
import com.example.model.ShapeSpec
import com.example.model.ShapeType
import com.example.model.StrokeSpec
import com.example.model.TextSpec
import com.example.model.TimelineMarker
import com.example.model.WorkedStep
import com.example.model.WorkedStepStatus
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private const val TAG = "AiAgentOrchestrator"
private const val SIMPLE_PRIMARY_TIMEOUT_MS = 12_000L
private const val COMPLEX_PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 25_000L
private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

enum class AiPromptComplexity {
    SIMPLE,
    COMPLEX
}

/**
 * Classifies editing instructions so straightforward single-step edits (adding shapes,
 * recoloring, resizing, repositioning, hiding/showing, deleting) take a lightweight low-latency
 * path while animation/effects/multi-step requests receive full reasoning capacity.
 */
object AiPromptClassifier {
    private val COMPLEX_KEYWORDS = listOf(
        "keyframe", "animate", "animation", "bounce", "elastic", "ease", "curve", "graph",
        "effect", "glow", "blur", "shake", "wave", "swirl", "glitch", "rgb", "chroma", "luma",
        "gradient", "pattern", "shadow", "mask", "clipping", "parent", "group", "camera",
        "transition", "cinematic", "beat", "sync", "pulse", "spin", "oscillate", "explode",
        "intro", "outro", "montage", "timeline", "split", "trim", "cascade", "reorder",
        "sequence", "choreograph", "3d", "perspective", "skew", "morph", "blend", "neon",
        "liquid", "glass", "particles", "text progress", "typewriter"
    )

    fun classify(userPrompt: String, buildMode: AgentBuildMode): AiPromptComplexity {
        if (buildMode == AgentBuildMode.PLAN) return AiPromptComplexity.COMPLEX
        val lower = userPrompt.lowercase().trim()
        if (lower.isEmpty()) return AiPromptComplexity.SIMPLE
        if (lower.contains(";") || lower.contains("\n") || lower.contains(" and then ") || lower.contains(" after that ")) {
            return AiPromptComplexity.COMPLEX
        }
        val words = lower.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size > 18) return AiPromptComplexity.COMPLEX
        if (COMPLEX_KEYWORDS.any { lower.contains(it) }) return AiPromptComplexity.COMPLEX
        return AiPromptComplexity.SIMPLE
    }
}

data class AiExecutionResult(
    val succeeded: Boolean,
    val phase: AiJobPhase,
    val replyText: String,
    val steps: List<WorkedStep>,
    val changeCards: List<ChatChangeCard>,
    val totalDurationMs: Long,
    val errorMessage: String? = null,
    val primaryTargetLayerId: String? = null
)

class AiAgentOrchestrator(
    private val projectRepository: ProjectRepository,
    private val settingsRepository: SettingsRepository
) {

    private val compactResponseSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "operationsJson" to Schema.string("Compact JSON array string of patch operations"),
                "userSummary" to Schema.string("Short confirmation with layer name and exact value change")
            )
        )
    }

    private val aiResponseSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "planSummary" to Schema.string("Brief plan of the edits to perform"),
                "thoughts" to Schema.array(Schema.string(), "Concise planning thoughts"),
                "operationsJson" to Schema.string("JSON array string of patch operation objects"),
                "userSummary" to Schema.string("Plain-language summary referencing layer names and exact old->new values"),
                "changes" to Schema.array(
                    Schema.obj(
                        properties = mapOf(
                            "layerName" to Schema.string("Layer name"),
                            "description" to Schema.string("Short description of what changed")
                        )
                    ),
                    "Per-layer change cards"
                )
            )
        )
    }

    private fun createFirebaseModel(
        modelName: String,
        level: ThinkingLevel,
        systemPrompt: String,
        compact: Boolean
    ): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content { text(systemPrompt) },
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = if (compact) compactResponseSchema else aiResponseSchema
                maxOutputTokens = if (compact) 1024 else 4096
                temperature = if (compact) 0.1f else 0.2f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private fun isTransient(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun runWithFirebaseFallback(
        preferredModelId: String,
        effortLevel: AgentEffortLevel?,
        complexity: AiPromptComplexity,
        systemPrompt: String,
        userPrompt: String
    ): String {
        val isSimple = complexity == AiPromptComplexity.SIMPLE
        val primaryName = if (isSimple) {
            "gemini-3.5-flash-lite"
        } else {
            when (preferredModelId) {
                "gemini-3.8-flash", "gemini-3.5-flash-lite" -> preferredModelId
                else -> "gemini-4-hydrogen"
            }
        }
        val primaryLevel = if (isSimple || primaryName == "gemini-3.5-flash-lite" || effortLevel == null) {
            ThinkingLevel.MINIMAL
        } else {
            when (effortLevel) {
                AgentEffortLevel.LOW -> ThinkingLevel.LOW
                AgentEffortLevel.MEDIUM -> ThinkingLevel.MEDIUM
                AgentEffortLevel.HIGH -> ThinkingLevel.HIGH
            }
        }
        val fallbackName = if (isSimple) "gemini-4-hydrogen" else "gemini-3.5-flash-lite"
        val fallbackLevel = ThinkingLevel.MINIMAL
        val primaryTimeout = if (isSimple) SIMPLE_PRIMARY_TIMEOUT_MS else COMPLEX_PRIMARY_TIMEOUT_MS

        val primary = createFirebaseModel(primaryName, primaryLevel, systemPrompt, compact = isSimple)
        val fallback = createFirebaseModel(fallbackName, fallbackLevel, systemPrompt, compact = isSimple)

        return try {
            withTimeout(primaryTimeout) {
                primary.generateContent(userPrompt).text.orEmpty()
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini ($primaryName) timed out; failing over to $fallbackName", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                fallback.generateContent(userPrompt).text.orEmpty()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransient(e)) throw e
            Log.w(TAG, "Primary Gemini ($primaryName) hit transient failure; failing over to $fallbackName", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                fallback.generateContent(userPrompt).text.orEmpty()
            }
        }
    }

    suspend fun executePrompt(
        projectId: String,
        userPrompt: String,
        buildMode: AgentBuildMode,
        effortLevel: AgentEffortLevel,
        provider: AiProviderConfig,
        modelId: String,
        onPhaseUpdate: (AiJobPhase, List<WorkedStep>) -> Unit,
        selectionContext: String? = null
    ): AiExecutionResult {
        val startMs = System.currentTimeMillis()
        val steps = mutableListOf<WorkedStep>()

        fun emit(phase: AiJobPhase) {
            onPhaseUpdate(phase, steps.toList())
        }

        return try {
            // 1. PREPARING
            val prepStart = System.currentTimeMillis()
            emit(AiJobPhase.PREPARING)
            val project = projectRepository.getProjectCopy(projectId)
                ?: return AiExecutionResult(
                    succeeded = false,
                    phase = AiJobPhase.FAILED,
                    replyText = "Could not load project.",
                    steps = steps,
                    changeCards = emptyList(),
                    totalDurationMs = System.currentTimeMillis() - startMs,
                    errorMessage = "Target project not found."
                )

            if (buildMode == AgentBuildMode.BUILD) {
                projectRepository.setProjectLock(projectId)
            }
            val permissions = settingsRepository.toolPermissions.value
            val enabledToolIds = permissions.filter { it.enabled }.map { it.id }.toSet()
            val skillsText = settingsRepository.skills.value.take(4).joinToString("\n") {
                "Skill[${it.name}]: ${it.content.take(400)}"
            }
            val mcpText = settingsRepository.mcpServers.value.joinToString(", ") { "${it.name} (${it.endpointUrl})" }

            steps += WorkedStep(
                title = "Inspect project state",
                detail = "Loaded '${project.name}' (${project.width}x${project.height}, ${project.fps}fps, ${project.layers.size} layers)",
                status = WorkedStepStatus.SUCCEEDED,
                durationMs = System.currentTimeMillis() - prepStart,
                exitCode = 0,
                toolName = "readProject"
            )

            val activeModelInfo = provider.availableModels.firstOrNull { it.id == modelId }
            val effectiveEffort = if (
                activeModelInfo?.supportedEfforts?.isNotEmpty() == true &&
                (provider.type == BuiltInProviderType.GOOGLE_BUILTIN || provider.hasApiKey)
            ) {
                if (effortLevel in activeModelInfo.supportedEfforts) effortLevel else activeModelInfo.supportedEfforts.first()
            } else {
                null
            }

            // 2. PLANNING (with complexity-aware fast path for simple single-step edits)
            val complexity = AiPromptClassifier.classify(userPrompt, buildMode)
            val isSimple = complexity == AiPromptComplexity.SIMPLE
            val planStart = System.currentTimeMillis()
            emit(AiJobPhase.PLANNING)
            val systemPrompt = if (isSimple) {
                buildCompactSystemPrompt(project, enabledToolIds)
            } else {
                buildSystemPrompt(project, buildMode, effectiveEffort, enabledToolIds, skillsText, mcpText)
            }
            val contextSuffix = selectionContext?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { "\nSelection context: $it" }
                .orEmpty()
            val modelInput = if (isSimple) {
                "Request: $userPrompt\nState: ${summarizeProjectCompact(project)}$contextSuffix"
            } else {
                "User request: $userPrompt\n\nCurrent project JSON summary:\n${summarizeProjectForPrompt(project)}$contextSuffix"
            }

            val rawJson = if (provider.type == BuiltInProviderType.GOOGLE_BUILTIN) {
                runWithFirebaseFallback(modelId, effectiveEffort, complexity, systemPrompt, modelInput)
            } else {
                val apiKey = settingsRepository.readProviderApiKey(provider.id)
                    ?: error("API key missing for ${provider.name}. Add your key in Settings → AI Provider.")
                ProviderClients.generateStructuredWithExternalProvider(
                    provider = provider,
                    apiKey = apiKey,
                    modelId = modelId,
                    systemPrompt = systemPrompt,
                    userPrompt = modelInput,
                    effortLevel = if (isSimple) null else effectiveEffort,
                    compact = isSimple
                )
            }

            if (rawJson.isBlank()) {
                error("Model returned an empty response.")
            }

            val parsedObj = parseJsonRoot(rawJson)
            val planSummary = parsedObj.optString(
                "planSummary",
                if (isSimple) "Fast-path edit" else "Planned project edits."
            )
            val thoughtsArr = parsedObj.optJSONArray("thoughts") ?: JSONArray()
            val thoughts = (0 until thoughtsArr.length()).map { thoughtsArr.optString(it) }.filter { it.isNotBlank() }

            thoughts.forEach { t ->
                steps += WorkedStep(
                    title = "Thought",
                    detail = t,
                    status = WorkedStepStatus.SUCCEEDED,
                    durationMs = 0L,
                    isThought = true
                )
            }
            steps += WorkedStep(
                title = if (isSimple) "Fast plan" else "Plan steps",
                detail = planSummary,
                status = WorkedStepStatus.SUCCEEDED,
                durationMs = System.currentTimeMillis() - planStart,
                exitCode = 0
            )

            // In Plan mode, return structured plan without mutating the live project
            if (buildMode == AgentBuildMode.PLAN) {
                val summary = parsedObj.optString("userSummary", planSummary)
                steps += WorkedStep(
                    title = "Plan ready",
                    detail = "No timeline mutations applied while in Plan mode. Switch to Build to apply.",
                    status = WorkedStepStatus.SUCCEEDED,
                    durationMs = 0L,
                    exitCode = 0
                )
                emit(AiJobPhase.DONE)
                return AiExecutionResult(
                    succeeded = true,
                    phase = AiJobPhase.DONE,
                    replyText = summary,
                    steps = steps,
                    changeCards = emptyList(),
                    totalDurationMs = System.currentTimeMillis() - startMs
                )
            }

            // 3. DRAFTING
            val draftStart = System.currentTimeMillis()
            emit(AiJobPhase.DRAFTING)
            val opsArray = extractOperationsArray(parsedObj)
            val ops = parseOperations(opsArray, project)

            // Enforce tool permissions strictly
            val blocked = ops.firstOrNull { !isOpPermitted(it, enabledToolIds) }
            if (blocked != null) {
                val neededTool = requiredToolId(blocked)
                steps += WorkedStep(
                    title = "Permission check",
                    detail = "Tool '$neededTool' is disabled in Permissions.",
                    status = WorkedStepStatus.FAILED,
                    durationMs = System.currentTimeMillis() - draftStart,
                    exitCode = 1,
                    toolName = neededTool
                )
                emit(AiJobPhase.FAILED)
                return AiExecutionResult(
                    succeeded = false,
                    phase = AiJobPhase.FAILED,
                    replyText = "Blocked: tool '$neededTool' is turned off in tool permissions.",
                    steps = steps,
                    changeCards = emptyList(),
                    totalDurationMs = System.currentTimeMillis() - startMs,
                    errorMessage = "Tool '$neededTool' is disabled."
                )
            }

            ops.forEach { op ->
                steps += WorkedStep(
                    title = opToolName(op),
                    detail = opDetail(op),
                    status = WorkedStepStatus.SUCCEEDED,
                    durationMs = 0L,
                    exitCode = 0,
                    toolName = opToolName(op)
                )
            }

            val draftFileMsg = "Drafted ${ops.size} JSON operation(s) for '${project.name}'"
            steps += WorkedStep(
                title = "Draft JSON patch",
                detail = draftFileMsg,
                status = WorkedStepStatus.SUCCEEDED,
                durationMs = System.currentTimeMillis() - draftStart,
                exitCode = 0,
                isFileArtifact = true
            )

            // 4. VALIDATING
            val valStart = System.currentTimeMillis()
            emit(AiJobPhase.VALIDATING)
            val userSummary = parsedObj.optString("userSummary", "Applied ${ops.size} edit(s) to '${project.name}'.")
            val draft = AiPatchDraft(
                planSummary = planSummary,
                thoughts = thoughts,
                operations = ops,
                userSummary = userSummary
            )

            // 5. COMMITTING
            emit(AiJobPhase.COMMITTING)
            when (val res = projectRepository.applyAiDraftAtomically(projectId, draft, userPrompt)) {
                is DraftValidationResult.Invalid -> {
                    steps += WorkedStep(
                        title = "Validate & commit draft",
                        detail = res.reason,
                        status = WorkedStepStatus.FAILED,
                        durationMs = System.currentTimeMillis() - valStart,
                        exitCode = 1
                    )
                    emit(AiJobPhase.FAILED)
                    AiExecutionResult(
                        succeeded = false,
                        phase = AiJobPhase.FAILED,
                        replyText = "Could not apply draft: ${res.reason}",
                        steps = steps,
                        changeCards = emptyList(),
                        totalDurationMs = System.currentTimeMillis() - startMs,
                        errorMessage = res.reason
                    )
                }
                is DraftValidationResult.Valid -> {
                    steps += WorkedStep(
                        title = "Validate & commit atomically",
                        detail = "Committed revision ${res.updatedProject.revision} (${res.appliedChanges} change(s))",
                        status = WorkedStepStatus.SUCCEEDED,
                        durationMs = System.currentTimeMillis() - valStart,
                        exitCode = 0,
                        isFileArtifact = true
                    )

                    // 6. RELOADING
                    emit(AiJobPhase.RELOADING)
                    val cards = buildChangeCards(ops, res.updatedProject, parsedObj.optJSONArray("changes"))
                    val primaryTargetId = ops.filterIsInstance<AiPatchOp.AddLayer>().lastOrNull()?.layer?.id
                        ?: ops.filterIsInstance<AiPatchOp.UpdateLayer>().lastOrNull()?.layerId
                    steps += WorkedStep(
                        title = "Sync timeline & preview",
                        detail = "Layer count is now ${res.updatedProject.layers.size}.",
                        status = WorkedStepStatus.SUCCEEDED,
                        durationMs = 0L,
                        exitCode = 0
                    )
                    emit(AiJobPhase.DONE)
                    AiExecutionResult(
                        succeeded = true,
                        phase = AiJobPhase.DONE,
                        replyText = "$userSummary\nDone — layer count is now ${res.updatedProject.layers.size}.",
                        steps = steps,
                        changeCards = cards,
                        totalDurationMs = System.currentTimeMillis() - startMs,
                        primaryTargetLayerId = primaryTargetId
                    )
                }
            }
        } catch (ce: CancellationException) {
            steps += WorkedStep(
                title = "Cancelled",
                detail = "Job cancelled by user. Live project remained untouched.",
                status = WorkedStepStatus.FAILED,
                exitCode = 130
            )
            emit(AiJobPhase.CANCELLED)
            throw ce
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI agent request timed out", e)
            steps += WorkedStep(
                title = "Model timeout",
                detail = "Request timed out before completing draft.",
                status = WorkedStepStatus.FAILED,
                exitCode = 124
            )
            emit(AiJobPhase.FAILED)
            AiExecutionResult(
                succeeded = false,
                phase = AiJobPhase.FAILED,
                replyText = "The AI model timed out. Your project was not modified.",
                steps = steps,
                changeCards = emptyList(),
                totalDurationMs = System.currentTimeMillis() - startMs,
                errorMessage = "Generation timed out. Tap Retry to try again."
            )
        } catch (e: Exception) {
            Log.e(TAG, "AI agent failed", e)
            val err = e.localizedMessage ?: "AI agent error"
            steps += WorkedStep(
                title = "Execution error",
                detail = err,
                status = WorkedStepStatus.FAILED,
                exitCode = 1
            )
            emit(AiJobPhase.FAILED)
            AiExecutionResult(
                succeeded = false,
                phase = AiJobPhase.FAILED,
                replyText = "Failed: $err",
                steps = steps,
                changeCards = emptyList(),
                totalDurationMs = System.currentTimeMillis() - startMs,
                errorMessage = err
            )
        } finally {
            projectRepository.setProjectLock(null)
        }
    }

    private fun buildCompactSystemPrompt(
        project: ProjectDocument,
        enabledToolIds: Set<String>
    ): String {
        val shapeList = "CIRCLE,ROUNDED_SQUARE,SQUARE,RECTANGLE,ROUNDED_RECT,TRIANGLE,STAR,HEXAGON,PENTAGON,OCTAGON,HEART,DIAMOND,ARROW,PLUS,RING,LINE,PILL,CLOUD,CRESCENT,FLOWER,SHIELD,LIGHTNING,GEAR,BADGE,DROPLET,LEAF"
        return """
AI Motion fast editor (canvas ${project.width}x${project.height}, center ${project.width / 2f},${project.height / 2f}, duration ${project.durationMs}ms).
Allowed tools: ${enabledToolIds.joinToString(",")}.
Shapes: $shapeList. Types: SHAPE,TEXT,GROUP,NULL,CAMERA.
Colors: #AARRGGBB hex (e.g. #FFC56F8D pink, #FFE9CC68 gold, #FF3B82F6 blue).
Return JSON with:
- "operationsJson": JSON string array of ops using exact existing layer "id" when modifying:
  add_layer: {"op":"add_layer","name":"...","type":"SHAPE|TEXT","shapeType":"...","x":${project.width / 2},"y":${project.height / 2},"width":240,"height":240,"fillColorHex":"#...","rotationZ":0,"opacity":1,"text":"...","fontSizeSp":64,"startTimeMs":0,"endTimeMs":${project.durationMs}}
  update_layer: {"op":"update_layer","layerId":"...","name":...,"x":...,"y":...,"width":...,"height":...,"rotationZ":...,"scaleX":...,"scaleY":...,"opacity":...,"fillColorHex":"#...","shapeType":"...","visible":true,"locked":false,"text":"...","fontSizeSp":...}
  remove_layer: {"op":"remove_layer","layerId":"..."}
  set_project_properties: {"op":"set_project_properties","name":...,"width":...,"height":...,"fps":...,"durationMs":...,"backgroundColorHex":"#..."}
- "userSummary": one concise sentence naming the layer and exact change.
        """.trimIndent()
    }

    private fun buildSystemPrompt(
        project: ProjectDocument,
        mode: AgentBuildMode,
        effort: AgentEffortLevel?,
        enabledToolIds: Set<String>,
        skillsText: String,
        mcpText: String
    ): String {
        val sampleEffectIds = EffectCatalog.all.take(40).joinToString(", ") { "${it.id}(${it.name})" }
        val allShapes = ShapeType.entries.joinToString(", ") { it.name }
        val modeInstruction = if (mode == AgentBuildMode.PLAN) {
            """
Mode: PLAN (Read-only planning mode).
- Do NOT apply changes right now. Set "operationsJson" to "[]".
- Produce a clear numbered step-by-step plan in "userSummary" detailing exact layers, effects, keyframes, and parameter changes recommended for '${project.name}'.
            """.trimIndent()
        } else {
            """
Mode: BUILD (Execute real timeline mutations).
- Draft concrete JSON operations in "operationsJson" using only allowed tools.
- When modifying a layer whose "animatedProps" includes the target property, update or add keyframes via upsert_keyframe so playback reflects the change immediately.
            """.trimIndent()
        }
        return """
You are the AI Motion Agent inside a real Alight Motion-style motion graphics editor.
$modeInstruction
${if (effort != null) "Reasoning Effort: ${effort.label}." else ""}
Allowed tools: ${enabledToolIds.joinToString(", ")}.
${if (skillsText.isNotBlank()) "Installed Skills:\n$skillsText\n" else ""}
${if (mcpText.isNotBlank()) "Connected MCP Servers: $mcpText\n" else ""}

Project coordinate system:
- Canvas is ${project.width}x${project.height} px, ${project.fps} fps, duration ${project.durationMs} ms.
- Layer positions (x, y) are the CENTER of the layer in project pixels (center of canvas is ${project.width / 2f}, ${project.height / 2f}).
- Colors are ARGB hex strings like "#FFC56F8D" (pink) or "#FFE9CC68" (gold).
- Shape types: $allShapes.
- Layer types: SHAPE, TEXT, GROUP, NULL, CAMERA.
- Easing presets: LINEAR, EASE_IN, EASE_OUT, EASE_IN_OUT, BOUNCE, ELASTIC, CYCLIC, STEPS, OVERSHOOT.
- Popular effectIds (and 169 total supported by id or name): $sampleEffectIds, deep_glow, beat_glow, warm_glow, liquid_glass, rgb_split, gaussian_blur, drop_shadow, pulse_opacity, pulse_size, spin, auto_shake, oscillate, wave_warp, swirl, chroma_key, luma_key, text_progress.

Return a JSON object with:
- "planSummary": short plain-text plan
- "thoughts": array of short reasoning strings
- "operationsJson": a JSON-encoded string containing an array of operation objects, each with "op":
  1) {"op":"set_project_properties","name":...,"width":...,"height":...,"fps":...,"durationMs":...,"backgroundColorHex":"#FF000000"}
  2) {"op":"add_layer","id":"optional_id","name":"Circle 1","type":"SHAPE","shapeType":"CIRCLE","x":540,"y":960,"width":240,"height":240,"rotationZ":0,"scaleX":1,"scaleY":1,"fillColorHex":"#FFC56F8D","gradientColorsHex":["#FF000000","#FFFFFFFF"],"gradientType":"LINEAR","gradientAngleDeg":45,"strokeEnabled":false,"strokeColorHex":"#FFFFFFFF","strokeWidth":4,"text":"...","fontSizeSp":64,"startTimeMs":0,"endTimeMs":5000}
  3) {"op":"update_layer","layerId":"existing_id_or_name","name":...,"x":...,"y":...,"width":...,"height":...,"rotationZ":...,"scaleX":...,"scaleY":...,"opacity":0.0..1.0,"blendMode":"NORMAL","fillColorHex":"#...","gradientColorsHex":["#...","#..."],"gradientType":"LINEAR","gradientAngleDeg":45,"strokeEnabled":true,"strokeColorHex":"#...","strokeWidth":4,"visible":true,"locked":false,"isClippingMask":false,"text":"..."}
  4) {"op":"remove_layer","layerId":"..."}
  5) {"op":"reorder_layers","orderedLayerIds":[...]}
  6) {"op":"set_layer_timing","layerId":"...","startTimeMs":0,"endTimeMs":5000}
  7) {"op":"upsert_keyframe","layerId":"...","propertyKey":"x|y|scaleX|scaleY|rotationZ|opacity|fillColor|fx:<effId>:<paramId>","timeMs":0,"numberValue":540,"colorHex":"#...","easing":"EASE_IN_OUT"}
  8) {"op":"remove_keyframe","layerId":"...","keyframeId":"..."}
  9) {"op":"add_effect","layerId":"existing_id_or_name_or_just_added_id","effectId":"motion_blur|glow|deep_glow|...","params":{"radius":24,"intensity":1.2,"tune":1.0}}
  10) {"op":"update_effect","layerId":"...","effectInstanceId":"...","enabled":true,"params":{...}}
  11) {"op":"remove_effect","layerId":"...","effectInstanceId":"..."}
  12) {"op":"add_marker","timeMs":1000,"label":"Beat 1","isBeat":true}
- "userSummary": plain words describing exact layer name and old -> new values (e.g. "Added Circle 1 in pink (#C56F8D)")
- "changes": array of {"layerName":"...","description":"..."}
        """.trimIndent()
    }

    private fun summarizeProjectCompact(project: ProjectDocument): String {
        val layersArr = JSONArray()
        project.layers.forEach { l ->
            layersArr.put(JSONObject().apply {
                put("id", l.id)
                put("name", l.name)
                put("type", l.type.name)
                if (l.type == LayerType.SHAPE) put("shape", l.shape.shapeType.name)
                put("x", l.x.toInt())
                put("y", l.y.toInt())
                put("w", l.width.toInt())
                put("h", l.height.toInt())
                put("color", "#%08X".format(l.fill.solidColorArgb))
                if (l.opacity < 0.99f) put("opacity", l.opacity)
                if (!l.visible) put("visible", false)
                if (l.keyframes.isNotEmpty()) {
                    put("animatedProps", JSONArray(l.keyframes.map { it.propertyKey }.distinct()))
                }
            })
        }
        return JSONObject().apply {
            put("dur", project.durationMs)
            put("bg", "#%08X".format(project.backgroundColorArgb))
            put("layers", layersArr)
        }.toString()
    }

    private fun summarizeProjectForPrompt(project: ProjectDocument): String {
        val layersArr = JSONArray()
        project.layers.forEach { l ->
            layersArr.put(JSONObject().apply {
                put("id", l.id)
                put("name", l.name)
                put("type", l.type.name)
                put("shapeType", l.shape.shapeType.name)
                put("x", l.x)
                put("y", l.y)
                put("width", l.width)
                put("height", l.height)
                put("scaleX", l.scaleX)
                put("scaleY", l.scaleY)
                put("rotationZ", l.rotationZ)
                put("opacity", l.opacity)
                put("visible", l.visible)
                put("locked", l.locked)
                put("fillColorHex", "#%08X".format(l.fill.solidColorArgb))
                put("startTimeMs", l.startTimeMs)
                put("endTimeMs", l.endTimeMs)
                if (l.effects.isNotEmpty()) {
                    put("effects", JSONArray(l.effects.map { "${it.id}:${it.effectId}(${it.displayName})" }))
                }
                put("keyframeCount", l.keyframes.size)
                if (l.keyframes.isNotEmpty()) {
                    put("animatedProps", JSONArray(l.keyframes.map { it.propertyKey }.distinct()))
                }
            })
        }
        return JSONObject().apply {
            put("name", project.name)
            put("width", project.width)
            put("height", project.height)
            put("fps", project.fps)
            put("durationMs", project.durationMs)
            put("layers", layersArr)
        }.toString()
    }

    private fun parseJsonRoot(raw: String): JSONObject {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        val slice = if (start >= 0 && end > start) cleaned.substring(start, end + 1) else cleaned
        return JSONObject(slice)
    }

    private fun extractOperationsArray(root: JSONObject): JSONArray {
        val direct = root.optJSONArray("operations")
        if (direct != null) return direct
        val opsJson = root.optString("operationsJson", "[]").trim()
        return if (opsJson.startsWith("[")) JSONArray(opsJson) else JSONArray()
    }

    internal fun parseOperations(arr: JSONArray, project: ProjectDocument): List<AiPatchOp> {
        val ops = mutableListOf<AiPatchOp>()
        // Map layer names created inside this draft or already existing so follow-up ops can reference by name or id
        val nameToId = project.layers.associate { it.name.lowercase() to it.id }.toMutableMap()
        var lastCreatedLayerId = project.layers.lastOrNull()?.id

        fun resolveLayerId(ref: String): String {
            val clean = ref.trim()
            if (clean.isEmpty() || clean.equals("last", true) || clean.equals("new", true) || clean.equals("this", true)) {
                return lastCreatedLayerId ?: clean
            }
            if (project.layers.any { it.id == clean }) return clean
            if (nameToId.containsValue(clean)) return clean
            nameToId[clean.lowercase()]?.let { return it }
            // Do NOT silently fall back to lastCreatedLayerId for unknown names/ids; let validator reject cleanly.
            return clean
        }

        fun resolveShapeType(raw: String): ShapeType {
            val key = raw.trim().uppercase().replace('-', '_').replace(' ', '_')
            val alias = when (key) {
                "OVAL", "ELLIPSE", "DOT" -> "CIRCLE"
                "BOX" -> "SQUARE"
                "RECT" -> "RECTANGLE"
                "ROUND_RECT", "ROUNDED_RECTANGLE" -> "ROUNDED_RECT"
                "ROUND_SQUARE" -> "ROUNDED_SQUARE"
                "BOLT" -> "LIGHTNING"
                "CROSS" -> "PLUS"
                else -> key
            }
            return runCatching { ShapeType.valueOf(alias) }.getOrDefault(ShapeType.CIRCLE)
        }

        fun parseFillSpec(o: JSONObject, baseFill: FillSpec = FillSpec()): FillSpec? {
            val gradArr = o.optJSONArray("gradientColorsHex")
            if (gradArr != null && gradArr.length() >= 2) {
                val parsedCols = (0 until gradArr.length()).mapNotNull { parseHexString(gradArr.optString(it)) }
                if (parsedCols.size >= 2) {
                    val stops = parsedCols.mapIndexed { idx, argb ->
                        GradientStop(idx.toFloat() / (parsedCols.size - 1).toFloat(), argb)
                    }
                    val gType = runCatching {
                        GradientType.valueOf(o.optString("gradientType", "LINEAR").uppercase())
                    }.getOrDefault(GradientType.LINEAR)
                    return baseFill.copy(
                        type = FillType.GRADIENT,
                        gradientType = gType,
                        gradientAngleDeg = o.optDouble("gradientAngleDeg", baseFill.gradientAngleDeg.toDouble()).toFloat(),
                        gradientStops = stops
                    )
                }
            }
            return null
        }

        fun parseStrokeSpec(o: JSONObject, baseStroke: StrokeSpec = StrokeSpec()): StrokeSpec? {
            if (!o.has("strokeEnabled") && !o.has("strokeColorHex") && !o.has("strokeWidth")) return null
            return baseStroke.copy(
                enabled = if (o.has("strokeEnabled")) o.optBoolean("strokeEnabled") else true,
                colorArgb = parseHexOpt(o, "strokeColorHex") ?: baseStroke.colorArgb,
                width = if (o.has("strokeWidth")) o.optDouble("strokeWidth", 4.0).toFloat().coerceIn(0f, 120f) else baseStroke.width
            )
        }

        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            when (o.optString("op").lowercase()) {
                "set_project_properties" -> ops += AiPatchOp.SetProjectProperties(
                    name = o.optString("name").takeIf { it.isNotBlank() },
                    width = if (o.has("width")) o.optInt("width") else null,
                    height = if (o.has("height")) o.optInt("height") else null,
                    fps = if (o.has("fps")) o.optInt("fps") else null,
                    durationMs = if (o.has("durationMs")) o.optLong("durationMs") else null,
                    backgroundColorArgb = parseHexOpt(o, "backgroundColorHex")
                )
                "add_layer" -> {
                    val newId = o.optString("id").takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                    val name = o.optString("name", "Layer ${project.layers.size + ops.size + 1}")
                    val type = runCatching { LayerType.valueOf(o.optString("type", "SHAPE").uppercase()) }
                        .getOrDefault(LayerType.SHAPE)
                    val shapeType = resolveShapeType(o.optString("shapeType", "CIRCLE"))
                    val w = o.optDouble("width", 220.0).toFloat()
                    val h = o.optDouble("height", 220.0).toFloat()
                    val fillCol = parseHexOpt(o, "fillColorHex") ?: 0xFFC56F8D
                    val fill = parseFillSpec(o, FillSpec(type = FillType.SOLID, solidColorArgb = fillCol))
                        ?: FillSpec(type = FillType.SOLID, solidColorArgb = fillCol)
                    val stroke = parseStrokeSpec(o) ?: StrokeSpec()
                    val layer = LayerNode(
                        id = newId,
                        name = name,
                        type = type,
                        startTimeMs = o.optLong("startTimeMs", 0L),
                        endTimeMs = o.optLong("endTimeMs", project.durationMs),
                        x = o.optDouble("x", project.width * 0.5).toFloat(),
                        y = o.optDouble("y", project.height * 0.5).toFloat(),
                        width = w,
                        height = h,
                        rotationZ = o.optDouble("rotationZ", 0.0).toFloat(),
                        scaleX = o.optDouble("scaleX", 1.0).toFloat(),
                        scaleY = o.optDouble("scaleY", 1.0).toFloat(),
                        opacity = o.optDouble("opacity", 1.0).toFloat(),
                        blendMode = o.optString("blendMode").takeIf { it.isNotBlank() }?.let {
                            runCatching { BlendModeType.valueOf(it.uppercase()) }.getOrNull()
                        } ?: BlendModeType.NORMAL,
                        fill = fill,
                        stroke = stroke,
                        shape = ShapeSpec(shapeType = shapeType, width = w, height = h, cornerRadius = o.optDouble("cornerRadius", 24.0).toFloat()),
                        text = TextSpec(
                            text = o.optString("text", name),
                            fontSizeSp = o.optDouble("fontSizeSp", 64.0).toFloat()
                        )
                    )
                    nameToId[name.lowercase()] = newId
                    lastCreatedLayerId = newId
                    ops += AiPatchOp.AddLayer(layer)
                }
                "update_layer" -> {
                    val targetId = resolveLayerId(o.optString("layerId"))
                    val existing = project.layers.firstOrNull { it.id == targetId }
                    val gradientFill = parseFillSpec(o, existing?.fill ?: FillSpec())
                    val strokeSpec = parseStrokeSpec(o, existing?.stroke ?: StrokeSpec())
                    ops += AiPatchOp.UpdateLayer(
                        layerId = targetId,
                        name = o.optString("name").takeIf { it.isNotBlank() },
                        x = if (o.has("x")) o.optDouble("x").toFloat() else null,
                        y = if (o.has("y")) o.optDouble("y").toFloat() else null,
                        z = if (o.has("z")) o.optDouble("z").toFloat() else null,
                        width = if (o.has("width")) o.optDouble("width").toFloat() else null,
                        height = if (o.has("height")) o.optDouble("height").toFloat() else null,
                        rotationZ = if (o.has("rotationZ")) o.optDouble("rotationZ").toFloat() else null,
                        scaleX = if (o.has("scaleX")) o.optDouble("scaleX").toFloat() else null,
                        scaleY = if (o.has("scaleY")) o.optDouble("scaleY").toFloat() else null,
                        skewX = if (o.has("skewX")) o.optDouble("skewX").toFloat() else null,
                        skewY = if (o.has("skewY")) o.optDouble("skewY").toFloat() else null,
                        opacity = if (o.has("opacity")) o.optDouble("opacity").toFloat() else null,
                        blendMode = o.optString("blendMode").takeIf { it.isNotBlank() }?.let {
                            runCatching { BlendModeType.valueOf(it.uppercase()) }.getOrNull()
                        },
                        fillColorArgb = if (gradientFill == null) parseHexOpt(o, "fillColorHex") else null,
                        fill = gradientFill,
                        stroke = strokeSpec,
                        shapeType = o.optString("shapeType").takeIf { it.isNotBlank() }?.let { resolveShapeType(it) },
                        cornerRadius = if (o.has("cornerRadius")) o.optDouble("cornerRadius").toFloat() else null,
                        text = o.optString("text").takeIf { it.isNotBlank() },
                        fontSizeSp = if (o.has("fontSizeSp")) o.optDouble("fontSizeSp").toFloat() else null,
                        visible = if (o.has("visible")) o.optBoolean("visible") else null,
                        locked = if (o.has("locked")) o.optBoolean("locked") else null,
                        parentId = o.optString("parentId").takeIf { o.has("parentId") && it.isNotBlank() }?.let { resolveLayerId(it) },
                        isClippingMask = if (o.has("isClippingMask")) o.optBoolean("isClippingMask") else null
                    )
                }
                "remove_layer" -> ops += AiPatchOp.RemoveLayer(resolveLayerId(o.optString("layerId")))
                "reorder_layers" -> {
                    val idsArr = o.optJSONArray("orderedLayerIds") ?: JSONArray()
                    ops += AiPatchOp.ReorderLayers((0 until idsArr.length()).map { resolveLayerId(idsArr.getString(it)) })
                }
                "set_layer_timing" -> ops += AiPatchOp.SetLayerTiming(
                    layerId = resolveLayerId(o.optString("layerId")),
                    startTimeMs = o.optLong("startTimeMs", 0L),
                    endTimeMs = o.optLong("endTimeMs", project.durationMs)
                )
                "upsert_keyframe" -> {
                    val targetId = resolveLayerId(o.optString("layerId"))
                    val colorHex = parseHexOpt(o, "colorHex")
                    val kfVal = if (colorHex != null) {
                        KeyframeValue.ColorValue(colorHex)
                    } else {
                        KeyframeValue.NumberValue(o.optDouble("numberValue", 0.0).toFloat())
                    }
                    val easing = runCatching { EasingPreset.valueOf(o.optString("easing", "EASE_IN_OUT").uppercase()) }
                        .getOrDefault(EasingPreset.EASE_IN_OUT)
                    ops += AiPatchOp.UpsertKeyframe(
                        layerId = targetId,
                        keyframe = Keyframe(
                            propertyKey = o.optString("propertyKey", "x"),
                            timeMs = o.optLong("timeMs", 0L),
                            value = kfVal,
                            easing = EasingSpec(preset = easing)
                        )
                    )
                }
                "remove_keyframe" -> ops += AiPatchOp.RemoveKeyframe(
                    layerId = resolveLayerId(o.optString("layerId")),
                    keyframeId = o.optString("keyframeId")
                )
                "add_effect" -> {
                    val targetId = resolveLayerId(o.optString("layerId"))
                    val effRef = o.optString("effectId", "beat_glow")
                    val def = EffectCatalog.byId(effRef) ?: EffectCatalog.byId("beat_glow")!!
                    val instance = def.createInstance()
                    val overrides = parseEffectParamOverrides(o.optJSONObject("params"))
                    val merged = instance.copy(params = instance.params + overrides)
                    ops += AiPatchOp.AddEffect(targetId, merged)
                }
                "update_effect" -> {
                    val targetId = resolveLayerId(o.optString("layerId"))
                    ops += AiPatchOp.UpdateEffect(
                        layerId = targetId,
                        effectInstanceId = o.optString("effectInstanceId"),
                        enabled = if (o.has("enabled")) o.optBoolean("enabled") else null,
                        params = parseEffectParamOverrides(o.optJSONObject("params"))
                    )
                }
                "remove_effect" -> ops += AiPatchOp.RemoveEffect(
                    layerId = resolveLayerId(o.optString("layerId")),
                    effectInstanceId = o.optString("effectInstanceId")
                )
                "add_marker" -> ops += AiPatchOp.AddMarker(
                    TimelineMarker(
                        timeMs = o.optLong("timeMs", 0L),
                        label = o.optString("label", "Beat"),
                        isBeat = o.optBoolean("isBeat", true)
                    )
                )
            }
        }
        return ops
    }

    private fun parseEffectParamOverrides(obj: JSONObject?): Map<String, EffectParamValue> {
        if (obj == null) return emptyMap()
        val map = mutableMapOf<String, EffectParamValue>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.opt(k)
            when (v) {
                is Boolean -> map[k] = EffectParamValue.BoolVal(v)
                is Number -> map[k] = EffectParamValue.FloatVal(v.toFloat())
                is String -> {
                    if (v.startsWith("#")) {
                        parseHexString(v)?.let { map[k] = EffectParamValue.ColorVal(it) }
                    } else {
                        map[k] = EffectParamValue.EnumVal(v)
                    }
                }
            }
        }
        return map
    }

    private fun parseHexOpt(obj: JSONObject, key: String): Long? {
        if (!obj.has(key)) return null
        return parseHexString(obj.optString(key))
    }

    private fun parseHexString(raw: String): Long? {
        val clean = raw.trim().removePrefix("#")
        return runCatching {
            when (clean.length) {
                6 -> 0xFF000000L or clean.toLong(16)
                8 -> clean.toLong(16)
                else -> null
            }
        }.getOrNull()
    }

    private fun requiredToolId(op: AiPatchOp): String = when (op) {
        is AiPatchOp.SetProjectProperties -> "set_project_properties"
        is AiPatchOp.AddLayer -> "add_layer"
        is AiPatchOp.UpdateLayer -> "update_layer"
        is AiPatchOp.RemoveLayer -> "remove_layer"
        is AiPatchOp.ReorderLayers -> "reorder_layers"
        is AiPatchOp.SetLayerTiming -> "set_layer_timing"
        is AiPatchOp.UpsertKeyframe, is AiPatchOp.RemoveKeyframe -> "manage_keyframes"
        is AiPatchOp.AddEffect, is AiPatchOp.UpdateEffect, is AiPatchOp.RemoveEffect, is AiPatchOp.ReorderEffects -> "manage_effects"
        is AiPatchOp.SetAsset -> "set_asset"
        is AiPatchOp.AddMarker -> "add_marker"
    }

    private fun isOpPermitted(op: AiPatchOp, enabled: Set<String>): Boolean =
        enabled.contains(requiredToolId(op))

    private fun opToolName(op: AiPatchOp): String = when (op) {
        is AiPatchOp.SetProjectProperties -> "setProjectProperties"
        is AiPatchOp.AddLayer -> "addLayer"
        is AiPatchOp.UpdateLayer -> "updateLayer"
        is AiPatchOp.RemoveLayer -> "removeLayer"
        is AiPatchOp.ReorderLayers -> "reorderLayers"
        is AiPatchOp.SetLayerTiming -> "setLayerTiming"
        is AiPatchOp.UpsertKeyframe -> "upsertKeyframe"
        is AiPatchOp.RemoveKeyframe -> "removeKeyframe"
        is AiPatchOp.AddEffect -> "apply${op.effect.displayName.replace(" ", "")}"
        is AiPatchOp.UpdateEffect -> "updateEffect"
        is AiPatchOp.RemoveEffect -> "removeEffect"
        is AiPatchOp.ReorderEffects -> "reorderEffects"
        is AiPatchOp.SetAsset -> "setAsset"
        is AiPatchOp.AddMarker -> "addMarker"
    }

    private fun opDetail(op: AiPatchOp): String = when (op) {
        is AiPatchOp.SetProjectProperties -> "Update project metadata (${op.name ?: "properties"})"
        is AiPatchOp.AddLayer -> "Added ${op.layer.name} (${op.layer.type.name})"
        is AiPatchOp.UpdateLayer -> "Updated layer ${op.name ?: op.layerId}"
        is AiPatchOp.RemoveLayer -> "Removed layer ${op.layerId}"
        is AiPatchOp.ReorderLayers -> "Reordered ${op.orderedLayerIds.size} layers"
        is AiPatchOp.SetLayerTiming -> "Set timing ${op.startTimeMs}ms..${op.endTimeMs}ms"
        is AiPatchOp.UpsertKeyframe -> "Keyframed ${op.keyframe.propertyKey} at ${op.keyframe.timeMs}ms"
        is AiPatchOp.RemoveKeyframe -> "Removed keyframe ${op.keyframeId}"
        is AiPatchOp.AddEffect -> "Added ${op.effect.displayName} (${op.effect.effectId})"
        is AiPatchOp.UpdateEffect -> "Updated effect ${op.effectInstanceId}"
        is AiPatchOp.RemoveEffect -> "Removed effect ${op.effectInstanceId}"
        is AiPatchOp.ReorderEffects -> "Reordered effects"
        is AiPatchOp.SetAsset -> "Assigned asset ${op.assetId}"
        is AiPatchOp.AddMarker -> "Added marker '${op.marker.label}' at ${op.marker.timeMs}ms"
    }

    private fun buildChangeCards(
        ops: List<AiPatchOp>,
        updated: ProjectDocument,
        rawChanges: JSONArray?
    ): List<ChatChangeCard> {
        val byName = updated.layers.associateBy { it.name.lowercase() }
        val byId = updated.layers.associateBy { it.id }
        val cards = mutableListOf<ChatChangeCard>()

        if (rawChanges != null) {
            for (i in 0 until rawChanges.length()) {
                val o = rawChanges.optJSONObject(i) ?: continue
                val lName = o.optString("layerName")
                val desc = o.optString("description")
                val layer = byName[lName.lowercase()]
                if (layer != null) {
                    cards += ChatChangeCard(layer.id, layer.name, desc.ifBlank { "Updated ${layer.name}" })
                }
            }
        }
        if (cards.isEmpty()) {
            ops.forEach { op ->
                val lid = when (op) {
                    is AiPatchOp.AddLayer -> op.layer.id
                    is AiPatchOp.UpdateLayer -> op.layerId
                    is AiPatchOp.SetLayerTiming -> op.layerId
                    is AiPatchOp.UpsertKeyframe -> op.layerId
                    is AiPatchOp.AddEffect -> op.layerId
                    is AiPatchOp.UpdateEffect -> op.layerId
                    else -> null
                }
                val layer = lid?.let { byId[it] }
                if (layer != null && cards.none { it.layerId == layer.id }) {
                    cards += ChatChangeCard(layer.id, layer.name, opDetail(op))
                }
            }
        }
        return cards
    }
}
