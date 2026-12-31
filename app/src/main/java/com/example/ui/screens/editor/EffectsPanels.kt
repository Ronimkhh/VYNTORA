package com.example.ui.screens.editor

import com.example.ui.icons.PanelIcons
import com.example.ui.theme.AppText
import com.example.ui.icons.TextIcons
import com.example.ui.icons.ChromeIcons
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Diamond
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.effects.EffectCatalog
import com.example.effects.EffectCategory
import com.example.effects.EffectDefinition
import com.example.effects.EffectParamDef
import com.example.effects.EffectSupportLevel
import com.example.effects.KeyframeEvaluator
import com.example.effects.TimelineOperations
import com.example.model.EffectInstance
import com.example.model.EffectParamValue
import com.example.model.KeyframeValue
import com.example.model.LayerNode
import com.example.model.PropertyKeys
import com.example.ui.components.IosAnchoredPopupMenu
import com.example.ui.components.IosMenuItem
import com.example.ui.components.IosMenuSection
import com.example.ui.theme.LocalAiMotionColors
import com.example.ui.theme.TabularNumberStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun EffectsStackPanel(
    layer: LayerNode,
    hasCopiedEffect: Boolean,
    hasCopiedAllEffects: Boolean,
    onClose: () -> Unit,
    onOpenLibrary: () -> Unit,
    onSelectEffect: (EffectInstance) -> Unit,
    onToggleEffectEnabled: (String) -> Unit,
    onMoveEffect: (String, Int, Boolean) -> Unit,
    onEndGesture: () -> Unit,
    onCopyEffect: (EffectInstance) -> Unit,
    onPasteEffect: () -> Unit,
    onRemoveEffect: (String) -> Unit,
    onCopyAllEffects: () -> Unit,
    onPasteAllEffects: () -> Unit
) {
    val colors = LocalAiMotionColors.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()

    var showBottomOverflow by remember { mutableStateOf(false) }
    var guideTarget by remember { mutableStateOf<EffectDefinition?>(null) }
    var draggingEffectId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    val rowStepPx = with(density) { 58.dp.toPx() }
    val edgeZonePx = with(density) { 36.dp.toPx() }
    val scrollSpeedPx = with(density) { 8.dp.toPx() }

    val currentEffects by rememberUpdatedState(layer.effects)
    val currentOnMoveEffect by rememberUpdatedState(onMoveEffect)
    val currentOnEndGesture by rememberUpdatedState(onEndGesture)
    val currentOnRemoveEffect by rememberUpdatedState(onRemoveEffect)

    // Smooth auto-scroll while long-press dragging inside long lists (10-12+ effects)
    LaunchedEffect(draggingEffectId) {
        val activeId = draggingEffectId ?: return@LaunchedEffect
        while (isActive && draggingEffectId == activeId) {
            val info = listState.layoutInfo
            val itemInfo = info.visibleItemsInfo.firstOrNull { it.key == activeId }
            val idx = currentEffects.indexOfFirst { it.id == activeId }
            if (itemInfo != null && idx >= 0) {
                val topEdge = itemInfo.offset + dragOffsetY
                val bottomEdge = topEdge + itemInfo.size
                if (bottomEdge > info.viewportEndOffset - edgeZonePx && listState.canScrollForward) {
                    val scrolled = listState.scrollBy(scrollSpeedPx)
                    dragOffsetY += scrolled
                    if (dragOffsetY > rowStepPx * 0.55f && idx < currentEffects.lastIndex) {
                        currentOnMoveEffect(activeId, 1, true)
                        dragOffsetY -= rowStepPx
                    }
                } else if (topEdge < info.viewportStartOffset + edgeZonePx && listState.canScrollBackward) {
                    val scrolled = listState.scrollBy(-scrollSpeedPx)
                    dragOffsetY += scrolled
                    if (dragOffsetY < -rowStepPx * 0.55f && idx > 0) {
                        currentOnMoveEffect(activeId, -1, true)
                        dragOffsetY += rowStepPx
                    }
                }
            }
            delay(16L)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
            .background(colors.panel)
    ) {
        // Left Rail matching screenshot: back arrow, disabled diamond, disabled curve, anchored controls.
        Column(
            modifier = Modifier
                .width(56.dp)
                .fillMaxHeight()
                .background(colors.rail)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onClose, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                }
                Icon(Icons.Outlined.Diamond, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Icon(Icons.Outlined.ShowChart, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(20.dp))
            }

            Box {
                IconButton(
                    onClick = { showBottomOverflow = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("effects_stack_overflow")
                ) {
                    Icon(Icons.Outlined.MoreHoriz, contentDescription = "Effect stack options", tint = colors.textPrimary)
                }
                if (showBottomOverflow) {
                    IosAnchoredPopupMenu(
                        title = "Effects Clipboard",
                        preferAbove = true,
                        menuWidth = 192.dp,
                        sections = listOf(
                            IosMenuSection(
                                columns = 1,
                                items = listOf(
                                    IosMenuItem("Copy All Effects", Icons.Outlined.ContentCopy, enabled = layer.effects.isNotEmpty(), onClick = onCopyAllEffects),
                                    IosMenuItem("Paste All Effects", Icons.Outlined.ContentPaste, enabled = hasCopiedAllEffects, onClick = onPasteAllEffects),
                                    IosMenuItem("Paste Single Effect", PanelIcons.Effects, enabled = hasCopiedEffect, onClick = onPasteEffect)
                                )
                            )
                        ),
                        onDismiss = { showBottomOverflow = false }
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top "+ Add Effect" card
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = colors.cardElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenLibrary)
                    .testTag("add_effect_button")
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Effect", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }

            if (layer.effects.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No effects on ${layer.name} yet",
                        color = colors.textSecondary,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(layer.effects, key = { _, it -> it.id }) { idx, eff ->
                        val def = EffectCatalog.byId(eff.effectId)
                        var itemMenu by remember { mutableStateOf(false) }
                        var rawSwipeX by remember(eff.id) { mutableFloatStateOf(0f) }
                        var isSwiping by remember(eff.id) { mutableStateOf(false) }
                        var itemWidthPx by remember(eff.id) { mutableFloatStateOf(300f) }

                        val isDragging = draggingEffectId == eff.id
                        val currentIdx by rememberUpdatedState(idx)
                        val currentEff by rememberUpdatedState(eff)

                        val animatedSwipeX by animateFloatAsState(
                            targetValue = rawSwipeX,
                            animationSpec = if (isSwiping) spring(stiffness = 2200f) else spring(dampingRatio = 0.78f, stiffness = 420f),
                            label = "effectSwipeX"
                        )
                        val dragScale by animateFloatAsState(
                            targetValue = if (isDragging) 1.035f else 1f,
                            animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f),
                            label = "effectDragScale"
                        )
                        val swipeThresholdPx = max(with(density) { 100.dp.toPx() }, itemWidthPx * 0.34f)
                        val swipeProgress = ((-animatedSwipeX) / swipeThresholdPx).coerceIn(0f, 1f)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(if (isDragging) 12f else 0f)
                                .onSizeChanged { itemWidthPx = it.width.toFloat().coerceAtLeast(180f) }
                        ) {
                            // Revealed delete backdrop when swiping left
                            if (animatedSwipeX < -2f) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.dangerRed.copy(alpha = 0.28f + 0.65f * swipeProgress))
                                        .padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.alpha((0.4f + 0.6f * swipeProgress).coerceIn(0f, 1f))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = if (swipeProgress >= 1f) "Release" else "Delete",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isDragging) colors.cardElevated else colors.rail,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        translationX = if (isDragging) 0f else animatedSwipeX
                                        translationY = if (isDragging) dragOffsetY else 0f
                                        scaleX = dragScale
                                        scaleY = dragScale
                                    }
                                    .let { m -> if (isDragging) m.shadow(8.dp, RoundedCornerShape(10.dp)) else m }
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        width = if (isDragging) 1.5.dp else 1.dp,
                                        color = if (isDragging) colors.accent else colors.borderSubtle,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .pointerInput(eff.id) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                rawSwipeX = 0f
                                                isSwiping = false
                                                draggingEffectId = eff.id
                                                dragOffsetY = 0f
                                            },
                                            onDrag = { change, drag ->
                                                change.consume()
                                                dragOffsetY += drag.y
                                                val curIdx = currentIdx
                                                val count = currentEffects.size
                                                if (dragOffsetY > rowStepPx * 0.55f && curIdx < count - 1) {
                                                    currentOnMoveEffect(eff.id, 1, true)
                                                    dragOffsetY -= rowStepPx
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                } else if (dragOffsetY < -rowStepPx * 0.55f && curIdx > 0) {
                                                    currentOnMoveEffect(eff.id, -1, true)
                                                    dragOffsetY += rowStepPx
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                            },
                                            onDragEnd = {
                                                draggingEffectId = null
                                                dragOffsetY = 0f
                                                currentOnEndGesture()
                                            },
                                            onDragCancel = {
                                                draggingEffectId = null
                                                dragOffsetY = 0f
                                                currentOnEndGesture()
                                            }
                                        )
                                    }
                                    .pointerInput(eff.id) {
                                        detectHorizontalDragGestures(
                                            onDragStart = {
                                                if (draggingEffectId == null) {
                                                    isSwiping = true
                                                }
                                            },
                                            onHorizontalDrag = { change, dragAmount ->
                                                if (draggingEffectId != null) return@detectHorizontalDragGestures
                                                val next = (rawSwipeX + dragAmount).coerceIn(-itemWidthPx * 0.65f, 0f)
                                                rawSwipeX = next
                                                if (next < -4f) change.consume()
                                            },
                                            onDragEnd = {
                                                isSwiping = false
                                                val thresh = max(100.dp.toPx(), itemWidthPx * 0.34f)
                                                if (rawSwipeX <= -thresh) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    currentOnRemoveEffect(currentEff.id)
                                                }
                                                rawSwipeX = 0f
                                            },
                                            onDragCancel = {
                                                isSwiping = false
                                                rawSwipeX = 0f
                                            }
                                        )
                                    }
                                    .clickable(enabled = !isDragging) { onSelectEffect(eff) }
                                    .testTag("effect_stack_item_${eff.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(
                                        onClick = { onToggleEffectEnabled(eff.id) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (eff.enabled) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                            contentDescription = "Toggle effect",
                                            tint = if (eff.enabled) colors.accent else colors.textMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = eff.displayName,
                                                color = if (eff.enabled) colors.textPrimary else colors.textSecondary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (def?.supportLevel == EffectSupportLevel.APPROXIMATE) {
                                                Text(
                                                    text = "APPROX",
                                                    color = colors.activeOrange,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        if (def != null) {
                                            Text(
                                                text = def.category.title,
                                                color = colors.textSecondary,
                                                fontSize = 10.sp
                                            )
                                        }
                                    }

                                    Box {
                                        IconButton(
                                            onClick = { itemMenu = true },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Outlined.MoreVert, contentDescription = "Effect actions", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                                        }
                                        if (itemMenu) {
                                            IosAnchoredPopupMenu(
                                                title = eff.displayName,
                                                menuWidth = 178.dp,
                                                sections = listOf(
                                                    IosMenuSection(
                                                        columns = 1,
                                                        items = listOf(
                                                            IosMenuItem("Guide", Icons.Outlined.HelpOutline, onClick = { guideTarget = def }),
                                                            IosMenuItem("Copy Effect", Icons.Outlined.ContentCopy, onClick = { onCopyEffect(eff) })
                                                        )
                                                    ),
                                                    IosMenuSection(
                                                        columns = 1,
                                                        items = listOf(
                                                            IosMenuItem("Remove Effect", Icons.Outlined.DeleteOutline, isDestructive = true, onClick = { onRemoveEffect(eff.id) })
                                                        )
                                                    )
                                                ),
                                                onDismiss = { itemMenu = false }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    guideTarget?.let { def ->
        AlertDialog(
            onDismissRequest = { guideTarget = null },
            containerColor = colors.panel,
            title = { Text(def.name, color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(def.description, color = colors.textSecondary, fontSize = 13.sp)
                    if (def.supportLevel == EffectSupportLevel.APPROXIMATE) {
                        Text(
                            text = "Note: Uses an optimized 2D canvas approximation for smooth real-time playback and MP4 export.",
                            color = colors.activeOrange,
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { guideTarget = null }) {
                    Text("Close", color = colors.accent)
                }
            }
        )
    }
}

@Composable
fun EffectParamsPanel(
    layer: LayerNode,
    effect: EffectInstance,
    playheadMs: Long,
    onBackToStack: () -> Unit,
    onUpdateParam: (paramId: String, value: EffectParamValue, live: Boolean) -> Unit,
    onEndGesture: () -> Unit,
    onToggleKeyframe: (propertyKey: String, value: KeyframeValue) -> Unit,
    onOpenCurve: (propertyKey: String) -> Unit
) {
    val colors = LocalAiMotionColors.current
    val def = EffectCatalog.byId(effect.effectId)
    val paramDefs = EffectCatalog.paramsFor(effect.effectId)
    var selectedParamId by remember(effect.id) { mutableStateOf(paramDefs.firstOrNull()?.id.orEmpty()) }
    val activeKey = if (selectedParamId.isNotEmpty()) PropertyKeys.effectParam(effect.id, selectedParamId) else ""
    val hasKf = activeKey.isNotEmpty() && layer.keyframes.any {
        it.propertyKey == activeKey && kotlin.math.abs(it.timeMs - playheadMs) < 40L
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(256.dp)
            .background(colors.panel)
    ) {
        LeftToolRail(
            hasKeyframeAtPlayhead = hasKf,
            canCurve = activeKey.isNotEmpty(),
            onBack = onBackToStack,
            onToggleKeyframe = {
                if (activeKey.isNotEmpty()) {
                    val curVal = effect.params[selectedParamId]
                    val kfVal = when (curVal) {
                        is EffectParamValue.FloatVal -> KeyframeValue.NumberValue(
                            KeyframeEvaluator.evalFloat(layer.keyframes, activeKey, playheadMs, curVal.value)
                        )
                        is EffectParamValue.ColorVal -> KeyframeValue.ColorValue(
                            KeyframeEvaluator.evalColor(layer.keyframes, activeKey, playheadMs, curVal.argb)
                        )
                        else -> KeyframeValue.NumberValue(0f)
                    }
                    onToggleKeyframe(activeKey, kfVal)
                }
            },
            onOpenCurve = { if (activeKey.isNotEmpty()) onOpenCurve(activeKey) }
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(effect.displayName, color = colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (def?.supportLevel == EffectSupportLevel.APPROXIMATE) {
                        Surface(shape = RoundedCornerShape(6.dp), color = colors.activeOrange.copy(alpha = 0.2f)) {
                            Text("APPROXIMATE", color = colors.activeOrange, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                }
                Text("Standard", color = colors.accent, fontSize = 11.sp)
            }

            if (paramDefs.isEmpty()) {
                Text("This effect runs automatically with no extra controls.", color = colors.textSecondary, fontSize = 12.sp)
            }

            paramDefs.forEach { pDef ->
                val propKey = PropertyKeys.effectParam(effect.id, pDef.id)
                val paramKfHere = layer.keyframes.any { it.propertyKey == propKey && kotlin.math.abs(it.timeMs - playheadMs) < 40L }
                val currentVal = effect.params[pDef.id]

                when (pDef) {
                    is EffectParamDef.FloatParam -> {
                        val rawVal = (currentVal as? EffectParamValue.FloatVal)?.value ?: pDef.default
                        val evalVal = KeyframeEvaluator.evalFloat(layer.keyframes, propKey, playheadMs, rawVal)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selectedParamId == pDef.id) colors.cardElevated.copy(alpha = 0.65f) else Color.Transparent)
                                .clickable { selectedParamId = pDef.id }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(pDef.label, color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "${"%.2f".format(evalVal)}${if (pDef.unit.isNotEmpty()) " ${pDef.unit}" else ""}",
                                        style = TabularNumberStyle,
                                        color = colors.accent,
                                        fontSize = 12.sp
                                    )
                                    IconButton(
                                        onClick = {
                                            selectedParamId = pDef.id
                                            onToggleKeyframe(propKey, KeyframeValue.NumberValue(evalVal))
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Diamond,
                                            contentDescription = "Keyframe ${pDef.label}",
                                            tint = if (paramKfHere) colors.accent else colors.textSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            TickRulerSlider(
                                value = evalVal,
                                min = pDef.min,
                                max = pDef.max,
                                onValueChangeLive = { v ->
                                    selectedParamId = pDef.id
                                    onUpdateParam(pDef.id, EffectParamValue.FloatVal(v), true)
                                },
                                onDragEnd = onEndGesture,
                                modifier = Modifier.fillMaxWidth().height(34.dp)
                            )
                        }
                    }
                    is EffectParamDef.BoolParam -> {
                        val checked = (currentVal as? EffectParamValue.BoolVal)?.value ?: pDef.default
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(pDef.label, color = colors.textPrimary, fontSize = 13.sp)
                            Switch(
                                checked = checked,
                                onCheckedChange = { onUpdateParam(pDef.id, EffectParamValue.BoolVal(it), false) },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = colors.accent)
                            )
                        }
                    }
                    is EffectParamDef.EnumParam -> {
                        val chosen = (currentVal as? EffectParamValue.EnumVal)?.value ?: pDef.default
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(horizontal = 6.dp)) {
                            Text(pDef.label, color = colors.textSecondary, fontSize = 11.sp)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(pDef.options) { opt ->
                                    val sel = chosen == opt
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (sel) colors.cardElevated else colors.rail,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(1.dp, if (sel) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                                            .clickable { onUpdateParam(pDef.id, EffectParamValue.EnumVal(opt), false) }
                                    ) {
                                        Text(opt, color = if (sel) colors.accent else colors.textPrimary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                                    }
                                }
                            }
                        }
                    }
                    is EffectParamDef.ColorParam -> {
                        val rawCol = (currentVal as? EffectParamValue.ColorVal)?.argb ?: pDef.defaultArgb
                        val col = KeyframeEvaluator.evalColor(layer.keyframes, propKey, playheadMs, rawCol)
                        var showColorWindow by remember(effect.id, pDef.id) { mutableStateOf(false) }
                        val hexText = "#%06X".format(col.toInt() and 0xFFFFFF)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(pDef.label, color = colors.textPrimary, fontSize = 12.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                listOf(0xFFE9CC68L, 0xFF45B0C0L, 0xFFC56F8DL, 0xFFFFFFFFL).forEach { c ->
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(Color(c.toInt()))
                                            .border(2.dp, if (col == c) colors.accent else colors.borderSubtle, CircleShape)
                                            .clickable {
                                                selectedParamId = pDef.id
                                                onUpdateParam(pDef.id, EffectParamValue.ColorVal(c), false)
                                            }
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = colors.cardElevated,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(1.dp, colors.accent.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                                        .clickable {
                                            selectedParamId = pDef.id
                                            showColorWindow = true
                                        }
                                        .testTag("effect_color_window_${pDef.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        CheckerSwatchBox(col, Modifier.size(13.dp).clip(CircleShape))
                                        Text(hexText, style = TabularNumberStyle, color = colors.accent, fontSize = 11.sp)
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        selectedParamId = pDef.id
                                        onToggleKeyframe(propKey, KeyframeValue.ColorValue(col))
                                    },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Diamond,
                                        contentDescription = "Keyframe ${pDef.label}",
                                        tint = if (paramKfHere) colors.accent else colors.textSecondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                        if (showColorWindow) {
                            ColorWindowDialog(
                                initialArgb = col,
                                title = "${effect.displayName} · ${pDef.label}",
                                onDismiss = { showColorWindow = false },
                                onColorCommitted = { picked ->
                                    showColorWindow = false
                                    selectedParamId = pDef.id
                                    onUpdateParam(pDef.id, EffectParamValue.ColorVal(picked), false)
                                }
                            )
                        }
                    }
                    is EffectParamDef.PointParam -> {
                        val pt = (currentVal as? EffectParamValue.PointVal) ?: EffectParamValue.PointVal(pDef.defaultX, pDef.defaultY)
                        Column(modifier = Modifier.padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${pDef.label} (${(pt.x * 100).roundToInt()}%, ${(pt.y * 100).roundToInt()}%)", style = TabularNumberStyle, color = colors.textPrimary, fontSize = 12.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Slider(
                                    value = pt.x,
                                    onValueChange = { nx -> onUpdateParam(pDef.id, EffectParamValue.PointVal(nx, pt.y), true) },
                                    onValueChangeFinished = onEndGesture,
                                    valueRange = 0f..1f,
                                    colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent),
                                    modifier = Modifier.weight(1f)
                                )
                                Slider(
                                    value = pt.y,
                                    onValueChange = { ny -> onUpdateParam(pDef.id, EffectParamValue.PointVal(pt.x, ny), true) },
                                    onValueChangeFinished = onEndGesture,
                                    valueRange = 0f..1f,
                                    colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EffectsLibraryOverlay(
    favouriteIds: Set<String>,
    recentIds: List<String>,
    onToggleFavourite: (String) -> Unit,
    onSelectEffect: (EffectDefinition) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalAiMotionColors.current
    var search by remember { mutableStateOf("") }

    val searchResults = remember(search) {
        if (search.isNotBlank()) EffectCatalog.search(search) else emptyList()
    }
    val historyEffects = remember(recentIds) {
        recentIds.distinct().mapNotNull { EffectCatalog.byId(it) }
    }
    val groupedCategories = remember {
        EffectCategory.entries.mapNotNull { cat ->
            val list = EffectCatalog.byCategory(cat)
            if (list.isEmpty()) null else cat to list
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.gutter)
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.topBar)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize().testTag("effects_library_close")) {
                    Icon(ChromeIcons.Close, contentDescription = "Close Effects Library", tint = colors.textPrimary)
                }
                Text(
                    text = "Effects Library",
                    style = AppText.ScreenTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${EffectCatalog.all.size} effects",
                    style = TabularNumberStyle,
                    color = colors.accent,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(end = 10.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Search Bar
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    leadingIcon = { Icon(TextIcons.Search, contentDescription = null, tint = colors.textSecondary) },
                    trailingIcon = {
                        if (search.isNotEmpty()) {
                            IconButton(onClick = { search = "" }, modifier = Modifier.size(32.dp)) {
                                Icon(ChromeIcons.Close, contentDescription = "Clear search", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    placeholder = { Text("Search ${EffectCatalog.all.size}+ effects…", color = colors.textSecondary, fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.borderSubtle,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("effects_library_search")
                )

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (search.isNotBlank()) {
                        if (searchResults.isEmpty()) {
                            item(key = "__empty_search__") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 36.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "No effects match \"$search\"",
                                        color = colors.textSecondary,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        } else {
                            items(searchResults.chunked(2), key = { row -> "sr_${row.first().id}" }) { rowDefs ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowDefs.forEach { def ->
                                        EffectLibraryCard(
                                            def = def,
                                            isFav = def.id in favouriteIds,
                                            onToggleFav = { onToggleFavourite(def.id) },
                                            onSelect = { onSelectEffect(def) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (rowDefs.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    } else {
                        // 2. History Section
                        item(key = "__history_header__") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Outlined.History, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "History",
                                    color = colors.textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (historyEffects.isNotEmpty()) {
                                    Text(
                                        text = "${historyEffects.size}",
                                        style = TabularNumberStyle,
                                        color = colors.textSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                        item(key = "__history_row__") {
                            if (historyEffects.isEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.panel,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, colors.borderSubtle.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                                ) {
                                    Text(
                                        text = "Recently used effects will appear here",
                                        color = colors.textSecondary,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            } else {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(historyEffects, key = { it.id }) { def ->
                                        CompactEffectChipCard(def = def, onClick = { onSelectEffect(def) })
                                    }
                                }
                            }
                        }

                        // 3. Group-wise Effects Categories
                        groupedCategories.forEach { (category, catEffects) ->
                            item(key = "__cat_header_${category.name}__") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = category.title,
                                        color = colors.textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = colors.rail,
                                        modifier = Modifier.border(1.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                                    ) {
                                        Text(
                                            text = "${catEffects.size}",
                                            style = TabularNumberStyle,
                                            color = colors.textSecondary,
                                            fontSize = 10.sp,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            items(
                                items = catEffects.chunked(2),
                                key = { row -> "${category.name}_${row.first().id}" }
                            ) { rowDefs ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowDefs.forEach { def ->
                                        EffectLibraryCard(
                                            def = def,
                                            isFav = def.id in favouriteIds,
                                            onToggleFav = { onToggleFavourite(def.id) },
                                            onSelect = { onSelectEffect(def) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (rowDefs.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EffectLibraryCard(
    def: EffectDefinition,
    isFav: Boolean,
    onToggleFav: () -> Unit,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiMotionColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.panel,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
            .clickable(onClick = onSelect)
            .testTag("effect_lib_item_${def.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            EffectThumbnail(def = def, modifier = Modifier.fillMaxWidth())
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(PanelIcons.Effects, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                    if (def.isNew) {
                        Surface(shape = RoundedCornerShape(4.dp), color = colors.rulerGreen.copy(alpha = 0.25f)) {
                            Text("NEW", color = colors.rulerGreen, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                        }
                    }
                    if (def.supportLevel == EffectSupportLevel.APPROXIMATE) {
                        Surface(shape = RoundedCornerShape(4.dp), color = colors.activeOrange.copy(alpha = 0.22f)) {
                            Text("APPROX", color = colors.activeOrange, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                        }
                    }
                }
                Icon(
                    imageVector = if (isFav) PanelIcons.StarFilled else PanelIcons.Star,
                    contentDescription = "Favourite",
                    tint = if (isFav) colors.dangerRed else colors.textSecondary,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(onClick = onToggleFav)
                )
            }
            Text(
                text = def.name,
                color = colors.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = def.description,
                color = colors.textSecondary,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 14.sp
            )
        }
    }
}

/**
 * Procedural, catalogue-driven thumbnail. No third-party effect art is bundled: each category
 * gets a deterministic original gradient and glyph drawn with Compose primitives.
 */
@Composable
private fun EffectThumbnail(
    def: EffectDefinition,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiMotionColors.current
    val accentPair = remember(def.category) {
        when (def.category) {
            EffectCategory.COLOR_LIGHT -> colors.accent to colors.activeOrange
            EffectCategory.GLOW_LIGHT -> colors.activeOrange to colors.accent
            EffectCategory.DRAWING_EDGE -> colors.rulerGreen to colors.accent
            EffectCategory.BLUR -> colors.textSecondary to colors.accent
            EffectCategory.DISTORTION_WARP -> colors.accent to colors.textSecondary
            EffectCategory.PROCEDURAL -> colors.rulerGreen to colors.activeOrange
            EffectCategory.THREE_D -> colors.accent to colors.rail
            EffectCategory.MOVE_TRANSFORM -> colors.accent to colors.rulerGreen
            EffectCategory.REPEAT -> colors.textSecondary to colors.rulerGreen
            EffectCategory.MATTE_MASK_KEY -> colors.rail to colors.textSecondary
            EffectCategory.OPACITY_VISIBILITY -> colors.textSecondary to colors.rail
            EffectCategory.TEXT -> colors.accent to colors.cardElevated
            EffectCategory.OTHER -> colors.accent to colors.cardElevated
            EffectCategory.NEW -> colors.rulerGreen to colors.accent
            EffectCategory.AI -> colors.accent to colors.activeOrange
        }
    }
    val seed = remember(def.id) { (def.id.hashCode() and 0x7fffffff) % 97 }
    Box(
        modifier = modifier
            .height(72.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        accentPair.first.copy(alpha = 0.42f),
                        colors.canvasBg,
                        accentPair.second.copy(alpha = 0.30f)
                    )
                )
            )
            .border(1.dp, colors.borderSubtle.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            when (def.category) {
                EffectCategory.BLUR, EffectCategory.OPACITY_VISIBILITY, EffectCategory.MATTE_MASK_KEY -> {
                    repeat(4) { ring ->
                        drawCircle(
                            color = accentPair.first.copy(alpha = 0.85f - ring * 0.16f),
                            radius = h * (0.16f + ring * 0.11f),
                            center = Offset(w * 0.5f, h * 0.5f),
                            style = Stroke(width = 2.2f)
                        )
                    }
                }
                EffectCategory.MOVE_TRANSFORM, EffectCategory.DISTORTION_WARP, EffectCategory.REPEAT -> {
                    repeat(3) { i ->
                        val x = w * (0.22f + i * 0.24f)
                        drawLine(
                            color = accentPair.first.copy(alpha = 0.75f - i * 0.14f),
                            start = Offset(x, h * 0.18f),
                            end = Offset(x + w * 0.12f, h * 0.82f),
                            strokeWidth = 3f
                        )
                    }
                    drawCircle(
                        color = accentPair.second.copy(alpha = 0.8f),
                        radius = h * 0.14f,
                        center = Offset(w * 0.78f, h * 0.5f),
                        style = Stroke(width = 2.4f)
                    )
                }
                else -> {
                    val stars = 3 + seed % 4
                    repeat(stars) { i ->
                        val fx = ((seed * 37 + i * 53) % 100) / 100f
                        val fy = ((seed * 19 + i * 29) % 100) / 100f
                        drawCircle(
                            color = if (i % 2 == 0) accentPair.first.copy(alpha = 0.72f) else accentPair.second.copy(alpha = 0.72f),
                            radius = h * (0.06f + (i % 3) * 0.035f),
                            center = Offset(w * (0.12f + fx * 0.76f), h * (0.16f + fy * 0.68f))
                        )
                    }
                    val wave = Path().apply {
                        moveTo(w * 0.08f, h * 0.68f)
                        cubicTo(w * 0.32f, h * 0.22f, w * 0.62f, h * 1.02f, w * 0.92f, h * 0.36f)
                    }
                    drawPath(
                        path = wave,
                        color = colors.textPrimary.copy(alpha = 0.65f),
                        style = Stroke(width = 2.2f)
                    )
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = colors.panel.copy(alpha = 0.82f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp)
        ) {
            Text(
                text = def.category.title,
                color = colors.textSecondary,
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun CompactEffectChipCard(def: EffectDefinition, onClick: () -> Unit) {
    val colors = LocalAiMotionColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.cardElevated,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(PanelIcons.Effects, contentDescription = null, tint = colors.accent, modifier = Modifier.size(15.dp))
            Text(def.name, color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}
