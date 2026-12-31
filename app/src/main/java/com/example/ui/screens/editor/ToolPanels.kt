package com.example.ui.screens.editor

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BorderOuter
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.Diamond
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.WbShade
import androidx.compose.material.icons.outlined.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.effects.KeyframeEvaluator
import com.example.effects.TimelineOperations
import com.example.model.BlendModeType
import com.example.model.EasingPreset
import com.example.model.EasingSpec
import com.example.model.FillType
import com.example.model.GradientStop
import com.example.model.GradientType
import com.example.model.KeyframeValue
import com.example.model.LayerNode
import com.example.model.PatternKind
import com.example.model.PropertyKeys
import com.example.model.ShapeType
import com.example.model.StrokeCapStyle
import com.example.model.StrokeJoinStyle
import com.example.ui.components.IosAnchoredPopupMenu
import com.example.ui.components.IosMenuItem
import com.example.ui.components.IosMenuSection
import com.example.ui.theme.LocalAiMotionColors
import com.example.ui.theme.TabularNumberStyle
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun LeftToolRail(
    hasKeyframeAtPlayhead: Boolean,
    canCurve: Boolean,
    onBack: () -> Unit,
    onToggleKeyframe: () -> Unit,
    onOpenCurve: () -> Unit,
    onCopyKeyframes: (() -> Unit)? = null,
    onPasteKeyframes: (() -> Unit)? = null,
    onMirrorKeyframes: (() -> Unit)? = null
) {
    val colors = LocalAiMotionColors.current
    var showOverflow by remember { mutableStateOf(false) }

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
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("tool_rail_back")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.textPrimary
                )
            }
            IconButton(
                onClick = onToggleKeyframe,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(if (hasKeyframeAtPlayhead) colors.accent.copy(alpha = 0.16f) else Color.Transparent)
                    .testTag("tool_rail_keyframe")
            ) {
                Icon(
                    imageVector = if (hasKeyframeAtPlayhead) Icons.Filled.Diamond else Icons.Outlined.Diamond,
                    contentDescription = if (hasKeyframeAtPlayhead) "Remove keyframe" else "Add keyframe",
                    tint = if (hasKeyframeAtPlayhead) colors.accent else colors.textSecondary
                )
            }
            if (canCurve) {
                IconButton(
                    onClick = onOpenCurve,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("tool_rail_curve")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ShowChart,
                        contentDescription = "Easing curve editor",
                        tint = colors.textSecondary
                    )
                }
            }
        }

        if (onCopyKeyframes != null || onPasteKeyframes != null) {
            Box {
                IconButton(
                    onClick = { showOverflow = true },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreHoriz,
                        contentDescription = "Keyframe options",
                        tint = colors.textSecondary
                    )
                }
                if (showOverflow) {
                    val kfItems = buildList {
                        onCopyKeyframes?.let { cb ->
                            add(IosMenuItem("Copy Keyframes", icon = Icons.Outlined.ContentCopy, onClick = cb))
                        }
                        onPasteKeyframes?.let { cb ->
                            add(IosMenuItem("Paste Keyframes", icon = Icons.Outlined.ContentPaste, onClick = cb))
                        }
                        onMirrorKeyframes?.let { cb ->
                            add(IosMenuItem("Mirror Curve", icon = Icons.Outlined.Flip, onClick = cb))
                        }
                    }
                    IosAnchoredPopupMenu(
                        title = "Keyframes",
                        preferAbove = true,
                        menuWidth = 178.dp,
                        sections = listOf(IosMenuSection(columns = 1, items = kfItems)),
                        onDismiss = { showOverflow = false }
                    )
                }
            }
        }
    }
}

@Composable
fun TickRulerSlider(
    value: Float,
    min: Float,
    max: Float,
    sensitivity: Float = 1f,
    onValueChangeLive: (Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiMotionColors.current
    val currentValue by rememberUpdatedState(value)
    var latestVal by remember { mutableFloatStateOf(value) }

    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.rail)
            .pointerInput(min, max, sensitivity) {
                detectDragGestures(
                    onDragStart = {
                        latestVal = currentValue
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val range = (max - min).coerceAtLeast(0.001f)
                        val deltaRatio = dragAmount.x / (size.width.toFloat().coerceAtLeast(120f))
                        // Alight Motion physics: drag left -> ruler moves left -> value increases; drag right -> value decreases
                        val deltaVal = -deltaRatio * range * sensitivity
                        latestVal = (latestVal + deltaVal).coerceIn(min, max)
                        onValueChangeLive(latestVal)
                    },
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val tickCount = 36
            val stepPx = size.width / tickCount
            val norm = ((value - min) / (max - min).coerceAtLeast(0.001f)).coerceIn(0f, 1f)
            val phase = -norm * size.width * 1.5f
            for (i in 0..tickCount) {
                val rawX = i * stepPx + phase
                val x = ((rawX % size.width) + size.width) % size.width
                val isMajor = i % 6 == 0
                val hRatio = if (isMajor) 0.58f else 0.34f
                val top = size.height * (1f - hRatio) * 0.5f
                drawLine(
                    color = if (isMajor) Color(0x66FFFFFF) else Color(0x33FFFFFF),
                    start = Offset(x, top),
                    end = Offset(x, size.height - top),
                    strokeWidth = if (isMajor) 2f else 1.2f
                )
            }
            // Center gold needle
            val cx = size.width * 0.5f
            drawLine(
                color = colors.accent,
                start = Offset(cx, 2f),
                end = Offset(cx, size.height - 2f),
                strokeWidth = 3.5f,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun MoveTransformPanel(
    layer: LayerNode,
    playheadMs: Long,
    onClose: () -> Unit,
    onMutateCommitted: ((LayerNode) -> LayerNode) -> Unit,
    onSetAnimatedFloats: (Map<String, Float>, Boolean) -> Unit,
    onEndGesture: () -> Unit,
    onToggleKeyframes: (List<Pair<String, KeyframeValue>>) -> Unit,
    onOpenCurve: (String) -> Unit,
    onCopyKf: (String) -> Unit,
    onPasteKf: (String) -> Unit,
    onMirrorKf: (String) -> Unit
) {
    val colors = LocalAiMotionColors.current
    var tab by remember { mutableIntStateOf(0) } // 0=Move, 1=Rotate, 2=Scale, 3=Skew
    var aspectLinked by remember { mutableStateOf(true) }

    val activePropKey = when (tab) {
        0 -> PropertyKeys.X
        1 -> PropertyKeys.ROTATION_Z
        2 -> PropertyKeys.SCALE_X
        else -> PropertyKeys.SKEW_X
    }
    val tabPropKeys = when (tab) {
        0 -> listOf(PropertyKeys.X, PropertyKeys.Y)
        1 -> listOf(PropertyKeys.ROTATION_Z)
        2 -> if (aspectLinked) listOf(PropertyKeys.SCALE_X, PropertyKeys.SCALE_Y) else listOf(PropertyKeys.SCALE_X, PropertyKeys.SCALE_Y)
        else -> listOf(PropertyKeys.SKEW_X, PropertyKeys.SKEW_Y)
    }
    val hasKfAtPlayhead = TimelineOperations.hasAnyKeyframeNear(layer, tabPropKeys, playheadMs)

    val evalX = KeyframeEvaluator.evalFloat(layer.keyframes, PropertyKeys.X, playheadMs, layer.x)
    val evalY = KeyframeEvaluator.evalFloat(layer.keyframes, PropertyKeys.Y, playheadMs, layer.y)
    val evalZ = KeyframeEvaluator.evalFloat(layer.keyframes, PropertyKeys.Z, playheadMs, layer.z)
    val evalRot = KeyframeEvaluator.evalFloat(layer.keyframes, PropertyKeys.ROTATION_Z, playheadMs, layer.rotationZ)
    val evalSx = KeyframeEvaluator.evalFloat(layer.keyframes, PropertyKeys.SCALE_X, playheadMs, layer.scaleX)
    val evalSy = KeyframeEvaluator.evalFloat(layer.keyframes, PropertyKeys.SCALE_Y, playheadMs, layer.scaleY)
    val evalSkx = KeyframeEvaluator.evalFloat(layer.keyframes, PropertyKeys.SKEW_X, playheadMs, layer.skewX)
    val evalSky = KeyframeEvaluator.evalFloat(layer.keyframes, PropertyKeys.SKEW_Y, playheadMs, layer.skewY)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(238.dp)
            .background(colors.panel)
    ) {
        LeftToolRail(
            hasKeyframeAtPlayhead = hasKfAtPlayhead,
            canCurve = true,
            onBack = onClose,
            onToggleKeyframe = {
                val entries = when (tab) {
                    0 -> listOf(
                        PropertyKeys.X to KeyframeValue.NumberValue(evalX),
                        PropertyKeys.Y to KeyframeValue.NumberValue(evalY)
                    )
                    1 -> listOf(
                        PropertyKeys.ROTATION_Z to KeyframeValue.NumberValue(evalRot)
                    )
                    2 -> if (aspectLinked) {
                        listOf(
                            PropertyKeys.SCALE_X to KeyframeValue.NumberValue(evalSx),
                            PropertyKeys.SCALE_Y to KeyframeValue.NumberValue(evalSy)
                        )
                    } else {
                        listOf(PropertyKeys.SCALE_X to KeyframeValue.NumberValue(evalSx))
                    }
                    else -> listOf(
                        PropertyKeys.SKEW_X to KeyframeValue.NumberValue(evalSkx),
                        PropertyKeys.SKEW_Y to KeyframeValue.NumberValue(evalSky)
                    )
                }
                onToggleKeyframes(entries)
            },
            onOpenCurve = { onOpenCurve(activePropKey) },
            onCopyKeyframes = { onCopyKf(activePropKey) },
            onPasteKeyframes = { onPasteKf(activePropKey) },
            onMirrorKeyframes = { onMirrorKf(activePropKey) }
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(12.dp)
        ) {
            when (tab) {
                0 -> {
                    val curEvalX by rememberUpdatedState(evalX)
                    val curEvalY by rememberUpdatedState(evalY)
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "X ${evalX.roundToInt()}  Y ${evalY.roundToInt()}  Z ${evalZ.roundToInt()}",
                                style = TabularNumberStyle,
                                color = colors.textSecondary,
                                fontSize = 12.sp
                            )
                            Text(
                                text = "Reset",
                                color = colors.accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        onSetAnimatedFloats(
                                            mapOf(PropertyKeys.X to 540f, PropertyKeys.Y to 960f, PropertyKeys.Z to 0f),
                                            false
                                        )
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        var dragX by remember(layer.id) { mutableFloatStateOf(evalX) }
                        var dragY by remember(layer.id) { mutableFloatStateOf(evalY) }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.rail)
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                .pointerInput(layer.id) {
                                    detectDragGestures(
                                        onDragStart = {
                                            dragX = curEvalX
                                            dragY = curEvalY
                                        },
                                        onDrag = { change, drag ->
                                            change.consume()
                                            dragX = (dragX + drag.x * 1.6f).coerceIn(-2000f, 4000f)
                                            dragY = (dragY + drag.y * 1.6f).coerceIn(-2000f, 4000f)
                                            onSetAnimatedFloats(mapOf(PropertyKeys.X to dragX, PropertyKeys.Y to dragY), true)
                                        },
                                        onDragEnd = onEndGesture,
                                        onDragCancel = onEndGesture
                                    )
                                }
                                .testTag("move_swipe_pad"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Outlined.OpenWith, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("Swipe here to move layer", color = colors.textSecondary, fontSize = 12.sp)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Z", color = colors.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            TickRulerSlider(
                                value = evalZ,
                                min = -500f,
                                max = 500f,
                                sensitivity = 0.6f,
                                onValueChangeLive = { nz -> onSetAnimatedFloats(mapOf(PropertyKeys.Z to nz), true) },
                                onDragEnd = onEndGesture,
                                modifier = Modifier.weight(1f).height(34.dp)
                            )
                        }
                    }
                }
                1 -> {
                    val rot = evalRot
                    val curEvalRot by rememberUpdatedState(rot)
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Angle ${rot.roundToInt()}°", style = TabularNumberStyle, color = colors.textPrimary, fontSize = 14.sp)
                            Text(
                                text = "Reset",
                                color = colors.accent,
                                fontSize = 12.sp,
                                modifier = Modifier.clickable {
                                    onSetAnimatedFloats(mapOf(PropertyKeys.ROTATION_Z to 0f), false)
                                    onMutateCommitted { it.copy(rotationX = 0f, rotationY = 0f, rotationZ = 0f) }
                                }
                            )
                        }
                        var curAngle by remember(layer.id) { mutableFloatStateOf(rot) }
                        Box(
                            modifier = Modifier
                                .size(136.dp)
                                .clip(CircleShape)
                                .background(colors.rail)
                                .border(1.5.dp, colors.borderSubtle, CircleShape)
                                .pointerInput(layer.id) {
                                    detectDragGestures(
                                        onDragStart = { curAngle = curEvalRot },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val c = Offset(size.width * 0.5f, size.height * 0.5f)
                                            val deg = (atan2(change.position.y - c.y, change.position.x - c.x) * 180.0 / PI).toFloat()
                                            curAngle = deg
                                            onSetAnimatedFloats(mapOf(PropertyKeys.ROTATION_Z to curAngle), true)
                                        },
                                        onDragEnd = onEndGesture,
                                        onDragCancel = onEndGesture
                                    )
                                }
                                .testTag("rotate_dial"),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val r = size.minDimension * 0.4f
                                val rad = Math.toRadians(rot.toDouble())
                                val pt = Offset(center.x + (cos(rad) * r).toFloat(), center.y + (sin(rad) * r).toFloat())
                                drawCircle(color = colors.borderSubtle, radius = r, style = Stroke(2f))
                                drawLine(color = colors.accent, start = center, end = pt, strokeWidth = 3f)
                                drawCircle(color = colors.accent, radius = 8.dp.toPx(), center = pt)
                            }
                            Text("${rot.roundToInt()}°", style = TabularNumberStyle, color = colors.textPrimary, fontSize = 13.sp)
                        }
                    }
                }
                2 -> {
                    val sx = evalSx
                    val sy = evalSy
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Scale ${(sx * 100).roundToInt()}% × ${(sy * 100).roundToInt()}%",
                                style = TabularNumberStyle,
                                color = colors.textPrimary,
                                fontSize = 13.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { aspectLinked = !aspectLinked },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = if (aspectLinked) Icons.Outlined.Link else Icons.Outlined.LinkOff,
                                        contentDescription = "Link scale",
                                        tint = if (aspectLinked) colors.accent else colors.textSecondary
                                    )
                                }
                                Text(
                                    text = "100%",
                                    color = colors.accent,
                                    fontSize = 12.sp,
                                    modifier = Modifier.clickable {
                                        onSetAnimatedFloats(mapOf(PropertyKeys.SCALE_X to 1f, PropertyKeys.SCALE_Y to 1f), false)
                                    }
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("X", color = colors.textSecondary, modifier = Modifier.width(18.dp))
                            TickRulerSlider(
                                value = sx,
                                min = 0.05f,
                                max = 5f,
                                sensitivity = 0.6f,
                                onValueChangeLive = { ns ->
                                    if (aspectLinked) {
                                        onSetAnimatedFloats(mapOf(PropertyKeys.SCALE_X to ns, PropertyKeys.SCALE_Y to ns), true)
                                    } else {
                                        onSetAnimatedFloats(mapOf(PropertyKeys.SCALE_X to ns), true)
                                    }
                                },
                                onDragEnd = onEndGesture,
                                modifier = Modifier.weight(1f)
                            )
                            Text("${(sx * 100).roundToInt()}%", style = TabularNumberStyle, color = colors.accent, modifier = Modifier.width(48.dp))
                        }

                        if (!aspectLinked) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Y", color = colors.textSecondary, modifier = Modifier.width(18.dp))
                                TickRulerSlider(
                                    value = sy,
                                    min = 0.05f,
                                    max = 5f,
                                    sensitivity = 0.6f,
                                    onValueChangeLive = { ns -> onSetAnimatedFloats(mapOf(PropertyKeys.SCALE_Y to ns), true) },
                                    onDragEnd = onEndGesture,
                                    modifier = Modifier.weight(1f)
                                )
                                Text("${(sy * 100).roundToInt()}%", style = TabularNumberStyle, color = colors.accent, modifier = Modifier.width(48.dp))
                            }
                        }
                    }
                }
                else -> {
                    val skx = evalSkx
                    val sky = evalSky
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Skew & Tilt", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(
                                text = "Reset",
                                color = colors.accent,
                                fontSize = 12.sp,
                                modifier = Modifier.clickable {
                                    onSetAnimatedFloats(mapOf(PropertyKeys.SKEW_X to 0f, PropertyKeys.SKEW_Y to 0f), false)
                                }
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("X", color = colors.textSecondary, modifier = Modifier.width(18.dp))
                            TickRulerSlider(
                                value = skx,
                                min = -45f,
                                max = 45f,
                                onValueChangeLive = { v -> onSetAnimatedFloats(mapOf(PropertyKeys.SKEW_X to v), true) },
                                onDragEnd = onEndGesture,
                                modifier = Modifier.weight(1f)
                            )
                            Text("${skx.roundToInt()}°", style = TabularNumberStyle, color = colors.accent, modifier = Modifier.width(40.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Y", color = colors.textSecondary, modifier = Modifier.width(18.dp))
                            TickRulerSlider(
                                value = sky,
                                min = -45f,
                                max = 45f,
                                onValueChangeLive = { v -> onSetAnimatedFloats(mapOf(PropertyKeys.SKEW_Y to v), true) },
                                onDragEnd = onEndGesture,
                                modifier = Modifier.weight(1f)
                            )
                            Text("${sky.roundToInt()}°", style = TabularNumberStyle, color = colors.accent, modifier = Modifier.width(40.dp))
                        }
                    }
                }
            }
        }

        // Right sub-tool vertical rail (Move, Rotate, Scale, Skew)
        Column(
            modifier = Modifier
                .width(56.dp)
                .fillMaxHeight()
                .background(colors.rail)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            RightRailTabIcon(Icons.Outlined.OpenWith, "Move", tab == 0) { tab = 0 }
            RightRailTabIcon(Icons.Outlined.RotateRight, "Rotate", tab == 1) { tab = 1 }
            RightRailTabIcon(Icons.Outlined.ZoomOutMap, "Scale", tab == 2) { tab = 2 }
            RightRailTabIcon(Icons.Outlined.Transform, "Skew", tab == 3) { tab = 3 }
        }
    }
}

@Composable
private fun RightRailTabIcon(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalAiMotionColors.current
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.cardElevated else Color.Transparent)
            .border(1.dp, if (selected) colors.accent else Color.Transparent, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("rail_tab_${label.lowercase()}"),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) colors.accent else colors.textSecondary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun ColorFillPanel(
    layer: LayerNode,
    playheadMs: Long,
    eyedropperActive: Boolean,
    onToggleEyedropper: () -> Unit,
    onClose: () -> Unit,
    onMutateLive: ((LayerNode) -> LayerNode) -> Unit,
    onMutateCommitted: ((LayerNode) -> LayerNode) -> Unit,
    onSetAnimatedColor: (String, Long, Boolean) -> Unit,
    onEndGesture: () -> Unit,
    onToggleKeyframe: (String, KeyframeValue) -> Unit,
    onOpenCurve: (String) -> Unit
) {
    val colors = LocalAiMotionColors.current
    val fill = layer.fill
    var selectedStopIndex by remember { mutableIntStateOf(0) }
    val safeStopIdx = selectedStopIndex.coerceIn(0, (fill.gradientStops.size - 1).coerceAtLeast(0))
    var colorWindowTarget by remember { mutableStateOf<String?>(null) } // "solid", "stop", "pat1", "pat2"

    val presets = listOf(
        0xFFC56F8DL, 0xFFE9CC68L, 0xFF45B0C0L, 0xFFFFFFFFL,
        0xFF101218L, 0xFFF58B3BL, 0xFFE85D5DL, 0xFF7D5FFFL,
        0xFF38B55BL, 0xFF3FA0D8L
    )

    val hasKf = layer.keyframes.any {
        it.propertyKey == PropertyKeys.FILL_COLOR && kotlin.math.abs(it.timeMs - playheadMs) < 40L
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (fill.type == FillType.GRADIENT) 316.dp else 292.dp)
            .background(colors.panel)
    ) {
        LeftToolRail(
            hasKeyframeAtPlayhead = hasKf,
            canCurve = true,
            onBack = onClose,
            onToggleKeyframe = {
                val cur = KeyframeEvaluator.evalColor(layer.keyframes, PropertyKeys.FILL_COLOR, playheadMs, fill.solidColorArgb)
                onToggleKeyframe(PropertyKeys.FILL_COLOR, KeyframeValue.ColorValue(cur))
            },
            onOpenCurve = { onOpenCurve(PropertyKeys.FILL_COLOR) }
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Fill Type selector row
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(
                    FillType.NONE to "None",
                    FillType.SOLID to "Solid",
                    FillType.GRADIENT to "Gradient",
                    FillType.PATTERN to "Pattern"
                ).forEach { (ft, lbl) ->
                    val sel = fill.type == ft
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (sel) colors.cardElevated else colors.rail,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, if (sel) colors.accent else colors.borderSubtle, RoundedCornerShape(10.dp))
                            .clickable { onMutateCommitted { it.copy(fill = it.fill.copy(type = ft)) } }
                            .testTag("fill_type_${lbl.lowercase()}")
                    ) {
                        Text(
                            text = lbl,
                            color = if (sel) colors.accent else colors.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                IconButton(
                    onClick = onToggleEyedropper,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (eyedropperActive) colors.accent else colors.rail)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Colorize,
                        contentDescription = "Eyedropper",
                        tint = if (eyedropperActive) colors.onAccent else colors.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            when (fill.type) {
                FillType.NONE -> {
                    Text(
                        text = "Fill disabled (transparent interior — border & effects still render).",
                        color = colors.textSecondary,
                        fontSize = 13.sp
                    )
                }
                FillType.SOLID -> {
                    val activeArgb = KeyframeEvaluator.evalColor(layer.keyframes, PropertyKeys.FILL_COLOR, playheadMs, fill.solidColorArgb)
                    AlightColorPicker(
                        currentArgb = activeArgb,
                        onColorChange = { argb ->
                            onSetAnimatedColor(PropertyKeys.FILL_COLOR, argb, true)
                        },
                        onEndGesture = onEndGesture,
                        showAlpha = true,
                        svHeight = 104.dp,
                        onOpenWindow = { colorWindowTarget = "solid" }
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(presets) { pArgb ->
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(pArgb.toInt()))
                                    .border(2.dp, if (activeArgb == pArgb) colors.accent else colors.borderSubtle, CircleShape)
                                    .clickable {
                                        onSetAnimatedColor(PropertyKeys.FILL_COLOR, pArgb, false)
                                    }
                            )
                        }
                    }
                }
                FillType.GRADIENT -> {
                    GradientStopsEditor(
                        fill = fill,
                        selectedStopIdx = safeStopIdx,
                        onSelectStop = { selectedStopIndex = it },
                        onUpdateFillLive = { fn -> onMutateLive { it.copy(fill = fn(it.fill)) } },
                        onUpdateFillCommitted = { fn -> onMutateCommitted { it.copy(fill = fn(it.fill)) } },
                        onEndGesture = onEndGesture,
                        onOpenColorWindow = { colorWindowTarget = "stop" }
                    )
                }
                FillType.PATTERN -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PatternKind.entries.forEach { pk ->
                            val sel = fill.patternKind == pk
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (sel) colors.cardElevated else colors.rail,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, if (sel) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                                    .clickable { onMutateCommitted { it.copy(fill = it.fill.copy(patternKind = pk)) } }
                            ) {
                                Text(
                                    text = pk.name.lowercase().replaceFirstChar { it.uppercase() },
                                    color = if (sel) colors.accent else colors.textSecondary,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.rail)
                                .clickable { colorWindowTarget = "pat1" }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            CheckerSwatchBox(fill.patternPrimaryArgb, Modifier.size(20.dp).clip(CircleShape))
                            Text("Primary", color = colors.textPrimary, fontSize = 11.sp)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.rail)
                                .clickable { colorWindowTarget = "pat2" }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            CheckerSwatchBox(fill.patternSecondaryArgb, Modifier.size(20.dp).clip(CircleShape))
                            Text("Secondary", color = colors.textPrimary, fontSize = 11.sp)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Scale", color = colors.textSecondary, fontSize = 12.sp)
                        TickRulerSlider(
                            value = fill.patternScale,
                            min = 0.4f,
                            max = 3.5f,
                            onValueChangeLive = { sc -> onMutateLive { it.copy(fill = it.fill.copy(patternScale = sc)) } },
                            onDragEnd = onEndGesture,
                            modifier = Modifier.weight(1f).height(34.dp)
                        )
                    }
                }
            }
        }
    }

    colorWindowTarget?.let { target ->
        val initArgb = when (target) {
            "stop" -> fill.gradientStops.getOrNull(safeStopIdx)?.colorArgb ?: 0xFFE9CC68L
            "pat1" -> fill.patternPrimaryArgb
            "pat2" -> fill.patternSecondaryArgb
            else -> fill.solidColorArgb
        }
        ColorWindowDialog(
            initialArgb = initArgb,
            title = when (target) {
                "stop" -> "Gradient Stop Colour"
                "pat1" -> "Pattern Primary Colour"
                "pat2" -> "Pattern Secondary Colour"
                else -> "Layer Fill Colour"
            },
            onDismiss = { colorWindowTarget = null },
            onColorCommitted = { argb ->
                colorWindowTarget = null
                when (target) {
                    "stop" -> onMutateCommitted { cur ->
                        val updated = cur.fill.gradientStops.mapIndexed { idx, s ->
                            if (idx == safeStopIdx) s.copy(colorArgb = argb) else s
                        }
                        cur.copy(fill = cur.fill.copy(gradientStops = updated))
                    }
                    "pat1" -> onMutateCommitted { it.copy(fill = it.fill.copy(patternPrimaryArgb = argb)) }
                    "pat2" -> onMutateCommitted { it.copy(fill = it.fill.copy(patternSecondaryArgb = argb)) }
                    else -> onSetAnimatedColor(PropertyKeys.FILL_COLOR, argb, false)
                }
            }
        )
    }
}

@Composable
fun BorderShadowPanel(
    layer: LayerNode,
    playheadMs: Long,
    onClose: () -> Unit,
    onMutateLive: ((LayerNode) -> LayerNode) -> Unit,
    onMutateCommitted: ((LayerNode) -> LayerNode) -> Unit,
    onSetAnimatedFloats: (Map<String, Float>, Boolean) -> Unit,
    onSetAnimatedColor: (String, Long, Boolean) -> Unit,
    onEndGesture: () -> Unit,
    onToggleKeyframe: (String, KeyframeValue) -> Unit,
    onOpenCurve: (String) -> Unit
) {
    val colors = LocalAiMotionColors.current
    var tab by remember { mutableIntStateOf(0) } // 0 = Stroke, 1 = Shadow
    var colorDialogTarget by remember { mutableStateOf<String?>(null) } // "stroke" or "shadow"
    val evalStrokeWidth = KeyframeEvaluator.evalFloat(layer.keyframes, PropertyKeys.STROKE_WIDTH, playheadMs, layer.stroke.width)
    val evalStrokeTrimEnd = KeyframeEvaluator.evalFloat(layer.keyframes, PropertyKeys.STROKE_TRIM_END, playheadMs, layer.stroke.trimEnd)
    val evalStrokeColor = KeyframeEvaluator.evalColor(layer.keyframes, PropertyKeys.STROKE_COLOR, playheadMs, layer.stroke.colorArgb)
    val propKey = if (tab == 0) PropertyKeys.STROKE_WIDTH else PropertyKeys.OPACITY
    val hasKf = TimelineOperations.hasKeyframeNear(layer, propKey, playheadMs)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(258.dp)
            .background(colors.panel)
    ) {
        LeftToolRail(
            hasKeyframeAtPlayhead = hasKf,
            canCurve = true,
            onBack = onClose,
            onToggleKeyframe = {
                onToggleKeyframe(PropertyKeys.STROKE_WIDTH, KeyframeValue.NumberValue(evalStrokeWidth))
            },
            onOpenCurve = { onOpenCurve(PropertyKeys.STROKE_WIDTH) }
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (tab == 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Stroke / Border", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Switch(
                        checked = layer.stroke.enabled,
                        onCheckedChange = { on -> onMutateCommitted { it.copy(stroke = it.stroke.copy(enabled = on)) } },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = colors.accent)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Width", color = colors.textSecondary, fontSize = 12.sp, modifier = Modifier.width(44.dp))
                    TickRulerSlider(
                        value = evalStrokeWidth,
                        min = 0f,
                        max = 80f,
                        onValueChangeLive = { w -> onSetAnimatedFloats(mapOf(PropertyKeys.STROKE_WIDTH to w), true) },
                        onDragEnd = onEndGesture,
                        modifier = Modifier.weight(1f).height(38.dp)
                    )
                    Text("${evalStrokeWidth.roundToInt()}", style = TabularNumberStyle, color = colors.accent, modifier = Modifier.width(34.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf(0xFFFFFFFFL, 0xFFE9CC68L, 0xFF45B0C0L, 0xFFE85D5DL, 0xFF000000L).forEach { col ->
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color(col.toInt()))
                                    .border(2.dp, if (evalStrokeColor == col) colors.accent else colors.borderSubtle, CircleShape)
                                    .clickable { onSetAnimatedColor(PropertyKeys.STROKE_COLOR, col, false) }
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.cardElevated,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, colors.accent.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                            .clickable { colorDialogTarget = "stroke" }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            CheckerSwatchBox(evalStrokeColor, Modifier.size(14.dp).clip(CircleShape))
                            Text("Colour", color = colors.accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StrokeCapStyle.entries.forEach { cap ->
                        val sel = layer.stroke.cap == cap
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (sel) colors.cardElevated else colors.rail,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, if (sel) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                                .clickable { onMutateCommitted { it.copy(stroke = it.stroke.copy(cap = cap)) } }
                        ) {
                            Text(cap.name.lowercase(), color = if (sel) colors.accent else colors.textSecondary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                    }
                    StrokeJoinStyle.entries.forEach { join ->
                        val sel = layer.stroke.join == join
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (sel) colors.cardElevated else colors.rail,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, if (sel) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                                .clickable { onMutateCommitted { it.copy(stroke = it.stroke.copy(join = join)) } }
                        ) {
                            Text(join.name.lowercase(), color = if (sel) colors.accent else colors.textSecondary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("End", color = colors.textSecondary, fontSize = 12.sp, modifier = Modifier.width(34.dp))
                    Slider(
                        value = evalStrokeTrimEnd,
                        onValueChange = { te -> onSetAnimatedFloats(mapOf(PropertyKeys.STROKE_TRIM_END to te), true) },
                        onValueChangeFinished = onEndGesture,
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent),
                        modifier = Modifier.weight(1f)
                    )
                    Text("${(evalStrokeTrimEnd * 100).roundToInt()}%", style = TabularNumberStyle, color = colors.accent)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Drop Shadow", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colors.cardElevated,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, colors.accent.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                                .clickable { colorDialogTarget = "shadow" }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                CheckerSwatchBox(layer.shadow.colorArgb, Modifier.size(14.dp).clip(CircleShape))
                                Text("Colour", color = colors.accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        Switch(
                            checked = layer.shadow.enabled,
                            onCheckedChange = { on -> onMutateCommitted { it.copy(shadow = it.shadow.copy(enabled = on)) } },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = colors.accent)
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Blur", color = colors.textSecondary, fontSize = 12.sp, modifier = Modifier.width(44.dp))
                    TickRulerSlider(
                        value = layer.shadow.blurRadius,
                        min = 1f,
                        max = 80f,
                        onValueChangeLive = { b -> onMutateLive { it.copy(shadow = it.shadow.copy(enabled = true, blurRadius = b)) } },
                        onDragEnd = onEndGesture,
                        modifier = Modifier.weight(1f).height(38.dp)
                    )
                    Text("${layer.shadow.blurRadius.roundToInt()}", style = TabularNumberStyle, color = colors.accent)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Offset X", color = colors.textSecondary, fontSize = 11.sp, modifier = Modifier.width(50.dp))
                    TickRulerSlider(
                        value = layer.shadow.offsetX,
                        min = -80f,
                        max = 80f,
                        onValueChangeLive = { ox -> onMutateLive { it.copy(shadow = it.shadow.copy(enabled = true, offsetX = ox)) } },
                        onDragEnd = onEndGesture,
                        modifier = Modifier.weight(1f).height(34.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Offset Y", color = colors.textSecondary, fontSize = 11.sp, modifier = Modifier.width(50.dp))
                    TickRulerSlider(
                        value = layer.shadow.offsetY,
                        min = -80f,
                        max = 80f,
                        onValueChangeLive = { oy -> onMutateLive { it.copy(shadow = it.shadow.copy(enabled = true, offsetY = oy)) } },
                        onDragEnd = onEndGesture,
                        modifier = Modifier.weight(1f).height(34.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .width(56.dp)
                .fillMaxHeight()
                .background(colors.rail)
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            RightRailTabIcon(Icons.Outlined.BorderOuter, "Stroke", tab == 0) { tab = 0 }
            RightRailTabIcon(Icons.Outlined.WbShade, "Shadow", tab == 1) { tab = 1 }
        }
    }

    colorDialogTarget?.let { target ->
        val initCol = if (target == "shadow") layer.shadow.colorArgb else layer.stroke.colorArgb
        ColorWindowDialog(
            initialArgb = initCol,
            title = if (target == "shadow") "Shadow Colour" else "Stroke Colour",
            onDismiss = { colorDialogTarget = null },
            onColorCommitted = { argb ->
                colorDialogTarget = null
                if (target == "shadow") {
                    onMutateCommitted { it.copy(shadow = it.shadow.copy(enabled = true, colorArgb = argb)) }
                } else {
                    onSetAnimatedColor(PropertyKeys.STROKE_COLOR, argb, false)
                }
            }
        )
    }
}

@Composable
fun BlendingOpacityPanel(
    layer: LayerNode,
    playheadMs: Long,
    onClose: () -> Unit,
    onMutateCommitted: ((LayerNode) -> LayerNode) -> Unit,
    onSetAnimatedFloats: (Map<String, Float>, Boolean) -> Unit,
    onEndGesture: () -> Unit,
    onToggleKeyframe: (String, KeyframeValue) -> Unit,
    onOpenCurve: (String) -> Unit
) {
    val colors = LocalAiMotionColors.current
    val curOpacity = KeyframeEvaluator.evalFloat(layer.keyframes, PropertyKeys.OPACITY, playheadMs, layer.opacity)
    val hasKf = TimelineOperations.hasKeyframeNear(layer, PropertyKeys.OPACITY, playheadMs)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
            .background(colors.panel)
    ) {
        LeftToolRail(
            hasKeyframeAtPlayhead = hasKf,
            canCurve = true,
            onBack = onClose,
            onToggleKeyframe = {
                onToggleKeyframe(PropertyKeys.OPACITY, KeyframeValue.NumberValue(curOpacity))
            },
            onOpenCurve = { onOpenCurve(PropertyKeys.OPACITY) }
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Opacity", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Slider(
                    value = curOpacity,
                    onValueChange = { op -> onSetAnimatedFloats(mapOf(PropertyKeys.OPACITY to op), true) },
                    onValueChangeFinished = onEndGesture,
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent),
                    modifier = Modifier.weight(1f)
                )
                Text("${(curOpacity * 100).roundToInt()}%", style = TabularNumberStyle, color = colors.accent, modifier = Modifier.width(44.dp))
            }

            val groups = BlendModeType.entries.groupBy { it.group }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                groups.forEach { (grp, modes) ->
                    item {
                        Text(grp, color = colors.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    items(modes, key = { it.name }) { mode ->
                        val sel = layer.blendMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) colors.cardElevated else colors.rail)
                                .border(1.dp, if (sel) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                                .clickable { onMutateCommitted { it.copy(blendMode = mode) } }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(mode.label, color = if (sel) colors.accent else colors.textPrimary, fontSize = 13.sp)
                            if (sel) Text("Active", color = colors.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EditShapePanel(
    layer: LayerNode,
    playheadMs: Long,
    aspectLinked: Boolean,
    onClose: () -> Unit,
    onMutateCommitted: ((LayerNode) -> LayerNode) -> Unit,
    onSetAnimatedFloats: (Map<String, Float>, Boolean) -> Unit,
    onEndGesture: () -> Unit,
    onToggleKeyframes: (List<Pair<String, KeyframeValue>>) -> Unit,
    onOpenCurve: (String) -> Unit
) {
    val colors = LocalAiMotionColors.current
    var editYMode by remember { mutableStateOf(false) }
    val curW = KeyframeEvaluator.evalFloat(layer.keyframes, PropertyKeys.WIDTH, playheadMs, layer.width)
    val curH = KeyframeEvaluator.evalFloat(layer.keyframes, PropertyKeys.HEIGHT, playheadMs, layer.height)
    val curRadius = KeyframeEvaluator.evalFloat(layer.keyframes, PropertyKeys.CORNER_RADIUS, playheadMs, layer.shape.cornerRadius)
    val propKey = if (editYMode && !aspectLinked) PropertyKeys.HEIGHT else PropertyKeys.WIDTH
    val hasKf = if (aspectLinked) {
        TimelineOperations.hasAnyKeyframeNear(layer, listOf(PropertyKeys.WIDTH, PropertyKeys.HEIGHT), playheadMs)
    } else {
        TimelineOperations.hasKeyframeNear(layer, propKey, playheadMs)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(216.dp)
            .background(colors.panel)
    ) {
        LeftToolRail(
            hasKeyframeAtPlayhead = hasKf,
            canCurve = true,
            onBack = onClose,
            onToggleKeyframe = {
                val entries = if (aspectLinked) {
                    listOf(
                        PropertyKeys.WIDTH to KeyframeValue.NumberValue(curW),
                        PropertyKeys.HEIGHT to KeyframeValue.NumberValue(curH)
                    )
                } else {
                    val v = if (propKey == PropertyKeys.HEIGHT) curH else curW
                    listOf(propKey to KeyframeValue.NumberValue(v))
                }
                onToggleKeyframes(entries)
            },
            onOpenCurve = { onOpenCurve(propKey) }
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Exact screenshot row: [Size] [||||| Tick Ruler |||||] [X: 100 / Y: 100]
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colors.rail,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                ) {
                    Text(
                        text = "Size",
                        color = colors.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }

                TickRulerSlider(
                    value = if (editYMode && !aspectLinked) curH else curW,
                    min = 24f,
                    max = 1800f,
                    sensitivity = 0.85f,
                    onValueChangeLive = { nv ->
                        if (aspectLinked) {
                            val ratio = if (curW > 1f) curH / curW else 1f
                            val nh = (nv * ratio).coerceIn(24f, 1800f)
                            onSetAnimatedFloats(mapOf(PropertyKeys.WIDTH to nv, PropertyKeys.HEIGHT to nh), true)
                        } else if (editYMode) {
                            onSetAnimatedFloats(mapOf(PropertyKeys.HEIGHT to nv), true)
                        } else {
                            onSetAnimatedFloats(mapOf(PropertyKeys.WIDTH to nv), true)
                        }
                    },
                    onDragEnd = onEndGesture,
                    modifier = Modifier.weight(1f)
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.rail)
                            .border(1.dp, if (!editYMode) colors.accent else Color.Transparent, RoundedCornerShape(6.dp))
                            .clickable { editYMode = false }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("X:", color = colors.textSecondary, fontSize = 11.sp)
                        Text("${(curW * 0.5f).roundToInt()}", style = TabularNumberStyle, color = if (!editYMode) colors.accent else colors.textPrimary, fontSize = 12.sp)
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.rail)
                            .border(1.dp, if (editYMode && !aspectLinked) colors.accent else Color.Transparent, RoundedCornerShape(6.dp))
                            .clickable { if (!aspectLinked) editYMode = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Y:", color = colors.textSecondary, fontSize = 11.sp)
                        Text("${(curH * 0.5f).roundToInt()}", style = TabularNumberStyle, color = if (editYMode && !aspectLinked) colors.accent else colors.textPrimary, fontSize = 12.sp)
                    }
                }
            }

            if (layer.shape.shapeType in setOf(ShapeType.ROUNDED_RECT, ShapeType.ROUNDED_SQUARE, ShapeType.SPEECH_BUBBLE)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Radius", color = colors.textSecondary, fontSize = 12.sp, modifier = Modifier.width(48.dp))
                    TickRulerSlider(
                        value = curRadius,
                        min = 0f,
                        max = 220f,
                        onValueChangeLive = { r -> onSetAnimatedFloats(mapOf(PropertyKeys.CORNER_RADIUS to r), true) },
                        onDragEnd = onEndGesture,
                        modifier = Modifier.weight(1f).height(34.dp)
                    )
                    Text("${curRadius.roundToInt()}", style = TabularNumberStyle, color = colors.accent)
                }
            } else if (layer.shape.shapeType == ShapeType.STAR) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Points", color = colors.textSecondary, fontSize = 12.sp)
                    Slider(
                        value = layer.shape.points.toFloat(),
                        onValueChange = { p -> onMutateCommitted { it.copy(shape = it.shape.copy(points = p.roundToInt().coerceIn(4, 12))) } },
                        valueRange = 4f..12f,
                        colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent),
                        modifier = Modifier.weight(1f)
                    )
                    Text("${layer.shape.points}", style = TabularNumberStyle, color = colors.accent)
                }
            }
        }
    }
}

@Composable
fun CurveGraphEditorPanel(
    layer: LayerNode,
    propertyKey: String,
    playheadMs: Long,
    onClose: () -> Unit,
    onUpdateEasing: (EasingSpec) -> Unit,
    onCopyKf: () -> Unit,
    onPasteKf: () -> Unit,
    onMirrorKf: () -> Unit
) {
    val colors = LocalAiMotionColors.current
    val kfs = layer.keyframes.filter { it.propertyKey == propertyKey }.sortedBy { it.timeMs }
    val activeKf = kfs.lastOrNull { it.timeMs <= playheadMs } ?: kfs.firstOrNull()
    val easing = activeKf?.easing ?: EasingSpec()

    var cx1 by remember(activeKf?.id, easing) { mutableFloatStateOf(easing.x1) }
    var cy1 by remember(activeKf?.id, easing) { mutableFloatStateOf(easing.y1) }
    var cx2 by remember(activeKf?.id, easing) { mutableFloatStateOf(easing.x2) }
    var cy2 by remember(activeKf?.id, easing) { mutableFloatStateOf(easing.y2) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(256.dp)
            .background(colors.panel)
    ) {
        Column(
            modifier = Modifier
                .width(56.dp)
                .fillMaxHeight()
                .background(colors.rail)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onClose, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = onCopyKf, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy curve keyframes", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onPasteKf, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.ContentPaste, contentDescription = "Paste curve keyframes", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onMirrorKf, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.Flip, contentDescription = "Mirror curve keyframes", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Easing: $propertyKey (${easing.preset.label})", color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text("${kfs.size} keyframes", style = TabularNumberStyle, color = colors.accent, fontSize = 11.sp)
            }

            // Interactive Bezier Curve Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.rail)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                    .pointerInput(activeKf?.id) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val nx = (change.position.x / size.width.toFloat()).coerceIn(0.05f, 0.95f)
                            val ny = (1f - (change.position.y / size.height.toFloat())).coerceIn(-0.4f, 1.4f)
                            val p1Dist = sqrt((nx - cx1) * (nx - cx1) + (ny - cy1) * (ny - cy1))
                            val p2Dist = sqrt((nx - cx2) * (nx - cx2) + (ny - cy2) * (ny - cy2))
                            if (p1Dist <= p2Dist) {
                                cx1 = nx; cy1 = ny
                            } else {
                                cx2 = nx; cy2 = ny
                            }
                            onUpdateEasing(EasingSpec(EasingPreset.CUSTOM, cx1, cy1, cx2, cy2))
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                    val w = size.width
                    val h = size.height
                    // Grid
                    for (g in 1..3) {
                        val gx = w * (g / 4f)
                        val gy = h * (g / 4f)
                        drawLine(Color(0x22FFFFFF), Offset(gx, 0f), Offset(gx, h), 1f)
                        drawLine(Color(0x22FFFFFF), Offset(0f, gy), Offset(w, gy), 1f)
                    }

                    val curvePath = Path()
                    val samples = 48
                    for (i in 0..samples) {
                        val t = i / samples.toFloat()
                        val yVal = KeyframeEvaluator.sampleEasing(
                            EasingSpec(easing.preset, cx1, cy1, cx2, cy2, easing.paramA, easing.paramB),
                            t
                        )
                        val px = t * w
                        val py = h - (yVal * h)
                        if (i == 0) curvePath.moveTo(px, py) else curvePath.lineTo(px, py)
                    }
                    drawPath(curvePath, color = colors.accent, style = Stroke(width = 4f, cap = StrokeCap.Round))

                    // Handles
                    val h1 = Offset(cx1 * w, h - cy1 * h)
                    val h2 = Offset(cx2 * w, h - cy2 * h)
                    drawLine(colors.timelineTeal, Offset(0f, h), h1, 2f)
                    drawLine(colors.timelineTeal, Offset(w, 0f), h2, 2f)
                    drawCircle(colors.timelineTeal, radius = 7.dp.toPx(), center = h1)
                    drawCircle(colors.timelineTeal, radius = 7.dp.toPx(), center = h2)
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(EasingPreset.entries.filter { it != EasingPreset.CUSTOM }) { preset ->
                    val sel = easing.preset == preset
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (sel) colors.cardElevated else colors.rail,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, if (sel) colors.accent else colors.borderSubtle, RoundedCornerShape(10.dp))
                            .clickable {
                                val nextSpec = when (preset) {
                                    EasingPreset.LINEAR -> EasingSpec(preset, 0f, 0f, 1f, 1f)
                                    EasingPreset.EASE_IN -> EasingSpec(preset, 0.65f, 0f, 1f, 1f)
                                    EasingPreset.EASE_OUT -> EasingSpec(preset, 0f, 0f, 0.35f, 1f)
                                    else -> EasingSpec(preset, 0.42f, 0f, 0.58f, 1f)
                                }
                                cx1 = nextSpec.x1; cy1 = nextSpec.y1; cx2 = nextSpec.x2; cy2 = nextSpec.y2
                                onUpdateEasing(nextSpec)
                            }
                    ) {
                        Text(
                            text = preset.label,
                            color = if (sel) colors.accent else colors.textSecondary,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AudioEditPanel(
    layer: LayerNode,
    onClose: () -> Unit,
    onMutateLive: ((LayerNode) -> LayerNode) -> Unit,
    onMutateCommitted: ((LayerNode) -> LayerNode) -> Unit,
    onEndGesture: () -> Unit
) {
    val colors = LocalAiMotionColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(224.dp)
            .background(colors.panel)
    ) {
        Column(
            modifier = Modifier
                .width(56.dp)
                .fillMaxHeight()
                .background(colors.rail)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            IconButton(onClick = onClose, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
            }
            IconButton(
                onClick = { onMutateCommitted { it.copy(audio = it.audio.copy(muted = !it.audio.muted)) } },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = if (layer.audio.muted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                    contentDescription = "Mute audio",
                    tint = if (layer.audio.muted) colors.dangerRed else colors.accent
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Audio · ${layer.name}",
                color = colors.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // Waveform visual preview
            val samples = layer.audio.waveformSamples.ifEmpty { List(28) { i -> 0.3f + 0.5f * kotlin.math.abs(sin(i * 0.6f)) } }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.rail)
            ) {
                val barW = size.width / samples.size
                samples.forEachIndexed { idx, amp ->
                    val bh = size.height * amp.coerceIn(0.1f, 0.95f) * layer.audio.volume.coerceIn(0.1f, 1.5f)
                    val bx = idx * barW + barW * 0.25f
                    drawLine(
                        color = if (layer.audio.muted) Color(0x44FFFFFF) else colors.timelineTeal,
                        start = Offset(bx, (size.height - bh) * 0.5f),
                        end = Offset(bx, (size.height + bh) * 0.5f),
                        strokeWidth = (barW * 0.5f).coerceAtLeast(2f),
                        cap = StrokeCap.Round
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Volume", color = colors.textSecondary, fontSize = 12.sp, modifier = Modifier.width(52.dp))
                Slider(
                    value = layer.audio.volume,
                    onValueChange = { v -> onMutateLive { it.copy(audio = it.audio.copy(volume = v)) } },
                    onValueChangeFinished = onEndGesture,
                    valueRange = 0f..2f,
                    colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent),
                    modifier = Modifier.weight(1f)
                )
                Text("${(layer.audio.volume * 100).roundToInt()}%", style = TabularNumberStyle, color = colors.accent)
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Fade In: ${layer.audio.fadeInMs}ms", style = TabularNumberStyle, color = colors.textSecondary, fontSize = 11.sp, modifier = Modifier.clickable {
                    onMutateCommitted { it.copy(audio = it.audio.copy(fadeInMs = (it.audio.fadeInMs + 250L) % 2250L)) }
                })
                Text("Fade Out: ${layer.audio.fadeOutMs}ms", style = TabularNumberStyle, color = colors.textSecondary, fontSize = 11.sp, modifier = Modifier.clickable {
                    onMutateCommitted { it.copy(audio = it.audio.copy(fadeOutMs = (it.audio.fadeOutMs + 250L) % 2250L)) }
                })
            }
        }
    }
}
