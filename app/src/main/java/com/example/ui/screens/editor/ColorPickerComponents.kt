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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.model.FillSpec
import com.example.model.GradientStop
import com.example.model.GradientType
import com.example.ui.theme.LocalAiMotionColors
import com.example.ui.theme.TabularNumberStyle
import kotlin.math.roundToInt

private val CURATED_SWATCHES = listOf(
    0xFFE9CC68L, 0xFFFFD54FL, 0xFFF58B3BL, 0xFFE85D5DL, 0xFFFF3B6BL, 0xFFC56F8DL,
    0xFF45B0C0L, 0xFF00E5FFL, 0xFF3FA0D8L, 0xFF4E6BFFL, 0xFF7D5FFFL, 0xFFBA68C8L,
    0xFF38B55BL, 0xFF00E676L, 0xFFAEE571L, 0xFFFFFFFFL, 0xFFB0B8C8L, 0xFF565E72L,
    0xFF282D40L, 0xFF141720L, 0xFF000000L, 0x00000000L, 0xFFFF6E40L, 0xFF64FFDAL
)

private val GRADIENT_PRESETS: List<Pair<String, List<GradientStop>>> = listOf(
    "Gold" to listOf(GradientStop(0f, 0xFFFDF2B8L), GradientStop(0.55f, 0xFFE9CC68L), GradientStop(1f, 0xFF9C7220L)),
    "Sunset" to listOf(GradientStop(0f, 0xFFFF5E62L), GradientStop(1f, 0xFFFF9966L)),
    "Neon" to listOf(GradientStop(0f, 0xFF00F5D4L), GradientStop(0.5f, 0xFF3FA0D8L), GradientStop(1f, 0xFF9B5DE5L)),
    "Sakura" to listOf(GradientStop(0f, 0xFFFFC1E3L), GradientStop(1f, 0xFFC56F8DL)),
    "Noir" to listOf(GradientStop(0f, 0xFFFFFFFFL), GradientStop(1f, 0xFF101218L)),
    "Cyber" to listOf(GradientStop(0f, 0xFFFF007FL), GradientStop(1f, 0xFF00E5FFL))
)

@Composable
fun AlightColorPicker(
    currentArgb: Long,
    onColorChange: (Long) -> Unit,
    onEndGesture: () -> Unit,
    showAlpha: Boolean = true,
    svHeight: Dp = 110.dp,
    onOpenWindow: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiMotionColors.current

    var lastEmittedArgb by remember { mutableLongStateOf(currentArgb) }
    var hue by remember { mutableFloatStateOf(0f) }
    var sat by remember { mutableFloatStateOf(1f) }
    var bright by remember { mutableFloatStateOf(1f) }
    var alpha by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(currentArgb) {
        if (currentArgb != lastEmittedArgb || (hue == 0f && sat == 1f && bright == 1f)) {
            val hsv = FloatArray(3)
            val argbInt = currentArgb.toInt()
            AndroidColor.colorToHSV(argbInt, hsv)
            if (hsv[1] > 0.01f && hsv[2] > 0.01f) {
                hue = hsv[0]
            }
            sat = hsv[1]
            bright = hsv[2]
            alpha = AndroidColor.alpha(argbInt) / 255f
            lastEmittedArgb = currentArgb
        }
    }

    fun emitColor() {
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        val argbInt = AndroidColor.HSVToColor(a, floatArrayOf(hue.coerceIn(0f, 360f), sat.coerceIn(0f, 1f), bright.coerceIn(0f, 1f)))
        val next = argbInt.toLong() and 0xFFFFFFFFL
        lastEmittedArgb = next
        onColorChange(next)
    }

    val currentColorInt = AndroidColor.HSVToColor(
        (alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255),
        floatArrayOf(hue, sat, bright)
    )
    val pureHueColor = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
    val hexText = "#%06X · %d%%".format(currentColorInt and 0xFFFFFF, (alpha * 100f).roundToInt())

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Header Swatch + Hex + Optional "Colour Window" trigger
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CheckerSwatchBox(
                    argb = currentColorInt.toLong() and 0xFFFFFFFFL,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                        .let { m -> if (onOpenWindow != null) m.clickable { onOpenWindow() } else m }
                )
                Text(hexText, style = TabularNumberStyle, color = colors.textPrimary, fontSize = 12.sp)
            }
            if (onOpenWindow != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.cardElevated,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, colors.accent.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                        .clickable { onOpenWindow() }
                        .testTag("open_color_window_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Outlined.ColorLens, contentDescription = null, tint = colors.accent, modifier = Modifier.size(14.dp))
                        Text("Colour Window", color = colors.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // 2D Saturation × Value Pad (Alight Motion square color pad)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(svHeight)
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                .pointerInput(Unit) {
                    detectTapGestures { pos ->
                        sat = (pos.x / size.width.toFloat()).coerceIn(0f, 1f)
                        bright = (1f - pos.y / size.height.toFloat()).coerceIn(0f, 1f)
                        emitColor()
                        onEndGesture()
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDrag = { change, _ ->
                            change.consume()
                            sat = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            bright = (1f - change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                            emitColor()
                        },
                        onDragEnd = onEndGesture,
                        onDragCancel = onEndGesture
                    )
                }
                .testTag("color_sv_pad")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(brush = Brush.horizontalGradient(listOf(Color.White, pureHueColor)))
                drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val sx = sat.coerceIn(0f, 1f) * size.width
                val sy = (1f - bright.coerceIn(0f, 1f)) * size.height
                drawCircle(color = Color.Black.copy(alpha = 0.7f), radius = 9.dp.toPx(), center = Offset(sx, sy), style = Stroke(width = 3.dp.toPx()))
                drawCircle(color = Color.White, radius = 8.dp.toPx(), center = Offset(sx, sy), style = Stroke(width = 2.dp.toPx()))
            }
        }

        // Rainbow Hue Slider
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                .pointerInput(Unit) {
                    detectTapGestures { pos ->
                        hue = ((pos.x / size.width.toFloat()).coerceIn(0f, 1f)) * 360f
                        emitColor()
                        onEndGesture()
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDrag = { change, _ ->
                            change.consume()
                            hue = ((change.position.x / size.width.toFloat()).coerceIn(0f, 1f)) * 360f
                            emitColor()
                        },
                        onDragEnd = onEndGesture,
                        onDragCancel = onEndGesture
                    )
                }
                .testTag("color_hue_bar")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color.Red, Color.Yellow, Color.Green,
                            Color.Cyan, Color.Blue, Color.Magenta, Color.Red
                        )
                    )
                )
                val hx = (hue / 360f).coerceIn(0f, 1f) * size.width
                val hy = size.height * 0.5f
                drawCircle(color = pureHueColor, radius = 10.dp.toPx(), center = Offset(hx, hy))
                drawCircle(color = Color.White, radius = 10.dp.toPx(), center = Offset(hx, hy), style = Stroke(width = 2.5.dp.toPx()))
            }
        }

        // Alpha / Opacity Slider
        if (showAlpha) {
            val opaqueCol = Color(AndroidColor.HSVToColor(255, floatArrayOf(hue, sat, bright)))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(11.dp))
                    .pointerInput(Unit) {
                        detectTapGestures { pos ->
                            alpha = (pos.x / size.width.toFloat()).coerceIn(0f, 1f)
                            emitColor()
                            onEndGesture()
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDrag = { change, _ ->
                                change.consume()
                                alpha = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                emitColor()
                            },
                            onDragEnd = onEndGesture,
                            onDragCancel = onEndGesture
                        )
                    }
                    .testTag("color_alpha_bar")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cell = 6.dp.toPx()
                    val cols = (size.width / cell).toInt() + 1
                    val rows = (size.height / cell).toInt() + 1
                    for (r in 0..rows) {
                        for (c in 0..cols) {
                            drawRect(
                                color = if ((r + c) % 2 == 0) colors.controlSurface else colors.gutter,
                                topLeft = Offset(c * cell, r * cell),
                                size = Size(cell, cell)
                            )
                        }
                    }
                    drawRect(brush = Brush.horizontalGradient(listOf(Color.Transparent, opaqueCol)))
                    val ax = alpha.coerceIn(0f, 1f) * size.width
                    val ay = size.height * 0.5f
                    drawCircle(color = Color(currentColorInt), radius = 9.dp.toPx(), center = Offset(ax, ay))
                    drawCircle(color = Color.White, radius = 9.dp.toPx(), center = Offset(ax, ay), style = Stroke(width = 2.dp.toPx()))
                }
            }
        }
    }
}

@Composable
fun GradientStopsEditor(
    fill: FillSpec,
    selectedStopIdx: Int,
    onSelectStop: (Int) -> Unit,
    onUpdateFillLive: ((FillSpec) -> FillSpec) -> Unit,
    onUpdateFillCommitted: ((FillSpec) -> FillSpec) -> Unit,
    onEndGesture: () -> Unit,
    onOpenColorWindow: () -> Unit
) {
    val colors = LocalAiMotionColors.current
    val stops = fill.gradientStops.ifEmpty {
        listOf(GradientStop(0f, 0xFF45B0C0L), GradientStop(1f, 0xFFE9CC68L))
    }
    val safeIdx = selectedStopIdx.coerceIn(0, stops.lastIndex)
    val sortedForBrush = remember(stops) { stops.sortedBy { it.position } }
    val currentStopsState by rememberUpdatedState(stops)
    val currentSafeIdx by rememberUpdatedState(safeIdx)
    val activeStop = stops[safeIdx]

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Top Row: Gradient Type (Linear / Radial / Sweep) + Stop Swap / Add / Remove actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                GradientType.entries.forEach { gt ->
                    val sel = fill.gradientType == gt
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (sel) colors.cardElevated else colors.rail,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, if (sel) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                            .clickable { onUpdateFillCommitted { it.copy(gradientType = gt) } }
                    ) {
                        Text(
                            text = gt.name.lowercase().replaceFirstChar { it.uppercase() },
                            color = if (sel) colors.accent else colors.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(
                    onClick = {
                        onUpdateFillCommitted { cur ->
                            val reversed = cur.gradientStops.map { it.copy(position = 1f - it.position) }
                            cur.copy(gradientStops = reversed)
                        }
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Outlined.SwapHoriz, contentDescription = "Swap gradient stops", tint = colors.textSecondary, modifier = Modifier.size(17.dp))
                }
                if (stops.size < 6) {
                    IconButton(
                        onClick = {
                            val newStop = GradientStop(0.5f, activeStop.colorArgb)
                            onSelectStop(stops.size)
                            onUpdateFillCommitted { cur -> cur.copy(gradientStops = cur.gradientStops + newStop) }
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Add stop", tint = colors.accent, modifier = Modifier.size(17.dp))
                    }
                }
                if (stops.size > 2) {
                    IconButton(
                        onClick = {
                            val next = stops.filterIndexed { i, _ -> i != safeIdx }
                            onSelectStop(0)
                            onUpdateFillCommitted { cur -> cur.copy(gradientStops = next) }
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Outlined.Remove, contentDescription = "Remove stop", tint = colors.dangerRed, modifier = Modifier.size(17.dp))
                    }
                }
            }
        }

        // Prominent Interactive Horizontal Gradient Stops Strip aligned edge-to-edge directly above color picker
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .testTag("gradient_stops_bar")
        ) {
            val density = LocalDensity.current
            val barWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(120f)
            val pinSize = 22.dp
            val pinSizePx = with(density) { pinSize.toPx() }
            val usableSpanPx = (barWidthPx - pinSizePx).coerceAtLeast(1f)

            // Gradient preview bar with checkerboard alpha backing
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .align(Alignment.TopCenter)
                    .clip(RoundedCornerShape(9.dp))
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(9.dp))
                    .pointerInput(usableSpanPx, pinSizePx) {
                        detectTapGestures { pos ->
                            if (currentStopsState.size < 6) {
                                val frac = ((pos.x - pinSizePx * 0.5f) / usableSpanPx).coerceIn(0f, 1f)
                                val newIdx = currentStopsState.size
                                val curCol = currentStopsState.getOrNull(currentSafeIdx)?.colorArgb ?: 0xFFE9CC68L
                                val nextList = currentStopsState + GradientStop(frac, curCol)
                                onSelectStop(newIdx)
                                onUpdateFillCommitted { it.copy(gradientStops = nextList) }
                            }
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cell = 5.dp.toPx()
                    val cols = (size.width / cell).toInt() + 1
                    val rows = (size.height / cell).toInt() + 1
                    for (r in 0..rows) {
                        for (c in 0..cols) {
                            drawRect(
                                color = if ((r + c) % 2 == 0) colors.controlSurface else colors.gutter,
                                topLeft = Offset(c * cell, r * cell),
                                size = Size(cell, cell)
                            )
                        }
                    }
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colorStops = sortedForBrush.map { it.position.coerceIn(0f, 1f) to Color(it.colorArgb.toInt()) }.toTypedArray()
                        )
                    )
                }
            }

            // Draggable stop pins neatly inset within edges (zero clipping at 0% / 100%)
            stops.forEachIndexed { idx, stop ->
                val isSelected = idx == safeIdx
                val xPx = (stop.position.coerceIn(0f, 1f) * usableSpanPx).roundToInt()
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset { IntOffset(xPx, 0) }
                        .size(pinSize)
                        .clip(CircleShape)
                        .background(Color(stop.colorArgb.toInt()))
                        .border(if (isSelected) 2.5.dp else 1.5.dp, if (isSelected) colors.accent else Color.White, CircleShape)
                        .pointerInput(idx) {
                            detectTapGestures { onSelectStop(idx) }
                        }
                        .pointerInput(idx, usableSpanPx) {
                            detectDragGestures(
                                onDragStart = { onSelectStop(idx) },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val prevPos = currentStopsState.getOrNull(idx)?.position ?: 0.5f
                                    val nextPos = (prevPos + dragAmount.x / usableSpanPx).coerceIn(0f, 1f)
                                    val updated = currentStopsState.mapIndexed { i, s ->
                                        if (i == idx) s.copy(position = nextPos) else s
                                    }
                                    onUpdateFillLive { it.copy(gradientStops = updated) }
                                },
                                onDragEnd = onEndGesture,
                                onDragCancel = onEndGesture
                            )
                        }
                )
            }
        }

        // Active stop badge + inline Angle readout
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Stop ${safeIdx + 1}/${stops.size} · ${(activeStop.position * 100).roundToInt()}%",
                style = TabularNumberStyle,
                color = colors.textSecondary,
                fontSize = 11.sp
            )
            Text(
                text = "Tap strip to add stop",
                color = colors.textMuted,
                fontSize = 10.sp
            )
        }

        // Full 2D SV + Hue + Alpha picker directly aligned beneath the gradient strip
        AlightColorPicker(
            currentArgb = activeStop.colorArgb,
            onColorChange = { newCol ->
                onUpdateFillLive { cur ->
                    val updated = cur.gradientStops.mapIndexed { idx, s ->
                        if (idx == safeIdx) s.copy(colorArgb = newCol) else s
                    }
                    cur.copy(gradientStops = updated)
                }
            },
            onEndGesture = onEndGesture,
            showAlpha = true,
            svHeight = 96.dp,
            onOpenWindow = onOpenColorWindow
        )

        // Angle control
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Angle", color = colors.textSecondary, fontSize = 12.sp)
            TickRulerSlider(
                value = fill.gradientAngleDeg,
                min = 0f,
                max = 360f,
                onValueChangeLive = { ang -> onUpdateFillLive { it.copy(gradientAngleDeg = ang) } },
                onDragEnd = onEndGesture,
                modifier = Modifier.weight(1f).height(32.dp)
            )
            Text("${fill.gradientAngleDeg.roundToInt()}°", style = TabularNumberStyle, color = colors.accent, fontSize = 12.sp)
        }

        // Preset gradient chips neatly integrated below
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(GRADIENT_PRESETS) { (name, presetStops) ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.rail)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                        .clickable {
                            onSelectStop(0)
                            onUpdateFillCommitted { it.copy(gradientStops = presetStops) }
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(presetStops.map { Color(it.colorArgb.toInt()) }))
                    )
                    Text(name, color = colors.textPrimary, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
fun ColorWindowDialog(
    initialArgb: Long,
    title: String = "Colour Window",
    showAlpha: Boolean = true,
    onDismiss: () -> Unit,
    onColorCommitted: (Long) -> Unit
) {
    val colors = LocalAiMotionColors.current
    var draftArgb by remember(initialArgb) { mutableLongStateOf(initialArgb) }
    var tab by remember { mutableIntStateOf(0) } // 0=Box, 1=RGB/Hex, 2=Palette
    var hexInput by remember(initialArgb) {
        mutableStateOf("%08X".format(initialArgb.toInt()))
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.panel,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                .testTag("color_window_dialog")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CheckerSwatchBox(
                            argb = initialArgb,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(6.dp))
                        )
                        Text("→", color = colors.textSecondary, fontSize = 12.sp)
                        CheckerSwatchBox(
                            argb = draftArgb,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(1.5.dp, colors.accent, RoundedCornerShape(6.dp))
                        )
                    }
                }

                // Mode Tabs (Box / RGB & Hex / Palette)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Colour Box", "RGB / Hex", "Palette").forEachIndexed { idx, lbl ->
                        val sel = tab == idx
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (sel) colors.cardElevated else colors.rail,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, if (sel) colors.accent else colors.borderSubtle, RoundedCornerShape(10.dp))
                                .clickable { tab = idx }
                        ) {
                            Text(
                                text = lbl,
                                color = if (sel) colors.accent else colors.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(vertical = 8.dp).padding(horizontal = 6.dp)
                            )
                        }
                    }
                }

                when (tab) {
                    0 -> {
                        AlightColorPicker(
                            currentArgb = draftArgb,
                            onColorChange = {
                                draftArgb = it
                                hexInput = "%08X".format(it.toInt())
                            },
                            onEndGesture = {},
                            showAlpha = showAlpha,
                            svHeight = 160.dp,
                            onOpenWindow = null
                        )
                    }
                    1 -> {
                        val intCol = draftArgb.toInt()
                        val a = AndroidColor.alpha(intCol)
                        val r = AndroidColor.red(intCol)
                        val g = AndroidColor.green(intCol)
                        val b = AndroidColor.blue(intCol)

                        OutlinedTextField(
                            value = hexInput,
                            onValueChange = { raw ->
                                val clean = raw.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(8)
                                hexInput = clean
                                if (clean.length == 6 || clean.length == 8) {
                                    val parsed = clean.toLongOrNull(16)
                                    if (parsed != null) {
                                        draftArgb = if (clean.length == 6) (0xFF000000L or parsed) else parsed
                                    }
                                }
                            },
                            prefix = { Text("#", color = colors.accent) },
                            label = { Text("AARRGGBB or RRGGBB") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.accent,
                                unfocusedBorderColor = colors.borderSubtle,
                                focusedTextColor = colors.textPrimary,
                                unfocusedTextColor = colors.textPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        @Composable
                        fun ChannelRow(label: String, channelVal: Int, trackColor: Color, onVal: (Int) -> Unit) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(label, color = colors.textSecondary, fontSize = 12.sp, modifier = Modifier.width(18.dp))
                                Slider(
                                    value = channelVal.toFloat(),
                                    onValueChange = { onVal(it.roundToInt().coerceIn(0, 255)) },
                                    valueRange = 0f..255f,
                                    colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = trackColor),
                                    modifier = Modifier.weight(1f)
                                )
                                Text("$channelVal", style = TabularNumberStyle, color = colors.textPrimary, fontSize = 12.sp, modifier = Modifier.width(34.dp))
                            }
                        }

                        ChannelRow("R", r, Color(0xFFE85D5D)) { nr ->
                            draftArgb = AndroidColor.argb(a, nr, g, b).toLong() and 0xFFFFFFFFL
                            hexInput = "%08X".format(draftArgb.toInt())
                        }
                        ChannelRow("G", g, Color(0xFF38B55B)) { ng ->
                            draftArgb = AndroidColor.argb(a, r, ng, b).toLong() and 0xFFFFFFFFL
                            hexInput = "%08X".format(draftArgb.toInt())
                        }
                        ChannelRow("B", b, Color(0xFF45B0C0)) { nb ->
                            draftArgb = AndroidColor.argb(a, r, g, nb).toLong() and 0xFFFFFFFFL
                            hexInput = "%08X".format(draftArgb.toInt())
                        }
                        if (showAlpha) {
                            ChannelRow("A", a, colors.accent) { na ->
                                draftArgb = AndroidColor.argb(na, r, g, b).toLong() and 0xFFFFFFFFL
                                hexInput = "%08X".format(draftArgb.toInt())
                            }
                        }
                    }
                    else -> {
                        val rows = CURATED_SWATCHES.chunked(6)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            rows.forEach { rowSwatches ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    rowSwatches.forEach { sw ->
                                        val isSel = draftArgb == sw
                                        CheckerSwatchBox(
                                            argb = sw,
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .border(
                                                    width = if (isSel) 2.5.dp else 1.dp,
                                                    color = if (isSel) colors.accent else colors.borderSubtle,
                                                    shape = CircleShape
                                                )
                                                .clickable {
                                                    draftArgb = sw
                                                    hexInput = "%08X".format(sw.toInt())
                                                }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = colors.textSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onColorCommitted(draftArgb) },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                        modifier = Modifier.testTag("color_window_apply_button")
                    ) {
                        Text("Apply", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun CheckerSwatchBox(argb: Long, modifier: Modifier = Modifier) {
    val colors = LocalAiMotionColors.current
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cell = (size.minDimension / 4f).coerceAtLeast(4f)
            val cols = (size.width / cell).toInt() + 1
            val rows = (size.height / cell).toInt() + 1
            for (r in 0..rows) {
                for (c in 0..cols) {
                    drawRect(
                        color = if ((r + c) % 2 == 0) colors.controlSurface else colors.gutter,
                        topLeft = Offset(c * cell, r * cell),
                        size = Size(cell, cell)
                    )
                }
            }
            drawRect(color = Color(argb.toInt()))
        }
    }
}
