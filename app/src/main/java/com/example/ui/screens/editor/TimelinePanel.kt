package com.example.ui.screens.editor

import com.example.ui.theme.StudioPalette
import com.example.ui.theme.AppText
import com.example.ui.icons.TimelineIcons
import com.example.ui.icons.ChromeIcons
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BorderOuter
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WbShade
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.effects.TimelineOperations
import com.example.model.Keyframe
import com.example.model.LayerNode
import com.example.model.LayerType
import com.example.model.ProjectDocument
import com.example.ui.components.captureAnchorBounds
import com.example.ui.theme.LocalAiMotionColors
import com.example.ui.theme.TabularNumberStyle
import com.example.viewmodel.EditorToolPanel
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val LEFT_GUTTER_DP = 76.dp
private val RIGHT_GUTTER_DP = 38.dp

private val ChamferedTimePillShape = GenericShape { size, _ ->
    val c = size.height * 0.24f
    moveTo(c, 0f)
    lineTo(size.width - 6f, 0f)
    lineTo(size.width, 6f)
    lineTo(size.width, size.height - 6f)
    lineTo(size.width - 6f, size.height)
    lineTo(6f, size.height)
    lineTo(0f, size.height - 6f)
    lineTo(0f, c)
    close()
}

@Composable
fun AlightTimelineWorkspace(
    project: ProjectDocument,
    playheadMs: Long,
    selectedLayerId: String?,
    selectedLayerIds: Set<String>,
    isSelectionMode: Boolean,
    selectedKeyframeRef: Pair<String, String>?,
    activeTool: EditorToolPanel,
    activeKeyframeProperty: String,
    isLockedByAi: Boolean,
    draggingLayerId: String?,
    onDraggingLayerChange: (String?) -> Unit,
    onScrubPlayhead: (Long, Boolean) -> Unit,
    onEndFastGesture: () -> Unit,
    onToggleBookmarkAtTime: (Long) -> Unit,
    onSelectLayer: (String?) -> Unit,
    onEnterOrToggleSelection: (String) -> Unit,
    onClearSelection: () -> Unit,
    onToggleVisible: (String) -> Unit,
    onMoveLayerClipInTime: (String, Long, Boolean) -> Unit,
    onTrimLayerEdgeStart: (String, Long, Boolean) -> Unit,
    onTrimLayerEdgeEnd: (String, Long, Boolean) -> Unit,
    onMoveStackLive: (String, Int) -> Unit,
    onOpenMenu: (LayerNode, IntRect?) -> Unit,
    onSelectKeyframe: (String?, String?) -> Unit,
    onMoveKeyframe: (String, String, Long, Boolean, Boolean) -> Unit,
    onDeleteKeyframe: (String, String) -> Unit,
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onTrimSelectedStart: () -> Unit,
    onSplitSelected: () -> Unit,
    onTrimSelectedEnd: () -> Unit,
    onShiftSelectedStartToPlayhead: () -> Unit,
    onExtendSelectedEndToPlayhead: () -> Unit,
    onAlignSelectedLeft: () -> Unit,
    onCascadeSelected: () -> Unit,
    onAlignSelectedRight: () -> Unit,
    onToggleMuteSelected: () -> Unit,
    onOpenTool: (EditorToolPanel) -> Unit,
    onEditTextLayer: (LayerNode) -> Unit,
    onOpenAddLayer: () -> Unit,
    toolPanelContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiMotionColors.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val totalDurMs = project.durationMs.coerceAtLeast(1000L)
    val defaultPxPerSec = with(density) { 96.dp.toPx() }
    val minPxPerSec = with(density) { 26.dp.toPx() }
    val maxPxPerSec = with(density) { 260.dp.toPx() }
    var pxPerSec by remember { mutableFloatStateOf(defaultPxPerSec) }
    val pxPerMs = (pxPerSec / 1000f).coerceAtLeast(0.01f)

    // Independent timeline viewport center (decoupled from playheadMs so panning never corrupts playback position)
    var viewCenterMs by remember(project.id) { mutableLongStateOf(playheadMs.coerceIn(0L, totalDurMs)) }
    var contextualPanelHeightPx by remember { mutableFloatStateOf(0f) }
    val gestureController = remember(project.id) { TimelineGestureController() }

    // Keep viewCenterMs synchronized when playhead changes externally (playback, keyframe jumps, undo/redo)
    // unless the user is actively panning the timeline viewport independently.
    LaunchedEffect(playheadMs) {
        if (gestureController.activeOwner != TimelineGestureOwner.PANNING_TIMELINE &&
            gestureController.activeOwner != TimelineGestureOwner.REPOSITIONING_LAYER &&
            gestureController.activeOwner != TimelineGestureOwner.TRIMMING_START &&
            gestureController.activeOwner != TimelineGestureOwner.TRIMMING_END
        ) {
            viewCenterMs = playheadMs.coerceIn(0L, totalDurMs)
        }
    }

    val currentPlayheadMs by rememberUpdatedState(playheadMs)
    val currentViewCenterMs by rememberUpdatedState(viewCenterMs)
    val currentTotalDurMs by rememberUpdatedState(totalDurMs)
    val currentPxPerMs by rememberUpdatedState(pxPerMs)

    val selectedLayer = project.layers.firstOrNull { it.id == selectedLayerId }
    val selectedKeyframe = remember(project.layers, selectedKeyframeRef) {
        val (lId, kfId) = selectedKeyframeRef ?: return@remember null
        val layer = project.layers.firstOrNull { it.id == lId } ?: return@remember null
        val kf = layer.keyframes.firstOrNull { it.id == kfId } ?: return@remember null
        Triple(layer, kf, layer.keyframes.count { abs(it.timeMs - kf.timeMs) <= 10L })
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.canvasBg)
    ) {
        val totalWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val leftGutterPx = with(density) { LEFT_GUTTER_DP.toPx() }
        val rightGutterPx = with(density) { RIGHT_GUTTER_DP.toPx() }
        val trackWidthPx = (totalWidthPx - leftGutterPx - rightGutterPx).coerceAtLeast(1f)
        val trackCenterX = trackWidthPx * 0.5f

        // Unified viewport X coordinate for ruler, playhead line, timecode pill, clips, and keyframes.
        // Every element maps project time using the exact same [leftGutterPx, totalWidthPx - rightGutterPx] span.
        val playheadLocalX = TimelineCoordinateMath.projectTimeToX(playheadMs, viewCenterMs, trackCenterX, pxPerMs)
        val playheadScreenX = leftGutterPx + playheadLocalX
        val isPlayheadOffscreen = playheadLocalX < 0f || playheadLocalX > trackWidthPx

        Box(
            modifier = Modifier
                .fillMaxWidth()
                // Two-finger horizontal pinch-to-zoom anywhere in the timeline
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount >= 2) {
                                val zoom = event.calculateZoom()
                                if (abs(zoom - 1f) > 0.01f) {
                                    gestureController.tryClaim(TimelineGestureOwner.PINCH_ZOOMING)
                                    pxPerSec = (pxPerSec * zoom).coerceIn(minPxPerSec, maxPxPerSec)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                        gestureController.release(TimelineGestureOwner.PINCH_ZOOMING)
                    }
                }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // ==================== TOP RULER (ALIGNED TO EXACT TRACK VIEWPORT) ====================
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("timeline_ruler")
                ) {
                    // Ruler canvas spans strictly [LEFT_GUTTER_DP .. totalWidth - RIGHT_GUTTER_DP]
                    // so every tick matches layer clip coordinates pixel-for-pixel.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = LEFT_GUTTER_DP, end = RIGHT_GUTTER_DP)
                            .clipToBounds()
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onTap = { pos ->
                                        val tappedMs = TimelineCoordinateMath.xToProjectTime(
                                            x = pos.x,
                                            viewCenterMs = currentViewCenterMs,
                                            centerX = size.width * 0.5f,
                                            pxPerMs = currentPxPerMs,
                                            maxDurationMs = currentTotalDurMs
                                        )
                                        onScrubPlayhead(tappedMs, false)
                                        viewCenterMs = tappedMs
                                    },
                                    onDoubleTap = { pos ->
                                        val tappedMs = TimelineCoordinateMath.xToProjectTime(
                                            x = pos.x,
                                            viewCenterMs = currentViewCenterMs,
                                            centerX = size.width * 0.5f,
                                            pxPerMs = currentPxPerMs,
                                            maxDurationMs = currentTotalDurMs
                                        )
                                        onToggleBookmarkAtTime(tappedMs)
                                    }
                                )
                            }
                            .pointerInput(Unit) {
                                var startCenterMs = 0L
                                var totalDragX = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        if (!gestureController.tryClaim(TimelineGestureOwner.SCRUBBING_PLAYHEAD)) return@detectHorizontalDragGestures
                                        startCenterMs = currentPlayheadMs
                                        viewCenterMs = currentPlayheadMs
                                        totalDragX = 0f
                                        onScrubPlayhead(currentPlayheadMs, true)
                                    },
                                    onHorizontalDrag = { change, dragAmount ->
                                        if (!gestureController.isOwnedBy(TimelineGestureOwner.SCRUBBING_PLAYHEAD)) return@detectHorizontalDragGestures
                                        change.consume()
                                        totalDragX += dragAmount
                                        val nextPlayhead = TimelineCoordinateMath.panViewCenter(
                                            startViewCenterMs = startCenterMs,
                                            totalDragPx = totalDragX,
                                            pxPerMs = currentPxPerMs,
                                            maxDurationMs = currentTotalDurMs
                                        )
                                        viewCenterMs = nextPlayhead
                                        onScrubPlayhead(nextPlayhead, true)
                                    },
                                    onDragEnd = {
                                        gestureController.release(TimelineGestureOwner.SCRUBBING_PLAYHEAD)
                                        onEndFastGesture()
                                    },
                                    onDragCancel = {
                                        gestureController.release(TimelineGestureOwner.SCRUBBING_PLAYHEAD)
                                        onEndFastGesture()
                                    }
                                )
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawAlightRuler(
                                viewCenterMs = viewCenterMs,
                                totalDurationMs = totalDurMs,
                                centerX = size.width * 0.5f,
                                pxPerMs = pxPerMs,
                                rulerGreen = colors.rulerGreen,
                                accentColor = colors.accent,
                                labelColor = colors.textSecondary,
                                tickColor = colors.textPrimary,
                                markers = project.markers.map { it.timeMs },
                                textMeasurer = textMeasurer
                            )
                        }
                    }

                    // Total duration badge pinned cleanly in the left gutter above the eye icon
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = colors.panel.copy(alpha = 0.88f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 6.dp, top = 8.dp)
                            .border(0.75.dp, colors.borderSubtle.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                            .testTag("timeline_total_duration")
                    ) {
                        Text(
                            text = formatTimecode(totalDurMs, project.fps),
                            style = TabularNumberStyle,
                            color = colors.textSecondary,
                            fontSize = 9.5.sp,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    // Jump back to playhead badge if viewport was panned away from playheadMs
                    if (isPlayheadOffscreen) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colors.accent,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(end = 6.dp, top = 6.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { viewCenterMs = playheadMs }
                                .testTag("timeline_jump_to_playhead")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MyLocation,
                                    contentDescription = "Jump to playhead",
                                    tint = colors.onAccent,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = formatTimecode(playheadMs, project.fps),
                                    style = TabularNumberStyle,
                                    color = colors.onAccent,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    // Draggable Playhead Timecode Pill aligned strictly to the playhead X coordinate
                    if (!isPlayheadOffscreen) {
                        val pillHalfPx = with(density) { 40.dp.toPx() }
                        val minPillX = leftGutterPx - pillHalfPx * 0.5f
                        val maxPillX = (totalWidthPx - pillHalfPx * 2f - 4f).coerceAtLeast(minPillX)
                        val clampedPillX = (playheadScreenX - pillHalfPx).coerceIn(minPillX, maxPillX)
                        Surface(
                            shape = ChamferedTimePillShape,
                            color = colors.cardElevated,
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .offset { IntOffset(clampedPillX.roundToInt(), -2) }
                                .border(0.8.dp, colors.borderSubtle, ChamferedTimePillShape)
                                .pointerInput(Unit) {
                                    var anchorPlayhead = 0L
                                    var totalDrag = 0f
                                    detectHorizontalDragGestures(
                                        onDragStart = {
                                            if (!gestureController.tryClaim(TimelineGestureOwner.SCRUBBING_PLAYHEAD)) return@detectHorizontalDragGestures
                                            anchorPlayhead = currentPlayheadMs
                                            totalDrag = 0f
                                            onScrubPlayhead(anchorPlayhead, true)
                                        },
                                        onHorizontalDrag = { change, dragAmount ->
                                            if (!gestureController.isOwnedBy(TimelineGestureOwner.SCRUBBING_PLAYHEAD)) return@detectHorizontalDragGestures
                                            change.consume()
                                            totalDrag += dragAmount
                                            val deltaMs = totalDrag.toDouble() / currentPxPerMs.toDouble()
                                            val nextMs = (anchorPlayhead.toDouble() + deltaMs)
                                                .roundToLong()
                                                .coerceIn(0L, currentTotalDurMs)
                                            onScrubPlayhead(nextMs, true)
                                        },
                                        onDragEnd = {
                                            gestureController.release(TimelineGestureOwner.SCRUBBING_PLAYHEAD)
                                            onEndFastGesture()
                                        },
                                        onDragCancel = {
                                            gestureController.release(TimelineGestureOwner.SCRUBBING_PLAYHEAD)
                                            onEndFastGesture()
                                        }
                                    )
                                }
                                .testTag("timeline_timecode")
                        ) {
                            Text(
                                text = formatTimecode(playheadMs, project.fps),
                                style = TabularNumberStyle,
                                color = colors.textPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // ==================== TOOL MODE OR NORMAL TRACK LIST ====================
                if (activeTool != EditorToolPanel.NONE && selectedLayer != null) {
                    ToolModeKeyframeStrip(
                        layer = selectedLayer,
                        playheadMs = playheadMs,
                        totalDurationMs = totalDurMs,
                        pxPerMs = pxPerMs,
                        activeKeyframeProperty = activeKeyframeProperty,
                        selectedKeyframeRef = selectedKeyframeRef,
                        isLockedByAi = isLockedByAi,
                        onToggleVisible = { onToggleVisible(selectedLayer.id) },
                        onPrevKeyframe = onPrevKeyframe,
                        onNextKeyframe = onNextKeyframe,
                        onScrubPlayhead = onScrubPlayhead,
                        onEndFastGesture = onEndFastGesture,
                        onSelectKeyframe = onSelectKeyframe,
                        onMoveKeyframe = onMoveKeyframe,
                        onDeleteKeyframe = onDeleteKeyframe
                    )
                    toolPanelContent()
                } else {
                    val stackOrder = remember(project.layers) { project.layers.reversed() }
                    val showContextualPanel = selectedLayer != null && !(isSelectionMode && selectedLayerIds.isNotEmpty())
                    val trackAreaHeight = if (showContextualPanel) 142.dp else 236.dp

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(trackAreaHeight)
                            .background(colors.canvasBg)
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Layer track list (each track handles its own stationary hit zones cleanly)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            ) {
                                if (stackOrder.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .pointerInput(Unit) {
                                                detectTapGestures(
                                                    onTap = {
                                                        if (selectedLayerId != null || isSelectionMode) {
                                                            onSelectLayer(null)
                                                        }
                                                    }
                                                )
                                            }
                                            .pointerInput(Unit) {
                                                var anchorCenter = 0L
                                                var accumX = 0f
                                                detectHorizontalDragGestures(
                                                    onDragStart = {
                                                        if (!gestureController.tryClaim(TimelineGestureOwner.PANNING_TIMELINE)) return@detectHorizontalDragGestures
                                                        anchorCenter = currentViewCenterMs
                                                        accumX = 0f
                                                    },
                                                    onHorizontalDrag = { change, dragAmount ->
                                                        if (!gestureController.isOwnedBy(TimelineGestureOwner.PANNING_TIMELINE)) return@detectHorizontalDragGestures
                                                        change.consume()
                                                        accumX += dragAmount
                                                        viewCenterMs = TimelineCoordinateMath.panViewCenter(
                                                            startViewCenterMs = anchorCenter,
                                                            totalDragPx = accumX,
                                                            pxPerMs = currentPxPerMs,
                                                            maxDurationMs = currentTotalDurMs
                                                        )
                                                    },
                                                    onDragEnd = { gestureController.release(TimelineGestureOwner.PANNING_TIMELINE) },
                                                    onDragCancel = { gestureController.release(TimelineGestureOwner.PANNING_TIMELINE) }
                                                )
                                            }
                                            .testTag("timeline_empty_seek_area"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Tap + to add a shape, text, media, or ask AI",
                                            color = colors.textSecondary,
                                            fontSize = 13.sp
                                        )
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        userScrollEnabled = gestureController.activeOwner != TimelineGestureOwner.REPOSITIONING_LAYER &&
                                            gestureController.activeOwner != TimelineGestureOwner.REORDERING_LAYER &&
                                            gestureController.activeOwner != TimelineGestureOwner.TRIMMING_START &&
                                            gestureController.activeOwner != TimelineGestureOwner.TRIMMING_END &&
                                            gestureController.activeOwner != TimelineGestureOwner.DRAGGING_KEYFRAME,
                                        contentPadding = PaddingValues(top = 6.dp, bottom = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(stackOrder.size, key = { idx -> stackOrder[idx].id }) { stackIdx ->
                                            val layer = stackOrder[stackIdx]
                                            val isMultiSelected = isSelectionMode && layer.id in selectedLayerIds
                                            AlightTimelineLayerRow(
                                                layer = layer,
                                                viewCenterMs = viewCenterMs,
                                                playheadMs = playheadMs,
                                                totalDurationMs = totalDurMs,
                                                fps = project.fps,
                                                trackWidthPx = trackWidthPx,
                                                pxPerMs = pxPerMs,
                                                stackIndex = stackIdx,
                                                totalLayers = stackOrder.size,
                                                selected = if (isSelectionMode) isMultiSelected else (layer.id == selectedLayerId),
                                                isSelectionMode = isSelectionMode,
                                                isMultiSelected = isMultiSelected,
                                                isDragging = draggingLayerId == layer.id,
                                                selectedKeyframeId = selectedKeyframeRef?.takeIf { it.first == layer.id }?.second,
                                                lockedByAi = isLockedByAi,
                                                gestureController = gestureController,
                                                onPanViewCenter = { nextCenter -> viewCenterMs = nextCenter },
                                                onSelect = {
                                                    if (isSelectionMode) {
                                                        onEnterOrToggleSelection(layer.id)
                                                    } else {
                                                        onSelectLayer(layer.id)
                                                    }
                                                },
                                                onClearSelection = { onSelectLayer(null) },
                                                onToggleSelection = { onEnterOrToggleSelection(layer.id) },
                                                onToggleVisible = { onToggleVisible(layer.id) },
                                                onDragStateChange = { active ->
                                                    onDraggingLayerChange(if (active) layer.id else null)
                                                },
                                                onMoveClipLive = { nextStart -> onMoveLayerClipInTime(layer.id, nextStart, true) },
                                                onTrimStartLive = { nextStart -> onTrimLayerEdgeStart(layer.id, nextStart, true) },
                                                onTrimEndLive = { nextEnd -> onTrimLayerEdgeEnd(layer.id, nextEnd, true) },
                                                onMoveStackLive = { delta -> onMoveStackLive(layer.id, delta) },
                                                onEndDrag = {
                                                    onDraggingLayerChange(null)
                                                    onEndFastGesture()
                                                },
                                                onOpenMenu = { anchor -> onOpenMenu(layer, anchor) },
                                                onSelectKeyframe = { kfId, tMs ->
                                                    onSelectKeyframe(layer.id, kfId)
                                                    onScrubPlayhead(tMs, false)
                                                },
                                                onMoveKeyframeLive = { kfId, nextT ->
                                                    onMoveKeyframe(layer.id, kfId, nextT, true, true)
                                                },
                                                onEndKeyframeDrag = onEndFastGesture
                                            )
                                        }

                                        // Dedicated empty tap-to-unselect & pan zone directly below all layers
                                        item(key = "__timeline_empty_seek_zone__") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(140.dp)
                                                    .pointerInput(Unit) {
                                                        detectTapGestures(
                                                            onTap = {
                                                                onSelectLayer(null)
                                                            }
                                                        )
                                                    }
                                                    .pointerInput(Unit) {
                                                        var anchorCenter = 0L
                                                        var accumX = 0f
                                                        detectHorizontalDragGestures(
                                                            onDragStart = {
                                                                if (!gestureController.tryClaim(TimelineGestureOwner.PANNING_TIMELINE)) return@detectHorizontalDragGestures
                                                                anchorCenter = currentViewCenterMs
                                                                accumX = 0f
                                                            },
                                                            onHorizontalDrag = { change, dragAmount ->
                                                                if (!gestureController.isOwnedBy(TimelineGestureOwner.PANNING_TIMELINE)) return@detectHorizontalDragGestures
                                                                change.consume()
                                                                accumX += dragAmount
                                                                viewCenterMs = TimelineCoordinateMath.panViewCenter(
                                                                    startViewCenterMs = anchorCenter,
                                                                    totalDragPx = accumX,
                                                                    pxPerMs = currentPxPerMs,
                                                                    maxDurationMs = currentTotalDurMs
                                                                )
                                                            },
                                                            onDragEnd = { gestureController.release(TimelineGestureOwner.PANNING_TIMELINE) },
                                                            onDragCancel = { gestureController.release(TimelineGestureOwner.PANNING_TIMELINE) }
                                                        )
                                                    }
                                                    .testTag("timeline_empty_seek_area")
                                            )
                                        }
                                    }
                                }
                            }

                            // Reserve bottom space only when the FAB or multi-selection bar is actually visible inside the timeline
                            if (!showContextualPanel) {
                                Spacer(modifier = Modifier.height(64.dp))
                            }
                        }

                        // ==================== LIVE GESTURE TOOLTIP (REPOSITION / TRIM / REORDER) ====================
                        androidx.compose.animation.AnimatedVisibility(
                            visible = gestureController.activeTooltipText != null,
                            enter = fadeIn(tween(110)),
                            exit = fadeOut(tween(110)),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 6.dp)
                                .zIndex(14f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = colors.cardElevated.copy(alpha = 0.96f),
                                shadowElevation = 6.dp,
                                modifier = Modifier
                                    .border(0.9.dp, colors.accent.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                                    .testTag("timeline_gesture_tooltip")
                            ) {
                                Text(
                                    text = gestureController.activeTooltipText.orEmpty(),
                                    style = TabularNumberStyle,
                                    color = colors.accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // ==================== SELECTED KEYFRAME ACTION PILL ====================
                        androidx.compose.animation.AnimatedVisibility(
                            visible = selectedKeyframe != null && !isSelectionMode && gestureController.activeOwner == TimelineGestureOwner.IDLE,
                            enter = fadeIn(tween(140)),
                            exit = fadeOut(tween(120)),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 72.dp)
                                .zIndex(9f)
                        ) {
                            selectedKeyframe?.let { (kfLayer, kf, countAtTime) ->
                                SelectedKeyframeActionPill(
                                    layerName = kfLayer.name,
                                    propertyKey = kf.propertyKey,
                                    timeMs = kf.timeMs,
                                    fps = project.fps,
                                    groupedCount = countAtTime,
                                    onNudge = { deltaMs ->
                                        val nextT = (kf.timeMs + deltaMs).coerceIn(0L, totalDurMs)
                                        onMoveKeyframe(kfLayer.id, kf.id, nextT, false, true)
                                        onScrubPlayhead(nextT, false)
                                        viewCenterMs = nextT
                                    },
                                    onDelete = { onDeleteKeyframe(kfLayer.id, kf.id) },
                                    onDismiss = { onSelectKeyframe(null, null) }
                                )
                            }
                        }

                        // ==================== MULTI-SELECTION TOOLBAR OR DEFAULT "+" FAB ====================
                        if (isSelectionMode && selectedLayerIds.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .zIndex(8f)
                            ) {
                                val selectedClips = remember(project.layers, selectedLayerIds) {
                                    project.layers.filter { it.id in selectedLayerIds }
                                }
                                val canTrimStart = selectedClips.any {
                                    !it.locked && playheadMs < it.endTimeMs - TimelineOperations.MIN_LAYER_DURATION_MS
                                }
                                val canSplit = selectedClips.any {
                                    !it.locked && playheadMs in (it.startTimeMs + TimelineOperations.MIN_LAYER_DURATION_MS)..(it.endTimeMs - TimelineOperations.MIN_LAYER_DURATION_MS)
                                }
                                val canTrimEnd = selectedClips.any {
                                    !it.locked && playheadMs > it.startTimeMs + TimelineOperations.MIN_LAYER_DURATION_MS
                                }
                                val canCascade = selectedClips.size >= 2

                                ContextualSelectionToolbar(
                                    selectedCount = selectedClips.size,
                                    canTrimStart = canTrimStart,
                                    canSplit = canSplit,
                                    canTrimEnd = canTrimEnd,
                                    canExtendEnd = canTrimEnd,
                                    canCascade = canCascade,
                                    isLockedByAi = isLockedByAi,
                                    onTrimStart = onTrimSelectedStart,
                                    onSplit = onSplitSelected,
                                    onTrimEnd = onTrimSelectedEnd,
                                    onShiftStartToPlayhead = onShiftSelectedStartToPlayhead,
                                    onExtendEndToPlayhead = onExtendSelectedEndToPlayhead,
                                    onAlignLeft = onAlignSelectedLeft,
                                    onCascade = onCascadeSelected,
                                    onAlignRight = onAlignSelectedRight,
                                    onCloseSelection = onClearSelection
                                )
                            }
                        } else if (!showContextualPanel) {
                            // Clean unselected state: show only the floating round "+" FAB
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 14.dp, bottom = 12.dp)
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(colors.panel)
                                    .border(1.8.dp, colors.accent, CircleShape)
                                    .clickable(enabled = !isLockedByAi) { onOpenAddLayer() }
                                    .zIndex(8f)
                                    .testTag("editor_add_layer_fab"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = "Add Layer",
                                    tint = colors.accent,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }

                    // ==================== ALIGHT MOTION CONTEXTUAL LAYER EDITING PANEL ====================
                    // Completely unmounted when no layer is selected (zero reserved space).
                    // Stays mounted when switching directly between layers to avoid close/reopen flicker.
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showContextualPanel,
                        enter = fadeIn(tween(150)) + slideInVertically(tween(190)) { it / 3 },
                        exit = fadeOut(tween(120)) + slideOutVertically(tween(160)) { it / 3 },
                        modifier = Modifier.onSizeChanged { sz ->
                            contextualPanelHeightPx = sz.height.toFloat()
                        }
                    ) {
                        val panelLayer = selectedLayer
                        if (panelLayer != null) {
                            ContextualLayerEditingPanel(
                                layer = panelLayer,
                                playheadMs = playheadMs,
                                fps = project.fps,
                                isLockedByAi = isLockedByAi,
                                onTrimStart = onTrimSelectedStart,
                                onSplit = onSplitSelected,
                                onTrimEnd = onTrimSelectedEnd,
                                onToggleMute = onToggleMuteSelected,
                                onOpenTool = onOpenTool,
                                onEditTextLayer = onEditTextLayer
                            )
                        }
                    }
                }
            }

            // ==================== REAL PROJECT PLAYHEAD VERTICAL WHITE LINE ====================
            // Runs across the ruler and track list only (never slicing through the contextual editing panel).
            if (activeTool == EditorToolPanel.NONE && !isPlayheadOffscreen) {
                val showContextual = selectedLayer != null && !(isSelectionMode && selectedLayerIds.isNotEmpty())
                val playheadBottomOffsetPx = if (showContextual) contextualPanelHeightPx else 0f
                Canvas(
                    modifier = Modifier
                        .matchParentSize()
                        .zIndex(5f)
                ) {
                    val px = leftGutterPx + TimelineCoordinateMath.projectTimeToX(playheadMs, viewCenterMs, trackCenterX, pxPerMs)
                    if (px in leftGutterPx..(size.width - rightGutterPx)) {
                        drawLine(
                            color = Color.White,
                            start = Offset(px, 3.dp.toPx()),
                            end = Offset(px, (size.height - playheadBottomOffsetPx).coerceAtLeast(56.dp.toPx())),
                            strokeWidth = 2.dp.toPx()
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawAlightRuler(
    viewCenterMs: Long,
    totalDurationMs: Long,
    centerX: Float,
    pxPerMs: Float,
    rulerGreen: Color,
    accentColor: Color,
    labelColor: Color,
    tickColor: Color,
    markers: List<Long>,
    textMeasurer: TextMeasurer
) {
    val startX = TimelineCoordinateMath.projectTimeToX(0L, viewCenterMs, centerX, pxPerMs)
    val endX = TimelineCoordinateMath.projectTimeToX(totalDurationMs, viewCenterMs, centerX, pxPerMs)

    // Green accent strip spanning 0..totalDurationMs
    val clampedGreenStart = startX.coerceIn(0f, size.width)
    val clampedGreenEnd = endX.coerceIn(0f, size.width)
    if (clampedGreenEnd > clampedGreenStart) {
        drawLine(
            color = rulerGreen,
            start = Offset(clampedGreenStart, 2.dp.toPx()),
            end = Offset(clampedGreenEnd, 2.dp.toPx()),
            strokeWidth = 3.dp.toPx()
        )
    }

    val pxPerSec = pxPerMs * 1000f
    val majorStepMs = when {
        pxPerSec >= 130f -> 500L
        pxPerSec >= 58f -> 1000L
        pxPerSec >= 28f -> 2000L
        else -> 5000L
    }
    val subDivisions = if (majorStepMs == 500L) 5 else 10
    val subStepMs = majorStepMs / subDivisions

    val visStartMs = (viewCenterMs - (centerX / pxPerMs).toLong() - majorStepMs).coerceAtLeast(0L)
    val visEndMs = (viewCenterMs + ((size.width - centerX) / pxPerMs).toLong() + majorStepMs).coerceAtMost(totalDurationMs)

    val firstTickIndex = floor(visStartMs.toDouble() / subStepMs).toLong().coerceAtLeast(0L)
    val lastTickIndex = ceil(visEndMs.toDouble() / subStepMs).toLong()

    val labelStyle = TextStyle(
        color = labelColor.copy(alpha = 0.85f),
        fontSize = 9.sp,
        fontWeight = FontWeight.Medium
    )

    for (idx in firstTickIndex..lastTickIndex) {
        val tMs = idx * subStepMs
        if (tMs > totalDurationMs) break
        val x = TimelineCoordinateMath.projectTimeToX(tMs, viewCenterMs, centerX, pxPerMs)
        if (x < -12f || x > size.width + 12f) continue
        val isMajor = (tMs % majorStepMs == 0L)
        val isMid = !isMajor && (subDivisions == 10 && idx % 5L == 0L)
        val tickH = when {
            isMajor -> 16.dp.toPx()
            isMid -> 11.dp.toPx()
            else -> 6.dp.toPx()
        }
        drawLine(
            color = if (isMajor) tickColor.copy(alpha = 0.55f) else tickColor.copy(alpha = 0.24f),
            start = Offset(x, 3.dp.toPx()),
            end = Offset(x, 3.dp.toPx() + tickH),
            strokeWidth = if (isMajor) 1.5f else 1f
        )

        if (isMajor) {
            val sec = tMs / 1000L
            val mm = sec / 60L
            val ss = sec % 60L
            val label = if (majorStepMs == 500L && tMs % 1000L != 0L) ".5" else "%02d:%02d".format(mm, ss)
            val measured = textMeasurer.measure(label, labelStyle)
            drawText(
                textLayoutResult = measured,
                topLeft = Offset(x - measured.size.width * 0.5f, 20.dp.toPx())
            )
        }
    }

    if (endX in -10f..(size.width + 10f)) {
        drawLine(
            color = rulerGreen,
            start = Offset(endX, 2.dp.toPx()),
            end = Offset(endX, 22.dp.toPx()),
            strokeWidth = 2.dp.toPx()
        )
    }

    markers.forEach { mkMs ->
        val mx = TimelineCoordinateMath.projectTimeToX(mkMs, viewCenterMs, centerX, pxPerMs)
        if (mx in -20f..(size.width + 20f)) {
            val pin = Path().apply {
                moveTo(mx, 2.dp.toPx())
                lineTo(mx + 5.dp.toPx(), 8.dp.toPx())
                lineTo(mx, 14.dp.toPx())
                lineTo(mx - 5.dp.toPx(), 8.dp.toPx())
                close()
            }
            drawPath(pin, color = accentColor)
        }
    }
}

@Composable
private fun AlightTimelineLayerRow(
    layer: LayerNode,
    viewCenterMs: Long,
    playheadMs: Long,
    totalDurationMs: Long,
    fps: Int,
    trackWidthPx: Float,
    pxPerMs: Float,
    stackIndex: Int,
    totalLayers: Int,
    selected: Boolean,
    isSelectionMode: Boolean,
    isMultiSelected: Boolean,
    isDragging: Boolean,
    selectedKeyframeId: String?,
    lockedByAi: Boolean,
    gestureController: TimelineGestureController,
    onPanViewCenter: (Long) -> Unit,
    onSelect: () -> Unit,
    onClearSelection: () -> Unit,
    onToggleSelection: () -> Unit,
    onToggleVisible: () -> Unit,
    onDragStateChange: (Boolean) -> Unit,
    onMoveClipLive: (Long) -> Unit,
    onTrimStartLive: (Long) -> Unit,
    onTrimEndLive: (Long) -> Unit,
    onMoveStackLive: (Int) -> Unit,
    onEndDrag: () -> Unit,
    onOpenMenu: (IntRect?) -> Unit,
    onSelectKeyframe: (String, Long) -> Unit,
    onMoveKeyframeLive: (String, Long) -> Unit,
    onEndKeyframeDrag: () -> Unit
) {
    val colors = LocalAiMotionColors.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    var dragOffsetY by remember(layer.id) { mutableFloatStateOf(0f) }
    var isRepositioning by remember(layer.id) { mutableStateOf(false) }
    var isReordering by remember(layer.id) { mutableStateOf(false) }
    var overflowBounds by remember(layer.id) { mutableStateOf<IntRect?>(null) }

    val activeLift = isDragging || isRepositioning || isReordering
    val scaleAnim by animateFloatAsState(
        targetValue = if (activeLift) 1.032f else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f),
        label = "timelineLayerDragScale"
    )

    val currentLayer by rememberUpdatedState(layer)
    val currentViewCenterMs by rememberUpdatedState(viewCenterMs)
    val currentPlayheadMs by rememberUpdatedState(playheadMs)
    val currentTotalDurMs by rememberUpdatedState(totalDurationMs)
    val currentPxPerMs by rememberUpdatedState(pxPerMs)
    val currentStackIndex by rememberUpdatedState(stackIndex)
    val currentTotalLayers by rememberUpdatedState(totalLayers)
    val currentLocked by rememberUpdatedState(lockedByAi || layer.locked)
    val currentOnPanViewCenter by rememberUpdatedState(onPanViewCenter)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnClearSelection by rememberUpdatedState(onClearSelection)
    val currentOnToggleSelection by rememberUpdatedState(onToggleSelection)
    val currentOnDragStateChange by rememberUpdatedState(onDragStateChange)
    val currentOnMoveClipLive by rememberUpdatedState(onMoveClipLive)
    val currentOnTrimStartLive by rememberUpdatedState(onTrimStartLive)
    val currentOnTrimEndLive by rememberUpdatedState(onTrimEndLive)
    val currentOnMoveStackLive by rememberUpdatedState(onMoveStackLive)
    val currentOnEndDrag by rememberUpdatedState(onEndDrag)
    val currentOnSelectKeyframe by rememberUpdatedState(onSelectKeyframe)
    val currentOnMoveKeyframeLive by rememberUpdatedState(onMoveKeyframeLive)
    val currentOnEndKeyframeDrag by rememberUpdatedState(onEndKeyframeDrag)

    val rowStepPx = with(density) { 48.dp.toPx() }
    val touchSlopPx = with(density) { 6.dp.toPx() }
    val edgeHandleW = with(density) { 20.dp.toPx() }
    val edgeOutsideSlopPx = with(density) { 12.dp.toPx() }
    val kfRadiusPx = with(density) { 16.dp.toPx() }
    val minClipPx = with(density) { 26.dp.toPx() }
    val localCenterX = trackWidthPx * 0.5f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .zIndex(if (activeLift) 12f else 0f)
            .graphicsLayer {
                translationY = if (isReordering) dragOffsetY else 0f
                scaleX = scaleAnim
                scaleY = scaleAnim
            }
            .let { m -> if (activeLift) m.shadow(10.dp, RoundedCornerShape(10.dp)) else m }
            .background(
                when {
                    activeLift -> colors.cardElevated
                    selected -> colors.panel.copy(alpha = 0.52f)
                    else -> Color.Transparent
                }
            )
            .testTag("timeline_layer_${layer.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // ==================== LEFT SELECTION / VISIBILITY GUTTER ====================
        Box(
            modifier = Modifier
                .width(LEFT_GUTTER_DP)
                .fillMaxHeight()
                .padding(end = 6.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (isSelectionMode) {
                Surface(
                    shape = RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp),
                    color = if (isMultiSelected) colors.accent else colors.panel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clip(RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp))
                        .clickable { currentOnToggleSelection() }
                        .testTag("layer_select_pill_${layer.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(if (isMultiSelected) colors.onAccent.copy(alpha = 0.22f) else Color.Transparent)
                                .border(1.5.dp, if (isMultiSelected) Color.Transparent else colors.accent, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isMultiSelected) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = "Selected",
                                    tint = colors.onAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                        LayerThumbDot(layer = layer)
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 6.dp)
                        .pointerInput(layer.id) {
                            detectTapGestures(
                                onTap = { currentOnSelect() },
                                onLongPress = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnToggleSelection()
                                }
                            )
                        }
                        .testTag("layer_gutter_${layer.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = onToggleVisible,
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("layer_eye_${layer.id}")
                    ) {
                        Icon(
                            imageVector = if (layer.visible) TimelineIcons.Eye else TimelineIcons.EyeOff,
                            contentDescription = "Toggle visibility",
                            tint = if (layer.visible) colors.accent else colors.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    LayerThumbDot(layer = layer)
                }
            }
        }

        // ==================== STATIONARY HORIZONTAL TRACK VIEWPORT ====================
        // All pointer coordinates are evaluated strictly in this stationary Box's coordinate space,
        // eliminating feedback loops/rubber-banding while dragging or trimming a moving clip!
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clipToBounds()
                .pointerInput(layer.id, localCenterX) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downX = down.position.x
                        val lyr = currentLayer
                        val vc = currentViewCenterMs
                        val ppm = currentPxPerMs
                        val dur = currentTotalDurMs
                        val clipLeft = TimelineCoordinateMath.projectTimeToX(lyr.startTimeMs, vc, localCenterX, ppm)
                        val clipRight = max(
                            clipLeft + minClipPx,
                            TimelineCoordinateMath.projectTimeToX(lyr.endTimeMs, vc, localCenterX, ppm)
                        )
                        val clusters = clusterKeyframesByTime(lyr.keyframes)
                        val kfCenters = clusters.map { c ->
                            val rep = c.first()
                            Triple(rep.id, rep.timeMs, TimelineCoordinateMath.projectTimeToX(rep.timeMs, vc, localCenterX, ppm))
                        }

                        val zone = TimelineCoordinateMath.hitTestTrackZone(
                            localX = downX,
                            clipLeftPx = clipLeft,
                            clipRightPx = clipRight,
                            edgeHandleWidthPx = edgeHandleW,
                            edgeOutsideSlopPx = edgeOutsideSlopPx,
                            keyframeTouchRadiusPx = kfRadiusPx,
                            keyframeCenters = kfCenters
                        )

                        when (zone) {
                            is TrackHitZone.KeyframeHit -> {
                                var totalDragX = 0f
                                var dragged = false
                                var active = true
                                while (active) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        active = false
                                        if (!dragged) {
                                            currentOnSelectKeyframe(zone.keyframeId, zone.timeMs)
                                        }
                                        break
                                    }
                                    val dx = change.positionChange().x
                                    totalDragX += dx
                                    if (!dragged && abs(totalDragX) >= touchSlopPx) {
                                        if (currentLocked) { active = false; break }
                                        if (!gestureController.tryClaim(TimelineGestureOwner.DRAGGING_KEYFRAME, lyr.id)) {
                                            active = false; break
                                        }
                                        dragged = true
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentOnSelectKeyframe(zone.keyframeId, zone.timeMs)
                                    }
                                    if (dragged) {
                                        change.consume()
                                        val deltaMs = (change.position.x - downX).toDouble() / currentPxPerMs.toDouble()
                                        var nextT = (zone.timeMs.toDouble() + deltaMs)
                                            .roundToLong()
                                            .coerceIn(0L, currentTotalDurMs)
                                        if (abs(nextT - currentPlayheadMs) <= 35L) nextT = currentPlayheadMs
                                        currentOnMoveKeyframeLive(zone.keyframeId, nextT)
                                        gestureController.activeTooltipText = "KF · ${formatTimecode(nextT, fps)}"
                                    }
                                }
                                if (dragged) {
                                    gestureController.release(TimelineGestureOwner.DRAGGING_KEYFRAME)
                                    currentOnEndKeyframeDrag()
                                }
                            }

                            TrackHitZone.LeftEdge -> {
                                if (currentLocked) return@awaitEachGesture
                                val initialStart = lyr.startTimeMs
                                val initialEnd = lyr.endTimeMs
                                var claimed = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    val totalDx = change.position.x - downX
                                    if (!claimed && abs(totalDx) >= touchSlopPx) {
                                        if (!gestureController.tryClaim(TimelineGestureOwner.TRIMMING_START, lyr.id)) break
                                        claimed = true
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentOnDragStateChange(true)
                                    }
                                    if (claimed) {
                                        change.consume()
                                        val deltaMs = totalDx.toDouble() / currentPxPerMs.toDouble()
                                        val maxStart = (initialEnd - TimelineOperations.MIN_LAYER_DURATION_MS).coerceAtLeast(0L)
                                        var nextStart = (initialStart.toDouble() + deltaMs).roundToLong().coerceIn(0L, maxStart)
                                        if (abs(nextStart - currentPlayheadMs) <= 45L && currentPlayheadMs <= maxStart) {
                                            nextStart = currentPlayheadMs
                                        }
                                        currentOnTrimStartLive(nextStart)
                                        gestureController.activeTooltipText = "In ${formatTimecode(nextStart, fps)} · Dur ${formatTimecode(initialEnd - nextStart, fps)}"
                                    }
                                }
                                if (claimed) {
                                    gestureController.release(TimelineGestureOwner.TRIMMING_START)
                                    currentOnDragStateChange(false)
                                    currentOnEndDrag()
                                }
                            }

                            TrackHitZone.RightEdge -> {
                                if (currentLocked) return@awaitEachGesture
                                val initialStart = lyr.startTimeMs
                                val initialEnd = lyr.endTimeMs
                                var claimed = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    val totalDx = change.position.x - downX
                                    if (!claimed && abs(totalDx) >= touchSlopPx) {
                                        if (!gestureController.tryClaim(TimelineGestureOwner.TRIMMING_END, lyr.id)) break
                                        claimed = true
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentOnDragStateChange(true)
                                    }
                                    if (claimed) {
                                        change.consume()
                                        val deltaMs = totalDx.toDouble() / currentPxPerMs.toDouble()
                                        val minEnd = initialStart + TimelineOperations.MIN_LAYER_DURATION_MS
                                        val maxEnd = max(currentTotalDurMs, minEnd)
                                        var nextEnd = (initialEnd.toDouble() + deltaMs).roundToLong().coerceIn(minEnd, maxEnd)
                                        if (abs(nextEnd - currentPlayheadMs) <= 45L && currentPlayheadMs >= minEnd) {
                                            nextEnd = currentPlayheadMs
                                        }
                                        currentOnTrimEndLive(nextEnd)
                                        gestureController.activeTooltipText = "Out ${formatTimecode(nextEnd, fps)} · Dur ${formatTimecode(nextEnd - initialStart, fps)}"
                                    }
                                }
                                if (claimed) {
                                    gestureController.release(TimelineGestureOwner.TRIMMING_END)
                                    currentOnDragStateChange(false)
                                    currentOnEndDrag()
                                }
                            }

                            TrackHitZone.ClipBody -> {
                                // Phase 1: Wait up to 280ms for deliberate long-press (horizontal move) vs tap vs quick timeline pan
                                var longPressTriggered = false
                                var releasedEarly = false
                                var movedBeforeLongPress = false
                                var panningStarted = false
                                val anchorCenter = currentViewCenterMs

                                val result = withTimeoutOrNull(280L) {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull null
                                        if (!change.pressed) {
                                            releasedEarly = true
                                            return@withTimeoutOrNull null
                                        }
                                        val dx = change.position.x - downX
                                        val dy = change.position.y - down.position.y
                                        if (hypot(dx, dy) > touchSlopPx) {
                                            movedBeforeLongPress = true
                                            // Quick horizontal swipe pans viewport cleanly without moving the layer!
                                            if (abs(dx) > abs(dy) * 1.15f) {
                                                if (gestureController.tryClaim(TimelineGestureOwner.PANNING_TIMELINE)) {
                                                    panningStarted = true
                                                    change.consume()
                                                    currentOnPanViewCenter(
                                                        TimelineCoordinateMath.panViewCenter(
                                                            anchorCenter, dx, currentPxPerMs, currentTotalDurMs
                                                        )
                                                    )
                                                }
                                            }
                                            return@withTimeoutOrNull null
                                        }
                                    }
                                }

                                if (releasedEarly && !movedBeforeLongPress) {
                                    currentOnSelect()
                                    return@awaitEachGesture
                                }

                                if (panningStarted) {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        change.consume()
                                        currentOnPanViewCenter(
                                            TimelineCoordinateMath.panViewCenter(
                                                anchorCenter, change.position.x - downX, currentPxPerMs, currentTotalDurMs
                                            )
                                        )
                                    }
                                    gestureController.release(TimelineGestureOwner.PANNING_TIMELINE)
                                    return@awaitEachGesture
                                }

                                if (movedBeforeLongPress && !panningStarted) {
                                    // Vertical scroll intent -> yield cleanly to LazyColumn
                                    return@awaitEachGesture
                                }

                                // Phase 2: Long-press achieved -> claim REPOSITIONING_LAYER and move horizontally ONLY!
                                if (result == null && !currentLocked &&
                                    gestureController.tryClaim(TimelineGestureOwner.REPOSITIONING_LAYER, lyr.id)
                                ) {
                                    longPressTriggered = true
                                    isRepositioning = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnDragStateChange(true)
                                    val initialStart = currentLayer.startTimeMs
                                    val spanMs = (currentLayer.endTimeMs - currentLayer.startTimeMs)
                                        .coerceAtLeast(TimelineOperations.MIN_LAYER_DURATION_MS)
                                    gestureController.activeTooltipText =
                                        "${formatTimecode(initialStart, fps)} → ${formatTimecode(initialStart + spanMs, fps)}"

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        change.consume()
                                        val totalDx = change.position.x - downX
                                        val nextStart = TimelineCoordinateMath.repositionLayerStart(
                                            initialStartMs = initialStart,
                                            spanMs = spanMs,
                                            totalDragPx = totalDx,
                                            pxPerMs = currentPxPerMs,
                                            maxDurationMs = currentTotalDurMs,
                                            playheadMs = currentPlayheadMs
                                        )
                                        currentOnMoveClipLive(nextStart)
                                        gestureController.activeTooltipText =
                                            "${formatTimecode(nextStart, fps)} → ${formatTimecode(nextStart + spanMs, fps)}"
                                    }
                                }

                                if (longPressTriggered) {
                                    isRepositioning = false
                                    gestureController.release(TimelineGestureOwner.REPOSITIONING_LAYER)
                                    currentOnDragStateChange(false)
                                    currentOnEndDrag()
                                }
                            }

                            TrackHitZone.EmptyTrack -> {
                                val anchorCenter = currentViewCenterMs
                                var claimed = false
                                var moved = false
                                var cancelled = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    val dx = change.position.x - downX
                                    val dy = change.position.y - down.position.y
                                    if (!claimed) {
                                        if (abs(dy) > touchSlopPx && abs(dy) > abs(dx)) {
                                            moved = true
                                            cancelled = true
                                            // Yield vertical scroll to LazyColumn
                                            break
                                        }
                                        if (abs(dx) >= touchSlopPx && abs(dx) >= abs(dy)) {
                                            if (!gestureController.tryClaim(TimelineGestureOwner.PANNING_TIMELINE)) {
                                                cancelled = true
                                                break
                                            }
                                            moved = true
                                            claimed = true
                                        }
                                    }
                                    if (claimed) {
                                        change.consume()
                                        currentOnPanViewCenter(
                                            TimelineCoordinateMath.panViewCenter(
                                                startViewCenterMs = anchorCenter,
                                                totalDragPx = dx,
                                                pxPerMs = currentPxPerMs,
                                                maxDurationMs = currentTotalDurMs
                                            )
                                        )
                                    }
                                }
                                if (claimed) {
                                    gestureController.release(TimelineGestureOwner.PANNING_TIMELINE)
                                } else if (!moved && !cancelled) {
                                    // Clean tap on empty track space clears active layer selection
                                    currentOnClearSelection()
                                }
                            }
                        }
                    }
                }
                .testTag("timeline_track_viewport_${layer.id}")
        ) {
            val clipLeftPx = TimelineCoordinateMath.projectTimeToX(layer.startTimeMs, viewCenterMs, localCenterX, pxPerMs)
            val clipRightPx = max(
                clipLeftPx + minClipPx,
                TimelineCoordinateMath.projectTimeToX(layer.endTimeMs, viewCenterMs, localCenterX, pxPerMs)
            )

            // Clamp drawn clip geometry strictly to the visible viewport [0f .. trackWidthPx].
            // This prevents Compose's Box from ever measuring a child wider than trackWidthPx
            // (which previously shifted clips off-axis relative to the ruler and playhead!).
            val visibleLeftPx = clipLeftPx.coerceIn(0f, trackWidthPx)
            val visibleRightPx = clipRightPx.coerceIn(0f, trackWidthPx)
            val visibleWidthPx = visibleRightPx - visibleLeftPx
            val leftEdgeVisible = clipLeftPx >= -1f && clipLeftPx <= trackWidthPx
            val rightEdgeVisible = clipRightPx >= 0f && clipRightPx <= trackWidthPx + 1f
            val stripePhaseOffsetPx = visibleLeftPx - clipLeftPx

            val baseColor = when (layer.type) {
                LayerType.AUDIO -> StudioPalette.LayerGreen
                LayerType.CAMERA -> StudioPalette.LayerBlue
                LayerType.NULL -> StudioPalette.LayerGray
                else -> colors.timelineTeal
            }

            if (visibleWidthPx > 1f) {
                val clipCornerRadius = 7.dp
                val clipShape = RoundedCornerShape(
                    topStart = if (leftEdgeVisible) clipCornerRadius else 0.dp,
                    bottomStart = if (leftEdgeVisible) clipCornerRadius else 0.dp,
                    topEnd = if (rightEdgeVisible) clipCornerRadius else 0.dp,
                    bottomEnd = if (rightEdgeVisible) clipCornerRadius else 0.dp
                )
                val visibleWidthDp = with(density) { visibleWidthPx.toDp() }

                // Clip visual bar (pure display — guaranteed inside [0 .. trackWidthPx])
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset(visibleLeftPx.roundToInt(), 0) }
                        .width(visibleWidthDp)
                        .height(32.dp)
                        .let { m -> if (isRepositioning) m.shadow(8.dp, clipShape) else m }
                        .clip(clipShape)
                        .background(if (selected || activeLift) colors.accentSubtleBg else colors.cardPanel)
                        .border(
                            width = when {
                                activeLift -> 2.dp
                                selected -> 1.6.dp
                                else -> 1.dp
                            },
                            color = when {
                                activeLift -> colors.accent
                                selected -> colors.accent
                                else -> colors.border
                            },
                            shape = clipShape
                        )
                        .testTag("timeline_clip_body_${layer.id}")
                ) {
                    StripedClipPattern(
                        stripeColor = colors.timelineStripe.copy(alpha = 0.18f),
                        phaseOffsetPx = stripePhaseOffsetPx
                    )

                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(baseColor)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 10.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isRepositioning) {
                                "${layer.name} · ${formatTimecode(layer.startTimeMs, fps)}"
                            } else {
                                layer.name
                            },
                            style = AppText.Secondary,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (layer.locked) {
                            Icon(TimelineIcons.Lock, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(12.dp))
                        }
                    }

                    // Crisp Alight Motion-style white rounded trim handles shown on true visible clip edges
                    if ((selected || activeLift) && leftEdgeVisible) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(18.dp)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(topStart = 7.dp, bottomStart = 7.dp, topEnd = 2.dp, bottomEnd = 2.dp))
                                .background(colors.accent)
                                .testTag("timeline_clip_left_handle_${layer.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = ChromeIcons.Back,
                                contentDescription = "Trim start",
                                tint = colors.onAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    if ((selected || activeLift) && rightEdgeVisible) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(18.dp)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(topEnd = 7.dp, bottomEnd = 7.dp, topStart = 2.dp, bottomStart = 2.dp))
                                .background(colors.accent)
                                .testTag("timeline_clip_right_handle_${layer.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = ChromeIcons.ChevronRight,
                                contentDescription = "Trim end",
                                tint = colors.onAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Visible keyframe diamonds (pure display — hit-tested accurately in stationary track box!)
            val keyframeClusters = remember(layer.keyframes) { clusterKeyframesByTime(layer.keyframes) }
            val drawHalfPx = with(density) { 8.dp.toPx() }
            keyframeClusters.forEach { cluster ->
                val rep = cluster.first()
                val kfLocalX = TimelineCoordinateMath.projectTimeToX(rep.timeMs, viewCenterMs, localCenterX, pxPerMs)
                if (kfLocalX >= -drawHalfPx && kfLocalX <= trackWidthPx + drawHalfPx) {
                    val isKfSelected = cluster.any { it.id == selectedKeyframeId } ||
                        abs(rep.timeMs - playheadMs) <= TimelineOperations.KEYFRAME_HIT_TOLERANCE_MS
                    Canvas(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .offset { IntOffset((kfLocalX - drawHalfPx).roundToInt(), 0) }
                            .size(16.dp)
                            .testTag("timeline_kf_${layer.id}_${rep.id}")
                    ) {
                        val r = if (isKfSelected) 6.5.dp.toPx() else 5.2.dp.toPx()
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val diamond = Path().apply {
                            moveTo(cx, cy - r)
                            lineTo(cx + r, cy)
                            lineTo(cx, cy + r)
                            lineTo(cx - r, cy)
                            close()
                        }
                        drawPath(diamond, color = if (isKfSelected) colors.accent else colors.canvasBg)
                        drawPath(diamond, color = Color.White, style = Stroke(width = if (isKfSelected) 2.dp.toPx() else 1.5.dp.toPx()))
                        if (cluster.size > 1) {
                            drawCircle(
                                color = if (isKfSelected) colors.canvasBg else colors.accent,
                                radius = 1.8.dp.toPx(),
                                center = Offset(cx, cy)
                            )
                        }
                    }
                }
            }
        }

        // ==================== DEDICATED VERTICAL REORDER HANDLE (≡) ====================
        // Tap opens layer menu; long-press + vertical drag reorders stacking order independently!
        Box(
            modifier = Modifier
                .width(RIGHT_GUTTER_DP)
                .fillMaxHeight()
                .captureAnchorBounds { overflowBounds = it }
                .pointerInput(layer.id, rowStepPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (currentLocked) return@awaitEachGesture
                        var releasedEarly = false
                        var movedEarly = false
                        val res = withTimeoutOrNull(220L) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull null
                                if (!change.pressed) {
                                    releasedEarly = true
                                    return@withTimeoutOrNull null
                                }
                                if (hypot(change.position.x - down.position.x, change.position.y - down.position.y) > touchSlopPx) {
                                    movedEarly = true
                                    return@withTimeoutOrNull null
                                }
                            }
                        }
                        if (releasedEarly && !movedEarly) {
                            onOpenMenu(overflowBounds)
                            return@awaitEachGesture
                        }
                        if (res == null && gestureController.tryClaim(TimelineGestureOwner.REORDERING_LAYER, layer.id)) {
                            isReordering = true
                            dragOffsetY = 0f
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentOnDragStateChange(true)
                            gestureController.activeTooltipText = "Reorder · ${currentLayer.name}"
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                change.consume()
                                dragOffsetY += change.positionChange().y
                                val idx = currentStackIndex
                                val count = currentTotalLayers
                                if (dragOffsetY > rowStepPx * 0.55f && idx < count - 1) {
                                    currentOnMoveStackLive(-1)
                                    dragOffsetY -= rowStepPx
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                } else if (dragOffsetY < -rowStepPx * 0.55f && idx > 0) {
                                    currentOnMoveStackLive(1)
                                    dragOffsetY += rowStepPx
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            dragOffsetY = 0f
                            isReordering = false
                            gestureController.release(TimelineGestureOwner.REORDERING_LAYER)
                            currentOnDragStateChange(false)
                            currentOnEndDrag()
                        }
                    }
                }
                .testTag("layer_overflow_${layer.id}"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.DragHandle,
                contentDescription = "Reorder layer or options",
                tint = if (isReordering) colors.accent else colors.textSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ToolModeKeyframeStrip(
    layer: LayerNode,
    playheadMs: Long,
    totalDurationMs: Long,
    pxPerMs: Float,
    activeKeyframeProperty: String,
    selectedKeyframeRef: Pair<String, String>?,
    isLockedByAi: Boolean,
    onToggleVisible: () -> Unit,
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onScrubPlayhead: (Long, Boolean) -> Unit,
    onEndFastGesture: () -> Unit,
    onSelectKeyframe: (String?, String?) -> Unit,
    onMoveKeyframe: (String, String, Long, Boolean, Boolean) -> Unit,
    onDeleteKeyframe: (String, String) -> Unit
) {
    val colors = LocalAiMotionColors.current
    val density = LocalDensity.current
    val currentPlayheadMs by rememberUpdatedState(playheadMs)
    val currentTotalDurMs by rememberUpdatedState(totalDurationMs)
    val currentPxPerMs by rememberUpdatedState(pxPerMs)

    val activeKfId = selectedKeyframeRef?.takeIf { it.first == layer.id }?.second
    val kfAtPlayhead = layer.keyframes.firstOrNull {
        (it.id == activeKfId) || (it.propertyKey == activeKeyframeProperty && abs(it.timeMs - playheadMs) <= TimelineOperations.KEYFRAME_HIT_TOLERANCE_MS)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.canvasBg)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        IconButton(onClick = onToggleVisible, modifier = Modifier.size(28.dp)) {
            Icon(
                imageVector = if (layer.visible) TimelineIcons.Eye else TimelineIcons.EyeOff,
                contentDescription = "Toggle layer visibility",
                tint = colors.accent,
                modifier = Modifier.size(18.dp)
            )
        }
        LayerThumbDot(layer = layer)
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.textPrimary)
                .clickable { onPrevKeyframe() },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous keyframe", tint = colors.canvasBg, modifier = Modifier.size(18.dp))
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .height(34.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.timelineTrackBg)
                .clipToBounds()
                .pointerInput(layer.id) {
                    var startPlayhead = 0L
                    var totalDx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = {
                            startPlayhead = currentPlayheadMs
                            totalDx = 0f
                            onScrubPlayhead(startPlayhead, true)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            totalDx += dragAmount
                            val nextMs = TimelineCoordinateMath.panViewCenter(startPlayhead, totalDx, currentPxPerMs, currentTotalDurMs)
                            onScrubPlayhead(nextMs, true)
                        },
                        onDragEnd = onEndFastGesture,
                        onDragCancel = onEndFastGesture
                    )
                }
        ) {
            val stripWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
            val centerX = stripWidthPx * 0.5f
            val clipLeftPx = centerX + (layer.startTimeMs - playheadMs) * pxPerMs
            val clipRightPx = max(clipLeftPx + with(density) { 24.dp.toPx() }, centerX + (layer.endTimeMs - playheadMs) * pxPerMs)
            val visLeftPx = clipLeftPx.coerceIn(0f, stripWidthPx)
            val visRightPx = clipRightPx.coerceIn(0f, stripWidthPx)
            val visWidthPx = visRightPx - visLeftPx
            val leftVisible = clipLeftPx >= -1f && clipLeftPx <= stripWidthPx
            val rightVisible = clipRightPx >= 0f && clipRightPx <= stripWidthPx + 1f

            if (visWidthPx > 1f) {
                val stripShape = RoundedCornerShape(
                    topStart = if (leftVisible) 6.dp else 0.dp,
                    bottomStart = if (leftVisible) 6.dp else 0.dp,
                    topEnd = if (rightVisible) 6.dp else 0.dp,
                    bottomEnd = if (rightVisible) 6.dp else 0.dp
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset(visLeftPx.roundToInt(), 0) }
                        .width(with(density) { visWidthPx.toDp() })
                        .height(28.dp)
                        .clip(stripShape)
                        .background(colors.cardPanel),
                    contentAlignment = Alignment.CenterStart
                ) {
                    StripedClipPattern(
                        stripeColor = colors.timelineStripe,
                        phaseOffsetPx = visLeftPx - clipLeftPx
                    )
                    Text(
                        text = layer.name,
                        style = AppText.Secondary,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }

            val clusters = remember(layer.keyframes) { clusterKeyframesByTime(layer.keyframes) }
            val touchHalfPx = with(density) { 14.dp.toPx() }
            clusters.forEach { cluster ->
                val rep = cluster.first()
                val kx = centerX + (rep.timeMs - playheadMs) * pxPerMs
                if (kx in -24f..(stripWidthPx + 24f)) {
                    val isSel = cluster.any { it.id == activeKfId } ||
                        abs(rep.timeMs - playheadMs) <= TimelineOperations.KEYFRAME_HIT_TOLERANCE_MS
                    KeyframeDiamondNode(
                        keyframe = rep,
                        isSelected = isSel,
                        multiCount = cluster.size,
                        centerXPx = kx,
                        touchHalfPx = touchHalfPx,
                        pxPerMs = pxPerMs,
                        totalDurationMs = totalDurationMs,
                        playheadMs = playheadMs,
                        onTap = {
                            onSelectKeyframe(layer.id, rep.id)
                            onScrubPlayhead(rep.timeMs, false)
                        },
                        onDragLive = { nextT ->
                            if (!isLockedByAi) onMoveKeyframe(layer.id, rep.id, nextT, true, true)
                        },
                        onDragEnd = onEndFastGesture,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )
                }
            }

            Canvas(modifier = Modifier.fillMaxSize()) {
                drawLine(
                    color = Color.White,
                    start = Offset(size.width * 0.5f, 0f),
                    end = Offset(size.width * 0.5f, size.height),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }

        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.textPrimary)
                .clickable { onNextKeyframe() },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.ChevronRight, contentDescription = "Next keyframe", tint = colors.canvasBg, modifier = Modifier.size(18.dp))
        }

        if (kfAtPlayhead != null && !isLockedByAi) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.dangerRed.copy(alpha = 0.22f))
                    .border(1.dp, colors.dangerRed.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                    .clickable { onDeleteKeyframe(layer.id, kfAtPlayhead.id) }
                    .testTag("tool_strip_delete_keyframe"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete keyframe", tint = colors.dangerRed, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun KeyframeDiamondNode(
    keyframe: Keyframe,
    isSelected: Boolean,
    multiCount: Int,
    centerXPx: Float,
    touchHalfPx: Float,
    pxPerMs: Float,
    totalDurationMs: Long,
    playheadMs: Long,
    onTap: () -> Unit,
    onDragLive: (Long) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiMotionColors.current
    val haptic = LocalHapticFeedback.current
    val currentTimeMs by rememberUpdatedState(keyframe.timeMs)
    val currentPxPerMs by rememberUpdatedState(pxPerMs)
    val currentTotalDurMs by rememberUpdatedState(totalDurationMs)
    val currentPlayheadMs by rememberUpdatedState(playheadMs)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnDragLive by rememberUpdatedState(onDragLive)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    Box(
        modifier = modifier
            .offset { IntOffset((centerXPx - touchHalfPx).roundToInt(), 0) }
            .size(28.dp)
            .pointerInput(keyframe.id) { detectTapGestures(onTap = { currentOnTap() }) }
            .pointerInput(keyframe.id) {
                var exactT = 0.0
                detectHorizontalDragGestures(
                    onDragStart = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnTap()
                        exactT = currentTimeMs.toDouble()
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val deltaMs = dragAmount.toDouble() / currentPxPerMs.toDouble()
                        exactT = (exactT + deltaMs).coerceIn(0.0, currentTotalDurMs.toDouble())
                        var nextT = exactT.roundToLong()
                        if (abs(nextT - currentPlayheadMs) <= 35L) nextT = currentPlayheadMs
                        currentOnDragLive(nextT)
                    },
                    onDragEnd = { currentOnDragEnd() },
                    onDragCancel = { currentOnDragEnd() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(16.dp)) {
            val r = if (isSelected) 6.5.dp.toPx() else 5.2.dp.toPx()
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val diamond = Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + r, cy)
                lineTo(cx, cy + r)
                lineTo(cx - r, cy)
                close()
            }
            drawPath(diamond, color = if (isSelected) colors.accent else colors.canvasBg)
            drawPath(diamond, color = Color.White, style = Stroke(width = if (isSelected) 2.dp.toPx() else 1.5.dp.toPx()))
            if (multiCount > 1) {
                drawCircle(
                    color = if (isSelected) colors.canvasBg else colors.accent,
                    radius = 1.8.dp.toPx(),
                    center = Offset(cx, cy)
                )
            }
        }
    }
}

@Composable
private fun SelectedKeyframeActionPill(
    layerName: String,
    propertyKey: String,
    timeMs: Long,
    fps: Int,
    groupedCount: Int,
    onNudge: (Long) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalAiMotionColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.panel,
        shadowElevation = 6.dp,
        modifier = Modifier
            .border(1.dp, colors.accent.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .testTag("selected_keyframe_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val labelProp = propertyKey.substringAfterLast(':')
            val suffix = if (groupedCount > 1) " (+${groupedCount - 1})" else ""
            Text(
                text = "$layerName · $labelProp$suffix @ ${formatTimecode(timeMs, fps)}",
                style = TabularNumberStyle,
                color = colors.textPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.rail)
                    .clickable { onNudge(-33L) }
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text("-1f", color = colors.textSecondary, fontSize = 10.sp)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.rail)
                    .clickable { onNudge(33L) }
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text("+1f", color = colors.textSecondary, fontSize = 10.sp)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.dangerRed.copy(alpha = 0.22f))
                    .clickable(onClick = onDelete)
                    .padding(horizontal = 7.dp, vertical = 3.dp)
                    .testTag("delete_selected_keyframe_button")
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete keyframe", tint = colors.dangerRed, modifier = Modifier.size(13.dp))
                    Text("Delete", color = colors.dangerRed, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss)
                    .padding(2.dp)
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "Dismiss keyframe", tint = colors.textSecondary, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun ContextualSelectionToolbar(
    selectedCount: Int,
    canTrimStart: Boolean,
    canSplit: Boolean,
    canTrimEnd: Boolean,
    canExtendEnd: Boolean,
    canCascade: Boolean,
    isLockedByAi: Boolean,
    onTrimStart: () -> Unit,
    onSplit: () -> Unit,
    onTrimEnd: () -> Unit,
    onShiftStartToPlayhead: () -> Unit,
    onExtendEndToPlayhead: () -> Unit,
    onAlignLeft: () -> Unit,
    onCascade: () -> Unit,
    onAlignRight: () -> Unit,
    onCloseSelection: () -> Unit
) {
    val colors = LocalAiMotionColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.panel,
        shadowElevation = 8.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
            .testTag("timeline_selection_toolbar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SelectionGlyphButton(!isLockedByAi && canTrimStart, "Trim start to playhead", testTag = "sel_trim_start", onClick = onTrimStart) { c -> drawTrimStartGlyph(c) }
                SelectionGlyphButton(!isLockedByAi && canSplit, "Split layer at playhead", testTag = "sel_split", onClick = onSplit) { c -> drawSplitGlyph(c) }
                SelectionGlyphButton(!isLockedByAi && canTrimEnd, "Trim end to playhead", testTag = "sel_trim_end", onClick = onTrimEnd) { c -> drawTrimEndGlyph(c) }
                SelectionGlyphButton(!isLockedByAi, "Move start to playhead", testTag = "sel_shift_start", onClick = onShiftStartToPlayhead) { c -> drawShiftStartGlyph(c) }
                SelectionGlyphButton(!isLockedByAi && canExtendEnd, "Extend end to playhead", testTag = "sel_extend_end", onClick = onExtendEndToPlayhead) { c -> drawExtendEndGlyph(c) }

                Spacer(modifier = Modifier.width(6.dp))
                Box(modifier = Modifier.width(1.dp).height(24.dp).background(colors.borderSubtle))
                Spacer(modifier = Modifier.width(4.dp))

                SelectionGlyphButton(!isLockedByAi, "Align left", boxBacked = true, testTag = "sel_align_left", onClick = onAlignLeft) { c -> drawAlignLeftGlyph(c) }
                SelectionGlyphButton(!isLockedByAi && canCascade, "Cascade layers sequentially", boxBacked = true, testTag = "sel_cascade", onClick = onCascade) { c -> drawCascadeGlyph(c) }
                SelectionGlyphButton(!isLockedByAi, "Align right", boxBacked = true, testTag = "sel_align_right", onClick = onAlignRight) { c -> drawAlignRightGlyph(c) }
            }

            Spacer(modifier = Modifier.width(6.dp))

            if (selectedCount > 1) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colors.accent.copy(alpha = 0.2f),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Text(
                        text = "$selectedCount",
                        style = TabularNumberStyle,
                        color = colors.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.controlSurface)
                    .clickable(onClick = onCloseSelection)
                    .testTag("timeline_selection_close"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Exit selection mode",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun SelectionGlyphButton(
    enabled: Boolean,
    description: String,
    boxBacked: Boolean = false,
    testTag: String,
    onClick: () -> Unit,
    drawGlyph: DrawScope.(Color) -> Unit
) {
    val colors = LocalAiMotionColors.current
    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 38.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (boxBacked) colors.controlSurface else Color.Transparent)
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(24.dp)) {
            drawGlyph(colors.textPrimary)
        }
    }
}

private fun DrawScope.drawTrimStartGlyph(c: Color) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f)
    val s = 1.8.dp.toPx()
    val cx = size.width * 0.5f
    drawLine(c, Offset(cx, 2f), Offset(cx, size.height - 2f), s, StrokeCap.Round)
    drawRect(c, Offset(2f, 6f), Size(cx - 5f, size.height - 12f), style = Stroke(s, pathEffect = dash))
    drawLine(c, Offset(cx + 3f, 6f), Offset(size.width - 2f, 6f), s)
    drawLine(c, Offset(cx + 3f, size.height - 6f), Offset(size.width - 2f, size.height - 6f), s)
    drawLine(c, Offset(cx + 3f, 6f), Offset(cx + 3f, size.height - 6f), s)
}

private fun DrawScope.drawSplitGlyph(c: Color) {
    val s = 1.8.dp.toPx()
    val cx = size.width * 0.5f
    drawLine(c, Offset(cx, 2f), Offset(cx, size.height - 2f), s, StrokeCap.Round)
    drawLine(c, Offset(2f, 6f), Offset(cx - 3f, 6f), s)
    drawLine(c, Offset(2f, size.height - 6f), Offset(cx - 3f, size.height - 6f), s)
    drawLine(c, Offset(cx - 3f, 6f), Offset(cx - 3f, size.height - 6f), s)
    drawLine(c, Offset(cx + 3f, 6f), Offset(size.width - 2f, 6f), s)
    drawLine(c, Offset(cx + 3f, size.height - 6f), Offset(size.width - 2f, size.height - 6f), s)
    drawLine(c, Offset(cx + 3f, 6f), Offset(cx + 3f, size.height - 6f), s)
}

private fun DrawScope.drawTrimEndGlyph(c: Color) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f)
    val s = 1.8.dp.toPx()
    val cx = size.width * 0.5f
    drawLine(c, Offset(cx, 2f), Offset(cx, size.height - 2f), s, StrokeCap.Round)
    drawLine(c, Offset(2f, 6f), Offset(cx - 3f, 6f), s)
    drawLine(c, Offset(2f, size.height - 6f), Offset(cx - 3f, size.height - 6f), s)
    drawLine(c, Offset(cx - 3f, 6f), Offset(cx - 3f, size.height - 6f), s)
    drawRect(c, Offset(cx + 3f, 6f), Size(cx - 5f, size.height - 12f), style = Stroke(s, pathEffect = dash))
}

private fun DrawScope.drawShiftStartGlyph(c: Color) {
    val s = 1.8.dp.toPx()
    drawLine(c, Offset(3f, 3f), Offset(3f, size.height - 3f), s, StrokeCap.Round)
    drawRoundRect(c, Offset(11f, 7f), Size(size.width - 13f, size.height - 14f), CornerRadius(3f), style = Stroke(s))
    val midY = size.height * 0.5f
    drawLine(c, Offset(10f, midY), Offset(5f, midY), s)
    drawLine(c, Offset(5f, midY), Offset(8f, midY - 3f), s)
    drawLine(c, Offset(5f, midY), Offset(8f, midY + 3f), s)
}

private fun DrawScope.drawExtendEndGlyph(c: Color) {
    val s = 1.8.dp.toPx()
    val dash = PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f)
    drawLine(c, Offset(size.width - 3f, 3f), Offset(size.width - 3f, size.height - 3f), s, StrokeCap.Round)
    drawRoundRect(c, Offset(2f, 7f), Size(size.width - 13f, size.height - 14f), CornerRadius(3f), style = Stroke(s, pathEffect = dash))
    val midY = size.height * 0.5f
    drawLine(c, Offset(size.width - 10f, midY), Offset(size.width - 5f, midY), s)
    drawLine(c, Offset(size.width - 5f, midY), Offset(size.width - 8f, midY - 3f), s)
    drawLine(c, Offset(size.width - 5f, midY), Offset(size.width - 8f, midY + 3f), s)
}

private fun DrawScope.drawAlignLeftGlyph(c: Color) {
    val h = 3.5.dp.toPx()
    drawRoundRect(c, Offset(3f, 4f), Size(size.width * 0.72f, h), CornerRadius(2f))
    drawRoundRect(c, Offset(3f, 10.5.dp.toPx()), Size(size.width * 0.48f, h), CornerRadius(2f))
    drawRoundRect(c, Offset(3f, 17.dp.toPx()), Size(size.width * 0.28f, h), CornerRadius(2f))
}

private fun DrawScope.drawCascadeGlyph(c: Color) {
    val h = 3.5.dp.toPx()
    val bw = size.width * 0.34f
    drawRoundRect(c, Offset(size.width * 0.62f, 4f), Size(bw, h), CornerRadius(2f))
    drawRoundRect(c, Offset(size.width * 0.33f, 10.5.dp.toPx()), Size(bw, h), CornerRadius(2f))
    drawRoundRect(c, Offset(3f, 17.dp.toPx()), Size(bw, h), CornerRadius(2f))
}

private fun DrawScope.drawAlignRightGlyph(c: Color) {
    val h = 3.5.dp.toPx()
    val w1 = size.width * 0.72f
    val w2 = size.width * 0.48f
    val w3 = size.width * 0.28f
    drawRoundRect(c, Offset(size.width - 3f - w1, 4f), Size(w1, h), CornerRadius(2f))
    drawRoundRect(c, Offset(size.width - 3f - w2, 10.5.dp.toPx()), Size(w2, h), CornerRadius(2f))
    drawRoundRect(c, Offset(size.width - 3f - w3, 17.dp.toPx()), Size(w3, h), CornerRadius(2f))
}

private fun clusterKeyframesByTime(keyframes: List<Keyframe>): List<List<Keyframe>> {
    if (keyframes.isEmpty()) return emptyList()
    val sorted = keyframes.sortedBy { it.timeMs }
    val clusters = mutableListOf<MutableList<Keyframe>>()
    for (kf in sorted) {
        val last = clusters.lastOrNull()
        if (last != null && abs(kf.timeMs - last.first().timeMs) <= 12L) {
            last.add(kf)
        } else {
            clusters.add(mutableListOf(kf))
        }
    }
    return clusters
}
