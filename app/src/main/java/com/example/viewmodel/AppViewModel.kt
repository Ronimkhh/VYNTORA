package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiAgentOrchestrator
import com.example.ai.ProviderClients
import com.example.data.ProjectRepository
import com.example.data.SettingsRepository
import com.example.effects.EffectCatalog
import com.example.effects.EffectDefinition
import com.example.effects.KeyframeEvaluator
import com.example.effects.TimelineOperations
import com.example.engine.ExportConfig
import com.example.engine.ExportOutcome
import com.example.engine.ExportProgress
import com.example.engine.ProjectRenderer
import com.example.engine.Mp4Exporter
import com.example.model.AgentBuildMode
import com.example.model.AgentEffortLevel
import com.example.model.AiAgentPreferences
import com.example.model.AiContextPermissions
import com.example.model.AiJobPhase
import com.example.model.AiProviderConfig
import com.example.model.AiStudioView
import com.example.model.AnimationSpeed
import com.example.model.AppBottomTab
import com.example.model.EditorPreferences
import com.example.model.PerformancePreferences
import com.example.model.SettingsRoute
import com.example.model.BlendModeType
import com.example.model.BuiltInProviderType
import com.example.model.ChatMessage
import com.example.model.ChatSession
import com.example.model.EasingPreset
import com.example.model.EasingSpec
import com.example.model.EffectInstance
import com.example.model.EffectParamValue
import com.example.model.FillSpec
import com.example.model.FillType
import com.example.model.Keyframe
import com.example.model.KeyframeValue
import com.example.model.LayerNode
import com.example.model.LayerType
import com.example.model.McpServerConfig
import com.example.model.ModelInfo
import com.example.model.ProjectDocument
import com.example.model.ProjectSummary
import com.example.model.PropertyKeys
import com.example.model.ShapeSpec
import com.example.model.ShapeType
import com.example.model.SkillEntry
import com.example.model.StrokeSpec
import com.example.model.ShadowSpec
import com.example.model.TextSpec
import com.example.model.TimelineMarker
import com.example.model.VectorStrokePath
import com.example.model.WorkedStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

enum class AppMode {
    AGENT,
    EDITOR,
    HOME,
    PROJECTS,
    ASSETS,
    SETTINGS
}

enum class EditorToolPanel(val title: String) {
    NONE(""),
    MOVE_TRANSFORM("Move & Transform"),
    COLOR_FILL("Color & Fill"),
    BORDER_SHADOW("Border & Shadow"),
    BLENDING_OPACITY("Blending & Opacity"),
    EFFECTS("Effects"),
    EDIT_SHAPE("Edit Shape"),
    EFFECT_PARAMS("Effect Parameters"),
    KEYFRAME_GRAPH("Curve Editor"),
    AUDIO_EDIT("Audio"),
    SPEED("Speed"),
    PRESETS("Presets")
}

data class CopiedLayerStyle(
    val fill: FillSpec,
    val stroke: StrokeSpec,
    val shadow: ShadowSpec,
    val opacity: Float,
    val blendMode: BlendModeType
)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    val projectRepository = ProjectRepository(application)
    val settingsRepository = SettingsRepository(application)
    private val orchestrator = AiAgentOrchestrator(projectRepository, settingsRepository)
    private val renderer = ProjectRenderer(projectRepository)

    // Single-shell launch lands directly in the Editor (most recent project or Editor empty state).
    private val _appMode = MutableStateFlow(AppMode.EDITOR)
    val appMode: StateFlow<AppMode> = _appMode.asStateFlow()

    private val _projectsLoading = MutableStateFlow(true)
    val projectsLoading: StateFlow<Boolean> = _projectsLoading.asStateFlow()

    private val _projectsError = MutableStateFlow<String?>(null)
    val projectsError: StateFlow<String?> = _projectsError.asStateFlow()

    // Immersive AI Studio pushed route (bottom navigation hidden while open).
    private val _aiStudioOpen = MutableStateFlow(false)
    val aiStudioOpen: StateFlow<Boolean> = _aiStudioOpen.asStateFlow()

    private val _aiStudioOrigin = MutableStateFlow(AppMode.EDITOR)
    val aiStudioOrigin: StateFlow<AppMode> = _aiStudioOrigin.asStateFlow()

    private val _aiStudioStack = MutableStateFlow(listOf(AiStudioView.MAIN))
    val aiStudioStack: StateFlow<List<AiStudioView>> = _aiStudioStack.asStateFlow()

    // Global Settings focused-screen stack (bottom navigation stays visible with Settings active).
    private val _settingsStack = MutableStateFlow(listOf(SettingsRoute.HOME))
    val settingsStack: StateFlow<List<SettingsRoute>> = _settingsStack.asStateFlow()

    // Session-only placeholder preferences shared by AI Studio and Settings.
    private val _agentPrefs = MutableStateFlow(AiAgentPreferences())
    val agentPrefs: StateFlow<AiAgentPreferences> = _agentPrefs.asStateFlow()

    private val _contextPermissions = MutableStateFlow(AiContextPermissions())
    val contextPermissions: StateFlow<AiContextPermissions> = _contextPermissions.asStateFlow()

    private val _editorPrefs = MutableStateFlow(EditorPreferences())
    val editorPrefs: StateFlow<EditorPreferences> = _editorPrefs.asStateFlow()

    private val _performancePrefs = MutableStateFlow(PerformancePreferences())
    val performancePrefs: StateFlow<PerformancePreferences> = _performancePrefs.asStateFlow()

    private val _reduceMotion = MutableStateFlow(false)
    val reduceMotion: StateFlow<Boolean> = _reduceMotion.asStateFlow()

    val projects: StateFlow<List<ProjectSummary>> = projectRepository.projects
    val activeProject: StateFlow<ProjectDocument?> = projectRepository.activeProject
    val lockedProjectId: StateFlow<String?> = projectRepository.lockedProjectId
    val canUndo: StateFlow<Boolean> = projectRepository.canUndo
    val canRedo: StateFlow<Boolean> = projectRepository.canRedo

    val themeId: StateFlow<String> = settingsRepository.themeId
    val animationSpeed: StateFlow<AnimationSpeed> = settingsRepository.animationSpeed
    val hasCompletedOnboarding: StateFlow<Boolean> = settingsRepository.hasCompletedOnboarding
    val providers: StateFlow<List<AiProviderConfig>> = settingsRepository.providers
    val selectedProviderId: StateFlow<String> = settingsRepository.selectedProviderId
    val selectedModelId: StateFlow<String> = settingsRepository.selectedModelId
    val skills: StateFlow<List<SkillEntry>> = settingsRepository.skills
    val mcpServers: StateFlow<List<McpServerConfig>> = settingsRepository.mcpServers
    val toolPermissions = settingsRepository.toolPermissions
    val chatSessions: StateFlow<List<ChatSession>> = settingsRepository.chatSessions
    val favouriteEffectIds = settingsRepository.favouriteEffectIds
    val recentEffectIds = settingsRepository.recentEffectIds

    // Editor runtime state
    private val _selectedLayerId = MutableStateFlow<String?>(null)
    val selectedLayerId: StateFlow<String?> = _selectedLayerId.asStateFlow()

    private val _selectedLayerIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedLayerIds: StateFlow<Set<String>> = _selectedLayerIds.asStateFlow()

    private val _isTimelineSelectionMode = MutableStateFlow(false)
    val isTimelineSelectionMode: StateFlow<Boolean> = _isTimelineSelectionMode.asStateFlow()

    private val _selectedKeyframeRef = MutableStateFlow<Pair<String, String>?>(null)
    val selectedKeyframeRef: StateFlow<Pair<String, String>?> = _selectedKeyframeRef.asStateFlow()

    private val _playheadMs = MutableStateFlow(0L)
    val playheadMs: StateFlow<Long> = _playheadMs.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _activeTool = MutableStateFlow(EditorToolPanel.NONE)
    val activeTool: StateFlow<EditorToolPanel> = _activeTool.asStateFlow()

    private val _selectedEffectInstanceId = MutableStateFlow<String?>(null)
    val selectedEffectInstanceId: StateFlow<String?> = _selectedEffectInstanceId.asStateFlow()

    private val _activeKeyframeProperty = MutableStateFlow(PropertyKeys.X)
    val activeKeyframeProperty: StateFlow<String> = _activeKeyframeProperty.asStateFlow()

    private val _isFastDragging = MutableStateFlow(false)
    val isFastDragging: StateFlow<Boolean> = _isFastDragging.asStateFlow()

    private val _previewBitmap = MutableStateFlow<Bitmap?>(null)
    val previewBitmap: StateFlow<Bitmap?> = _previewBitmap.asStateFlow()

    private val _copiedStyle = MutableStateFlow<CopiedLayerStyle?>(null)
    val copiedStyle: StateFlow<CopiedLayerStyle?> = _copiedStyle.asStateFlow()

    private val _copiedEffect = MutableStateFlow<EffectInstance?>(null)
    val copiedEffect: StateFlow<EffectInstance?> = _copiedEffect.asStateFlow()

    private val _copiedAllEffects = MutableStateFlow<List<EffectInstance>>(emptyList())
    val copiedAllEffects: StateFlow<List<EffectInstance>> = _copiedAllEffects.asStateFlow()

    private val _copiedLayer = MutableStateFlow<LayerNode?>(null)
    val copiedLayer: StateFlow<LayerNode?> = _copiedLayer.asStateFlow()

    private val _copiedKeyframes = MutableStateFlow<List<Keyframe>>(emptyList())
    val copiedKeyframes: StateFlow<List<Keyframe>> = _copiedKeyframes.asStateFlow()

    private val _savedElements = MutableStateFlow<List<LayerNode>>(emptyList())
    val savedElements: StateFlow<List<LayerNode>> = _savedElements.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    // AI Agent Chat runtime state
    private val _currentChatId = MutableStateFlow(UUID.randomUUID().toString())
    val currentChatId: StateFlow<String> = _currentChatId.asStateFlow()

    private val _currentMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val currentMessages: StateFlow<List<ChatMessage>> = _currentMessages.asStateFlow()

    private val _buildMode = MutableStateFlow(AgentBuildMode.BUILD)
    val buildMode: StateFlow<AgentBuildMode> = _buildMode.asStateFlow()

    private val _effortLevel = MutableStateFlow(AgentEffortLevel.MEDIUM)
    val effortLevel: StateFlow<AgentEffortLevel> = _effortLevel.asStateFlow()

    private val _aiJobPhase = MutableStateFlow(AiJobPhase.IDLE)
    val aiJobPhase: StateFlow<AiJobPhase> = _aiJobPhase.asStateFlow()

    private val _liveWorkedSteps = MutableStateFlow<List<WorkedStep>>(emptyList())
    val liveWorkedSteps: StateFlow<List<WorkedStep>> = _liveWorkedSteps.asStateFlow()

    private val _pendingAttachmentName = MutableStateFlow<String?>(null)
    val pendingAttachmentName: StateFlow<String?> = _pendingAttachmentName.asStateFlow()

    // Export state
    private val _exportProgress = MutableStateFlow<ExportProgress?>(null)
    val exportProgress: StateFlow<ExportProgress?> = _exportProgress.asStateFlow()

    private val _exportOutcome = MutableStateFlow<ExportOutcome?>(null)
    val exportOutcome: StateFlow<ExportOutcome?> = _exportOutcome.asStateFlow()

    private var playJob: Job? = null
    private var aiJob: Job? = null
    private var restoreQualityJob: Job? = null
    private var exportJob: Job? = null
    private var gestureStartSnapshot: ProjectDocument? = null

    init {
        // Ensure projects list is fresh, then resume the most recent project in the Editor.
        projectRepository.refreshProjectListSync()
        viewModelScope.launch {
            refreshProjectsInternal()
            if (projectRepository.activeProject.value == null) {
                val recent = projectRepository.projects.value.maxByOrNull { it.lastOpenedAtMs }
                if (recent != null) {
                    projectRepository.openProjectSync(recent.id)?.let {
                        _playheadMs.value = 0L
                        _activeTool.value = EditorToolPanel.NONE
                    }
                }
            }
        }

        // Reactive deterministic frame renderer. Conflate rapid scrub/playback emissions and let
        // collectLatest cancel superseded work so the newest playhead frame always wins.
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(
                projectRepository.activeProject,
                _playheadMs,
                _isFastDragging,
                _isPlaying
            ) { project, timeMs, fast, playing ->
                PreviewFrameRequest(project, timeMs, fast, playing)
            }.conflate().collectLatest { request ->
                val project = request.project
                if (project == null) {
                    _previewBitmap.value = null
                    return@collectLatest
                }
                val maxDim = when {
                    request.fast -> 288
                    request.playing -> 540
                    else -> 720
                }
                val aspect = project.width.toFloat() / max(1, project.height)
                val (rw, rh) = if (aspect >= 1f) {
                    maxDim to max(64, (maxDim / aspect).roundToInt())
                } else {
                    max(64, (maxDim * aspect).roundToInt()) to maxDim
                }
                val bmp = withContext(Dispatchers.Default) {
                    renderer.renderFrame(project, request.timeMs, rw, rh, fastPreview = request.fast)
                }
                if (currentCoroutineContext().isActive) {
                    _previewBitmap.value = bmp
                } else {
                    bmp.recycle()
                }
            }
        }
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    // ==================== NAVIGATION ====================
    private suspend fun refreshProjectsInternal() {
        _projectsLoading.value = true
        _projectsError.value = null
        val res = withContext(Dispatchers.IO) {
            runCatching { projectRepository.refreshProjectListSync() }
        }
        res.onFailure {
            _projectsError.value = it.localizedMessage ?: "Couldn't read projects stored on this device."
        }
        _projectsLoading.value = false
    }

    fun retryLoadProjects() {
        viewModelScope.launch { refreshProjectsInternal() }
    }

    fun switchMode(target: AppMode) {
        if (_appMode.value == AppMode.EDITOR && target != AppMode.EDITOR) {
            stopPlayback()
            projectRepository.flushActiveProjectNow()
        }
        _appMode.value = target
    }

    fun returnToEditor() {
        switchMode(AppMode.EDITOR)
    }

    fun selectBottomTab(tab: AppBottomTab) {
        if (_aiStudioOpen.value) return
        when (tab) {
            AppBottomTab.HOME -> switchMode(AppMode.HOME)
            AppBottomTab.PROJECTS -> switchMode(AppMode.PROJECTS)
            AppBottomTab.AI_STUDIO -> openAiStudio()
            AppBottomTab.ASSETS -> switchMode(AppMode.ASSETS)
            AppBottomTab.SETTINGS -> {
                _settingsStack.value = listOf(SettingsRoute.HOME)
                switchMode(AppMode.SETTINGS)
            }
        }
    }

    /** System Back while on a top-level tab: sub-screens pop first, otherwise returns to the Editor. */
    fun handleTabBack(): Boolean {
        if (_appMode.value == AppMode.EDITOR || _appMode.value == AppMode.AGENT) return false
        if (_appMode.value == AppMode.SETTINGS && _settingsStack.value.size > 1) {
            _settingsStack.value = _settingsStack.value.dropLast(1)
            return true
        }
        switchMode(AppMode.EDITOR)
        return true
    }

    fun closeSettings() {
        if (!settingsBack()) switchMode(AppMode.EDITOR)
    }

    /** Called when the first-run onboarding finishes. */
    fun completeOnboarding() {
        settingsRepository.markOnboardingShown()
        _appMode.value = AppMode.EDITOR
    }

    fun openSettings() {
        _settingsStack.value = listOf(SettingsRoute.HOME)
        switchMode(AppMode.SETTINGS)
    }

    fun openSettingsRoute(route: SettingsRoute) {
        if (route == SettingsRoute.HOME) {
            _settingsStack.value = listOf(SettingsRoute.HOME)
            return
        }
        val cur = _settingsStack.value
        if (cur.lastOrNull() == route) return
        _settingsStack.value = cur + route
    }

    fun settingsBack(): Boolean {
        val cur = _settingsStack.value
        if (cur.size > 1) {
            _settingsStack.value = cur.dropLast(1)
            return true
        }
        return false
    }

    // ==================== IMMERSIVE AI STUDIO ROUTE ====================
    fun openAiStudio() {
        if (_aiStudioOpen.value) return
        val origin = _appMode.value
        _aiStudioOrigin.value = if (origin == AppMode.AGENT) AppMode.EDITOR else origin
        _aiStudioStack.value = listOf(AiStudioView.MAIN)
        // Apply the saved default build mode / effort level to the new AI Studio session.
        val prefs = _agentPrefs.value
        _buildMode.value = prefs.defaultBuildMode
        _effortLevel.value = prefs.defaultEffortLevel
        _aiStudioOpen.value = true
    }

    fun pushAiStudioView(view: AiStudioView) {
        if (!_aiStudioOpen.value) return
        if (view == AiStudioView.MAIN) {
            _aiStudioStack.value = listOf(AiStudioView.MAIN)
            return
        }
        val cur = _aiStudioStack.value
        if (cur.lastOrNull() == view) return
        _aiStudioStack.value = cur + view
    }

    /** Identical for the top-left back arrow and system Back. Returns false when already closed. */
    fun aiStudioBack(): Boolean {
        if (!_aiStudioOpen.value) return false
        val cur = _aiStudioStack.value
        return if (cur.size > 1) {
            _aiStudioStack.value = cur.dropLast(1)
            true
        } else {
            _aiStudioOpen.value = false
            _aiStudioStack.value = listOf(AiStudioView.MAIN)
            true
        }
    }

    /** Closes AI Studio from any depth and restores the recorded origin screen below. */
    fun closeAiStudio() {
        if (!_aiStudioOpen.value) return
        _aiStudioOpen.value = false
        _aiStudioStack.value = listOf(AiStudioView.MAIN)
    }

    // ==================== SHARED LOCAL PLACEHOLDER PREFERENCES ====================
    fun updateAgentPrefs(prefs: AiAgentPreferences) {
        _agentPrefs.value = if (!prefs.cloudProcessingConsent) {
            prefs.copy(sendPreviewFrames = false)
        } else prefs
    }

    fun updateContextPermissions(permissions: AiContextPermissions) {
        _contextPermissions.value = permissions
    }

    fun updateEditorPrefs(prefs: EditorPreferences) {
        _editorPrefs.value = prefs
    }

    fun updatePerformancePrefs(prefs: PerformancePreferences) {
        _performancePrefs.value = prefs
    }

    fun setReduceMotion(enabled: Boolean) {
        _reduceMotion.value = enabled
    }

    /** Provider/model selection used by the single-shell Settings screen (capabilities refresh in background). */
    fun selectProviderAndModelLocal(providerId: String, modelId: String) {
        if (providerId.isBlank() || modelId.isBlank()) return
        selectModel(providerId, modelId)
    }

    /** API key save into the on-device encrypted vault (no network request, no model change). */
    fun saveProviderKeyLocal(providerId: String, rawApiKey: String) {
        settingsRepository.updateProviderKeyLocal(providerId, rawApiKey)
        showToast(if (rawApiKey.isBlank()) "API key cleared from this device" else "API key saved on this device")
    }

    /** Endpoint save into local settings; nothing is probed or validated until you test. */
    fun saveProviderEndpointLocal(providerId: String, baseUrl: String) {
        settingsRepository.updateProviderEndpointLocal(providerId, baseUrl)
        showToast("Endpoint saved. Tap Test connection to verify it.")
    }

    /** Opens global Settings → AI Provider from AI Studio (closes the immersive route first). */
    fun openProviderSettings() {
        _aiStudioOpen.value = false
        _aiStudioStack.value = listOf(AiStudioView.MAIN)
        _settingsStack.value = listOf(SettingsRoute.HOME, SettingsRoute.AI_PROVIDER)
        switchMode(AppMode.SETTINGS)
    }

    /** Saves an MCP server config locally without probing or testing the endpoint. */
    fun saveMcpServerLocal(name: String, endpointUrl: String, transport: String) {
        val cleanName = name.trim().ifBlank { "MCP Server" }
        val cleanUrl = endpointUrl.trim()
        if (cleanUrl.isBlank()) {
            showToast("Enter an MCP endpoint URL first")
            return
        }
        settingsRepository.addOrUpdateMcpServer(
            McpServerConfig(
                name = cleanName,
                endpointUrl = cleanUrl,
                transport = transport,
                connected = false,
                lastStatus = "Saved — not tested (UI-only build)"
            ),
            null
        )
        showToast("Saved '$cleanName' locally. No connection test was run.")
    }

    fun shareProject(projectId: String) {
        val intent = shareProjectJsonIntent(projectId) ?: return
        val ctx = getApplication<Application>()
        ctx.startActivity(Intent.createChooser(intent, "Share project").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openProjectInEditor(projectId: String, selectLayerId: String? = null) {
        stopPlayback()
        val opened = projectRepository.openProjectSync(projectId)
        if (opened != null) {
            _playheadMs.value = 0L
            _selectedLayerId.value = selectLayerId
            _selectedLayerIds.value = emptySet()
            _isTimelineSelectionMode.value = false
            _selectedKeyframeRef.value = null
            _activeTool.value = EditorToolPanel.NONE
            _appMode.value = AppMode.EDITOR
        }
    }

    fun startEditingStarterProject() {
        projectRepository.createStarterProject()
        _playheadMs.value = 0L
        _selectedLayerId.value = null
        _selectedLayerIds.value = emptySet()
        _isTimelineSelectionMode.value = false
        _selectedKeyframeRef.value = null
        _activeTool.value = EditorToolPanel.NONE
        _appMode.value = AppMode.EDITOR
    }

    fun createNewProject(
        name: String,
        width: Int,
        height: Int,
        fps: Int,
        backgroundColorArgb: Long
    ) {
        projectRepository.createProject(name, width, height, fps, backgroundColorArgb)
        _playheadMs.value = 0L
        _selectedLayerId.value = null
        _selectedLayerIds.value = emptySet()
        _isTimelineSelectionMode.value = false
        _selectedKeyframeRef.value = null
        _activeTool.value = EditorToolPanel.NONE
        _appMode.value = AppMode.EDITOR
    }

    // ==================== PROJECTS CRUD ====================
    fun togglePinProject(id: String) = projectRepository.togglePinProject(id)
    fun renameProject(id: String, name: String) = projectRepository.renameProject(id, name)
    fun deleteProject(id: String) = projectRepository.deleteProject(id)

    fun duplicateProject(id: String) {
        val copy = projectRepository.duplicateProject(id)
        if (copy != null) {
            showToast("Duplicated as '${copy.name}'")
        } else {
            showToast("Couldn't duplicate this project")
        }
    }

    /** Home → Import Media: uses the active/most recent project, or creates a blank one when none exists. */
    fun importMediaFromHome(uri: Uri) {
        if (activeProject.value == null) {
            val recent = projects.value.maxByOrNull { it.lastOpenedAtMs }
            if (recent != null) {
                openProjectInEditor(recent.id)
            } else {
                createNewProject("Project 1", 1080, 1920, 30, 0xFF17191D)
            }
        }
        addMediaFromUri(uri, false)
    }
    fun exportProjectJson(id: String): String? = projectRepository.exportProjectJson(id)

    fun shareProjectJsonIntent(id: String): Intent? {
        val file = projectRepository.createShareableJsonFile(id) ?: return null
        val ctx = getApplication<Application>()
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun importProjectFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val text = getApplication<Application>().contentResolver.openInputStream(uri)?.use {
                    it.bufferedReader().readText()
                } ?: error("Cannot read selected file.")
                projectRepository.importProjectJson(text).getOrThrow()
            }
            withContext(Dispatchers.Main) {
                result.onSuccess { doc ->
                    openProjectInEditor(doc.id)
                    showToast("Imported '${doc.name}'")
                }.onFailure { err ->
                    showToast("Import failed: ${err.localizedMessage ?: "Invalid JSON project"}")
                }
            }
        }
    }

    // ==================== EDITOR PLAYBACK & TIMELINE ====================
    fun togglePlay() {
        if (_isPlaying.value) {
            stopPlayback()
        } else {
            val proj = activeProject.value ?: return
            _isPlaying.value = true
            playJob?.cancel()
            playJob = viewModelScope.launch {
                var lastTick = System.currentTimeMillis()
                while (isActive && _isPlaying.value) {
                    val liveProj = activeProject.value ?: break
                    val frameMs = (1000L / liveProj.fps.coerceIn(1, 60)).coerceAtLeast(16L)
                    delay(frameMs)
                    val now = System.currentTimeMillis()
                    val dt = now - lastTick
                    lastTick = now
                    val liveDur = (activeProject.value?.durationMs ?: liveProj.durationMs).coerceAtLeast(1L)
                    val next = _playheadMs.value + dt
                    _playheadMs.value = if (next >= liveDur) 0L else next
                }
            }
        }
    }

    fun stopPlayback() {
        _isPlaying.value = false
        playJob?.cancel()
        playJob = null
    }

    fun scrubPlayhead(timeMs: Long, fromUserDrag: Boolean = false) {
        val dur = activeProject.value?.durationMs ?: 5000L
        _playheadMs.value = timeMs.coerceIn(0L, dur)
        if (fromUserDrag) {
            beginFastGesture(recordSnapshot = false)
        }
    }

    fun endFastGesture() {
        gestureStartSnapshot?.let { snap ->
            projectRepository.recordUndoCheckpoint(snap)
            gestureStartSnapshot = null
        }
        projectRepository.scheduleDebouncedSave()
        restoreQualityJob?.cancel()
        restoreQualityJob = viewModelScope.launch {
            delay(130L)
            _isFastDragging.value = false
        }
    }

    private fun beginFastGesture(recordSnapshot: Boolean = true) {
        restoreQualityJob?.cancel()
        if (recordSnapshot && gestureStartSnapshot == null) {
            gestureStartSnapshot = activeProject.value
        }
        _isFastDragging.value = true
    }

    fun selectLayer(layerId: String?) {
        _selectedLayerId.value = layerId
        if (_selectedKeyframeRef.value?.first != layerId) {
            _selectedKeyframeRef.value = null
        }
        if (layerId == null) {
            _activeTool.value = EditorToolPanel.NONE
            _selectedEffectInstanceId.value = null
            _isTimelineSelectionMode.value = false
            _selectedLayerIds.value = emptySet()
        }
    }

    fun enterOrToggleLayerSelection(layerId: String) {
        val doc = activeProject.value ?: return
        if (doc.layers.none { it.id == layerId }) return
        val currentlySelected = _selectedLayerIds.value
        if (!_isTimelineSelectionMode.value) {
            _isTimelineSelectionMode.value = true
            _selectedLayerIds.value = setOf(layerId)
            _selectedLayerId.value = layerId
            _activeTool.value = EditorToolPanel.NONE
        } else {
            val next = if (layerId in currentlySelected) {
                currentlySelected - layerId
            } else {
                currentlySelected + layerId
            }
            if (next.isEmpty()) {
                _selectedLayerIds.value = emptySet()
                _isTimelineSelectionMode.value = false
            } else {
                _selectedLayerIds.value = next
                _selectedLayerId.value = if (layerId in next) layerId else next.last()
            }
        }
    }

    fun clearTimelineSelection() {
        _isTimelineSelectionMode.value = false
        _selectedLayerIds.value = emptySet()
    }

    private fun effectiveSelectedIds(): Set<String> {
        val doc = activeProject.value ?: return emptySet()
        val existingIds = doc.layers.map { it.id }.toSet()
        val multi = _selectedLayerIds.value.intersect(existingIds)
        if (_isTimelineSelectionMode.value && multi.isNotEmpty()) return multi
        val single = _selectedLayerId.value?.takeIf { it in existingIds }
        return if (single != null) setOf(single) else emptySet()
    }

    fun openTool(tool: EditorToolPanel) {
        _isTimelineSelectionMode.value = false
        _selectedLayerIds.value = emptySet()
        _activeTool.value = tool
    }

    fun selectEffectInstance(instanceId: String?) {
        _selectedEffectInstanceId.value = instanceId
        if (instanceId != null) {
            _activeTool.value = EditorToolPanel.EFFECT_PARAMS
        }
    }

    fun closeTool() {
        _activeTool.value = EditorToolPanel.NONE
        _selectedEffectInstanceId.value = null
    }

    fun undo() {
        val res = projectRepository.undo() ?: return
        val existingIds = res.layers.map { it.id }.toSet()
        if (_selectedLayerId.value != null && _selectedLayerId.value !in existingIds) {
            _selectedLayerId.value = res.layers.lastOrNull()?.id
        }
        val filteredMulti = _selectedLayerIds.value.intersect(existingIds)
        _selectedLayerIds.value = filteredMulti
        if (filteredMulti.isEmpty()) _isTimelineSelectionMode.value = false
        _selectedKeyframeRef.value?.let { (lId, kfId) ->
            val stillExists = res.layers.firstOrNull { it.id == lId }?.keyframes?.any { it.id == kfId } == true
            if (!stillExists) _selectedKeyframeRef.value = null
        }
        _playheadMs.value = _playheadMs.value.coerceIn(0L, res.durationMs)
    }

    fun redo() {
        val res = projectRepository.redo() ?: return
        _playheadMs.value = _playheadMs.value.coerceIn(0L, res.durationMs)
    }

    fun jumpToPreviousKeyframe() {
        val proj = activeProject.value ?: return
        val t = _playheadMs.value
        val activeLayer = selectedLayer()
        val sourceKfs = activeLayer?.keyframes ?: proj.layers.flatMap { it.keyframes }
        val times = sourceKfs.map { it.timeMs }.distinct().sorted()
        val prev = times.lastOrNull { it < t - 12L } ?: 0L
        _playheadMs.value = prev
        if (activeLayer != null) {
            val match = activeLayer.keyframes.firstOrNull { kotlin.math.abs(it.timeMs - prev) <= 12L }
            _selectedKeyframeRef.value = match?.let { activeLayer.id to it.id }
        }
    }

    fun jumpToNextKeyframe() {
        val proj = activeProject.value ?: return
        val t = _playheadMs.value
        val activeLayer = selectedLayer()
        val sourceKfs = activeLayer?.keyframes ?: proj.layers.flatMap { it.keyframes }
        val times = sourceKfs.map { it.timeMs }.distinct().sorted()
        val next = times.firstOrNull { it > t + 12L } ?: proj.durationMs
        _playheadMs.value = next
        if (activeLayer != null) {
            val match = activeLayer.keyframes.firstOrNull { kotlin.math.abs(it.timeMs - next) <= 12L }
            _selectedKeyframeRef.value = match?.let { activeLayer.id to it.id }
        }
    }

    fun toggleBookmarkAtPlayhead() {
        toggleBookmarkAtTime(_playheadMs.value)
    }

    fun toggleBookmarkAtTime(timeMs: Long) {
        val dur = activeProject.value?.durationMs ?: 60_000L
        val t = timeMs.coerceIn(0L, dur)
        val snapTolerance = max(60L, dur / 120L)
        projectRepository.applyManualMutation { doc ->
            val existing = doc.markers.firstOrNull { kotlin.math.abs(it.timeMs - t) < snapTolerance }
            val updated = if (existing != null) {
                doc.markers.filterNot { it.id == existing.id }
            } else {
                (doc.markers + TimelineMarker(timeMs = t, label = "Bookmark ${doc.markers.size + 1}", isBeat = true))
                    .sortedBy { it.timeMs }
            }
            doc.copy(markers = updated)
        }
    }

    fun updateProjectSettings(name: String, width: Int, height: Int, fps: Int, durationMs: Long, bgArgb: Long) {
        val nextDur = durationMs.coerceIn(1000L, 7_200_000L)
        projectRepository.applyManualMutation { doc ->
            doc.copy(
                name = name.trim().ifBlank { doc.name },
                width = width.coerceIn(64, 4320),
                height = height.coerceIn(64, 4320),
                fps = fps.coerceIn(1, 120),
                durationMs = nextDur,
                backgroundColorArgb = bgArgb
            )
        }
        if (_playheadMs.value > nextDur) {
            _playheadMs.value = nextDur
        }
    }

    // ==================== ADDING & EDITING LAYERS ====================
    fun selectedLayer(): LayerNode? {
        val id = _selectedLayerId.value ?: return null
        return activeProject.value?.layers?.firstOrNull { it.id == id }
    }

    fun addShapeLayer(shapeType: ShapeType) {
        val doc = activeProject.value ?: return
        val count = doc.layers.count { it.shape.shapeType == shapeType } + 1
        val layer = LayerNode(
            name = "${shapeType.label} $count",
            type = LayerType.SHAPE,
            startTimeMs = 0L,
            endTimeMs = doc.durationMs,
            x = doc.width * 0.5f,
            y = doc.height * 0.5f,
            width = 220f,
            height = 220f,
            fill = FillSpec(type = FillType.SOLID, solidColorArgb = 0xFFC56F8D),
            shape = ShapeSpec(shapeType = shapeType, width = 220f, height = 220f)
        )
        projectRepository.applyManualMutation { it.copy(layers = it.layers + layer) }
        _selectedLayerId.value = layer.id
    }

    fun addTextLayer(text: String) {
        val doc = activeProject.value ?: return
        val count = doc.layers.count { it.type == LayerType.TEXT } + 1
        val layer = LayerNode(
            name = "Text $count",
            type = LayerType.TEXT,
            startTimeMs = 0L,
            endTimeMs = doc.durationMs,
            x = doc.width * 0.5f,
            y = doc.height * 0.5f,
            width = 640f,
            height = 220f,
            fill = FillSpec(type = FillType.SOLID, solidColorArgb = 0xFFFFFFFF),
            text = TextSpec(text = text.ifBlank { "AI Motion" }, fontSizeSp = 68f)
        )
        projectRepository.applyManualMutation { it.copy(layers = it.layers + layer) }
        _selectedLayerId.value = layer.id
    }

    fun addSpecialLayer(type: LayerType) {
        val doc = activeProject.value ?: return
        val label = when (type) {
            LayerType.NULL -> "Null ${doc.layers.count { it.type == LayerType.NULL } + 1}"
            LayerType.GROUP -> "Group ${doc.layers.count { it.type == LayerType.GROUP } + 1}"
            LayerType.CAMERA -> "Camera ${doc.layers.count { it.type == LayerType.CAMERA } + 1}"
            LayerType.VECTOR -> "Drawing ${doc.layers.count { it.type == LayerType.VECTOR } + 1}"
            else -> "Layer ${doc.layers.size + 1}"
        }
        val layer = LayerNode(
            name = label,
            type = type,
            startTimeMs = 0L,
            endTimeMs = doc.durationMs,
            x = doc.width * 0.5f,
            y = doc.height * 0.5f,
            width = 320f,
            height = 320f,
            fill = FillSpec(type = FillType.SOLID, solidColorArgb = 0xFFE9CC68)
        )
        projectRepository.applyManualMutation { it.copy(layers = it.layers + layer) }
        _selectedLayerId.value = layer.id
    }

    fun addVectorDrawingLayer(paths: List<VectorStrokePath>) {
        if (paths.isEmpty()) return
        val doc = activeProject.value ?: return
        val layer = LayerNode(
            name = "Drawing ${doc.layers.count { it.type == LayerType.VECTOR } + 1}",
            type = LayerType.VECTOR,
            startTimeMs = 0L,
            endTimeMs = doc.durationMs,
            x = doc.width * 0.5f,
            y = doc.height * 0.5f,
            width = doc.width.toFloat(),
            height = doc.height.toFloat(),
            vectorPaths = paths
        )
        projectRepository.applyManualMutation { it.copy(layers = it.layers + layer) }
        _selectedLayerId.value = layer.id
    }

    fun addMediaFromUri(uri: Uri, forceAudio: Boolean = false) {
        viewModelScope.launch {
            val res = projectRepository.importMediaAsset(uri)
            res.onSuccess { asset ->
                val doc = activeProject.value ?: return@onSuccess
                val type = when {
                    forceAudio || asset.mimeType.startsWith("audio/") -> LayerType.AUDIO
                    asset.mimeType.startsWith("video/") -> LayerType.VIDEO
                    else -> LayerType.IMAGE
                }
                val dur = if (asset.durationMs > 500L) minOf(asset.durationMs, doc.durationMs) else doc.durationMs
                val w = if (asset.width > 0) minOf(asset.width.toFloat(), doc.width * 0.85f) else 480f
                val h = if (asset.height > 0 && asset.width > 0) w * (asset.height.toFloat() / asset.width) else 480f
                val wave = if (type == LayerType.AUDIO) List(32) { i -> 0.25f + 0.7f * kotlin.math.abs(kotlin.math.sin(i * 0.7f)) } else emptyList()
                val layer = LayerNode(
                    name = asset.name.substringBeforeLast('.').take(28),
                    type = type,
                    startTimeMs = 0L,
                    endTimeMs = dur,
                    x = doc.width * 0.5f,
                    y = doc.height * 0.5f,
                    width = w,
                    height = h,
                    assetId = asset.id,
                    audio = com.example.model.AudioSpec(waveformSamples = wave)
                )
                projectRepository.applyManualMutation { cur ->
                    cur.copy(assets = cur.assets + asset, layers = cur.layers + layer)
                }
                _selectedLayerId.value = layer.id
            }.onFailure {
                showToast("Failed to import media: ${it.localizedMessage}")
            }
        }
    }

    fun addSavedElementToProject(element: LayerNode) {
        val doc = activeProject.value ?: return
        val copy = element.copy(
            id = UUID.randomUUID().toString(),
            name = "${element.name} Copy",
            startTimeMs = 0L,
            endTimeMs = doc.durationMs
        )
        projectRepository.applyManualMutation { it.copy(layers = it.layers + copy) }
        _selectedLayerId.value = copy.id
    }

    fun mutateSelectedLayerLive(transform: (LayerNode) -> LayerNode) {
        val id = _selectedLayerId.value ?: return
        beginFastGesture(recordSnapshot = true)
        projectRepository.applyManualMutation(recordUndo = false, scheduleSave = false) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) transform(it) else it })
        }
    }

    fun mutateSelectedLayer(transform: (LayerNode) -> LayerNode) {
        val id = _selectedLayerId.value ?: return
        projectRepository.applyManualMutation(recordUndo = true, scheduleSave = true) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) transform(it) else it })
        }
    }

    fun mutateLayerById(layerId: String, recordUndo: Boolean = true, transform: (LayerNode) -> LayerNode) {
        projectRepository.applyManualMutation(recordUndo = recordUndo, scheduleSave = recordUndo) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == layerId) transform(it) else it })
        }
    }

    // ==================== 13 LAYER OVERFLOW MENU ACTIONS ====================
    fun renameLayer(layerId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        mutateLayerById(layerId) { it.copy(name = clean) }
    }

    fun duplicateLayer(layerId: String) {
        projectRepository.applyManualMutation { doc ->
            val target = doc.layers.firstOrNull { it.id == layerId } ?: return@applyManualMutation doc
            val copy = target.copy(
                id = UUID.randomUUID().toString(),
                name = "${target.name} Copy",
                x = target.x + 32f,
                y = target.y + 32f,
                effects = target.effects.map { it.copy(id = UUID.randomUUID().toString()) },
                keyframes = target.keyframes.map { it.copy(id = UUID.randomUUID().toString()) }
            )
            _selectedLayerId.value = copy.id
            doc.copy(layers = doc.layers + copy)
        }
    }

    fun deleteLayer(layerId: String) {
        projectRepository.applyManualMutation { doc ->
            val remaining = doc.layers
                .filterNot { it.id == layerId }
                .map { if (it.parentId == layerId) it.copy(parentId = null) else it }
            if (_selectedLayerId.value == layerId) {
                _selectedLayerId.value = remaining.lastOrNull()?.id
                if (_selectedLayerId.value == null) _activeTool.value = EditorToolPanel.NONE
            }
            val nextMulti = _selectedLayerIds.value - layerId
            _selectedLayerIds.value = nextMulti
            if (nextMulti.isEmpty()) _isTimelineSelectionMode.value = false
            if (_selectedKeyframeRef.value?.first == layerId) _selectedKeyframeRef.value = null
            doc.copy(layers = remaining)
        }
    }

    fun fitLayerToComposition(layerId: String) {
        val doc = activeProject.value ?: return
        mutateLayerById(layerId) { l ->
            val sx = doc.width.toFloat() / max(1f, l.width)
            val sy = doc.height.toFloat() / max(1f, l.height)
            val fitScale = minOf(sx, sy).coerceIn(0.05f, 12f)
            if (l.type == LayerType.SHAPE) {
                l.copy(
                    x = doc.width * 0.5f,
                    y = doc.height * 0.5f,
                    width = doc.width.toFloat(),
                    height = doc.height.toFloat(),
                    scaleX = 1f,
                    scaleY = 1f,
                    shape = l.shape.copy(width = doc.width.toFloat(), height = doc.height.toFloat())
                )
            } else {
                l.copy(
                    x = doc.width * 0.5f,
                    y = doc.height * 0.5f,
                    scaleX = fitScale,
                    scaleY = fitScale
                )
            }
        }
        showToast("Fitted to composition area")
    }

    fun fillLayerToComposition(layerId: String) {
        val doc = activeProject.value ?: return
        mutateLayerById(layerId) { l ->
            if (l.type == LayerType.SHAPE) {
                l.copy(
                    x = doc.width * 0.5f,
                    y = doc.height * 0.5f,
                    width = doc.width.toFloat(),
                    height = doc.height.toFloat(),
                    scaleX = 1f,
                    scaleY = 1f,
                    shape = l.shape.copy(width = doc.width.toFloat(), height = doc.height.toFloat())
                )
            } else {
                val sx = doc.width.toFloat() / max(1f, l.width)
                val sy = doc.height.toFloat() / max(1f, l.height)
                val coverScale = maxOf(sx, sy).coerceIn(0.05f, 16f)
                l.copy(
                    x = doc.width * 0.5f,
                    y = doc.height * 0.5f,
                    scaleX = coverScale,
                    scaleY = coverScale
                )
            }
        }
        showToast("Filled composition area")
    }

    fun copyLayer(layerId: String) {
        val l = activeProject.value?.layers?.firstOrNull { it.id == layerId } ?: return
        _copiedLayer.value = l
        showToast("Copied layer '${l.name}'")
    }

    fun pasteCopiedLayer() {
        val template = _copiedLayer.value ?: return
        projectRepository.applyManualMutation { doc ->
            val copy = template.copy(
                id = UUID.randomUUID().toString(),
                name = "${template.name} Copy",
                effects = template.effects.map { it.copy(id = UUID.randomUUID().toString()) },
                keyframes = template.keyframes.map { it.copy(id = UUID.randomUUID().toString()) }
            )
            _selectedLayerId.value = copy.id
            doc.copy(layers = doc.layers + copy)
        }
        showToast("Pasted layer")
    }

    fun flipLayerHorizontally(layerId: String) {
        mutateLayerById(layerId) { it.copy(flipHorizontal = !it.flipHorizontal) }
    }

    fun copyLayerStyle(layerId: String) {
        val l = activeProject.value?.layers?.firstOrNull { it.id == layerId } ?: return
        _copiedStyle.value = CopiedLayerStyle(l.fill, l.stroke, l.shadow, l.opacity, l.blendMode)
        showToast("Copied style from ${l.name}")
    }

    fun pasteStyleToLayer(layerId: String) {
        val st = _copiedStyle.value ?: return
        mutateLayerById(layerId) {
            it.copy(fill = st.fill, stroke = st.stroke, shadow = st.shadow, opacity = st.opacity, blendMode = st.blendMode)
        }
    }

    fun copyAllEffectsFromLayer(layerId: String) {
        val l = activeProject.value?.layers?.firstOrNull { it.id == layerId } ?: return
        _copiedAllEffects.value = l.effects
        showToast("Copied ${l.effects.size} effect(s)")
    }

    fun pasteAllEffectsToLayer(layerId: String) {
        val list = _copiedAllEffects.value
        if (list.isEmpty()) return
        mutateLayerById(layerId) { l ->
            l.copy(effects = l.effects + list.map { it.copy(id = UUID.randomUUID().toString()) })
        }
    }

    fun toggleClippingMask(layerId: String) {
        mutateLayerById(layerId) { it.copy(isClippingMask = !it.isClippingMask) }
    }

    fun saveLayerToElements(layerId: String) {
        val l = activeProject.value?.layers?.firstOrNull { it.id == layerId } ?: return
        _savedElements.value = listOf(l) + _savedElements.value.filterNot { it.id == l.id }
        showToast("Saved '${l.name}' to My Elements")
    }

    fun toggleGroupWithParent(layerId: String) {
        val doc = activeProject.value ?: return
        val l = doc.layers.firstOrNull { it.id == layerId } ?: return
        if (l.parentId != null) {
            mutateLayerById(layerId) { it.copy(parentId = null) }
            showToast("Ungrouped '${l.name}'")
        } else {
            val group = LayerNode(
                name = "Group ${doc.layers.count { it.type == LayerType.GROUP } + 1}",
                type = LayerType.GROUP,
                startTimeMs = l.startTimeMs,
                endTimeMs = l.endTimeMs,
                x = l.x,
                y = l.y,
                width = l.width,
                height = l.height
            )
            projectRepository.applyManualMutation { cur ->
                val updated = cur.layers.map { if (it.id == layerId) it.copy(parentId = group.id) else it }
                cur.copy(layers = updated + group)
            }
            showToast("Grouped '${l.name}'")
        }
    }

    fun setParentLayer(childId: String, parentId: String?) {
        if (childId == parentId) return
        mutateLayerById(childId) { it.copy(parentId = parentId) }
    }

    fun toggleLockLayer(layerId: String) {
        mutateLayerById(layerId) { it.copy(locked = !it.locked) }
    }

    fun toggleVisibleLayer(layerId: String) {
        mutateLayerById(layerId) { it.copy(visible = !it.visible) }
    }

    fun moveLayer(layerId: String, delta: Int, live: Boolean = false) {
        if (live) beginFastGesture(recordSnapshot = true)
        projectRepository.applyManualMutation(recordUndo = !live, scheduleSave = !live) { doc ->
            val list = doc.layers.toMutableList()
            val idx = list.indexOfFirst { it.id == layerId }
            if (idx < 0) return@applyManualMutation doc
            val target = (idx + delta).coerceIn(0, list.lastIndex)
            if (target == idx) return@applyManualMutation doc
            val item = list.removeAt(idx)
            list.add(target, item)
            doc.copy(layers = list)
        }
    }

    fun setLayerTiming(layerId: String, startMs: Long, endMs: Long, live: Boolean) {
        val dur = activeProject.value?.durationMs ?: 60_000L
        val safeStart = startMs.coerceIn(0L, (dur - TimelineOperations.MIN_LAYER_DURATION_MS).coerceAtLeast(0L))
        val safeEnd = endMs.coerceIn(safeStart + TimelineOperations.MIN_LAYER_DURATION_MS, dur.coerceAtLeast(safeStart + TimelineOperations.MIN_LAYER_DURATION_MS))
        if (live) {
            beginFastGesture(recordSnapshot = true)
            projectRepository.applyManualMutation(recordUndo = false, scheduleSave = false) { doc ->
                doc.copy(layers = doc.layers.map { if (it.id == layerId) it.copy(startTimeMs = safeStart, endTimeMs = safeEnd) else it })
            }
        } else {
            mutateLayerById(layerId) { it.copy(startTimeMs = safeStart, endTimeMs = safeEnd) }
        }
    }

    fun moveLayerClipInTime(layerId: String, newStartMs: Long, live: Boolean) {
        if (live) beginFastGesture(recordSnapshot = true)
        projectRepository.applyManualMutation(recordUndo = !live, scheduleSave = !live) { doc ->
            doc.copy(layers = doc.layers.map { l ->
                if (l.id == layerId) TimelineOperations.moveLayerClip(l, newStartMs, doc.durationMs) else l
            })
        }
    }

    fun trimLayerEdgeStart(layerId: String, newStartMs: Long, live: Boolean) {
        if (live) beginFastGesture(recordSnapshot = true)
        projectRepository.applyManualMutation(recordUndo = !live, scheduleSave = !live) { doc ->
            doc.copy(layers = doc.layers.map { l ->
                if (l.id == layerId) TimelineOperations.trimLayerEdgeStart(l, newStartMs) else l
            })
        }
    }

    fun trimLayerEdgeEnd(layerId: String, newEndMs: Long, live: Boolean) {
        if (live) beginFastGesture(recordSnapshot = true)
        projectRepository.applyManualMutation(recordUndo = !live, scheduleSave = !live) { doc ->
            doc.copy(layers = doc.layers.map { l ->
                if (l.id == layerId) TimelineOperations.trimLayerEdgeEnd(l, newEndMs, doc.durationMs) else l
            })
        }
    }

    fun setLayerSpeed(layerId: String, newSpeed: Float, live: Boolean) {
        if (live) beginFastGesture(recordSnapshot = true)
        projectRepository.applyManualMutation(recordUndo = !live, scheduleSave = !live) { doc ->
            doc.copy(layers = doc.layers.map { l ->
                if (l.id == layerId) TimelineOperations.setLayerSpeed(l, newSpeed, doc.durationMs) else l
            })
        }
    }

    fun toggleMuteLayer(layerId: String) {
        mutateLayerById(layerId) { l ->
            l.copy(audio = l.audio.copy(muted = !l.audio.muted))
        }
    }

    fun trimSelectedStartToPlayhead() {
        val ids = effectiveSelectedIds()
        if (ids.isEmpty()) return
        val t = _playheadMs.value
        projectRepository.applyManualMutation { doc ->
            TimelineOperations.trimSelectedStartToPlayhead(doc, ids, t)
        }
    }

    fun trimSelectedEndToPlayhead() {
        val ids = effectiveSelectedIds()
        if (ids.isEmpty()) return
        val t = _playheadMs.value
        projectRepository.applyManualMutation { doc ->
            TimelineOperations.trimSelectedEndToPlayhead(doc, ids, t)
        }
    }

    fun extendSelectedEndToPlayhead() {
        val ids = effectiveSelectedIds()
        if (ids.isEmpty()) return
        val t = _playheadMs.value
        projectRepository.applyManualMutation { doc ->
            TimelineOperations.extendSelectedEndToPlayhead(doc, ids, t)
        }
    }

    fun shiftSelectedStartToPlayhead() {
        val ids = effectiveSelectedIds()
        if (ids.isEmpty()) return
        val t = _playheadMs.value
        projectRepository.applyManualMutation { doc ->
            TimelineOperations.shiftSelectedStartToPlayhead(doc, ids, t)
        }
    }

    fun splitSelectedAtPlayhead() {
        val ids = effectiveSelectedIds()
        if (ids.isEmpty()) return
        val t = _playheadMs.value
        projectRepository.applyManualMutation { doc ->
            val (nextDoc, rightIds) = TimelineOperations.splitSelectedAtPlayhead(doc, ids, t)
            if (rightIds.isNotEmpty() && _isTimelineSelectionMode.value) {
                _selectedLayerIds.value = (_selectedLayerIds.value + rightIds).intersect(nextDoc.layers.map { it.id }.toSet())
            }
            if (rightIds.isNotEmpty()) {
                _selectedLayerId.value = rightIds.last()
            }
            nextDoc
        }
    }

    fun alignSelectedLeft() {
        val ids = effectiveSelectedIds()
        if (ids.isEmpty()) return
        val t = _playheadMs.value
        projectRepository.applyManualMutation { doc ->
            TimelineOperations.alignSelectedLeft(doc, ids, t)
        }
    }

    fun alignSelectedRight() {
        val ids = effectiveSelectedIds()
        if (ids.isEmpty()) return
        val t = _playheadMs.value
        projectRepository.applyManualMutation { doc ->
            TimelineOperations.alignSelectedRight(doc, ids, t)
        }
    }

    fun cascadeSelectedSequentially() {
        val ids = effectiveSelectedIds()
        if (ids.size < 2) return
        projectRepository.applyManualMutation { doc ->
            TimelineOperations.cascadeSelectedSequentially(doc, ids)
        }
    }

    fun toggleFavouriteEffect(effectId: String) {
        settingsRepository.toggleFavouriteEffect(effectId)
    }

    // ==================== EFFECTS STACK ====================
    fun addEffectToSelectedLayer(def: EffectDefinition) {
        val layerId = _selectedLayerId.value ?: return
        val instance = def.createInstance()
        mutateLayerById(layerId) { it.copy(effects = it.effects + instance) }
        settingsRepository.recordRecentEffect(def.id)
        _selectedEffectInstanceId.value = instance.id
        _activeTool.value = EditorToolPanel.EFFECT_PARAMS
    }

    fun toggleEffectEnabled(layerId: String, instanceId: String) {
        mutateLayerById(layerId) { l ->
            l.copy(effects = l.effects.map { if (it.id == instanceId) it.copy(enabled = !it.enabled) else it })
        }
    }

    fun removeEffectInstance(layerId: String, instanceId: String) {
        mutateLayerById(layerId) { l ->
            l.copy(
                effects = l.effects.filterNot { it.id == instanceId },
                keyframes = l.keyframes.filterNot { it.propertyKey.startsWith("fx:$instanceId:") }
            )
        }
        if (_selectedEffectInstanceId.value == instanceId) {
            _selectedEffectInstanceId.value = null
            _activeTool.value = EditorToolPanel.EFFECTS
        }
    }

    fun moveEffectInstance(layerId: String, instanceId: String, delta: Int, live: Boolean = false) {
        if (live) beginFastGesture(recordSnapshot = true)
        projectRepository.applyManualMutation(recordUndo = !live, scheduleSave = !live) { doc ->
            doc.copy(layers = doc.layers.map { l ->
                if (l.id != layerId) l else {
                    val list = l.effects.toMutableList()
                    val idx = list.indexOfFirst { it.id == instanceId }
                    if (idx < 0) l else {
                        val target = (idx + delta).coerceIn(0, list.lastIndex)
                        if (target == idx) l else {
                            val item = list.removeAt(idx)
                            list.add(target, item)
                            l.copy(effects = list)
                        }
                    }
                }
            })
        }
    }

    fun copyEffectInstance(effect: EffectInstance) {
        _copiedEffect.value = effect
        showToast("Copied ${effect.displayName}")
    }

    fun pasteEffectToSelectedLayer() {
        val eff = _copiedEffect.value ?: return
        val layerId = _selectedLayerId.value ?: return
        mutateLayerById(layerId) { l ->
            l.copy(effects = l.effects + eff.copy(id = UUID.randomUUID().toString()))
        }
    }

    fun updateEffectParam(layerId: String, instanceId: String, paramId: String, value: EffectParamValue, live: Boolean) {
        val t = _playheadMs.value
        val propKey = PropertyKeys.effectParam(instanceId, paramId)
        val transform: (LayerNode) -> LayerNode = { l ->
            when (value) {
                is EffectParamValue.FloatVal -> TimelineOperations.updateAnimatedFloatProperties(
                    layer = l,
                    updates = mapOf(propKey to value.value),
                    timeMs = t
                )
                is EffectParamValue.ColorVal -> TimelineOperations.updateAnimatedColorProperty(
                    layer = l,
                    propertyKey = propKey,
                    argb = value.argb,
                    timeMs = t
                )
                else -> l.copy(effects = l.effects.map { e ->
                    if (e.id == instanceId) e.copy(params = e.params + (paramId to value)) else e
                })
            }
        }
        if (live) {
            beginFastGesture(recordSnapshot = true)
            mutateLayerById(layerId, recordUndo = false, transform = transform)
        } else {
            mutateLayerById(layerId, recordUndo = true, transform = transform)
        }
    }

    // ==================== KEYFRAMES & CURVE EDITOR ====================
    fun setAnimatedFloatValues(updates: Map<String, Float>, live: Boolean) {
        val t = _playheadMs.value
        val fn: (LayerNode) -> LayerNode = { cur ->
            TimelineOperations.updateAnimatedFloatProperties(cur, updates, t)
        }
        if (live) mutateSelectedLayerLive(fn) else mutateSelectedLayer(fn)
    }

    fun setAnimatedColorValue(propertyKey: String, argb: Long, live: Boolean) {
        val t = _playheadMs.value
        val fn: (LayerNode) -> LayerNode = { cur ->
            TimelineOperations.updateAnimatedColorProperty(cur, propertyKey, argb, t)
        }
        if (live) mutateSelectedLayerLive(fn) else mutateSelectedLayer(fn)
    }

    fun toggleKeyframeAtPlayhead(propertyKey: String, value: KeyframeValue) {
        toggleKeyframesAtPlayhead(listOf(propertyKey to value))
    }

    fun toggleKeyframesAtPlayhead(entries: List<Pair<String, KeyframeValue>>) {
        val l = selectedLayer() ?: return
        val t = _playheadMs.value
        mutateLayerById(l.id) { cur ->
            val (next, createdId) = TimelineOperations.toggleKeyframesAtTime(cur, entries, t)
            _selectedKeyframeRef.value = createdId?.let { cur.id to it }
            next
        }
    }

    fun selectKeyframe(layerId: String?, keyframeId: String?) {
        _selectedKeyframeRef.value = if (layerId != null && keyframeId != null) layerId to keyframeId else null
    }

    fun moveKeyframe(layerId: String, keyframeId: String, newTimeMs: Long, live: Boolean, moveCoincidentGroup: Boolean = false) {
        if (live) beginFastGesture(recordSnapshot = true)
        projectRepository.applyManualMutation(recordUndo = !live, scheduleSave = !live) { doc ->
            doc.copy(layers = doc.layers.map { l ->
                if (l.id == layerId) TimelineOperations.moveKeyframe(l, keyframeId, newTimeMs, doc.durationMs, moveCoincidentGroup) else l
            })
        }
    }

    fun deleteKeyframe(layerId: String, keyframeId: String) {
        mutateLayerById(layerId) { cur ->
            TimelineOperations.deleteKeyframe(cur, keyframeId)
        }
        if (_selectedKeyframeRef.value == (layerId to keyframeId)) {
            _selectedKeyframeRef.value = null
        }
    }

    fun openCurveEditor(propertyKey: String) {
        _activeKeyframeProperty.value = propertyKey
        _activeTool.value = EditorToolPanel.KEYFRAME_GRAPH
    }

    fun updateEasingForActiveProperty(easing: EasingSpec) {
        val l = selectedLayer() ?: return
        val prop = _activeKeyframeProperty.value
        val t = _playheadMs.value
        mutateLayerById(l.id) { cur ->
            val sorted = cur.keyframes.filter { it.propertyKey == prop }.sortedBy { it.timeMs }
            val targetKf = sorted.lastOrNull { it.timeMs <= t } ?: sorted.firstOrNull() ?: return@mutateLayerById cur
            cur.copy(keyframes = cur.keyframes.map { if (it.id == targetKf.id) it.copy(easing = easing) else it })
        }
    }

    fun copyPropertyKeyframes(propertyKey: String) {
        val l = selectedLayer() ?: return
        _copiedKeyframes.value = l.keyframes.filter { it.propertyKey == propertyKey }
        showToast("Copied ${_copiedKeyframes.value.size} keyframe(s)")
    }

    fun pastePropertyKeyframes(propertyKey: String) {
        val l = selectedLayer() ?: return
        val list = _copiedKeyframes.value
        if (list.isEmpty()) return
        mutateLayerById(l.id) { cur ->
            val filtered = cur.keyframes.filterNot { it.propertyKey == propertyKey }
            val pasted = list.map { it.copy(id = UUID.randomUUID().toString(), propertyKey = propertyKey) }
            cur.copy(keyframes = (filtered + pasted).sortedBy { it.timeMs })
        }
    }

    fun mirrorPropertyKeyframes(propertyKey: String) {
        val l = selectedLayer() ?: return
        mutateLayerById(l.id) { cur ->
            val target = cur.keyframes.filter { it.propertyKey == propertyKey }.sortedBy { it.timeMs }
            if (target.size < 2) return@mutateLayerById cur
            val minT = target.first().timeMs
            val maxT = target.last().timeMs
            val mirrored = target.map { kf ->
                kf.copy(timeMs = maxT - (kf.timeMs - minT))
            }
            val others = cur.keyframes.filterNot { it.propertyKey == propertyKey }
            cur.copy(keyframes = (others + mirrored).sortedBy { it.timeMs })
        }
    }

    // ==================== AI AGENT CHAT ====================
    fun setBuildMode(mode: AgentBuildMode) { _buildMode.value = mode }
    fun setEffortLevel(level: AgentEffortLevel) { _effortLevel.value = level }
    fun setPendingAttachment(name: String?) { _pendingAttachmentName.value = name }

    fun startNewChat() {
        aiJob?.cancel()
        aiJob = null
        projectRepository.setProjectLock(null)
        val newId = UUID.randomUUID().toString()
        _currentChatId.value = newId
        _currentMessages.value = emptyList()
        _liveWorkedSteps.value = emptyList()
        _aiJobPhase.value = AiJobPhase.IDLE
    }

    fun selectChatSession(sessionId: String) {
        val session = chatSessions.value.firstOrNull { it.id == sessionId } ?: return
        aiJob?.cancel()
        aiJob = null
        projectRepository.setProjectLock(null)
        _liveWorkedSteps.value = emptyList()
        _aiJobPhase.value = AiJobPhase.IDLE
        _currentChatId.value = session.id
        _currentMessages.value = session.messages
        session.projectId?.let { projectRepository.openProjectSync(it) }
    }

    fun pinChatSession(sessionId: String) {
        settingsRepository.togglePinChat(sessionId)
    }

    fun renameChatSession(sessionId: String, newTitle: String) {
        settingsRepository.renameChat(sessionId, newTitle)
    }

    fun deleteChatSession(sessionId: String) {
        settingsRepository.deleteChat(sessionId)
        if (_currentChatId.value == sessionId) {
            val next = settingsRepository.chatSessions.value.firstOrNull()
            if (next != null) {
                _currentChatId.value = next.id
                _currentMessages.value = next.messages
            } else {
                startNewChat()
            }
        }
    }

    fun isAiJobRunning(): Boolean {
        val phase = _aiJobPhase.value
        return phase != AiJobPhase.IDLE &&
            phase != AiJobPhase.DONE &&
            phase != AiJobPhase.FAILED &&
            phase != AiJobPhase.CANCELLED
    }

    /** Returns a user-facing reason when cloud AI cannot send right now, or null when ready. */
    fun aiPrerequisiteMessage(): String? {
        if (!_agentPrefs.value.cloudProcessingConsent) {
            return "Turn on 'Allow cloud AI processing' in AI Settings & Capabilities before sending a prompt."
        }
        if (!_contextPermissions.value.projectStructure) {
            return "Project structure access is turned off in AI context permissions. Enable it so the assistant can read and edit the project."
        }
        return null
    }

    fun sendChatPrompt(promptText: String) = sendChatPromptInternal(promptText, appendUserMessage = true)

    /**
     * Re-runs the last Plan-mode request in Build mode without duplicating the user's bubble.
     * Used by Plan & Confirmation → Apply as Build.
     */
    fun applyLatestPlanAsBuild() {
        val lastUser = _currentMessages.value.lastOrNull { it.isUser }
        if (lastUser == null) {
            showToast("No prompt to apply. Send a request in Plan mode first.")
            return
        }
        _buildMode.value = AgentBuildMode.BUILD
        sendChatPromptInternal(lastUser.text, appendUserMessage = false)
    }

    /** Reverts the project to the snapshot taken before the latest AI edit. */
    fun revertLastAiVersion() {
        val proj = activeProject.value
        if (proj == null) {
            showToast("No project open")
            return
        }
        val latest = proj.aiHistory.firstOrNull()
        if (latest == null) {
            showToast("No AI version to revert")
            return
        }
        if (revertAiVersion(latest.id)) {
            _selectedLayerId.value = null
            _selectedLayerIds.value = emptySet()
            _selectedKeyframeRef.value = null
        }
    }

    private fun sendChatPromptInternal(promptText: String, appendUserMessage: Boolean) {
        val clean = promptText.trim()
        if (clean.isEmpty() || isAiJobRunning()) {
            return
        }
        aiPrerequisiteMessage()?.let { reason ->
            showToast(reason)
            return
        }

        settingsRepository.markOnboardingShown()
        val targetProject = projectRepository.ensureActiveProjectForAgent()
        val provider = providers.value.firstOrNull { it.id == selectedProviderId.value } ?: providers.value.firstOrNull()
        if (provider == null) {
            showToast("No AI provider configured. Open Settings → AI Provider.")
            return
        }
        val modelId = selectedModelId.value.ifBlank { provider.selectedModel }
        val buildModeSnapshot = _buildMode.value
        val permissions = _contextPermissions.value
        val selectionContext = if (permissions.selectionPlayhead) {
            val selectedName = targetProject.layers
                .firstOrNull { it.id == _selectedLayerId.value }
                ?.let { "'${it.name}' (id=${it.id})" }
                ?: "none"
            "selectedLayer=$selectedName, playheadMs=${_playheadMs.value}"
        } else {
            null
        }

        if (appendUserMessage) {
            val userMsg = ChatMessage(
                isUser = true,
                text = clean,
                attachmentName = _pendingAttachmentName.value,
                projectId = targetProject.id
            )
            _pendingAttachmentName.value = null
            val updatedMsgs = _currentMessages.value + userMsg
            _currentMessages.value = updatedMsgs
            persistCurrentChat(updatedMsgs, targetProject.id, clean)
        }

        _liveWorkedSteps.value = emptyList()
        _aiJobPhase.value = AiJobPhase.PREPARING

        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            try {
                val res = orchestrator.executePrompt(
                    projectId = targetProject.id,
                    userPrompt = clean,
                    buildMode = buildModeSnapshot,
                    effortLevel = _effortLevel.value,
                    provider = provider,
                    modelId = modelId,
                    onPhaseUpdate = { phase, steps ->
                        _aiJobPhase.value = phase
                        _liveWorkedSteps.value = steps
                    },
                    selectionContext = selectionContext
                )
                if (res.succeeded && res.primaryTargetLayerId != null && activeProject.value?.id == targetProject.id) {
                    _selectedLayerId.value = res.primaryTargetLayerId
                }
                if (res.succeeded && buildModeSnapshot == AgentBuildMode.BUILD) {
                    showToast("AI edit applied")
                }
                val agentMsg = ChatMessage(
                    isUser = false,
                    text = res.replyText,
                    phase = res.phase,
                    totalDurationMs = res.totalDurationMs,
                    toolCallCount = res.steps.count { it.toolName != null },
                    thoughtCount = res.steps.count { it.isThought },
                    failedCount = res.steps.count { it.status == com.example.model.WorkedStepStatus.FAILED },
                    workedSteps = res.steps,
                    changeCards = res.changeCards,
                    projectId = targetProject.id,
                    errorMessage = res.errorMessage
                )
                val finalMsgs = _currentMessages.value + agentMsg
                _currentMessages.value = finalMsgs
                persistCurrentChat(finalMsgs, targetProject.id, clean)
            } catch (_: CancellationException) {
                _aiJobPhase.value = AiJobPhase.CANCELLED
                val cancelMsg = ChatMessage(
                    isUser = false,
                    text = "Cancelled. The live project was left unchanged.",
                    phase = AiJobPhase.CANCELLED,
                    workedSteps = _liveWorkedSteps.value,
                    projectId = targetProject.id
                )
                val finalMsgs = _currentMessages.value + cancelMsg
                _currentMessages.value = finalMsgs
                persistCurrentChat(finalMsgs, targetProject.id, clean)
            }
        }
    }

    fun cancelAiJob() {
        aiJob?.cancel()
        aiJob = null
        projectRepository.setProjectLock(null)
        _aiJobPhase.value = AiJobPhase.CANCELLED
    }

    fun retryLastUserPrompt() {
        val lastUser = _currentMessages.value.lastOrNull { it.isUser } ?: return
        sendChatPromptInternal(lastUser.text, appendUserMessage = false)
    }

    fun revertAiVersion(versionId: String): Boolean {
        val proj = activeProject.value ?: return false
        return if (projectRepository.revertToAiVersion(proj.id, versionId)) {
            showToast("Reverted to previous version")
            true
        } else {
            showToast("Couldn't revert this AI version")
            false
        }
    }

    private fun persistCurrentChat(msgs: List<ChatMessage>, projectId: String?, titleHint: String) {
        // "Keep local history" processing preference: when off, the current chat stays in memory
        // for this session but is not written to the History store.
        if (!_agentPrefs.value.keepHistory) return
        val existing = chatSessions.value.firstOrNull { it.id == _currentChatId.value }
        val title = existing?.title?.takeIf { it != "New Chat" } ?: titleHint.take(36)
        settingsRepository.upsertChatSession(
            ChatSession(
                id = _currentChatId.value,
                title = title,
                pinned = existing?.pinned == true,
                updatedAtMs = System.currentTimeMillis(),
                projectId = projectId,
                messages = msgs
            )
        )
    }

    // ==================== SETTINGS ACTIONS ====================
    fun setTheme(themeId: String) = settingsRepository.setTheme(themeId)
    fun setAnimationSpeed(speed: AnimationSpeed) = settingsRepository.setAnimationSpeed(speed)

    fun selectModel(providerId: String, modelId: String) {
        settingsRepository.selectProviderAndModel(providerId, modelId)
        analyzeModelCapabilitiesAsync(providerId, modelId)
    }

    private fun analyzeModelCapabilitiesAsync(providerId: String, modelId: String) {
        val provider = providers.value.firstOrNull { it.id == providerId } ?: return
        val apiKey = settingsRepository.readProviderApiKey(providerId).orEmpty()
        if (provider.type != BuiltInProviderType.GOOGLE_BUILTIN && apiKey.isBlank()) return
        viewModelScope.launch {
            ProviderClients.analyzeModelCapabilities(provider, apiKey, modelId).onSuccess { efforts ->
                settingsRepository.updateModelSupportedEfforts(providerId, modelId, efforts)
                if (efforts.isNotEmpty() && _effortLevel.value !in efforts) {
                    _effortLevel.value = efforts.first()
                }
            }
        }
    }

    fun toggleToolPermission(toolId: String) = settingsRepository.toggleToolPermission(toolId)
    fun setAllToolPermissions(enabled: Boolean) = settingsRepository.setAllToolPermissions(enabled)

    suspend fun testProviderConnection(type: BuiltInProviderType, baseUrl: String, apiKey: String, existingId: String?): Result<String> {
        val key = apiKey.ifBlank { existingId?.let { settingsRepository.readProviderApiKey(it) }.orEmpty() }
        val provider = existingId?.let { id -> providers.value.firstOrNull { it.id == id } }
        val modelId = if (provider != null && selectedProviderId.value == provider.id) {
            selectedModelId.value.ifBlank { provider.selectedModel }
        } else {
            provider?.selectedModel
        }
        return ProviderClients.testConnection(type, baseUrl, key, modelId)
    }

    suspend fun fetchProviderModels(type: BuiltInProviderType, name: String, baseUrl: String, apiKey: String, existingId: String?): Result<List<ModelInfo>> {
        val key = apiKey.ifBlank { existingId?.let { settingsRepository.readProviderApiKey(it) }.orEmpty() }
        val res = ProviderClients.fetchModels(type, name, baseUrl, key)
        res.onSuccess { list ->
            if (existingId != null) {
                settingsRepository.updateProviderModels(existingId, list)
                val updated = providers.value.firstOrNull { it.id == existingId }
                if (updated != null &&
                    selectedProviderId.value == existingId &&
                    list.none { it.id == selectedModelId.value }
                ) {
                    settingsRepository.selectProviderAndModel(existingId, updated.selectedModel)
                }
            }
        }
        return res
    }

    fun saveProviderConfig(
        existingId: String?,
        type: BuiltInProviderType,
        name: String,
        baseUrl: String,
        rawApiKey: String?,
        models: List<ModelInfo>
    ) {
        val saved = settingsRepository.saveProvider(existingId, type, name, baseUrl, rawApiKey, models)
        analyzeModelCapabilitiesAsync(saved.id, saved.selectedModel)
    }

    fun deleteProvider(id: String) = settingsRepository.deleteProvider(id)

    fun importSkillFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = runCatching {
                val content = getApplication<Application>().contentResolver.openInputStream(uri)?.use {
                    it.bufferedReader().readText()
                } ?: error("Cannot read skill.md")
                val name = uri.lastPathSegment?.substringAfterLast('/')?.removeSuffix(".md") ?: "Local Skill"
                SkillEntry(name = name, source = "Local File", content = content)
            }
            withContext(Dispatchers.Main) {
                res.onSuccess {
                    settingsRepository.addSkill(it)
                    showToast("Added skill '${it.name}'")
                }.onFailure {
                    showToast("Skill import failed: ${it.localizedMessage}")
                }
            }
        }
    }

    fun importSkillFromGitHub(url: String) {
        viewModelScope.launch {
            val res = ProviderClients.fetchSkillFromGitHub(url)
            res.onSuccess { (name, content) ->
                settingsRepository.addSkill(SkillEntry(name = name, source = url, content = content))
                showToast("Added skill '$name'")
            }.onFailure {
                showToast("GitHub fetch failed: ${it.localizedMessage}")
            }
        }
    }

    fun removeSkill(id: String) = settingsRepository.removeSkill(id)

    fun addAndTestMcpServer(name: String, endpointUrl: String, transport: String, authHeader: String?) {
        viewModelScope.launch {
            val probe = ProviderClients.probeMcpServer(endpointUrl, authHeader)
            val status = probe.fold(onSuccess = { it }, onFailure = { it.localizedMessage ?: "Saved (offline)" })
            settingsRepository.addOrUpdateMcpServer(
                McpServerConfig(
                    name = name.trim().ifBlank { "MCP Server" },
                    endpointUrl = endpointUrl.trim(),
                    transport = transport,
                    connected = probe.isSuccess,
                    lastStatus = status
                ),
                authHeader
            )
            showToast(if (probe.isSuccess) "MCP connected" else "MCP saved: $status")
        }
    }

    fun removeMcpServer(id: String) = settingsRepository.removeMcpServer(id)

    // ==================== MP4 EXPORT ====================
    fun startMp4Export(config: ExportConfig) {
        val proj = activeProject.value ?: return
        stopPlayback()
        _exportOutcome.value = null
        _exportProgress.value = ExportProgress(0, 1, "Initializing encoder…")
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            val outcome = Mp4Exporter.exportProjectToMp4(
                context = getApplication(),
                repository = projectRepository,
                project = proj,
                config = config,
                onProgress = { _exportProgress.value = it }
            )
            _exportProgress.value = null
            _exportOutcome.value = outcome
        }
    }

    fun cancelMp4Export() {
        exportJob?.cancel()
        exportJob = null
        _exportProgress.value = null
        _exportOutcome.value = ExportOutcome.Cancelled
    }

    fun clearExportOutcome() {
        _exportOutcome.value = null
    }

    override fun onCleared() {
        super.onCleared()
        projectRepository.flushActiveProjectNow()
        renderer.release()
    }
}

private data class PreviewFrameRequest(
    val project: ProjectDocument?,
    val timeMs: Long,
    val fast: Boolean,
    val playing: Boolean
)
