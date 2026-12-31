package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.configureAppCheck
import com.example.model.AppBottomTab
import com.example.ui.components.AppBottomNav
import com.example.ui.components.StudioToast
import com.example.ui.screens.AiStudioScreen
import com.example.ui.screens.AssetsScreen
import com.example.ui.screens.CreateProjectSheet
import com.example.ui.screens.EditorEmptyScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InfoPage
import com.example.ui.screens.InfoScreenHost
import com.example.ui.screens.ProjectsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.editor.EditorScreen
import com.example.ui.theme.AiMotionTheme
import com.example.ui.theme.AppText
import com.example.ui.theme.StudioPalette
import com.example.viewmodel.AppMode
import com.example.viewmodel.AppViewModel
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureAppCheck(this, intent)

        setContent {
            val animationSpeed by viewModel.animationSpeed.collectAsStateWithLifecycle()
            val reduceMotion by viewModel.reduceMotion.collectAsStateWithLifecycle()
            val appMode by viewModel.appMode.collectAsStateWithLifecycle()
            val aiStudioOpen by viewModel.aiStudioOpen.collectAsStateWithLifecycle()
            val projects by viewModel.projects.collectAsStateWithLifecycle()
            val projectsLoading by viewModel.projectsLoading.collectAsStateWithLifecycle()
            val projectsError by viewModel.projectsError.collectAsStateWithLifecycle()
            val activeProject by viewModel.activeProject.collectAsStateWithLifecycle()
            val lockedProjectId by viewModel.lockedProjectId.collectAsStateWithLifecycle()
            val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
            val canRedo by viewModel.canRedo.collectAsStateWithLifecycle()

            val selectedLayerId by viewModel.selectedLayerId.collectAsStateWithLifecycle()
            val selectedLayerIds by viewModel.selectedLayerIds.collectAsStateWithLifecycle()
            val isTimelineSelectionMode by viewModel.isTimelineSelectionMode.collectAsStateWithLifecycle()
            val selectedKeyframeRef by viewModel.selectedKeyframeRef.collectAsStateWithLifecycle()
            val playheadMs by viewModel.playheadMs.collectAsStateWithLifecycle()
            val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
            val activeTool by viewModel.activeTool.collectAsStateWithLifecycle()
            val selectedEffectInstanceId by viewModel.selectedEffectInstanceId.collectAsStateWithLifecycle()
            val activeKeyframeProperty by viewModel.activeKeyframeProperty.collectAsStateWithLifecycle()
            val previewBitmap by viewModel.previewBitmap.collectAsStateWithLifecycle()
            val copiedStyle by viewModel.copiedStyle.collectAsStateWithLifecycle()
            val copiedEffect by viewModel.copiedEffect.collectAsStateWithLifecycle()
            val copiedAllEffects by viewModel.copiedAllEffects.collectAsStateWithLifecycle()
            val copiedLayer by viewModel.copiedLayer.collectAsStateWithLifecycle()
            val savedElements by viewModel.savedElements.collectAsStateWithLifecycle()
            val favouriteEffectIds by viewModel.favouriteEffectIds.collectAsStateWithLifecycle()
            val recentEffectIds by viewModel.recentEffectIds.collectAsStateWithLifecycle()
            val exportProgress by viewModel.exportProgress.collectAsStateWithLifecycle()
            val exportOutcome by viewModel.exportOutcome.collectAsStateWithLifecycle()
            val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

            var showCreateProjectSheet by remember { mutableStateOf(false) }
            var infoPage by remember { mutableStateOf<InfoPage?>(null) }

            // Keyboard-open hides the bottom navigation and restores it on close. The Editor
            // and immersive AI Studio routes never show the shell navigation; they own their insets.
            val density = LocalDensity.current
            val imeVisible = WindowInsets.ime.getBottom(density) > 0
            val immersiveRoute = aiStudioOpen || appMode == AppMode.AGENT || appMode == AppMode.EDITOR
            val navVisible = !immersiveRoute && !imeVisible

            // Top-level tabs reserve a deterministic strip above the system navigation bar so the
            // nav can be overlaid without resizing the content viewport during tab switches.
            val navigationBarInsetDp = with(density) {
                WindowInsets.navigationBars.getBottom(density).toDp()
            }
            val topLevelBottomReserve = if (immersiveRoute || imeVisible) 0.dp else 56.dp + navigationBarInsetDp

            val activeTab = when (appMode) {
                AppMode.EDITOR, AppMode.AGENT -> AppBottomTab.PROJECTS
                AppMode.HOME -> AppBottomTab.HOME
                AppMode.PROJECTS -> AppBottomTab.PROJECTS
                AppMode.ASSETS -> AppBottomTab.ASSETS
                AppMode.SETTINGS -> AppBottomTab.SETTINGS
            }

            LaunchedEffect(toastMessage) {
                if (toastMessage != null) {
                    delay(2400L)
                    viewModel.clearToast()
                }
            }

            // Keeps rememberSaveable state (timeline scroll, list positions) alive while a
            // destination leaves composition during tab switches.
            val saveableStateHolder = rememberSaveableStateHolder()
            val destinationKey = when {
                aiStudioOpen || appMode == AppMode.AGENT -> "ai_studio"
                appMode == AppMode.EDITOR -> "editor"
                appMode == AppMode.HOME -> "home"
                appMode == AppMode.PROJECTS -> "projects"
                appMode == AppMode.ASSETS -> "assets"
                else -> "settings"
            }

            AiMotionTheme(animationSpeed = animationSpeed, reduceMotion = reduceMotion) {
                Box(modifier = Modifier.fillMaxSize().background(StudioPalette.MainBg)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = topLevelBottomReserve)
                    ) {
                            saveableStateHolder.SaveableStateProvider(destinationKey) {
                            when {
                                // Immersive AI Studio pushed route: bottom navigation hidden.
                                aiStudioOpen || appMode == AppMode.AGENT -> {
                                    AiStudioScreen(viewModel = viewModel)
                                }

                                appMode == AppMode.EDITOR -> {
                                    val proj = activeProject
                                    if (proj != null) {
                                        EditorScreen(
                                            project = proj,
                                            previewBitmap = previewBitmap,
                                            selectedLayerId = selectedLayerId,
                                            selectedLayerIds = selectedLayerIds,
                                            isTimelineSelectionMode = isTimelineSelectionMode,
                                            selectedKeyframeRef = selectedKeyframeRef,
                                            playheadMs = playheadMs,
                                            isPlaying = isPlaying,
                                            activeTool = activeTool,
                                            selectedEffectInstanceId = selectedEffectInstanceId,
                                            activeKeyframeProperty = activeKeyframeProperty,
                                            isLockedByAi = lockedProjectId == proj.id,
                                            canUndo = canUndo,
                                            canRedo = canRedo,
                                            copiedStyle = copiedStyle,
                                            copiedEffect = copiedEffect,
                                            copiedAllEffects = copiedAllEffects,
                                            hasCopiedLayer = copiedLayer != null,
                                            savedElements = savedElements,
                                            favouriteEffectIds = favouriteEffectIds,
                                            recentEffectIds = recentEffectIds,
                                            exportProgress = exportProgress,
                                            exportOutcome = exportOutcome,
                                            onExitEditor = { viewModel.switchMode(AppMode.HOME) },
                                            onTogglePlay = { viewModel.togglePlay() },
                                            onScrubPlayhead = { t, drag -> viewModel.scrubPlayhead(t, drag) },
                                            onEndFastGesture = { viewModel.endFastGesture() },
                                            onUndo = { viewModel.undo() },
                                            onRedo = { viewModel.redo() },
                                            onPrevKeyframe = { viewModel.jumpToPreviousKeyframe() },
                                            onNextKeyframe = { viewModel.jumpToNextKeyframe() },
                                            onToggleBookmarkAtTime = { t -> viewModel.toggleBookmarkAtTime(t) },
                                            onSelectLayer = { viewModel.selectLayer(it) },
                                            onEnterOrToggleLayerSelection = { viewModel.enterOrToggleLayerSelection(it) },
                                            onClearTimelineSelection = { viewModel.clearTimelineSelection() },
                                            onOpenTool = { viewModel.openTool(it) },
                                            onCloseTool = { viewModel.closeTool() },
                                            onSelectEffectInstance = { effId ->
                                                viewModel.selectEffectInstance(effId)
                                            },
                                            onMutateSelectedLayerLive = { fn -> viewModel.mutateSelectedLayerLive(fn) },
                                            onMutateSelectedLayer = { fn -> viewModel.mutateSelectedLayer(fn) },
                                            onSetAnimatedFloats = { updates, live -> viewModel.setAnimatedFloatValues(updates, live) },
                                            onSetAnimatedColor = { key, argb, live -> viewModel.setAnimatedColorValue(key, argb, live) },
                                            onMoveLayerClipInTime = { id, startMs, live -> viewModel.moveLayerClipInTime(id, startMs, live) },
                                            onTrimLayerEdgeStart = { id, startMs, live -> viewModel.trimLayerEdgeStart(id, startMs, live) },
                                            onTrimLayerEdgeEnd = { id, endMs, live -> viewModel.trimLayerEdgeEnd(id, endMs, live) },
                                            onSetLayerSpeed = { id, spd, live -> viewModel.setLayerSpeed(id, spd, live) },
                                            onToggleMuteLayer = { id -> viewModel.toggleMuteLayer(id) },
                                            onTrimSelectedStart = { viewModel.trimSelectedStartToPlayhead() },
                                            onSplitSelected = { viewModel.splitSelectedAtPlayhead() },
                                            onTrimSelectedEnd = { viewModel.trimSelectedEndToPlayhead() },
                                            onShiftSelectedStartToPlayhead = { viewModel.shiftSelectedStartToPlayhead() },
                                            onExtendSelectedEndToPlayhead = { viewModel.extendSelectedEndToPlayhead() },
                                            onAlignSelectedLeft = { viewModel.alignSelectedLeft() },
                                            onCascadeSelected = { viewModel.cascadeSelectedSequentially() },
                                            onAlignSelectedRight = { viewModel.alignSelectedRight() },
                                            onUpdateProjectSettings = { n, w, h, fps, dur, bg ->
                                                viewModel.updateProjectSettings(n, w, h, fps, dur, bg)
                                            },
                                            onAddShape = { viewModel.addShapeLayer(it) },
                                            onAddText = { viewModel.addTextLayer(it) },
                                            onAddSpecialLayer = { viewModel.addSpecialLayer(it) },
                                            onAddVectorDrawing = { viewModel.addVectorDrawingLayer(it) },
                                            onAddMediaUri = { uri, audio -> viewModel.addMediaFromUri(uri, audio) },
                                            onAddSavedElement = { viewModel.addSavedElementToProject(it) },
                                            onMoveLayer = { id, delta, live -> viewModel.moveLayer(id, delta, live) },
                                            onRenameLayer = { id, n -> viewModel.renameLayer(id, n) },
                                            onDuplicateLayer = { id -> viewModel.duplicateLayer(id) },
                                            onCopyLayer = { id -> viewModel.copyLayer(id) },
                                            onPasteLayer = { viewModel.pasteCopiedLayer() },
                                            onDeleteLayer = { id -> viewModel.deleteLayer(id) },
                                            onFillLayer = { id -> viewModel.fillLayerToComposition(id) },
                                            onFitLayer = { id -> viewModel.fitLayerToComposition(id) },
                                            onFlipLayer = { id -> viewModel.flipLayerHorizontally(id) },
                                            onCopyStyle = { id -> viewModel.copyLayerStyle(id) },
                                            onPasteStyle = { id -> viewModel.pasteStyleToLayer(id) },
                                            onCopyAllEffects = { id -> viewModel.copyAllEffectsFromLayer(id) },
                                            onPasteAllEffects = { id -> viewModel.pasteAllEffectsToLayer(id) },
                                            onToggleClippingMask = { id -> viewModel.toggleClippingMask(id) },
                                            onSaveElement = { id -> viewModel.saveLayerToElements(id) },
                                            onToggleGroup = { id -> viewModel.toggleGroupWithParent(id) },
                                            onToggleLock = { id -> viewModel.toggleLockLayer(id) },
                                            onToggleVisible = { id -> viewModel.toggleVisibleLayer(id) },
                                            onAddEffect = { def -> viewModel.addEffectToSelectedLayer(def) },
                                            onToggleEffectEnabled = { lId, iId -> viewModel.toggleEffectEnabled(lId, iId) },
                                            onMoveEffect = { lId, iId, d, live -> viewModel.moveEffectInstance(lId, iId, d, live) },
                                            onCopyEffect = { eff -> viewModel.copyEffectInstance(eff) },
                                            onPasteEffect = { viewModel.pasteEffectToSelectedLayer() },
                                            onRemoveEffect = { lId, iId -> viewModel.removeEffectInstance(lId, iId) },
                                            onUpdateEffectParam = { lId, iId, pId, v, live ->
                                                viewModel.updateEffectParam(lId, iId, pId, v, live)
                                            },
                                            onToggleFavouriteEffect = { id -> viewModel.toggleFavouriteEffect(id) },
                                            onToggleKeyframe = { key, v -> viewModel.toggleKeyframeAtPlayhead(key, v) },
                                            onToggleKeyframes = { entries -> viewModel.toggleKeyframesAtPlayhead(entries) },
                                            onSelectKeyframe = { lId, kfId -> viewModel.selectKeyframe(lId, kfId) },
                                            onMoveKeyframe = { lId, kfId, newTimeMs, live, moveGroup ->
                                                viewModel.moveKeyframe(lId, kfId, newTimeMs, live, moveGroup)
                                            },
                                            onDeleteKeyframe = { lId, kfId -> viewModel.deleteKeyframe(lId, kfId) },
                                            onOpenCurve = { key -> viewModel.openCurveEditor(key) },
                                            onUpdateEasing = { spec -> viewModel.updateEasingForActiveProperty(spec) },
                                            onCopyKeyframes = { key -> viewModel.copyPropertyKeyframes(key) },
                                            onPasteKeyframes = { key -> viewModel.pastePropertyKeyframes(key) },
                                            onMirrorKeyframes = { key -> viewModel.mirrorPropertyKeyframes(key) },
                                            onStartExport = { cfg -> viewModel.startMp4Export(cfg) },
                                            onCancelExport = { viewModel.cancelMp4Export() },
                                            onClearExportOutcome = { viewModel.clearExportOutcome() },
                                            onOpenAiStudio = { viewModel.openAiStudio() },
                                            bottomInsetHandledByShell = false
                                        )
                                    } else if (projectsLoading) {
                                        // Resume check is still reading local projects; avoid flashing the empty state.
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(StudioPalette.MainBg)
                                                .statusBarsPadding(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Opening editor…",
                                                style = AppText.Secondary,
                                                color = StudioPalette.TextSecondary
                                            )
                                        }
                                    } else {
                                        EditorEmptyScreen(
                                            onNewProject = { showCreateProjectSheet = true },
                                            onOpenProjects = { viewModel.switchMode(AppMode.PROJECTS) },
                                            onImportProjectUri = { uri -> viewModel.importProjectFromUri(uri) }
                                        )
                                    }
                                }

                                appMode == AppMode.HOME -> {
                                    BackHandler(enabled = infoPage == null) { viewModel.handleTabBack() }
                                    HomeScreen(
                                        projects = projects,
                                        isLoading = projectsLoading,
                                        errorMessage = projectsError,
                                        onRetry = { viewModel.retryLoadProjects() },
                                        onOpenProject = { id -> viewModel.openProjectInEditor(id) },
                                        onRequestCreateProject = { showCreateProjectSheet = true },
                                        onSeeAllProjects = { viewModel.selectBottomTab(AppBottomTab.PROJECTS) },
                                        onImportUri = { uri -> viewModel.importMediaFromHome(uri) },
                                        onPinProject = { id -> viewModel.togglePinProject(id) },
                                        onRenameProject = { id, n -> viewModel.renameProject(id, n) },
                                        onDuplicateProject = { id -> viewModel.duplicateProject(id) },
                                        onDeleteProject = { id -> viewModel.deleteProject(id) },
                                        onShareProject = { id -> viewModel.shareProject(id) },
                                        onTemplateClick = { title ->
                                            viewModel.showToast("'$title' is a UI preview only in this build. No project was created.")
                                        }
                                    )
                                }

                                appMode == AppMode.PROJECTS -> {
                                    BackHandler(enabled = infoPage == null) { viewModel.handleTabBack() }
                                    ProjectsScreen(
                                        projects = projects,
                                        isLoading = projectsLoading,
                                        errorMessage = projectsError,
                                        onRetry = { viewModel.retryLoadProjects() },
                                        onOpenProject = { id -> viewModel.openProjectInEditor(id) },
                                        onRequestCreateProject = { showCreateProjectSheet = true },
                                        onImportProjectUri = { uri -> viewModel.importProjectFromUri(uri) },
                                        onPinProject = { id -> viewModel.togglePinProject(id) },
                                        onRenameProject = { id, n -> viewModel.renameProject(id, n) },
                                        onDuplicateProject = { id -> viewModel.duplicateProject(id) },
                                        onDeleteProject = { id -> viewModel.deleteProject(id) },
                                        onShareProject = { id -> viewModel.shareProject(id) }
                                    )
                                }

                                appMode == AppMode.ASSETS -> {
                                    BackHandler(enabled = infoPage == null) { viewModel.handleTabBack() }
                                    AssetsScreen(
                                        projectCount = projects.size,
                                        onOpenEditor = { viewModel.returnToEditor() },
                                        onOpenProjects = { viewModel.switchMode(AppMode.PROJECTS) }
                                    )
                                }

                                appMode == AppMode.SETTINGS -> {
                                    BackHandler(enabled = infoPage == null) { viewModel.handleTabBack() }
                                    SettingsScreen(
                                        viewModel = viewModel,
                                        onOpenInfo = { infoPage = it }
                                    )
                                }
                            }
                            }
                    }

                    if (navVisible) {
                        AppBottomNav(
                            activeTab = activeTab,
                            onSelectTab = { viewModel.selectBottomTab(it) },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }

                    // Full-screen info pages opened from Settings → About.
                    infoPage?.let { page ->
                        BackHandler { infoPage = null }
                        InfoScreenHost(page = page, onBack = { infoPage = null })
                    }

                    // Global non-blocking status toast, lifted above the bottom navigation when visible.
                    AnimatedVisibility(
                        visible = toastMessage != null,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .then(
                                if (navVisible) {
                                    Modifier.padding(bottom = topLevelBottomReserve + 16.dp)
                                } else {
                                    Modifier.navigationBarsPadding().padding(bottom = 24.dp)
                                }
                            )
                            .padding(horizontal = 20.dp)
                    ) {
                        StudioToast(message = toastMessage.orEmpty())
                    }

                    if (showCreateProjectSheet) {
                        CreateProjectSheet(
                            defaultName = "Project ${projects.size + 1}",
                            onDismiss = { showCreateProjectSheet = false },
                            onCreate = { name, w, h, fps, bg ->
                                showCreateProjectSheet = false
                                viewModel.createNewProject(name, w, h, fps, bg)
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        viewModel.projectRepository.flushActiveProjectNow()
    }
}
