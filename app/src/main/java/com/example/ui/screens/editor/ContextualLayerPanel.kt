package com.example.ui.screens.editor

import com.example.ui.theme.StudioPalette
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BorderOuter
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.effects.EffectCatalog
import com.example.effects.TimelineOperations
import com.example.model.BlendModeType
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
import com.example.model.PropertyKeys
import com.example.model.ShadowSpec
import com.example.model.StrokeSpec
import com.example.ui.theme.LocalAiMotionColors
import com.example.ui.theme.TabularNumberStyle
import com.example.viewmodel.EditorToolPanel
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

private data class ContextualToolAction(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val highlighted: Boolean = false,
    val testTag: String,
    val onClick: () -> Unit
)

/**
 * Alight Motion-style contextual editing panel displayed directly below the timeline
 * ONLY while a layer is selected and not in multi-selection mode.
 *
 * Switching between layers keeps the panel mounted and swaps tools seamlessly
 * to match the newly selected layer's type without close/reopen flicker.
 */
@Composable
fun ContextualLayerEditingPanel(
    layer: LayerNode,
    playheadMs: Long,
    fps: Int,
    isLockedByAi: Boolean,
    onTrimStart: () -> Unit,
    onSplit: () -> Unit,
    onTrimEnd: () -> Unit,
    onToggleMute: () -> Unit,
    onOpenTool: (EditorToolPanel) -> Unit,
    onEditTextLayer: (LayerNode) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiMotionColors.current
    val haptic = LocalHapticFeedback.current

    val isEditable = !isLockedByAi && !layer.locked
    val supportsAudio = layer.type == LayerType.AUDIO || layer.type == LayerType.VIDEO
    val canTrimStart = isEditable && playheadMs < layer.endTimeMs - TimelineOperations.MIN_LAYER_DURATION_MS
    val canSplit = isEditable &&
        playheadMs in (layer.startTimeMs + TimelineOperations.MIN_LAYER_DURATION_MS)..(layer.endTimeMs - TimelineOperations.MIN_LAYER_DURATION_MS)
    val canTrimEnd = isEditable && playheadMs > layer.startTimeMs + TimelineOperations.MIN_LAYER_DURATION_MS
    val speedModified = abs(layer.speed - 1f) > 0.01f

    val tileBg = if (colors.isLight) colors.cardElevated else colors.rail
    val tileBorder = colors.borderSubtle.copy(alpha = if (colors.isLight) 0.7f else 0.35f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.panel)
            .border(width = 0.75.dp, color = tileBorder, shape = RoundedCornerShape(0.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("contextual_layer_editing_panel"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // ==================== ROW 1: TIMING, TRIM, SPLIT & MUTE BAR ====================
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tileBg)
                .border(0.75.dp, tileBorder, RoundedCornerShape(10.dp)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TimingBarIconButton(
                enabled = isEditable,
                active = speedModified,
                description = "Speed and duration",
                testTag = "ctx_action_speed",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenTool(EditorToolPanel.SPEED)
                },
                modifier = Modifier.weight(1f)
            ) { tint ->
                Icon(
                    imageVector = Icons.Outlined.Speed,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }

            TimingHairline(tileBorder)

            TimingBarIconButton(
                enabled = canTrimStart,
                active = false,
                description = "Trim from beginning",
                testTag = "ctx_action_trim_start",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTrimStart()
                },
                modifier = Modifier.weight(1f)
            ) { tint ->
                TrimGlyph(mode = TrimGlyphMode.TRIM_LEFT, tint = tint)
            }

            TimingHairline(tileBorder)

            TimingBarIconButton(
                enabled = canSplit,
                active = false,
                description = "Split at playhead",
                testTag = "ctx_action_split",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSplit()
                },
                modifier = Modifier.weight(1f)
            ) { tint ->
                TrimGlyph(mode = TrimGlyphMode.SPLIT, tint = tint)
            }

            TimingHairline(tileBorder)

            TimingBarIconButton(
                enabled = canTrimEnd,
                active = false,
                description = "Trim from ending",
                testTag = "ctx_action_trim_end",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTrimEnd()
                },
                modifier = Modifier.weight(1f)
            ) { tint ->
                TrimGlyph(mode = TrimGlyphMode.TRIM_RIGHT, tint = tint)
            }

            TimingHairline(tileBorder)

            TimingBarIconButton(
                enabled = supportsAudio && isEditable,
                active = supportsAudio && layer.audio.muted,
                activeColor = colors.dangerRed,
                description = if (layer.audio.muted) "Unmute" else "Mute",
                testTag = "ctx_action_mute",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleMute()
                },
                modifier = Modifier.weight(1f)
            ) { tint ->
                Icon(
                    imageVector = if (supportsAudio && !layer.audio.muted) {
                        Icons.AutoMirrored.Outlined.VolumeUp
                    } else {
                        Icons.AutoMirrored.Outlined.VolumeOff
                    },
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // ==================== ROWS 2 & 3: LAYER-TYPE CONTEXTUAL TOOL GRID ====================
        val (primaryRow, secondaryRow) = remember(layer.id, layer.type, layer.audio.muted, layer.speed, fps) {
            buildContextualRows(
                layer = layer,
                onOpenTool = onOpenTool,
                onEditTextLayer = onEditTextLayer,
                onToggleMute = onToggleMute
            )
        }

        if (primaryRow.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                primaryRow.forEach { tool ->
                    ContextualGridTile(
                        action = tool,
                        enabled = !isLockedByAi,
                        backgroundColor = tileBg,
                        borderColor = tileBorder,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (secondaryRow.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                secondaryRow.forEach { tool ->
                    ContextualGridTile(
                        action = tool,
                        enabled = !isLockedByAi,
                        backgroundColor = tileBg,
                        borderColor = tileBorder,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

private fun buildContextualRows(
    layer: LayerNode,
    onOpenTool: (EditorToolPanel) -> Unit,
    onEditTextLayer: (LayerNode) -> Unit,
    onToggleMute: () -> Unit
): Pair<List<ContextualToolAction>, List<ContextualToolAction>> {
    return when (layer.type) {
        LayerType.SHAPE -> listOf(
            ContextualToolAction("color", "Color & Fill", Icons.Outlined.FormatColorFill, testTag = "ctx_tool_color") {
                onOpenTool(EditorToolPanel.COLOR_FILL)
            },
            ContextualToolAction("border", "Border & Shadow", Icons.Outlined.BorderOuter, testTag = "ctx_tool_border") {
                onOpenTool(EditorToolPanel.BORDER_SHADOW)
            },
            ContextualToolAction("blend", "Blending & Opacity", Icons.Outlined.Layers, testTag = "ctx_tool_blend") {
                onOpenTool(EditorToolPanel.BLENDING_OPACITY)
            }
        ) to listOf(
            ContextualToolAction("move", "Move & Transform", Icons.Outlined.OpenWith, testTag = "ctx_tool_move") {
                onOpenTool(EditorToolPanel.MOVE_TRANSFORM)
            },
            ContextualToolAction("shape", "Edit Shape", Icons.Outlined.Category, testTag = "ctx_tool_edit_shape") {
                onOpenTool(EditorToolPanel.EDIT_SHAPE)
            },
            ContextualToolAction("presets", "Presets", Icons.Outlined.StarOutline, testTag = "ctx_tool_presets") {
                onOpenTool(EditorToolPanel.PRESETS)
            },
            ContextualToolAction("effects", "Effects", Icons.Outlined.AutoAwesome, testTag = "ctx_tool_effects") {
                onOpenTool(EditorToolPanel.EFFECTS)
            }
        )

        LayerType.TEXT -> listOf(
            ContextualToolAction("color", "Color & Fill", Icons.Outlined.FormatColorFill, testTag = "ctx_tool_color") {
                onOpenTool(EditorToolPanel.COLOR_FILL)
            },
            ContextualToolAction("border", "Border & Shadow", Icons.Outlined.BorderOuter, testTag = "ctx_tool_border") {
                onOpenTool(EditorToolPanel.BORDER_SHADOW)
            },
            ContextualToolAction("blend", "Blending & Opacity", Icons.Outlined.Layers, testTag = "ctx_tool_blend") {
                onOpenTool(EditorToolPanel.BLENDING_OPACITY)
            }
        ) to listOf(
            ContextualToolAction("move", "Move & Transform", Icons.Outlined.OpenWith, testTag = "ctx_tool_move") {
                onOpenTool(EditorToolPanel.MOVE_TRANSFORM)
            },
            ContextualToolAction("text", "Edit Text", Icons.Outlined.Edit, testTag = "ctx_tool_edit_text") {
                onEditTextLayer(layer)
            },
            ContextualToolAction("presets", "Presets", Icons.Outlined.StarOutline, testTag = "ctx_tool_presets") {
                onOpenTool(EditorToolPanel.PRESETS)
            },
            ContextualToolAction("effects", "Effects", Icons.Outlined.AutoAwesome, testTag = "ctx_tool_effects") {
                onOpenTool(EditorToolPanel.EFFECTS)
            }
        )

        LayerType.IMAGE -> listOf(
            ContextualToolAction("border", "Border & Shadow", Icons.Outlined.BorderOuter, testTag = "ctx_tool_border") {
                onOpenTool(EditorToolPanel.BORDER_SHADOW)
            },
            ContextualToolAction("blend", "Blending & Opacity", Icons.Outlined.Layers, testTag = "ctx_tool_blend") {
                onOpenTool(EditorToolPanel.BLENDING_OPACITY)
            }
        ) to listOf(
            ContextualToolAction("move", "Move & Transform", Icons.Outlined.OpenWith, testTag = "ctx_tool_move") {
                onOpenTool(EditorToolPanel.MOVE_TRANSFORM)
            },
            ContextualToolAction("presets", "Presets", Icons.Outlined.StarOutline, testTag = "ctx_tool_presets") {
                onOpenTool(EditorToolPanel.PRESETS)
            },
            ContextualToolAction("effects", "Effects", Icons.Outlined.AutoAwesome, testTag = "ctx_tool_effects") {
                onOpenTool(EditorToolPanel.EFFECTS)
            }
        )

        LayerType.VIDEO -> listOf(
            ContextualToolAction("border", "Border & Shadow", Icons.Outlined.BorderOuter, testTag = "ctx_tool_border") {
                onOpenTool(EditorToolPanel.BORDER_SHADOW)
            },
            ContextualToolAction("blend", "Blending & Opacity", Icons.Outlined.Layers, testTag = "ctx_tool_blend") {
                onOpenTool(EditorToolPanel.BLENDING_OPACITY)
            }
        ) to listOf(
            ContextualToolAction("move", "Move & Transform", Icons.Outlined.OpenWith, testTag = "ctx_tool_move") {
                onOpenTool(EditorToolPanel.MOVE_TRANSFORM)
            },
            ContextualToolAction("audio", "Audio", Icons.Outlined.GraphicEq, testTag = "ctx_tool_audio") {
                onOpenTool(EditorToolPanel.AUDIO_EDIT)
            },
            ContextualToolAction("presets", "Presets", Icons.Outlined.StarOutline, testTag = "ctx_tool_presets") {
                onOpenTool(EditorToolPanel.PRESETS)
            },
            ContextualToolAction("effects", "Effects", Icons.Outlined.AutoAwesome, testTag = "ctx_tool_effects") {
                onOpenTool(EditorToolPanel.EFFECTS)
            }
        )

        LayerType.AUDIO -> listOf(
            ContextualToolAction("volume", "Volume & Fade", Icons.Outlined.GraphicEq, testTag = "ctx_tool_audio") {
                onOpenTool(EditorToolPanel.AUDIO_EDIT)
            },
            ContextualToolAction(
                id = "speed",
                label = "Speed ${String.format("%.1fx", layer.speed)}",
                icon = Icons.Outlined.Speed,
                highlighted = abs(layer.speed - 1f) > 0.01f,
                testTag = "ctx_tool_speed"
            ) {
                onOpenTool(EditorToolPanel.SPEED)
            },
            ContextualToolAction(
                id = "mute",
                label = if (layer.audio.muted) "Unmute" else "Mute",
                icon = if (layer.audio.muted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                highlighted = layer.audio.muted,
                testTag = "ctx_tool_mute_toggle"
            ) {
                onToggleMute()
            }
        ) to emptyList()

        LayerType.VECTOR -> listOf(
            ContextualToolAction("color", "Color & Fill", Icons.Outlined.FormatColorFill, testTag = "ctx_tool_color") {
                onOpenTool(EditorToolPanel.COLOR_FILL)
            },
            ContextualToolAction("border", "Border & Shadow", Icons.Outlined.BorderOuter, testTag = "ctx_tool_border") {
                onOpenTool(EditorToolPanel.BORDER_SHADOW)
            },
            ContextualToolAction("blend", "Blending & Opacity", Icons.Outlined.Layers, testTag = "ctx_tool_blend") {
                onOpenTool(EditorToolPanel.BLENDING_OPACITY)
            }
        ) to listOf(
            ContextualToolAction("move", "Move & Transform", Icons.Outlined.OpenWith, testTag = "ctx_tool_move") {
                onOpenTool(EditorToolPanel.MOVE_TRANSFORM)
            },
            ContextualToolAction("presets", "Presets", Icons.Outlined.StarOutline, testTag = "ctx_tool_presets") {
                onOpenTool(EditorToolPanel.PRESETS)
            },
            ContextualToolAction("effects", "Effects", Icons.Outlined.AutoAwesome, testTag = "ctx_tool_effects") {
                onOpenTool(EditorToolPanel.EFFECTS)
            }
        )

        LayerType.GROUP -> listOf(
            ContextualToolAction("blend", "Blending & Opacity", Icons.Outlined.Layers, testTag = "ctx_tool_blend") {
                onOpenTool(EditorToolPanel.BLENDING_OPACITY)
            },
            ContextualToolAction("effects", "Effects", Icons.Outlined.AutoAwesome, testTag = "ctx_tool_effects") {
                onOpenTool(EditorToolPanel.EFFECTS)
            }
        ) to listOf(
            ContextualToolAction("move", "Move & Transform", Icons.Outlined.OpenWith, testTag = "ctx_tool_move") {
                onOpenTool(EditorToolPanel.MOVE_TRANSFORM)
            },
            ContextualToolAction("presets", "Presets", Icons.Outlined.StarOutline, testTag = "ctx_tool_presets") {
                onOpenTool(EditorToolPanel.PRESETS)
            }
        )

        LayerType.NULL -> listOf(
            ContextualToolAction("move", "Move & Transform", Icons.Outlined.OpenWith, testTag = "ctx_tool_move") {
                onOpenTool(EditorToolPanel.MOVE_TRANSFORM)
            },
            ContextualToolAction("speed", "Speed & Duration", Icons.Outlined.Schedule, testTag = "ctx_tool_speed") {
                onOpenTool(EditorToolPanel.SPEED)
            }
        ) to emptyList()

        LayerType.CAMERA -> listOf(
            ContextualToolAction("move", "Move & Transform", Icons.Outlined.OpenWith, testTag = "ctx_tool_move") {
                onOpenTool(EditorToolPanel.MOVE_TRANSFORM)
            },
            ContextualToolAction("effects", "Effects", Icons.Outlined.AutoAwesome, testTag = "ctx_tool_effects") {
                onOpenTool(EditorToolPanel.EFFECTS)
            },
            ContextualToolAction("speed", "Speed & Duration", Icons.Outlined.Schedule, testTag = "ctx_tool_speed") {
                onOpenTool(EditorToolPanel.SPEED)
            }
        ) to emptyList()
    }
}

@Composable
private fun TimingHairline(color: Color) {
    Box(
        modifier = Modifier
            .width(1.dp)
            .fillMaxHeight(0.62f)
            .background(color)
    )
}

@Composable
private fun TimingBarIconButton(
    enabled: Boolean,
    active: Boolean,
    activeColor: Color? = null,
    description: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconContent: @Composable (Color) -> Unit
) {
    val colors = LocalAiMotionColors.current
    val resolvedTint = when {
        !enabled -> colors.textMuted.copy(alpha = 0.35f)
        active -> activeColor ?: colors.accent
        else -> colors.textPrimary
    }
    Box(
        modifier = modifier
            .fillMaxHeight()
            .minimumInteractiveComponentSize()
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true),
                onClick = onClick
            )
            .semantics { contentDescription = description }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        iconContent(resolvedTint)
    }
}

private enum class TrimGlyphMode { TRIM_LEFT, SPLIT, TRIM_RIGHT }

@Composable
private fun TrimGlyph(mode: TrimGlyphMode, tint: Color) {
    Canvas(modifier = Modifier.size(width = 26.dp, height = 20.dp)) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val stroke = 1.8.dp.toPx()
        val gap = 3.2.dp.toPx()
        val dash = PathEffect.dashPathEffect(floatArrayOf(2.5.dp.toPx(), 2.dp.toPx()))
        val boxTop = 3.dp.toPx()
        val boxBot = h - 3.dp.toPx()

        // Vertical playhead cut line
        drawLine(
            color = tint,
            start = Offset(cx, 0.5.dp.toPx()),
            end = Offset(cx, h - 0.5.dp.toPx()),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )

        val leftEffect = if (mode == TrimGlyphMode.TRIM_LEFT) dash else null
        val rightEffect = if (mode == TrimGlyphMode.TRIM_RIGHT) dash else null

        // Left clip bracket
        val lx = cx - gap
        drawLine(tint, Offset(1.dp.toPx(), boxTop), Offset(lx, boxTop), stroke, StrokeCap.Round, pathEffect = leftEffect)
        drawLine(tint, Offset(1.dp.toPx(), boxBot), Offset(lx, boxBot), stroke, StrokeCap.Round, pathEffect = leftEffect)
        drawLine(tint, Offset(lx, boxTop), Offset(lx, boxBot), stroke, StrokeCap.Round)

        // Right clip bracket
        val rx = cx + gap
        drawLine(tint, Offset(rx, boxTop), Offset(w - 1.dp.toPx(), boxTop), stroke, StrokeCap.Round, pathEffect = rightEffect)
        drawLine(tint, Offset(rx, boxBot), Offset(w - 1.dp.toPx(), boxBot), stroke, StrokeCap.Round, pathEffect = rightEffect)
        drawLine(tint, Offset(rx, boxTop), Offset(rx, boxBot), stroke, StrokeCap.Round)
    }
}

@Composable
private fun ContextualGridTile(
    action: ContextualToolAction,
    enabled: Boolean,
    backgroundColor: Color,
    borderColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiMotionColors.current
    val shape = RoundedCornerShape(10.dp)
    val bgColor by animateColorAsState(
        targetValue = if (action.highlighted) colors.accent.copy(alpha = 0.16f) else backgroundColor,
        animationSpec = tween(140),
        label = "ctxTileBg"
    )
    val iconColor = if (action.highlighted) colors.accent else colors.textPrimary
    val labelColor = if (action.highlighted) colors.accent else colors.textSecondary

    Column(
        modifier = modifier
            .height(66.dp)
            .clip(shape)
            .background(bgColor)
            .border(
                width = if (action.highlighted) 1.dp else 0.75.dp,
                color = if (action.highlighted) colors.accent.copy(alpha = 0.7f) else borderColor,
                shape = shape
            )
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true),
                onClick = action.onClick
            )
            .padding(horizontal = 4.dp, vertical = 7.dp)
            .testTag(action.testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = action.icon,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = action.label,
            color = labelColor,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ==================== FUNCTIONAL SPEED & DURATION PANEL ====================
@Composable
fun SpeedTimingPanel(
    layer: LayerNode,
    projectDurationMs: Long,
    fps: Int,
    onClose: () -> Unit,
    onSetSpeed: (Float, Boolean) -> Unit,
    onSetDurationEnd: (Long) -> Unit,
    onToggleMute: () -> Unit,
    onEndGesture: () -> Unit
) {
    val colors = LocalAiMotionColors.current
    val supportsAudio = layer.type == LayerType.AUDIO || layer.type == LayerType.VIDEO
    val spanMs = (layer.endTimeMs - layer.startTimeMs).coerceAtLeast(TimelineOperations.MIN_LAYER_DURATION_MS)
    val presets = listOf(0.5f, 0.75f, 1f, 1.5f, 2f, 3f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(224.dp)
            .background(colors.panel)
            .testTag("speed_timing_panel")
    ) {
        // Left navigation rail matching other tool panels
        Column(
            modifier = Modifier
                .width(56.dp)
                .fillMaxHeight()
                .background(colors.rail)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("speed_panel_back")
            ) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
            }
            IconButton(
                onClick = { onSetSpeed(1f, false) },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("speed_panel_reset")
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Reset speed to 1x", tint = colors.accent)
            }
            if (supportsAudio) {
                IconButton(
                    onClick = onToggleMute,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("speed_panel_mute")
                ) {
                    Icon(
                        imageVector = if (layer.audio.muted) {
                            Icons.AutoMirrored.Outlined.VolumeOff
                        } else {
                            Icons.AutoMirrored.Outlined.VolumeUp
                        },
                        contentDescription = "Toggle mute",
                        tint = if (layer.audio.muted) colors.dangerRed else colors.accent
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Speed & Duration",
                    color = colors.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = String.format("%.2fx", layer.speed),
                    style = TabularNumberStyle,
                    color = colors.accent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Real speed slider (0.25x..4.0x)
            Slider(
                value = layer.speed.coerceIn(0.25f, 4f),
                onValueChange = { v -> onSetSpeed(v, true) },
                onValueChangeFinished = onEndGesture,
                valueRange = 0.25f..4f,
                colors = SliderDefaults.colors(
                    thumbColor = colors.accent,
                    activeTrackColor = colors.accent,
                    inactiveTrackColor = colors.borderSubtle
                ),
                modifier = Modifier.fillMaxWidth().testTag("speed_slider")
            )

            // Quick speed presets
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(presets) { preset ->
                    val selected = abs(layer.speed - preset) < 0.03f
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) colors.accent else colors.cardElevated,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSetSpeed(preset, false) }
                            .testTag("speed_preset_$preset")
                    ) {
                        Text(
                            text = if (preset == preset.toInt().toFloat()) "${preset.toInt()}x" else "${preset}x",
                            style = TabularNumberStyle,
                            color = if (selected) colors.onAccent else colors.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Duration readout and steppers
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Clip Duration", color = colors.textSecondary, fontSize = 11.sp)
                    Text(
                        text = "${formatTimecode(spanMs, fps)} (${formatTimecode(layer.startTimeMs, fps)} → ${formatTimecode(layer.endTimeMs, fps)})",
                        style = TabularNumberStyle,
                        color = colors.textPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.cardElevated,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                val nextEnd = (layer.endTimeMs - 500L).coerceAtLeast(layer.startTimeMs + TimelineOperations.MIN_LAYER_DURATION_MS)
                                onSetDurationEnd(nextEnd)
                            }
                            .testTag("duration_minus_btn")
                    ) {
                        Text(
                            "-0.5s",
                            style = TabularNumberStyle,
                            color = colors.textPrimary,
                            fontSize = 11.5.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.cardElevated,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                val nextEnd = (layer.endTimeMs + 500L).coerceAtMost(projectDurationMs.coerceAtLeast(layer.endTimeMs))
                                onSetDurationEnd(nextEnd)
                            }
                            .testTag("duration_plus_btn")
                    ) {
                        Text(
                            "+0.5s",
                            style = TabularNumberStyle,
                            color = colors.textPrimary,
                            fontSize = 11.5.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

// ==================== FUNCTIONAL PRESETS PANEL ====================
private data class LayerPresetItem(
    val id: String,
    val label: String,
    val subtitle: String,
    val swatchColor: Color,
    val apply: (LayerNode, Long) -> LayerNode
)

@Composable
fun LayerPresetsPanel(
    layer: LayerNode,
    playheadMs: Long,
    onClose: () -> Unit,
    onApplyPreset: ((LayerNode) -> LayerNode) -> Unit
) {
    val colors = LocalAiMotionColors.current
    val haptic = LocalHapticFeedback.current
    val canStyle = layer.type == LayerType.SHAPE || layer.type == LayerType.TEXT ||
        layer.type == LayerType.IMAGE || layer.type == LayerType.VIDEO || layer.type == LayerType.VECTOR
    var selectedTab by remember(layer.id) { mutableIntStateOf(0) } // 0 = Motion, 1 = Style

    val motionPresets = remember {
        listOf(
            LayerPresetItem("pop_in", "Pop In", "Scale bounce", StudioPalette.LayerBlue) { l, t ->
                val endT = (t + 450L).coerceAtMost(l.endTimeMs)
                val kfs = listOf(
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.SCALE_X, t, KeyframeValue.NumberValue(0.1f), EasingSpec(EasingPreset.OVERSHOOT)),
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.SCALE_Y, t, KeyframeValue.NumberValue(0.1f), EasingSpec(EasingPreset.OVERSHOOT)),
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.SCALE_X, endT, KeyframeValue.NumberValue(1f), EasingSpec(EasingPreset.EASE_OUT)),
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.SCALE_Y, endT, KeyframeValue.NumberValue(1f), EasingSpec(EasingPreset.EASE_OUT))
                )
                l.copy(keyframes = l.keyframes.filterNot { it.propertyKey in listOf(PropertyKeys.SCALE_X, PropertyKeys.SCALE_Y) } + kfs)
            },
            LayerPresetItem("fade_in", "Fade In", "Opacity 0→1", StudioPalette.LayerGray) { l, t ->
                val endT = (t + 600L).coerceAtMost(l.endTimeMs)
                val kfs = listOf(
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.OPACITY, t, KeyframeValue.NumberValue(0f), EasingSpec(EasingPreset.EASE_OUT)),
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.OPACITY, endT, KeyframeValue.NumberValue(1f), EasingSpec(EasingPreset.EASE_OUT))
                )
                l.copy(keyframes = l.keyframes.filterNot { it.propertyKey == PropertyKeys.OPACITY } + kfs)
            },
            LayerPresetItem("slide_up", "Slide Up", "Smooth rise", StudioPalette.LayerAmber) { l, t ->
                val endT = (t + 550L).coerceAtMost(l.endTimeMs)
                val kfs = listOf(
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.Y, t, KeyframeValue.NumberValue(l.y + 240f), EasingSpec(EasingPreset.EASE_OUT)),
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.Y, endT, KeyframeValue.NumberValue(l.y), EasingSpec(EasingPreset.EASE_OUT))
                )
                l.copy(keyframes = l.keyframes.filterNot { it.propertyKey == PropertyKeys.Y } + kfs)
            },
            LayerPresetItem("spin", "Spin 360°", "Full turn", StudioPalette.LayerBlue) { l, t ->
                val endT = (t + 1000L).coerceAtMost(l.endTimeMs)
                val kfs = listOf(
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.ROTATION_Z, t, KeyframeValue.NumberValue(0f), EasingSpec(EasingPreset.EASE_IN_OUT)),
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.ROTATION_Z, endT, KeyframeValue.NumberValue(360f), EasingSpec(EasingPreset.EASE_IN_OUT))
                )
                l.copy(keyframes = l.keyframes.filterNot { it.propertyKey == PropertyKeys.ROTATION_Z } + kfs)
            },
            LayerPresetItem("pulse", "Pulse Beat", "Scale rhythm", StudioPalette.LayerRed) { l, t ->
                val midT = (t + 220L).coerceAtMost(l.endTimeMs)
                val endT = (t + 520L).coerceAtMost(l.endTimeMs)
                val kfs = listOf(
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.SCALE_X, t, KeyframeValue.NumberValue(1f), EasingSpec(EasingPreset.EASE_OUT)),
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.SCALE_Y, t, KeyframeValue.NumberValue(1f), EasingSpec(EasingPreset.EASE_OUT)),
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.SCALE_X, midT, KeyframeValue.NumberValue(1.25f), EasingSpec(EasingPreset.EASE_IN_OUT)),
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.SCALE_Y, midT, KeyframeValue.NumberValue(1.25f), EasingSpec(EasingPreset.EASE_IN_OUT)),
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.SCALE_X, endT, KeyframeValue.NumberValue(1f), EasingSpec(EasingPreset.EASE_IN)),
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.SCALE_Y, endT, KeyframeValue.NumberValue(1f), EasingSpec(EasingPreset.EASE_IN))
                )
                l.copy(keyframes = l.keyframes.filterNot { it.propertyKey in listOf(PropertyKeys.SCALE_X, PropertyKeys.SCALE_Y) } + kfs)
            },
            LayerPresetItem("bounce_drop", "Bounce Drop", "Gravity drop", StudioPalette.LayerGreen) { l, t ->
                val endT = (t + 800L).coerceAtMost(l.endTimeMs)
                val kfs = listOf(
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.Y, t, KeyframeValue.NumberValue(l.y - 300f), EasingSpec(EasingPreset.BOUNCE)),
                    Keyframe(UUID.randomUUID().toString(), PropertyKeys.Y, endT, KeyframeValue.NumberValue(l.y), EasingSpec(EasingPreset.BOUNCE))
                )
                l.copy(keyframes = l.keyframes.filterNot { it.propertyKey == PropertyKeys.Y } + kfs)
            }
        )
    }

    val stylePresets = remember {
        listOf(
            LayerPresetItem("sunset_grad", "Sunset", "Warm gradient", StudioPalette.LayerAmber) { l, _ ->
                if (l.type == LayerType.IMAGE || l.type == LayerType.VIDEO) l else l.copy(
                    fill = FillSpec(
                        type = FillType.GRADIENT,
                        gradientType = GradientType.LINEAR,
                        gradientAngleDeg = 135f,
                        gradientStops = listOf(GradientStop(0f, 0xFFFF5E62), GradientStop(1f, 0xFFFF9966))
                    )
                )
            },
            LayerPresetItem("neon_glow", "Neon Glow", "Stroke + glow", StudioPalette.LayerBlue) { l, _ ->
                val glowDef = EffectCatalog.byId("beat_glow")
                val nextEffects = if (glowDef != null && l.effects.none { it.effectId == glowDef.id }) {
                    val inst = glowDef.createInstance().let { e ->
                        e.copy(params = e.params + ("intensity" to EffectParamValue.FloatVal(0.9f)))
                    }
                    l.effects + inst
                } else l.effects
                l.copy(
                    stroke = StrokeSpec(enabled = true, colorArgb = 0xFF00E5FF, width = 6f),
                    shadow = ShadowSpec(enabled = true, colorArgb = 0xAA00E5FF, blurRadius = 28f, offsetY = 0f),
                    effects = nextEffects
                )
            },
            LayerPresetItem("soft_shadow", "Elevated", "Clean shadow", StudioPalette.LayerGray) { l, _ ->
                l.copy(
                    shadow = ShadowSpec(enabled = true, colorArgb = 0xBB000000, blurRadius = 32f, offsetX = 0f, offsetY = 14f)
                )
            },
            LayerPresetItem("crisp_border", "Crisp Frame", "White stroke", StudioPalette.TextPrimary) { l, _ ->
                l.copy(
                    stroke = StrokeSpec(enabled = true, colorArgb = 0xFFFFFFFF, width = 8f, borderInside = true)
                )
            },
            LayerPresetItem("ocean_grad", "Ocean", "Teal gradient", StudioPalette.LayerBlue) { l, _ ->
                if (l.type == LayerType.IMAGE || l.type == LayerType.VIDEO) l else l.copy(
                    fill = FillSpec(
                        type = FillType.GRADIENT,
                        gradientType = GradientType.LINEAR,
                        gradientAngleDeg = 45f,
                        gradientStops = listOf(GradientStop(0f, 0xFF00B4DB), GradientStop(1f, 0xFF0083B0))
                    )
                )
            },
            LayerPresetItem("glass_blend", "Glass", "Soft overlay", StudioPalette.LayerBlue) { l, _ ->
                l.copy(
                    opacity = 0.72f,
                    blendMode = BlendModeType.SCREEN,
                    stroke = StrokeSpec(enabled = true, colorArgb = 0x88FFFFFF, width = 3f)
                )
            }
        )
    }

    val activeItems = if (selectedTab == 1 && canStyle) stylePresets else motionPresets

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(224.dp)
            .background(colors.panel)
            .testTag("layer_presets_panel")
    ) {
        Column(
            modifier = Modifier
                .width(56.dp)
                .fillMaxHeight()
                .background(colors.rail)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("presets_panel_back")
            ) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
            }
            IconButton(
                onClick = { selectedTab = 0 },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("presets_tab_motion")
            ) {
                Icon(
                    Icons.Outlined.Animation,
                    contentDescription = "Motion presets",
                    tint = if (selectedTab == 0) colors.accent else colors.textSecondary
                )
            }
            if (canStyle) {
                IconButton(
                    onClick = { selectedTab = 1 },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("presets_tab_style")
                ) {
                    Icon(
                        Icons.Outlined.Palette,
                        contentDescription = "Style presets",
                        tint = if (selectedTab == 1) colors.accent else colors.textSecondary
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (selectedTab == 1 && canStyle) "Style Presets" else "Motion Presets",
                    color = colors.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (selectedTab == 0 && layer.keyframes.isNotEmpty()) {
                    Text(
                        text = "Clear Motion",
                        color = colors.dangerRed,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onApplyPreset { it.copy(keyframes = emptyList()) } }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 96.dp),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 4.dp)
            ) {
                items(activeItems, key = { it.id }) { preset ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.cardElevated,
                        modifier = Modifier
                            .height(68.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(0.75.dp, colors.borderSubtle.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onApplyPreset { l -> preset.apply(l, playheadMs) }
                            }
                            .testTag("preset_card_${preset.id}")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(preset.swatchColor)
                            )
                            Column {
                                Text(
                                    text = preset.label,
                                    color = colors.textPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = preset.subtitle,
                                    color = colors.textSecondary,
                                    fontSize = 9.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
