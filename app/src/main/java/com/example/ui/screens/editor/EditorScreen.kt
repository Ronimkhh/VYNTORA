package com.example.ui.screens.editor

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.example.ui.theme.StudioPalette
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.BorderOuter
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.FormatPaint
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WbShade
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.ui.icons.AppNavIcons
import com.example.ui.icons.AudioIcons
import com.example.ui.icons.ChromeIcons
import com.example.ui.icons.DrawingIcons
import com.example.ui.icons.HomeIcons
import com.example.ui.icons.PanelIcons
import com.example.ui.components.IosAnchoredPopupMenu
import com.example.ui.components.IosMenuItem
import com.example.ui.components.IosMenuSection
import com.example.ui.components.StudioBottomSheet
import com.example.ui.components.StudioDivider
import com.example.ui.components.captureAnchorBounds
import com.example.ui.components.studioClickable
import com.example.effects.EffectCatalog
import com.example.effects.EffectDefinition
import com.example.effects.KeyframeEvaluator
import com.example.engine.ExportConfig
import com.example.engine.ExportOutcome
import com.example.engine.ExportProgress
import com.example.engine.ShapePathBuilder
import com.example.model.EasingSpec
import com.example.model.EffectInstance
import com.example.model.EffectParamValue
import com.example.model.FillType
import com.example.model.KeyframeValue
import com.example.model.LayerNode
import com.example.model.LayerType
import com.example.model.ProjectDocument
import com.example.model.PropertyKeys
import com.example.model.ShapeType
import com.example.model.VectorPoint
import com.example.model.VectorStrokePath
import com.example.ui.theme.AiMotionColors
import com.example.ui.theme.AppText
import com.example.ui.theme.LocalAiMotionColors
import com.example.ui.theme.TabularNumberStyle
import com.example.viewmodel.CopiedLayerStyle
import com.example.viewmodel.EditorToolPanel
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun EditorScreen(
    project: ProjectDocument,
    previewBitmap: Bitmap?,
    selectedLayerId: String?,
    selectedLayerIds: Set<String>,
    isTimelineSelectionMode: Boolean,
    selectedKeyframeRef: Pair<String, String>?,
    playheadMs: Long,
    isPlaying: Boolean,
    activeTool: EditorToolPanel,
    selectedEffectInstanceId: String?,
    activeKeyframeProperty: String,
    isLockedByAi: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    copiedStyle: CopiedLayerStyle?,
    copiedEffect: EffectInstance?,
    copiedAllEffects: List<EffectInstance>,
    hasCopiedLayer: Boolean,
    savedElements: List<LayerNode>,
    favouriteEffectIds: Set<String>,
    recentEffectIds: List<String>,
    exportProgress: ExportProgress?,
    exportOutcome: ExportOutcome?,
    onExitEditor: () -> Unit,
    onTogglePlay: () -> Unit,
    onScrubPlayhead: (Long, Boolean) -> Unit,
    onEndFastGesture: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onToggleBookmarkAtTime: (Long) -> Unit,
    onSelectLayer: (String?) -> Unit,
    onEnterOrToggleLayerSelection: (String) -> Unit,
    onClearTimelineSelection: () -> Unit,
    onOpenTool: (EditorToolPanel) -> Unit,
    onCloseTool: () -> Unit,
    onSelectEffectInstance: (String) -> Unit,
    onMutateSelectedLayerLive: ((LayerNode) -> LayerNode) -> Unit,
    onMutateSelectedLayer: ((LayerNode) -> LayerNode) -> Unit,
    onSetAnimatedFloats: (Map<String, Float>, Boolean) -> Unit,
    onSetAnimatedColor: (String, Long, Boolean) -> Unit,
    onMoveLayerClipInTime: (String, Long, Boolean) -> Unit,
    onTrimLayerEdgeStart: (String, Long, Boolean) -> Unit,
    onTrimLayerEdgeEnd: (String, Long, Boolean) -> Unit,
    onSetLayerSpeed: (String, Float, Boolean) -> Unit,
    onToggleMuteLayer: (String) -> Unit,
    onTrimSelectedStart: () -> Unit,
    onSplitSelected: () -> Unit,
    onTrimSelectedEnd: () -> Unit,
    onShiftSelectedStartToPlayhead: () -> Unit,
    onExtendSelectedEndToPlayhead: () -> Unit,
    onAlignSelectedLeft: () -> Unit,
    onCascadeSelected: () -> Unit,
    onAlignSelectedRight: () -> Unit,
    onUpdateProjectSettings: (String, Int, Int, Int, Long, Long) -> Unit,
    onAddShape: (ShapeType) -> Unit,
    onAddText: (String) -> Unit,
    onAddSpecialLayer: (LayerType) -> Unit,
    onAddVectorDrawing: (List<VectorStrokePath>) -> Unit,
    onAddMediaUri: (Uri, Boolean) -> Unit,
    onAddSavedElement: (LayerNode) -> Unit,
    onMoveLayer: (String, Int, Boolean) -> Unit,
    onRenameLayer: (String, String) -> Unit,
    onDuplicateLayer: (String) -> Unit,
    onCopyLayer: (String) -> Unit,
    onPasteLayer: () -> Unit,
    onDeleteLayer: (String) -> Unit,
    onFillLayer: (String) -> Unit,
    onFitLayer: (String) -> Unit,
    onFlipLayer: (String) -> Unit,
    onCopyStyle: (String) -> Unit,
    onPasteStyle: (String) -> Unit,
    onCopyAllEffects: (String) -> Unit,
    onPasteAllEffects: (String) -> Unit,
    onToggleClippingMask: (String) -> Unit,
    onSaveElement: (String) -> Unit,
    onToggleGroup: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onToggleVisible: (String) -> Unit,
    onAddEffect: (EffectDefinition) -> Unit,
    onToggleEffectEnabled: (String, String) -> Unit,
    onMoveEffect: (String, String, Int, Boolean) -> Unit,
    onCopyEffect: (EffectInstance) -> Unit,
    onPasteEffect: () -> Unit,
    onRemoveEffect: (String, String) -> Unit,
    onUpdateEffectParam: (String, String, String, EffectParamValue, Boolean) -> Unit,
    onToggleFavouriteEffect: (String) -> Unit,
    onToggleKeyframe: (String, KeyframeValue) -> Unit,
    onToggleKeyframes: (List<Pair<String, KeyframeValue>>) -> Unit,
    onSelectKeyframe: (String?, String?) -> Unit,
    onMoveKeyframe: (String, String, Long, Boolean, Boolean) -> Unit,
    onDeleteKeyframe: (String, String) -> Unit,
    onOpenCurve: (String) -> Unit,
    onUpdateEasing: (EasingSpec) -> Unit,
    onCopyKeyframes: (String) -> Unit,
    onPasteKeyframes: (String) -> Unit,
    onMirrorKeyframes: (String) -> Unit,
    onStartExport: (ExportConfig) -> Unit,
    onCancelExport: () -> Unit,
    onClearExportOutcome: () -> Unit,
    onOpenAiStudio: () -> Unit = {},
    bottomInsetHandledByShell: Boolean = false
) {
    val colors = LocalAiMotionColors.current
    val selectedLayer = project.layers.firstOrNull { it.id == selectedLayerId }

    var showAddLayerSheet by remember { mutableStateOf(false) }
    var showLayersManager by remember { mutableStateOf(false) }
    var showProjectSettings by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showEffectsLibrary by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showTextDialog by remember { mutableStateOf<LayerNode?>(null) }
    var showNewTextDialog by remember { mutableStateOf(false) }
    var showVectorDrawOverlay by remember { mutableStateOf(false) }
    var overflowMenuLayer by remember { mutableStateOf<LayerNode?>(null) }
    var overflowMenuAnchor by remember { mutableStateOf<IntRect?>(null) }
    var topOverflowButtonBounds by remember { mutableStateOf<IntRect?>(null) }
    var draggingLayerId by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<LayerNode?>(null) }
    var deleteTarget by remember { mutableStateOf<LayerNode?>(null) }
    var showSafeFrameGuides by remember { mutableStateOf(false) }
    var shapeAspectLinked by remember { mutableStateOf(true) }
    var eyedropperActive by remember { mutableStateOf(false) }
    var zoomFitResetTick by remember { mutableIntStateOf(0) }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onAddMediaUri(uri, false)
    }
    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onAddMediaUri(uri, true)
    }

    BackHandler {
        when {
            showEffectsLibrary -> showEffectsLibrary = false
            showVectorDrawOverlay -> showVectorDrawOverlay = false
            activeTool != EditorToolPanel.NONE -> onCloseTool()
            isTimelineSelectionMode -> onClearTimelineSelection()
            selectedLayerId != null -> onSelectLayer(null)
            else -> onExitEditor()
        }
    }

    ImmersiveEditorStatusBar()

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = colors.gutter,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.topBar)
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (activeTool != EditorToolPanel.NONE) onCloseTool() else onExitEditor()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("editor_back_button")
                    ) {
                        Icon(
                            imageVector = ChromeIcons.Back,
                            contentDescription = if (activeTool != EditorToolPanel.NONE) "Close tool" else "Back",
                            tint = if (activeTool != EditorToolPanel.NONE) colors.textPrimary else colors.accent
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (activeTool != EditorToolPanel.NONE) activeTool.title else project.name,
                            style = AppText.ScreenTitle,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isLockedByAi) {
                            Text(
                                text = "Project is locked",
                                style = AppText.Label,
                                color = colors.warning
                            )
                        }
                    }

                    if (activeTool == EditorToolPanel.EDIT_SHAPE) {
                        IconButton(
                            onClick = { shapeAspectLinked = !shapeAspectLinked },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, if (shapeAspectLinked) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                        ) {
                            Icon(
                                imageVector = if (shapeAspectLinked) PanelIcons.Link else PanelIcons.Unlink,
                                contentDescription = "Link X/Y size",
                                tint = if (shapeAspectLinked) colors.accent else colors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        IconButton(
                            onClick = { selectedLayer?.let { onFitLayer(it.id) } },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(HomeIcons.Aspect, contentDescription = "Fit size", tint = colors.textPrimary)
                        }
                    } else if (activeTool == EditorToolPanel.NONE) {
                        IconButton(
                            onClick = { showProjectSettings = true },
                            enabled = !isLockedByAi,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("editor_project_settings_button")
                        ) {
                            Icon(ChromeIcons.Gear, contentDescription = "Project settings", tint = colors.accent)
                        }
                        IconButton(
                            onClick = { showExportSheet = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("editor_export_button")
                        ) {
                            Icon(HomeIcons.Export, contentDescription = "Export MP4", tint = colors.accent)
                        }
                    }

                    if (selectedLayer != null && !isLockedByAi) {
                        IconButton(
                            onClick = {
                                overflowMenuAnchor = topOverflowButtonBounds
                                overflowMenuLayer = selectedLayer
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .captureAnchorBounds { topOverflowButtonBounds = it }
                                .testTag("editor_layer_overflow_button")
                        ) {
                            Icon(
                                imageVector = ChromeIcons.More,
                                contentDescription = "Layer options",
                                tint = colors.accent
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .then(if (bottomInsetHandledByShell) Modifier else Modifier.navigationBarsPadding())
            ) {
                // Source-inspired adaptive thresholds: tablet >= 600 dp smallest width,
                // tablet editor >= 768 dp, wide/rail editor >= 840 dp landscape. Landscape phones
                // also use the side-by-side branch so the preview is never squeezed into a strip.
                val wideLayout = EditorLayoutPolicy.isWide(maxWidth.value, maxHeight.value)
                val toolOpen = activeTool != EditorToolPanel.NONE
                val phonePreviewHeight = EditorLayoutPolicy.phonePreviewHeightDp(
                    maxHeightDp = maxHeight.value,
                    toolOpen = toolOpen,
                    hasSelection = selectedLayer != null
                ).dp
                val previewWeight = when {
                    !wideLayout -> 0.44f
                    toolOpen -> 0.36f
                    maxWidth < 700.dp -> 0.34f
                    else -> 0.44f
                }

                val previewStage: @Composable (Modifier) -> Unit = { stageModifier ->
                // ==================== PREVIEW CANVAS + GUTTERS ====================
                Box(
                    modifier = stageModifier
                        .background(colors.gutter)
                        .testTag("editor_preview_stage"),
                    contentAlignment = Alignment.Center
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val aspect = (project.width.toFloat() / max(1, project.height).toFloat()).coerceIn(0.3f, 3f)
                        val fittedWidth = min(maxWidth.value, maxHeight.value * aspect).coerceAtLeast(1f)
                        val fittedHeight = (fittedWidth / aspect).coerceAtLeast(1f)
                        Box(
                            modifier = Modifier
                                .size(fittedWidth.dp, fittedHeight.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(project.backgroundColorArgb.toInt()))
                                .border(1.dp, colors.borderSubtle.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                                .testTag("editor_preview_canvas")
                        ) {
                            if (previewBitmap != null) {
                                Image(
                                    bitmap = previewBitmap.asImageBitmap(),
                                    contentDescription = "Composition canvas",
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            // Direct Canvas Hit-test, Drag & Selection Overlay
                            CanvasInteractionOverlay(
                                project = project,
                                selectedLayer = selectedLayer,
                                playheadMs = playheadMs,
                                activeTool = activeTool,
                                isLockedByAi = isLockedByAi,
                                eyedropperActive = eyedropperActive,
                                showSafeFrameGuides = showSafeFrameGuides,
                                previewBitmap = previewBitmap,
                                onEyedropperPick = { pickedArgb ->
                                    eyedropperActive = false
                                    onMutateSelectedLayer { it.copy(fill = it.fill.copy(solidColorArgb = pickedArgb)) }
                                },
                                onSelectLayer = onSelectLayer,
                                onDoubleTapText = { layer -> showTextDialog = layer },
                                onTransformSelectedLive = { dxProj, dyProj, zoom, rotationDeg ->
                                    val cur = selectedLayer ?: return@CanvasInteractionOverlay
                                    val st = KeyframeEvaluator.evaluateLayer(cur, playheadMs, project.layers)
                                    val updates = mutableMapOf<String, Float>()
                                    if (dxProj != 0f || dyProj != 0f) {
                                        updates[PropertyKeys.X] = st.x + dxProj
                                        updates[PropertyKeys.Y] = st.y + dyProj
                                    }
                                    if (zoom != 1f) {
                                        updates[PropertyKeys.SCALE_X] = st.scaleX * zoom
                                        updates[PropertyKeys.SCALE_Y] = st.scaleY * zoom
                                    }
                                    if (rotationDeg != 0f) {
                                        updates[PropertyKeys.ROTATION_Z] = st.rotationZ + rotationDeg
                                    }
                                    if (updates.isNotEmpty()) onSetAnimatedFloats(updates, true)
                                },
                                onDragGradientAngleLive = { deg ->
                                    onMutateSelectedLayerLive { it.copy(fill = it.fill.copy(gradientAngleDeg = deg)) }
                                },
                                onEndGesture = onEndFastGesture
                            )
                        }
                    }

                    // Zoom-Fit button in top-left gutter matching Effects & Edit Shape screenshots
                    if (activeTool != EditorToolPanel.NONE) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.panel)
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                                .clickable { zoomFitResetTick++ },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.ZoomIn, contentDescription = "Reset zoom", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                }

                val transportRow: @Composable () -> Unit = {
                // ==================== 7 GOLD TRANSPORT BUTTONS ====================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.canvasBg)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onUndo,
                        enabled = canUndo && !isLockedByAi,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("transport_undo")
                    ) {
                        Icon(
                            ChromeIcons.Undo,
                            contentDescription = "Undo",
                            tint = if (canUndo) colors.accent else colors.textMuted
                        )
                    }
                    IconButton(
                        onClick = onRedo,
                        enabled = canRedo && !isLockedByAi,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("transport_redo")
                    ) {
                        Icon(
                            ChromeIcons.Redo,
                            contentDescription = "Redo",
                            tint = if (canRedo) colors.accent else colors.textMuted
                        )
                    }
                    IconButton(
                        onClick = onPrevKeyframe,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("transport_prev_kf")
                    ) {
                        Icon(ChromeIcons.SkipBack, contentDescription = "Previous keyframe", tint = colors.accent)
                    }
                    IconButton(
                        onClick = onTogglePlay,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("transport_play_pause")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) ChromeIcons.Pause else ChromeIcons.Play,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = colors.accent
                        )
                    }
                    IconButton(
                        onClick = onNextKeyframe,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("transport_next_kf")
                    ) {
                        Icon(ChromeIcons.SkipForward, contentDescription = "Next keyframe", tint = colors.accent)
                    }
                    IconButton(
                        onClick = { showLayersManager = true },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("transport_layers")
                    ) {
                        Icon(DrawingIcons.Layers, contentDescription = "Layers panel", tint = colors.accent)
                    }
                    IconButton(
                        onClick = { showSafeFrameGuides = !showSafeFrameGuides },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("transport_frame_guides")
                    ) {
                        Icon(
                            HomeIcons.CropFit,
                            contentDescription = "Safe frame guides",
                            tint = if (showSafeFrameGuides) colors.activeOrange else colors.accent
                        )
                    }
                }
                }

                val timelineWorkspace: @Composable (Modifier) -> Unit = { workspaceModifier ->
                // ==================== ALIGHT MOTION TIMELINE & KEYFRAME WORKSPACE ====================
                Box(modifier = workspaceModifier.clipToBounds()) {
                AlightTimelineWorkspace(
                    project = project,
                    playheadMs = playheadMs,
                    selectedLayerId = selectedLayerId,
                    selectedLayerIds = selectedLayerIds,
                    isSelectionMode = isTimelineSelectionMode,
                    selectedKeyframeRef = selectedKeyframeRef,
                    activeTool = activeTool,
                    activeKeyframeProperty = activeKeyframeProperty,
                    isLockedByAi = isLockedByAi,
                    draggingLayerId = draggingLayerId,
                    onDraggingLayerChange = { draggingLayerId = it },
                    onScrubPlayhead = onScrubPlayhead,
                    onEndFastGesture = onEndFastGesture,
                    onToggleBookmarkAtTime = onToggleBookmarkAtTime,
                    onSelectLayer = onSelectLayer,
                    onEnterOrToggleSelection = onEnterOrToggleLayerSelection,
                    onClearSelection = onClearTimelineSelection,
                    onToggleVisible = onToggleVisible,
                    onMoveLayerClipInTime = onMoveLayerClipInTime,
                    onTrimLayerEdgeStart = onTrimLayerEdgeStart,
                    onTrimLayerEdgeEnd = onTrimLayerEdgeEnd,
                    onMoveStackLive = { id, delta -> onMoveLayer(id, delta, true) },
                    onOpenMenu = { layer, anchor ->
                        overflowMenuAnchor = anchor
                        overflowMenuLayer = layer
                    },
                    onSelectKeyframe = onSelectKeyframe,
                    onMoveKeyframe = onMoveKeyframe,
                    onDeleteKeyframe = onDeleteKeyframe,
                    onPrevKeyframe = onPrevKeyframe,
                    onNextKeyframe = onNextKeyframe,
                    onTrimSelectedStart = onTrimSelectedStart,
                    onSplitSelected = onSplitSelected,
                    onTrimSelectedEnd = onTrimSelectedEnd,
                    onShiftSelectedStartToPlayhead = onShiftSelectedStartToPlayhead,
                    onExtendSelectedEndToPlayhead = onExtendSelectedEndToPlayhead,
                    onAlignSelectedLeft = onAlignSelectedLeft,
                    onCascadeSelected = onCascadeSelected,
                    onAlignSelectedRight = onAlignSelectedRight,
                    onToggleMuteSelected = { selectedLayer?.let { onToggleMuteLayer(it.id) } },
                    onOpenTool = onOpenTool,
                    onEditTextLayer = { showTextDialog = it },
                    onOpenAddLayer = { showAddLayerSheet = true },
                    toolPanelContent = {
                        selectedLayer?.let { toolLayer ->
                            ActiveToolPanelHost(
                                activeTool = activeTool,
                                layer = toolLayer,
                                projectDurationMs = project.durationMs,
                                fps = project.fps,
                                playheadMs = playheadMs,
                                selectedEffectInstanceId = selectedEffectInstanceId,
                                activeKeyframeProperty = activeKeyframeProperty,
                                aspectLinked = shapeAspectLinked,
                                eyedropperActive = eyedropperActive,
                                hasCopiedEffect = copiedEffect != null,
                                hasCopiedAllEffects = copiedAllEffects.isNotEmpty(),
                                onToggleEyedropper = { eyedropperActive = !eyedropperActive },
                                onCloseTool = onCloseTool,
                                onBackToEffectsStack = { onOpenTool(EditorToolPanel.EFFECTS) },
                                onOpenEffectsLibrary = { showEffectsLibrary = true },
                                onSetSpeed = { spd, live -> onSetLayerSpeed(toolLayer.id, spd, live) },
                                onSetDurationEnd = { endMs -> onTrimLayerEdgeEnd(toolLayer.id, endMs, false) },
                                onToggleMute = { onToggleMuteLayer(toolLayer.id) },
                                onSelectEffect = { eff ->
                                    onSelectEffectInstance(eff.id)
                                    onOpenTool(EditorToolPanel.EFFECT_PARAMS)
                                },
                                onMutateLive = onMutateSelectedLayerLive,
                                onMutateCommitted = onMutateSelectedLayer,
                                onSetAnimatedFloats = onSetAnimatedFloats,
                                onSetAnimatedColor = onSetAnimatedColor,
                                onEndGesture = onEndFastGesture,
                                onToggleEffectEnabled = { instId -> onToggleEffectEnabled(toolLayer.id, instId) },
                                onMoveEffect = { instId, d, live -> onMoveEffect(toolLayer.id, instId, d, live) },
                                onCopyEffect = onCopyEffect,
                                onPasteEffect = onPasteEffect,
                                onRemoveEffect = { instId -> onRemoveEffect(toolLayer.id, instId) },
                                onCopyAllEffects = { onCopyAllEffects(toolLayer.id) },
                                onPasteAllEffects = { onPasteAllEffects(toolLayer.id) },
                                onUpdateEffectParam = { instId, pId, v, live ->
                                    onUpdateEffectParam(toolLayer.id, instId, pId, v, live)
                                },
                                onToggleKeyframe = onToggleKeyframe,
                                onToggleKeyframes = onToggleKeyframes,
                                onOpenCurve = onOpenCurve,
                                onUpdateEasing = onUpdateEasing,
                                onCopyKf = onCopyKeyframes,
                                onPasteKf = onPasteKeyframes,
                                onMirrorKf = onMirrorKeyframes
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                }
                }

                val toolDock: @Composable () -> Unit = {
                // ==================== 8-ITEM TOOL DOCK ====================
                EditorToolDock(
                    colors = colors,
                    onAdd = { showAddLayerSheet = true },
                    onEffects = { showEffectsLibrary = true },
                    onShapes = { showAddLayerSheet = true },
                    onText = { showNewTextDialog = true },
                    onAudio = { audioPicker.launch(arrayOf("audio/*")) },
                    onMedia = {
                        mediaPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                        )
                    },
                    onAi = onOpenAiStudio,
                    onMore = { showMoreSheet = true }
                )
                }

                if (wideLayout) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        previewStage(
                            Modifier
                                .weight(previewWeight)
                                .fillMaxHeight()
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f - previewWeight)
                                .fillMaxHeight()
                        ) {
                            transportRow()
                            timelineWorkspace(
                                Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                            toolDock()
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        previewStage(
                            Modifier
                                .fillMaxWidth()
                                .height(phonePreviewHeight)
                        )
                        transportRow()
                        timelineWorkspace(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                        toolDock()
                    }
                }
            }
        }

        // ==================== FULL-SCREEN EFFECTS LIBRARY ====================
        if (showEffectsLibrary) {
            EffectsLibraryOverlay(
                favouriteIds = favouriteEffectIds,
                recentIds = recentEffectIds,
                onToggleFavourite = onToggleFavouriteEffect,
                onSelectEffect = { def ->
                    onAddEffect(def)
                    showEffectsLibrary = false
                },
                onDismiss = { showEffectsLibrary = false }
            )
        }

        // ==================== VECTOR / FREEHAND DRAWING OVERLAY ====================
        if (showVectorDrawOverlay) {
            VectorDrawingOverlay(
                projectWidth = project.width,
                projectHeight = project.height,
                onCancel = { showVectorDrawOverlay = false },
                onSaveDrawing = { paths ->
                    showVectorDrawOverlay = false
                    onAddVectorDrawing(paths)
                }
            )
        }

        // ==================== LAYER OVERFLOW MENU ====================
        overflowMenuLayer?.let { target ->
            LayerOverflowMenuDialog(
                layer = target,
                anchorBounds = overflowMenuAnchor,
                hasCopiedStyle = copiedStyle != null,
                hasCopiedLayer = hasCopiedLayer,
                hasCopiedAllEffects = copiedAllEffects.isNotEmpty(),
                onDismiss = { overflowMenuLayer = null },
                onRename = { overflowMenuLayer = null; renameTarget = target },
                onDuplicate = { overflowMenuLayer = null; onDuplicateLayer(target.id) },
                onCopyLayer = { overflowMenuLayer = null; onCopyLayer(target.id) },
                onPasteLayer = { overflowMenuLayer = null; onPasteLayer() },
                onDelete = { overflowMenuLayer = null; deleteTarget = target },
                onFillArea = { overflowMenuLayer = null; onFillLayer(target.id) },
                onFitArea = { overflowMenuLayer = null; onFitLayer(target.id) },
                onFlipHorizontal = { overflowMenuLayer = null; onFlipLayer(target.id) },
                onCopyStyle = { overflowMenuLayer = null; onCopyStyle(target.id) },
                onPasteStyle = { overflowMenuLayer = null; onPasteStyle(target.id) },
                onCopyEffects = { overflowMenuLayer = null; onCopyAllEffects(target.id) },
                onPasteEffects = { overflowMenuLayer = null; onPasteAllEffects(target.id) },
                onToggleMask = { overflowMenuLayer = null; onToggleClippingMask(target.id) },
                onSaveElement = { overflowMenuLayer = null; onSaveElement(target.id) },
                onToggleGroup = { overflowMenuLayer = null; onToggleGroup(target.id) },
                onToggleLock = { overflowMenuLayer = null; onToggleLock(target.id) },
                onToggleVisible = { overflowMenuLayer = null; onToggleVisible(target.id) }
            )
        }
    }

    // ==================== SHEETS & DIALOGS ====================
    if (showAddLayerSheet) {
        AddLayerSheet(
            savedElements = savedElements,
            onDismiss = { showAddLayerSheet = false },
            onAddShape = { showAddLayerSheet = false; onAddShape(it) },
            onPickMedia = {
                showAddLayerSheet = false
                mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            },
            onPickAudio = {
                showAddLayerSheet = false
                audioPicker.launch(arrayOf("audio/*"))
            },
            onAddSpecial = { t -> showAddLayerSheet = false; onAddSpecialLayer(t) },
            onAddSavedElement = { el -> showAddLayerSheet = false; onAddSavedElement(el) },
            onOpenDrawing = { showAddLayerSheet = false; showVectorDrawOverlay = true },
            onOpenNewText = { showAddLayerSheet = false; showNewTextDialog = true }
        )
    }

    if (showLayersManager) {
        LayersManagerSheet(
            layers = project.layers,
            selectedLayerId = selectedLayerId,
            onSelectLayer = onSelectLayer,
            onMoveLayer = { id, d -> onMoveLayer(id, d, false) },
            onToggleVisible = onToggleVisible,
            onToggleLock = onToggleLock,
            onDismiss = { showLayersManager = false }
        )
    }

    if (showProjectSettings) {
        ProjectSettingsDialog(
            project = project,
            onDismiss = { showProjectSettings = false },
            onSave = { n, w, h, fps, dur, bg ->
                showProjectSettings = false
                onUpdateProjectSettings(n, w, h, fps, dur, bg)
            }
        )
    }

    if (showExportSheet) {
        ExportMp4Sheet(
            project = project,
            playheadMs = playheadMs,
            exportProgress = exportProgress,
            exportOutcome = exportOutcome,
            onStartExport = onStartExport,
            onCancelExport = onCancelExport,
            onClearOutcome = onClearExportOutcome,
            onDismiss = { showExportSheet = false }
        )
    }

    if (showNewTextDialog) {
        TextEditorDialog(
            initialText = "AI Motion",
            title = "Add Text Layer",
            onDismiss = { showNewTextDialog = false },
            onConfirm = { txt, _, _, _ ->
                showNewTextDialog = false
                onAddText(txt)
            }
        )
    }

    if (showMoreSheet) {
        StudioBottomSheet(onDismissRequest = { showMoreSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 18.dp)
            ) {
                Text(text = "More tools", style = AppText.SectionTitle, color = colors.textPrimary)
                Spacer(Modifier.height(10.dp))
                StudioDivider()
                Spacer(Modifier.height(6.dp))
                EditorMoreRow(
                    icon = DrawingIcons.Layers,
                    title = "Layers",
                    subtitle = "Reorder, rename, lock or hide layers",
                    onClick = {
                        showMoreSheet = false
                        showLayersManager = true
                    }
                )
                EditorMoreRow(
                    icon = ChromeIcons.Gear,
                    title = "Project settings",
                    subtitle = "Name, canvas size, frame rate and duration",
                    onClick = {
                        showMoreSheet = false
                        showProjectSettings = true
                    }
                )
                EditorMoreRow(
                    icon = HomeIcons.Export,
                    title = "Export MP4",
                    subtitle = "Render the composition to a video file",
                    onClick = {
                        showMoreSheet = false
                        showExportSheet = true
                    }
                )
                EditorMoreRow(
                    icon = HomeIcons.CropFit,
                    title = if (showSafeFrameGuides) "Hide safe frame guides" else "Show safe frame guides",
                    subtitle = "Title-safe guides over the preview canvas",
                    onClick = {
                        showSafeFrameGuides = !showSafeFrameGuides
                        showMoreSheet = false
                    }
                )
            }
        }
    }

    showTextDialog?.let { txtLayer ->
        TextEditorDialog(
            initialText = txtLayer.text.text,
            initialSize = txtLayer.text.fontSizeSp,
            initialBold = txtLayer.text.bold,
            initialAlign = txtLayer.text.align,
            title = "Edit Text",
            onDismiss = { showTextDialog = null },
            onConfirm = { txt, sz, bold, align ->
                showTextDialog = null
                onMutateSelectedLayer {
                    it.copy(text = it.text.copy(text = txt, fontSizeSp = sz, bold = bold, align = align))
                }
            }
        )
    }

    renameTarget?.let { target ->
        var newName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = colors.panel,
            title = { Text("Rename Layer", color = colors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.borderSubtle,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { onRenameLayer(target.id, newName); renameTarget = null }) {
                    Text("Save", color = colors.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel", color = colors.textSecondary) }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = colors.panel,
            title = { Text("Delete Layer?", color = colors.textPrimary) },
            text = { Text("Delete '${target.name}' from this project? You can still undo.", color = colors.textSecondary) },
            confirmButton = {
                TextButton(onClick = { onDeleteLayer(target.id); deleteTarget = null }) {
                    Text("Delete", color = colors.dangerRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel", color = colors.textSecondary) }
            }
        )
    }
}

/**
 * Hides the system status bar while the Editor is composed so the top bar actions remain
 * reachable and notification icons cannot overlap them. Restores the bar on exit.
 */
@Composable
private fun ImmersiveEditorStatusBar() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.let { c ->
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.statusBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.statusBars())
        }
    }
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun ActiveToolPanelHost(
    activeTool: EditorToolPanel,
    layer: LayerNode,
    projectDurationMs: Long,
    fps: Int,
    playheadMs: Long,
    selectedEffectInstanceId: String?,
    activeKeyframeProperty: String,
    aspectLinked: Boolean,
    eyedropperActive: Boolean,
    hasCopiedEffect: Boolean,
    hasCopiedAllEffects: Boolean,
    onToggleEyedropper: () -> Unit,
    onCloseTool: () -> Unit,
    onBackToEffectsStack: () -> Unit,
    onOpenEffectsLibrary: () -> Unit,
    onSetSpeed: (Float, Boolean) -> Unit,
    onSetDurationEnd: (Long) -> Unit,
    onToggleMute: () -> Unit,
    onSelectEffect: (EffectInstance) -> Unit,
    onMutateLive: ((LayerNode) -> LayerNode) -> Unit,
    onMutateCommitted: ((LayerNode) -> LayerNode) -> Unit,
    onSetAnimatedFloats: (Map<String, Float>, Boolean) -> Unit,
    onSetAnimatedColor: (String, Long, Boolean) -> Unit,
    onEndGesture: () -> Unit,
    onToggleEffectEnabled: (String) -> Unit,
    onMoveEffect: (String, Int, Boolean) -> Unit,
    onCopyEffect: (EffectInstance) -> Unit,
    onPasteEffect: () -> Unit,
    onRemoveEffect: (String) -> Unit,
    onCopyAllEffects: () -> Unit,
    onPasteAllEffects: () -> Unit,
    onUpdateEffectParam: (String, String, EffectParamValue, Boolean) -> Unit,
    onToggleKeyframe: (String, KeyframeValue) -> Unit,
    onToggleKeyframes: (List<Pair<String, KeyframeValue>>) -> Unit,
    onOpenCurve: (String) -> Unit,
    onUpdateEasing: (EasingSpec) -> Unit,
    onCopyKf: (String) -> Unit,
    onPasteKf: (String) -> Unit,
    onMirrorKf: (String) -> Unit
) {
    when (activeTool) {
        EditorToolPanel.MOVE_TRANSFORM -> MoveTransformPanel(
            layer = layer, playheadMs = playheadMs, onClose = onCloseTool,
            onMutateCommitted = onMutateCommitted, onSetAnimatedFloats = onSetAnimatedFloats,
            onEndGesture = onEndGesture, onToggleKeyframes = onToggleKeyframes,
            onOpenCurve = onOpenCurve, onCopyKf = onCopyKf, onPasteKf = onPasteKf, onMirrorKf = onMirrorKf
        )
        EditorToolPanel.COLOR_FILL -> ColorFillPanel(
            layer = layer, playheadMs = playheadMs, eyedropperActive = eyedropperActive,
            onToggleEyedropper = onToggleEyedropper, onClose = onCloseTool,
            onMutateLive = onMutateLive, onMutateCommitted = onMutateCommitted,
            onSetAnimatedColor = onSetAnimatedColor, onEndGesture = onEndGesture,
            onToggleKeyframe = onToggleKeyframe, onOpenCurve = onOpenCurve
        )
        EditorToolPanel.BORDER_SHADOW -> BorderShadowPanel(
            layer = layer, playheadMs = playheadMs, onClose = onCloseTool,
            onMutateLive = onMutateLive, onMutateCommitted = onMutateCommitted,
            onSetAnimatedFloats = onSetAnimatedFloats, onSetAnimatedColor = onSetAnimatedColor,
            onEndGesture = onEndGesture, onToggleKeyframe = onToggleKeyframe, onOpenCurve = onOpenCurve
        )
        EditorToolPanel.BLENDING_OPACITY -> BlendingOpacityPanel(
            layer = layer, playheadMs = playheadMs, onClose = onCloseTool,
            onMutateCommitted = onMutateCommitted, onSetAnimatedFloats = onSetAnimatedFloats,
            onEndGesture = onEndGesture, onToggleKeyframe = onToggleKeyframe, onOpenCurve = onOpenCurve
        )
        EditorToolPanel.EDIT_SHAPE -> EditShapePanel(
            layer = layer, playheadMs = playheadMs, aspectLinked = aspectLinked, onClose = onCloseTool,
            onMutateCommitted = onMutateCommitted, onSetAnimatedFloats = onSetAnimatedFloats,
            onEndGesture = onEndGesture, onToggleKeyframes = onToggleKeyframes, onOpenCurve = onOpenCurve
        )
        EditorToolPanel.EFFECTS -> EffectsStackPanel(
            layer = layer, hasCopiedEffect = hasCopiedEffect, hasCopiedAllEffects = hasCopiedAllEffects,
            onClose = onCloseTool, onOpenLibrary = onOpenEffectsLibrary, onSelectEffect = onSelectEffect,
            onToggleEffectEnabled = onToggleEffectEnabled, onMoveEffect = onMoveEffect,
            onEndGesture = onEndGesture,
            onCopyEffect = onCopyEffect, onPasteEffect = onPasteEffect, onRemoveEffect = onRemoveEffect,
            onCopyAllEffects = onCopyAllEffects, onPasteAllEffects = onPasteAllEffects
        )
        EditorToolPanel.EFFECT_PARAMS -> {
            val eff = layer.effects.firstOrNull { it.id == selectedEffectInstanceId }
            if (eff != null) {
                EffectParamsPanel(
                    layer = layer, effect = eff, playheadMs = playheadMs,
                    onBackToStack = onBackToEffectsStack,
                    onUpdateParam = { pId, v, live -> onUpdateEffectParam(eff.id, pId, v, live) },
                    onEndGesture = onEndGesture,
                    onToggleKeyframe = onToggleKeyframe,
                    onOpenCurve = onOpenCurve
                )
            } else {
                EffectsStackPanel(
                    layer = layer, hasCopiedEffect = hasCopiedEffect, hasCopiedAllEffects = hasCopiedAllEffects,
                    onClose = onCloseTool, onOpenLibrary = onOpenEffectsLibrary, onSelectEffect = onSelectEffect,
                    onToggleEffectEnabled = onToggleEffectEnabled, onMoveEffect = onMoveEffect,
                    onEndGesture = onEndGesture,
                    onCopyEffect = onCopyEffect, onPasteEffect = onPasteEffect, onRemoveEffect = onRemoveEffect,
                    onCopyAllEffects = onCopyAllEffects, onPasteAllEffects = onPasteAllEffects
                )
            }
        }
        EditorToolPanel.KEYFRAME_GRAPH -> CurveGraphEditorPanel(
            layer = layer, propertyKey = activeKeyframeProperty, playheadMs = playheadMs,
            onClose = onCloseTool, onUpdateEasing = onUpdateEasing,
            onCopyKf = { onCopyKf(activeKeyframeProperty) },
            onPasteKf = { onPasteKf(activeKeyframeProperty) },
            onMirrorKf = { onMirrorKf(activeKeyframeProperty) }
        )
        EditorToolPanel.AUDIO_EDIT -> AudioEditPanel(
            layer = layer, onClose = onCloseTool,
            onMutateLive = onMutateLive, onMutateCommitted = onMutateCommitted, onEndGesture = onEndGesture
        )
        EditorToolPanel.SPEED -> SpeedTimingPanel(
            layer = layer,
            projectDurationMs = projectDurationMs,
            fps = fps,
            onClose = onCloseTool,
            onSetSpeed = onSetSpeed,
            onSetDurationEnd = onSetDurationEnd,
            onToggleMute = onToggleMute,
            onEndGesture = onEndGesture
        )
        EditorToolPanel.PRESETS -> LayerPresetsPanel(
            layer = layer,
            playheadMs = playheadMs,
            onClose = onCloseTool,
            onApplyPreset = onMutateCommitted
        )
        EditorToolPanel.NONE -> Unit
    }
}

@Composable
private fun CanvasInteractionOverlay(
    project: ProjectDocument,
    selectedLayer: LayerNode?,
    playheadMs: Long,
    activeTool: EditorToolPanel,
    isLockedByAi: Boolean,
    eyedropperActive: Boolean,
    showSafeFrameGuides: Boolean,
    previewBitmap: Bitmap?,
    onEyedropperPick: (Long) -> Unit,
    onSelectLayer: (String?) -> Unit,
    onDoubleTapText: (LayerNode) -> Unit,
    onTransformSelectedLive: (Float, Float, Float, Float) -> Unit,
    onDragGradientAngleLive: (Float) -> Unit,
    onEndGesture: () -> Unit
) {
    val colors = LocalAiMotionColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(project.id, selectedLayer?.id, isLockedByAi, eyedropperActive) {
                detectTapGestures(
                    onTap = { tap ->
                        if (eyedropperActive && previewBitmap != null) {
                            val px = ((tap.x / size.width.toFloat()) * previewBitmap.width).roundToInt().coerceIn(0, previewBitmap.width - 1)
                            val py = ((tap.y / size.height.toFloat()) * previewBitmap.height).roundToInt().coerceIn(0, previewBitmap.height - 1)
                            val c = previewBitmap.getPixel(px, py).toLong() and 0xFFFFFFFFL
                            onEyedropperPick(c)
                            return@detectTapGestures
                        }
                        val projX = (tap.x / size.width.toFloat()) * project.width
                        val projY = (tap.y / size.height.toFloat()) * project.height
                        val hit = project.layers.lastOrNull { l ->
                            if (!l.visible || l.locked || l.type == LayerType.AUDIO || playheadMs !in l.startTimeMs..l.endTimeMs) return@lastOrNull false
                            val st = KeyframeEvaluator.evaluateLayer(l, playheadMs, project.layers)
                            val hw = max(48f, st.width * abs(st.scaleX) * 0.5f)
                            val hh = max(48f, st.height * abs(st.scaleY) * 0.5f)
                            abs(projX - st.x) <= hw && abs(projY - st.y) <= hh
                        }
                        onSelectLayer(hit?.id)
                    },
                    onDoubleTap = {
                        if (selectedLayer?.type == LayerType.TEXT) {
                            onDoubleTapText(selectedLayer)
                        }
                    }
                )
            }
            .pointerInput(selectedLayer?.id, activeTool, isLockedByAi) {
                if (selectedLayer == null || selectedLayer.locked || isLockedByAi) return@pointerInput
                try {
                    // One finger drags to move; two fingers pinch to resize and twist to rotate.
                    detectTransformGestures { centroid, pan, zoom, rotation ->
                        if (activeTool == EditorToolPanel.COLOR_FILL && selectedLayer.fill.type == FillType.GRADIENT) {
                            val st = KeyframeEvaluator.evaluateLayer(selectedLayer, playheadMs, project.layers)
                            val cx = (st.x / project.width) * size.width
                            val cy = (st.y / project.height) * size.height
                            val deg = (atan2(centroid.y - cy, centroid.x - cx) * 180.0 / PI).toFloat()
                            onDragGradientAngleLive((deg + 360f) % 360f)
                        } else {
                            val dxProj = (pan.x / size.width.toFloat()) * project.width
                            val dyProj = (pan.y / size.height.toFloat()) * project.height
                            onTransformSelectedLive(dxProj, dyProj, zoom, rotation)
                        }
                    }
                } finally {
                    onEndGesture()
                }
            }
    ) {
        // Safe composition center & 3x3 guide lines
        if (showSafeFrameGuides) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                for (i in 1..2) {
                    val x = size.width * (i / 3f)
                    val y = size.height * (i / 3f)
                    drawLine(colors.accent.copy(alpha = 0.28f), Offset(x, 0f), Offset(x, size.height), 1.5f)
                    drawLine(colors.accent.copy(alpha = 0.28f), Offset(0f, y), Offset(size.width, y), 1.5f)
                }
            }
        }

        AnimatedVisibility(
            visible = selectedLayer != null && selectedLayer.type != LayerType.AUDIO,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(120))
        ) {
            selectedLayer?.let { layer ->
                val state = KeyframeEvaluator.evaluateLayer(layer, playheadMs, project.layers)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val sx = size.width / project.width.toFloat()
                    val sy = size.height / project.height.toFloat()
                    val cx = state.x * sx
                    val cy = state.y * sy
                    val hw = (state.width * abs(state.scaleX) * sx) * 0.5f
                    val hh = (state.height * abs(state.scaleY) * sy) * 0.5f

                    // 8 control dots matching screenshot: corners + cardinal midpoints, gold right-mid dot
                    val pts = listOf(
                        Offset(cx - hw, cy - hh),
                        Offset(cx, cy - hh),
                        Offset(cx + hw, cy - hh),
                        Offset(cx + hw, cy),
                        Offset(cx + hw, cy + hh),
                        Offset(cx, cy + hh),
                        Offset(cx - hw, cy + hh),
                        Offset(cx - hw, cy)
                    )
                    pts.forEachIndexed { idx, pt ->
                        drawCircle(
                            color = if (idx == 3) colors.accent else Color.White,
                            radius = if (idx == 3) 4.dp.toPx() else 3.dp.toPx(),
                            center = pt
                        )
                    }

                    // Live Gradient angle indicator line
                    if (activeTool == EditorToolPanel.COLOR_FILL && layer.fill.type == FillType.GRADIENT) {
                        val rad = Math.toRadians(layer.fill.gradientAngleDeg.toDouble())
                        val rLen = max(hw, hh).coerceAtLeast(48f)
                        val pA = Offset(cx - (cos(rad) * rLen).toFloat(), cy - (sin(rad) * rLen).toFloat())
                        val pB = Offset(cx + (cos(rad) * rLen).toFloat(), cy + (sin(rad) * rLen).toFloat())
                        drawLine(colors.accent, pA, pB, strokeWidth = 2.5f)
                        drawCircle(colors.accent, radius = 6.dp.toPx(), center = pA)
                        drawCircle(Color.White, radius = 6.dp.toPx(), center = pB)
                    }
                }
            }
        }
    }
}

@Composable
internal fun StripedClipPattern(stripeColor: Color, phaseOffsetPx: Float = 0f) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val step = 10.dp.toPx()
        val offset = ((phaseOffsetPx % step) + step) % step
        var x = -offset
        while (x < size.width) {
            drawRect(stripeColor, topLeft = Offset(x, 0f), size = Size(step * 0.45f, size.height))
            x += step
        }
    }
}

@Composable
internal fun LayerThumbDot(layer: LayerNode) {
    val colors = LocalAiMotionColors.current
    // Layer identity is drawn from the five fixed layer colours only (dots/bars, never large fills).
    val identityCol = when (layer.type) {
        LayerType.AUDIO -> StudioPalette.LayerGreen
        LayerType.CAMERA -> StudioPalette.LayerBlue
        LayerType.NULL -> StudioPalette.LayerGray
        else -> com.example.ui.theme.layerIdentityColor(layer.id.hashCode())
    }
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(colors.rail),
        contentAlignment = Alignment.Center
    ) {
        when (layer.type) {
            LayerType.SHAPE -> Canvas(modifier = Modifier.size(16.dp)) {
                drawCircle(color = identityCol)
            }
            LayerType.TEXT -> Icon(com.example.ui.icons.TextIcons.Edit, contentDescription = null, tint = identityCol, modifier = Modifier.size(14.dp))
            LayerType.IMAGE, LayerType.VIDEO -> Icon(com.example.ui.icons.HomeIcons.ImageConvert, contentDescription = null, tint = identityCol, modifier = Modifier.size(14.dp))
            LayerType.AUDIO -> Icon(com.example.ui.icons.AudioIcons.Note, contentDescription = null, tint = identityCol, modifier = Modifier.size(14.dp))
            LayerType.CAMERA -> Icon(com.example.ui.icons.CameraIcons.Camera, contentDescription = null, tint = identityCol, modifier = Modifier.size(14.dp))
            else -> Icon(com.example.ui.icons.ChromeIcons.ShapeTab, contentDescription = null, tint = identityCol, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
internal fun QuickToolPill(label: String, icon: ImageVector, onClick: () -> Unit) {
    val colors = LocalAiMotionColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.panel,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("quick_tool_${label.lowercase().replace(" ", "_")}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(15.dp))
            Text(label, color = colors.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddLayerSheet(
    savedElements: List<LayerNode>,
    onDismiss: () -> Unit,
    onAddShape: (ShapeType) -> Unit,
    onPickMedia: () -> Unit,
    onPickAudio: () -> Unit,
    onAddSpecial: (LayerType) -> Unit,
    onAddSavedElement: (LayerNode) -> Unit,
    onOpenDrawing: () -> Unit,
    onOpenNewText: () -> Unit
) {
    val colors = LocalAiMotionColors.current
    var activeTab by remember { mutableIntStateOf(0) } // 0=Shape, 1=Media, 2=Audio, 3=Object/Element, 4=Template
    var shapePage by remember { mutableIntStateOf(0) }
    val allShapes = ShapeType.entries
    val pageShapes = if (shapePage == 0) allShapes.take(21) else allShapes.drop(21)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(380.dp)
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Category Tab Row
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val tabs = listOf("Shape", "Media", "Audio", "Object", "Template")
                    items(tabs.size) { idx ->
                        val sel = activeTab == idx
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (sel) colors.cardElevated else colors.rail,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, if (sel) colors.accent else colors.borderSubtle, RoundedCornerShape(14.dp))
                                .clickable { activeTab = idx }
                                .testTag("add_tab_${tabs[idx].lowercase()}")
                        ) {
                            Text(
                                text = tabs[idx],
                                color = if (sel) colors.accent else colors.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                when (activeTab) {
                    0 -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(pageShapes, key = { it.name }) { sh ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.rail)
                                        .clickable { onAddShape(sh) }
                                        .padding(vertical = 8.dp, horizontal = 4.dp)
                                        .testTag("add_shape_${sh.name.lowercase()}")
                                ) {
                                    Canvas(modifier = Modifier.size(28.dp)) {
                                        val androidPath = ShapePathBuilder.buildPath(sh, size.width, size.height, 6f)
                                        val composePath = Path()
                                        val pm = android.graphics.PathMeasure(androidPath, false)
                                        val coords = floatArrayOf(0f, 0f)
                                        var d = 0f
                                        val len = pm.length
                                        val step = max(2f, len / 28f)
                                        while (d <= len) {
                                            pm.getPosTan(d, coords, null)
                                            val px = coords[0] + size.width * 0.5f
                                            val py = coords[1] + size.height * 0.5f
                                            if (d == 0f) composePath.moveTo(px, py) else composePath.lineTo(px, py)
                                            d += step
                                        }
                                        composePath.close()
                                        drawPath(composePath, color = colors.textPrimary)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(sh.label, color = colors.textSecondary, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(0, 1).forEach { p ->
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 6.dp)
                                        .size(if (shapePage == p) 10.dp else 8.dp)
                                        .clip(CircleShape)
                                        .background(if (shapePage == p) colors.accent else colors.textMuted)
                                        .clickable { shapePage = p }
                                )
                            }
                        }
                    }
                    1 -> {
                        Button(
                            onClick = onPickMedia,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Icon(Icons.Outlined.Image, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Pick Photo or Video", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    2 -> {
                        Button(
                            onClick = onPickAudio,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Icon(Icons.Outlined.AudioFile, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Import Audio Track", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    3 -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                LayerType.NULL to "Null Object (Parent Controller)",
                                LayerType.GROUP to "Group Container",
                                LayerType.CAMERA to "2D/3D Camera Layer"
                            ).forEach { (lt, lbl) ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.rail,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                        .clickable { onAddSpecial(lt) }
                                ) {
                                    Text(lbl, color = colors.textPrimary, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
                                }
                            }
                            if (savedElements.isNotEmpty()) {
                                Text("My Elements", color = colors.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                savedElements.forEach { el ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = colors.cardElevated,
                                        modifier = Modifier.fillMaxWidth().clickable { onAddSavedElement(el) }
                                    ) {
                                        Text(el.name, color = colors.textPrimary, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                Triple("Title Card", ShapeType.ROUNDED_RECT, "Bold centered banner"),
                                Triple("Neon Pulse Badge", ShapeType.STAR, "Glowing accent shape"),
                                Triple("Lower Third", ShapeType.PILL, "Clean caption bar")
                            ).forEach { (title, sh, desc) ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.rail,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                        .clickable { onAddShape(sh) }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(title, color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text(desc, color = colors.textSecondary, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Right Vertical Rail matching screenshot (Freehand, Vector, Text, X)
            Column(
                modifier = Modifier
                    .width(68.dp)
                    .fillMaxHeight()
                    .background(colors.rail)
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    RailSheetToolItem(Icons.Outlined.Brush, "Draw", onOpenDrawing)
                    RailSheetToolItem(Icons.Outlined.Gesture, "Vector", onOpenDrawing)
                    RailSheetToolItem(Icons.Outlined.TextFields, "Text", onOpenNewText)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close sheet", tint = colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun RailSheetToolItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    val colors = LocalAiMotionColors.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("add_rail_${label.lowercase()}")
    ) {
        Icon(icon, contentDescription = label, tint = colors.accent, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.height(2.dp))
        Text(label, color = colors.textSecondary, fontSize = 10.sp)
    }
}

@Composable
private fun LayerOverflowMenuDialog(
    layer: LayerNode,
    anchorBounds: IntRect?,
    hasCopiedStyle: Boolean,
    hasCopiedLayer: Boolean,
    hasCopiedAllEffects: Boolean,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onCopyLayer: () -> Unit,
    onPasteLayer: () -> Unit,
    onDelete: () -> Unit,
    onFillArea: () -> Unit,
    onFitArea: () -> Unit,
    onFlipHorizontal: () -> Unit,
    onCopyStyle: () -> Unit,
    onPasteStyle: () -> Unit,
    onCopyEffects: () -> Unit,
    onPasteEffects: () -> Unit,
    onToggleMask: () -> Unit,
    onSaveElement: () -> Unit,
    onToggleGroup: () -> Unit,
    onToggleLock: () -> Unit,
    onToggleVisible: () -> Unit
) {
    IosAnchoredPopupMenu(
        title = layer.name,
        explicitAnchorBounds = anchorBounds,
        preferAbove = false,
        menuWidth = 216.dp,
        maxHeight = 350.dp,
        sections = listOf(
            IosMenuSection(
                title = "Transform",
                columns = 1,
                items = listOf(
                    IosMenuItem("Fill Area", Icons.Outlined.AspectRatio, onClick = onFillArea),
                    IosMenuItem("Fit Area", Icons.Outlined.CropFree, onClick = onFitArea),
                    IosMenuItem("Flip Horizontal", Icons.Outlined.Flip, onClick = onFlipHorizontal)
                )
            ),
            IosMenuSection(
                title = "Clipboard",
                columns = 1,
                items = listOf(
                    IosMenuItem("Duplicate", Icons.Outlined.FileCopy, onClick = onDuplicate),
                    IosMenuItem("Copy Layer", Icons.Outlined.ContentCopy, onClick = onCopyLayer),
                    IosMenuItem("Paste Layer", Icons.Outlined.ContentPaste, enabled = hasCopiedLayer, onClick = onPasteLayer)
                )
            ),
            IosMenuSection(
                title = "Style & Effects",
                columns = 1,
                items = listOf(
                    IosMenuItem("Copy Style", Icons.Outlined.Palette, onClick = onCopyStyle),
                    IosMenuItem("Paste Style", Icons.Outlined.FormatPaint, enabled = hasCopiedStyle, onClick = onPasteStyle),
                    IosMenuItem("Copy Effects", Icons.Outlined.AutoFixHigh, enabled = layer.effects.isNotEmpty(), onClick = onCopyEffects),
                    IosMenuItem("Paste Effects", Icons.Outlined.AutoAwesome, enabled = hasCopiedAllEffects, onClick = onPasteEffects)
                )
            ),
            IosMenuSection(
                title = "Layer Controls",
                columns = 1,
                items = listOf(
                    IosMenuItem(if (layer.isClippingMask) "Unmask" else "Mask", Icons.Outlined.Layers, selected = layer.isClippingMask, onClick = onToggleMask),
                    IosMenuItem("Save Element", Icons.Outlined.BookmarkAdd, onClick = onSaveElement),
                    IosMenuItem(if (layer.parentId != null) "Ungroup" else "Group", Icons.Outlined.FolderCopy, selected = layer.parentId != null, onClick = onToggleGroup),
                    IosMenuItem(if (layer.locked) "Unlock" else "Lock", if (layer.locked) Icons.Outlined.LockOpen else Icons.Outlined.Lock, selected = layer.locked, onClick = onToggleLock),
                    IosMenuItem(if (layer.visible) "Hide" else "Show", if (layer.visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, onClick = onToggleVisible),
                    IosMenuItem("Rename", Icons.Outlined.Edit, onClick = onRename)
                )
            ),
            IosMenuSection(
                columns = 1,
                items = listOf(
                    IosMenuItem("Delete Layer", Icons.Outlined.DeleteOutline, isDestructive = true, onClick = onDelete)
                )
            )
        ),
        onDismiss = onDismiss,
        testTag = "layer_overflow_dialog"
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LayersManagerSheet(
    layers: List<LayerNode>,
    selectedLayerId: String?,
    onSelectLayer: (String?) -> Unit,
    onMoveLayer: (String, Int) -> Unit,
    onToggleVisible: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalAiMotionColors.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.panel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Layers (${layers.size})", color = colors.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            LazyColumn(
                modifier = Modifier.height(280.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(layers.reversed(), key = { it.id }) { l ->
                    val sel = l.id == selectedLayerId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) colors.cardElevated else colors.rail)
                            .border(1.dp, if (sel) colors.accent else colors.borderSubtle, RoundedCornerShape(10.dp))
                            .clickable { onSelectLayer(l.id) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LayerThumbDot(l)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(l.name, color = colors.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { onMoveLayer(l.id, 1) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Outlined.ArrowUpward, contentDescription = "Bring forward", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { onMoveLayer(l.id, -1) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Outlined.ArrowDownward, contentDescription = "Send backward", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { onToggleLock(l.id) }, modifier = Modifier.size(30.dp)) {
                            Icon(if (l.locked) Icons.Outlined.Lock else Icons.Outlined.LockOpen, contentDescription = "Lock", tint = if (l.locked) colors.activeOrange else colors.textSecondary, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { onToggleVisible(l.id) }, modifier = Modifier.size(30.dp)) {
                            Icon(if (l.visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, contentDescription = "Visible", tint = if (l.visible) colors.accent else colors.textMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectSettingsDialog(
    project: ProjectDocument,
    onDismiss: () -> Unit,
    onSave: (name: String, width: Int, height: Int, fps: Int, durationMs: Long, bgArgb: Long) -> Unit
) {
    val colors = LocalAiMotionColors.current
    var name by remember { mutableStateOf(project.name) }
    var w by remember { mutableStateOf(project.width.toString()) }
    var h by remember { mutableStateOf(project.height.toString()) }
    var fps by remember { mutableStateOf(project.fps.toString()) }
    var durSec by remember { mutableStateOf((project.durationMs / 1000f).toString()) }
    var bg by remember { mutableStateOf(project.backgroundColorArgb) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        title = { Text("Project Settings", color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = w, onValueChange = { w = it.filter(Char::isDigit) }, label = { Text("Width") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = h, onValueChange = { h = it.filter(Char::isDigit) }, label = { Text("Height") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = fps, onValueChange = { fps = it.filter(Char::isDigit) }, label = { Text("FPS") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = durSec, onValueChange = { durSec = it }, label = { Text("Seconds") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Black" to 0xFF000000L, "Dark" to 0xFF141720L, "White" to 0xFFFFFFFFL).forEach { (lbl, argb) ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (bg == argb) colors.cardElevated else colors.rail,
                            modifier = Modifier
                                .border(1.dp, if (bg == argb) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                                .clickable { bg = argb }
                        ) {
                            Text(lbl, color = colors.textPrimary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    name,
                    w.toIntOrNull() ?: project.width,
                    h.toIntOrNull() ?: project.height,
                    fps.toIntOrNull() ?: project.fps,
                    ((durSec.toFloatOrNull() ?: 5f) * 1000f).toLong(),
                    bg
                )
            }) { Text("Apply", color = colors.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = colors.textSecondary) }
        }
    )
}

@Composable
private fun TextEditorDialog(
    initialText: String,
    initialSize: Float = 64f,
    initialBold: Boolean = true,
    initialAlign: Int = 0,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (String, Float, Boolean, Int) -> Unit
) {
    val colors = LocalAiMotionColors.current
    var txt by remember { mutableStateOf(initialText) }
    var sz by remember { mutableFloatStateOf(initialSize) }
    var bold by remember { mutableStateOf(initialBold) }
    var align by remember { mutableIntStateOf(initialAlign) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        title = { Text(title, color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = txt, onValueChange = { txt = it }, label = { Text("Text content") })
                Text("Size: ${sz.roundToInt()}sp", style = TabularNumberStyle, color = colors.accent, fontSize = 12.sp)
                androidx.compose.material3.Slider(
                    value = sz,
                    onValueChange = { sz = it },
                    valueRange = 18f..180f,
                    colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (bold) colors.cardElevated else colors.rail,
                        modifier = Modifier.clickable { bold = !bold }.border(1.dp, if (bold) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                    ) { Text("Bold", color = colors.textPrimary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) }
                    listOf(-1 to "Left", 0 to "Center", 1 to "Right").forEach { (a, lbl) ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (align == a) colors.cardElevated else colors.rail,
                            modifier = Modifier.clickable { align = a }.border(1.dp, if (align == a) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                        ) { Text(lbl, color = colors.textPrimary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(txt, sz, bold, align) }) { Text("Save", color = colors.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = colors.textSecondary) }
        }
    )
}

@Composable
private fun VectorDrawingOverlay(
    projectWidth: Int,
    projectHeight: Int,
    onCancel: () -> Unit,
    onSaveDrawing: (List<VectorStrokePath>) -> Unit
) {
    val colors = LocalAiMotionColors.current
    var strokes by remember { mutableStateOf<List<VectorStrokePath>>(emptyList()) }
    var activePoints by remember { mutableStateOf<List<VectorPoint>>(emptyList()) }
    var activeColor by remember { mutableStateOf(0xFFE9CC68L) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvasBg.copy(alpha = 0.94f))
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.topBar)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = onCancel) { Text("Cancel", color = colors.textSecondary) }
                Text("Freehand & Vector Draw", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { onSaveDrawing(strokes) }) { Text("Save Layer", color = colors.accent) }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black)
                    .border(1.dp, colors.accent, RoundedCornerShape(16.dp))
                    .pointerInput(activeColor) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val px = (start.x / size.width.toFloat()) * projectWidth
                                val py = (start.y / size.height.toFloat()) * projectHeight
                                activePoints = listOf(VectorPoint(px, py))
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val px = (change.position.x / size.width.toFloat()) * projectWidth
                                val py = (change.position.y / size.height.toFloat()) * projectHeight
                                activePoints = activePoints + VectorPoint(px, py)
                            },
                            onDragEnd = {
                                if (activePoints.size >= 2) {
                                    strokes = strokes + VectorStrokePath(activePoints, activeColor, 12f)
                                }
                                activePoints = emptyList()
                            }
                        )
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    fun drawPts(pts: List<VectorPoint>, col: Long, w: Float) {
                        if (pts.size < 2) return
                        val p = Path()
                        pts.forEachIndexed { idx, pt ->
                            val x = (pt.x / projectWidth) * size.width
                            val y = (pt.y / projectHeight) * size.height
                            if (idx == 0) p.moveTo(x, y) else p.lineTo(x, y)
                        }
                        drawPath(p, Color(col.toInt()), style = Stroke(width = w, cap = StrokeCap.Round))
                    }
                    strokes.forEach { drawPts(it.points, it.colorArgb, it.width) }
                    drawPts(activePoints, activeColor, 12f)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(0xFFE9CC68L, 0xFF45B0C0L, 0xFFC56F8DL, 0xFFFFFFFFL, 0xFFF58B3BL).forEach { col ->
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 8.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(col.toInt()))
                            .border(2.5.dp, if (activeColor == col) Color.White else colors.borderSubtle, CircleShape)
                            .clickable { activeColor = col }
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorToolDock(
    colors: AiMotionColors,
    onAdd: () -> Unit,
    onEffects: () -> Unit,
    onShapes: () -> Unit,
    onText: () -> Unit,
    onAudio: () -> Unit,
    onMedia: () -> Unit,
    onAi: () -> Unit,
    onMore: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.topBar)
            .testTag("editor_tool_dock")
    ) {
        StudioDivider(color = colors.dividerSubtle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EditorDockItem(icon = HomeIcons.Plus, label = "Add", tint = colors.accent, onClick = onAdd, modifier = Modifier.weight(1f).testTag("editor_dock_add"))
            EditorDockItem(icon = PanelIcons.Effects, label = "Effects", tint = colors.accent, onClick = onEffects, modifier = Modifier.weight(1f).testTag("editor_dock_effects"))
            EditorDockItem(icon = ChromeIcons.ShapeTab, label = "Shapes", tint = colors.accent, onClick = onShapes, modifier = Modifier.weight(1f).testTag("editor_dock_shapes"))
            EditorDockItem(icon = ChromeIcons.TextTool, label = "Text", tint = colors.accent, onClick = onText, modifier = Modifier.weight(1f).testTag("editor_dock_text"))
            EditorDockItem(icon = AudioIcons.Note, label = "Audio", tint = colors.accent, onClick = onAudio, modifier = Modifier.weight(1f).testTag("editor_dock_audio"))
            EditorDockItem(icon = ChromeIcons.MediaTab, label = "Media", tint = colors.accent, onClick = onMedia, modifier = Modifier.weight(1f).testTag("editor_dock_media"))
            EditorDockItem(icon = AppNavIcons.AiStudio, label = "AI", tint = colors.accent, onClick = onAi, modifier = Modifier.weight(1f).testTag("editor_dock_ai"))
            EditorDockItem(icon = HomeIcons.More, label = "More", tint = colors.textSecondary, onClick = onMore, modifier = Modifier.weight(1f).testTag("editor_dock_more"))
        }
    }
}

@Composable
private fun EditorDockItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .studioClickable(onClick = onClick)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = AppText.Metadata,
            color = tint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
    }
}

@Composable
private fun EditorMoreRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val colors = LocalAiMotionColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .studioClickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(colors.panel),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(text = title, style = AppText.BodyMedium, color = colors.textPrimary)
            Text(text = subtitle, style = AppText.Secondary, color = colors.textSecondary)
        }
    }
}

internal fun formatTimecode(timeMs: Long, fps: Int): String {
    val safeFps = fps.coerceIn(1, 60)
    val totalSec = timeMs / 1000L
    val mm = (totalSec / 60L).toInt()
    val ss = (totalSec % 60L).toInt()
    val ff = (((timeMs % 1000L) * safeFps) / 1000L).toInt()
    return "%02d:%02d:%02d".format(mm, ss, ff)
}
