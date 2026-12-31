package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.example.model.AnimationSpeed
import com.example.ui.theme.LocalAiMotionColors
import com.example.ui.theme.LocalAnimationSpeed
import com.example.ui.theme.LocalReduceMotion
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Scales animation durations uniformly according to the global AnimationSpeed preference.
 */
@Composable
fun durationScaled(baseMs: Int): Int {
    if (LocalReduceMotion.current) return 0
    val speed = LocalAnimationSpeed.current
    return (baseMs * speed.scale).roundToInt().coerceAtLeast(35)
}

@Composable
fun <T> iosSpring(
    dampingRatio: Float = 0.84f,
    baseStiffness: Float = Spring.StiffnessMediumLow
): FiniteAnimationSpec<T> {
    if (LocalReduceMotion.current) return snap<T>()
    val speed = LocalAnimationSpeed.current
    val stiffnessScale = when (speed) {
        AnimationSpeed.FAST -> 1.9f
        AnimationSpeed.NORMAL -> 1.0f
        AnimationSpeed.SLOW -> 0.52f
    }
    return spring(dampingRatio = dampingRatio, stiffness = baseStiffness * stiffnessScale)
}

@Composable
fun StaggeredReveal(
    visible: Boolean = true,
    index: Int = 0,
    stepDelayMs: Int = 24,
    triggerKey: Any? = visible,
    content: @Composable () -> Unit
) {
    val speed = LocalAnimationSpeed.current
    val reduceMotion = LocalReduceMotion.current
    var shown by remember(triggerKey) { mutableStateOf(false) }

    LaunchedEffect(visible, triggerKey, speed, reduceMotion) {
        if (visible) {
            val d = if (reduceMotion) 0 else ((index * stepDelayMs) * speed.scale).roundToInt().coerceAtMost(360)
            if (d > 0) delay(d.toLong())
            shown = true
        } else {
            shown = false
        }
    }

    val progress by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = iosSpring(dampingRatio = 0.86f, baseStiffness = Spring.StiffnessMediumLow),
        label = "staggeredReveal"
    )

    Box(
        modifier = Modifier.graphicsLayer {
            alpha = progress
            val s = 0.92f + 0.08f * progress
            scaleX = s
            scaleY = s
            translationY = (1f - progress) * 16f
        }
    ) {
        content()
    }
}

fun Modifier.captureAnchorBounds(onBounds: (IntRect) -> Unit): Modifier =
    this.onGloballyPositioned { coords ->
        val b = coords.boundsInWindow()
        onBounds(
            IntRect(
                left = b.left.roundToInt(),
                top = b.top.roundToInt(),
                right = b.right.roundToInt(),
                bottom = b.bottom.roundToInt()
            )
        )
    }

data class IosMenuItem(
    val label: String,
    val icon: ImageVector? = null,
    val subtitle: String? = null,
    val selected: Boolean = false,
    val isDestructive: Boolean = false,
    val enabled: Boolean = true,
    val testTag: String? = null,
    val onClick: () -> Unit
)

data class IosMenuSection(
    val title: String? = null,
    val columns: Int = 1,
    val items: List<IosMenuItem>
)

private class AnchoredPopoverPositionProvider(
    private val explicitAnchorBounds: IntRect?,
    private val preferAbove: Boolean,
    private val marginPx: Int,
    private val gapPx: Int
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val anchor = explicitAnchorBounds ?: anchorBounds
        val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
        val rawX = if (anchor.center.x > windowSize.width / 2) {
            anchor.right - popupContentSize.width
        } else {
            anchor.left
        }
        val x = rawX.coerceIn(marginPx, maxX)

        val spaceAbove = anchor.top - marginPx
        val spaceBelow = windowSize.height - anchor.bottom - marginPx
        val placeAbove = if (preferAbove) {
            spaceAbove >= popupContentSize.height + gapPx || spaceAbove > spaceBelow
        } else {
            spaceBelow < popupContentSize.height + gapPx && spaceAbove > spaceBelow
        }

        val rawY = if (placeAbove) {
            anchor.top - popupContentSize.height - gapPx
        } else {
            anchor.bottom + gapPx
        }
        val maxY = (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx)
        val y = rawY.coerceIn(marginPx, maxY)
        return IntOffset(x, y)
    }
}

/**
 * Compact anchored iOS-inspired floating popover menu.
 * Appears directly beside its anchor trigger with a localized bottom-to-top stack reveal.
 * Never expands across the full screen.
 */
@Composable
fun IosAnchoredPopupMenu(
    sections: List<IosMenuSection>,
    onDismiss: () -> Unit,
    title: String? = null,
    explicitAnchorBounds: IntRect? = null,
    preferAbove: Boolean = false,
    menuWidth: Dp = 212.dp,
    maxHeight: Dp = 330.dp,
    testTag: String? = null
) {
    val colors = LocalAiMotionColors.current
    val density = LocalDensity.current
    val enterMs = durationScaled(165)

    val marginPx = with(density) { 10.dp.roundToPx() }
    val gapPx = with(density) { 6.dp.roundToPx() }
    val positionProvider = remember(explicitAnchorBounds, preferAbove, marginPx, gapPx) {
        AnchoredPopoverPositionProvider(
            explicitAnchorBounds = explicitAnchorBounds,
            preferAbove = preferAbove,
            marginPx = marginPx,
            gapPx = gapPx
        )
    }

    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            clippingEnabled = true
        )
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(enterMs)) +
                scaleIn(
                    initialScale = 0.88f,
                    transformOrigin = TransformOrigin(0.5f, 1f),
                    animationSpec = iosSpring(0.82f, Spring.StiffnessMedium)
                ) +
                slideInVertically(tween(enterMs)) { 18 },
            exit = fadeOut(tween((enterMs * 0.65f).roundToInt()))
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.panel,
                shadowElevation = 14.dp,
                modifier = Modifier
                    .width(menuWidth)
                    .heightIn(max = maxHeight)
                    .shadow(14.dp, RoundedCornerShape(18.dp))
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                colors.cardElevated.copy(alpha = if (colors.isLight) 0.96f else 0.95f),
                                colors.panel.copy(alpha = 0.97f)
                            )
                        )
                    )
                    .border(
                        0.9.dp,
                        Brush.verticalGradient(
                            listOf(
                                colors.glassBorder.copy(alpha = if (colors.isLight) 0.85f else 0.36f),
                                colors.borderSubtle.copy(alpha = 0.88f)
                            )
                        ),
                        RoundedCornerShape(18.dp)
                    )
                    .let { m -> if (testTag != null) m.testTag(testTag) else m }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!title.isNullOrBlank()) {
                        Text(
                            text = title,
                            color = colors.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    var globalIndex = 0
                    sections.forEachIndexed { sIdx, section ->
                        if (sIdx > 0) {
                            HorizontalDivider(
                                color = colors.borderSubtle.copy(alpha = 0.5f),
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (!section.title.isNullOrBlank()) {
                                Text(
                                    text = section.title.uppercase(),
                                    color = colors.textMuted,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.5.sp,
                                    modifier = Modifier.padding(start = 6.dp, top = 2.dp)
                                )
                            }

                            val cols = section.columns.coerceAtLeast(1)
                            if (cols == 1) {
                                section.items.forEach { item ->
                                    val myIdx = globalIndex++
                                    StaggeredReveal(
                                        visible = visible,
                                        index = myIdx,
                                        stepDelayMs = 20
                                    ) {
                                        IosMenuRowButton(
                                            item = item,
                                            onTrigger = {
                                                onDismiss()
                                                item.onClick()
                                            }
                                        )
                                    }
                                }
                            } else {
                                section.items.chunked(cols).forEach { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        rowItems.forEach { item ->
                                            val myIdx = globalIndex++
                                            Box(modifier = Modifier.weight(1f)) {
                                                StaggeredReveal(
                                                    visible = visible,
                                                    index = myIdx,
                                                    stepDelayMs = 20
                                                ) {
                                                    IosMenuRowButton(
                                                        item = item,
                                                        onTrigger = {
                                                            onDismiss()
                                                            item.onClick()
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        repeat(cols - rowItems.size) {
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
}

@Composable
private fun IosMenuRowButton(
    item: IosMenuItem,
    onTrigger: () -> Unit
) {
    val colors = LocalAiMotionColors.current
    val shape = RoundedCornerShape(12.dp)

    val bgBrush = when {
        item.isDestructive -> Brush.verticalGradient(
            listOf(colors.dangerRed.copy(alpha = 0.22f), colors.dangerRed.copy(alpha = 0.12f))
        )
        item.selected -> Brush.verticalGradient(
            listOf(colors.accent.copy(alpha = 0.22f), colors.cardElevated)
        )
        else -> Brush.verticalGradient(
            listOf(colors.cardElevated.copy(alpha = 0.85f), colors.rail)
        )
    }

    val borderColor = when {
        !item.enabled -> colors.borderSubtle.copy(alpha = 0.35f)
        item.isDestructive -> colors.dangerRed.copy(alpha = 0.55f)
        item.selected -> colors.accent
        else -> colors.borderSubtle.copy(alpha = 0.7f)
    }

    val fgColor = when {
        !item.enabled -> colors.textMuted
        item.isDestructive -> colors.dangerRed
        item.selected -> colors.accent
        else -> colors.textPrimary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (item.enabled) 1f else 0.45f)
            .clip(shape)
            .background(bgBrush)
            .border(0.8.dp, borderColor, shape)
            .clickable(enabled = item.enabled, onClick = onTrigger)
            .let { m -> if (item.testTag != null) m.testTag(item.testTag) else m }
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (item.icon != null) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        when {
                            item.isDestructive -> colors.dangerRed.copy(alpha = 0.18f)
                            item.selected -> colors.accent.copy(alpha = 0.18f)
                            else -> colors.panel
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = when {
                        !item.enabled -> colors.textMuted
                        item.isDestructive -> colors.dangerRed
                        else -> colors.accent
                    },
                    modifier = Modifier.size(15.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.label,
                color = fgColor,
                fontSize = 12.5.sp,
                fontWeight = if (item.selected || item.isDestructive) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!item.subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = item.subtitle,
                    color = colors.textSecondary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Refined iOS-inspired translucent glass card surface used selectively across Settings,
 * floating navigation, and elevated sheets so every screen shares one cohesive visual language.
 */
@Composable
fun Modifier.iosGlassCard(
    shape: Shape = RoundedCornerShape(18.dp),
    selected: Boolean = false,
    accentGlow: Boolean = false,
    elevation: Dp = 6.dp
): Modifier {
    val colors = LocalAiMotionColors.current
    val topFill = when {
        selected && colors.isLight -> colors.cardElevated.copy(alpha = 0.96f)
        selected -> colors.cardElevated.copy(alpha = 0.88f)
        colors.isLight -> Color.White.copy(alpha = 0.72f)
        else -> colors.cardElevated.copy(alpha = 0.56f)
    }
    val bottomFill = when {
        selected && colors.isLight -> colors.panel.copy(alpha = 0.92f)
        selected -> colors.panel.copy(alpha = 0.82f)
        colors.isLight -> colors.panel.copy(alpha = 0.64f)
        else -> colors.panel.copy(alpha = 0.44f)
    }
    val topRim = when {
        selected || accentGlow -> colors.accent.copy(alpha = if (colors.isLight) 0.55f else 0.62f)
        colors.isLight -> Color.White.copy(alpha = 0.95f)
        else -> Color.White.copy(alpha = 0.16f)
    }
    val bottomRim = when {
        selected || accentGlow -> colors.accent.copy(alpha = if (colors.isLight) 0.30f else 0.28f)
        colors.isLight -> colors.borderSubtle.copy(alpha = 0.75f)
        else -> colors.borderSubtle.copy(alpha = 0.65f)
    }
    return this
        .shadow(
            elevation = if (selected) elevation + 2.dp else elevation,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = if (colors.isLight) 0.08f else 0.26f),
            spotColor = if (accentGlow) colors.accent.copy(alpha = 0.22f)
            else Color.Black.copy(alpha = if (colors.isLight) 0.09f else 0.28f)
        )
        .clip(shape)
        .background(Brush.verticalGradient(listOf(topFill, bottomFill)))
        .border(
            width = if (selected) 1.dp else 0.8.dp,
            brush = Brush.verticalGradient(listOf(topRim, bottomRim)),
            shape = shape
        )
}

