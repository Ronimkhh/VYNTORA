package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.ui.theme.AppText
import com.example.ui.theme.StudioPalette

/** Borderless, ripple-free pressable used across studio surfaces. */
fun Modifier.studioClickable(
    enabled: Boolean = true,
    role: Role? = Role.Button,
    onClick: () -> Unit
): Modifier = this.then(
    Modifier.clickable(
        interactionSource = MutableInteractionSource(),
        indication = null,
        enabled = enabled,
        role = role,
        onClick = onClick
    )
)

@Composable
fun StudioDivider(modifier: Modifier = Modifier, color: Color = StudioPalette.Divider) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

@Composable
fun StudioCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    selected: Boolean = false,
    background: Color = StudioPalette.CardPanel,
    borderColor: Color = if (selected) StudioPalette.SelectedBorder else StudioPalette.Border,
    contentPadding: PaddingValues = PaddingValues(12.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(background)
            .border(1.dp, borderColor, shape)
            .then(if (onClick != null) Modifier.clickable(enabled = true, role = Role.Button, onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content
    )
}

enum class StudioButtonStyle { Primary, Secondary, Ghost, Danger }

@Composable
fun StudioButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: StudioButtonStyle = StudioButtonStyle.Primary,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    fillWidth: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val background = when (style) {
        StudioButtonStyle.Primary -> if (pressed) StudioPalette.AccentHover else StudioPalette.Accent
        StudioButtonStyle.Secondary -> if (pressed) StudioPalette.Elevated else StudioPalette.InputBg
        StudioButtonStyle.Ghost -> if (pressed) StudioPalette.SecondaryPanel else Color.Transparent
        StudioButtonStyle.Danger -> if (pressed) StudioPalette.Error.copy(alpha = 0.82f) else StudioPalette.Error
    }
    val contentColor = when (style) {
        StudioButtonStyle.Primary -> StudioPalette.OnAccent
        StudioButtonStyle.Secondary -> StudioPalette.TextPrimary
        StudioButtonStyle.Ghost -> StudioPalette.TextSecondary
        StudioButtonStyle.Danger -> StudioPalette.MainBg
    }.let { if (enabled) it else StudioPalette.TextMuted }
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .defaultMinSize(minHeight = 44.dp)
            .clip(shape)
            .background(if (enabled) background else StudioPalette.InputBg.copy(alpha = 0.5f))
            .then(
                if (style == StudioButtonStyle.Secondary) Modifier.border(1.dp, StudioPalette.Border, shape) else Modifier
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = if (fillWidth) Arrangement.Center else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text = text, style = AppText.BodyMedium, color = contentColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun StudioIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = StudioPalette.TextSecondary,
    active: Boolean = false,
    activeTint: Color = StudioPalette.Accent,
    enabled: Boolean = true,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    background: Color = Color.Transparent,
    bordered: Boolean = false
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(if (active) StudioPalette.AccentSubtleBg else background)
            .then(if (bordered) Modifier.border(1.dp, StudioPalette.Border, shape) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = when {
                !enabled -> StudioPalette.TextMuted.copy(alpha = 0.5f)
                active -> activeTint
                else -> tint
            },
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun StudioTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    label: String? = null,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    minLines: Int = 1,
    textStyle: TextStyle = AppText.Body,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    Column(modifier = modifier) {
        if (label != null) {
            Text(
                text = label,
                style = AppText.Label,
                color = StudioPalette.TextSecondary,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            minLines = minLines,
            textStyle = textStyle.copy(color = if (enabled) StudioPalette.TextPrimary else StudioPalette.TextMuted),
            cursorBrush = SolidColor(StudioPalette.Accent),
            keyboardOptions = keyboardOptions,
            visualTransformation = visualTransformation,
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(StudioPalette.InputBg)
                        .border(1.dp, if (focused) StudioPalette.FocusBorder else StudioPalette.Border, shape)
                        .padding(horizontal = 12.dp, vertical = if (singleLine) 11.dp else 10.dp),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top
                ) {
                    if (leadingIcon != null) {
                        Icon(
                            imageVector = leadingIcon,
                            contentDescription = null,
                            tint = if (focused) StudioPalette.Accent else StudioPalette.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            Text(text = placeholder, style = textStyle, color = StudioPalette.TextMuted)
                        }
                        inner()
                    }
                    if (trailing != null) {
                        Spacer(Modifier.width(8.dp))
                        trailing()
                    }
                }
            }
        )
    }
}

@Composable
fun StudioSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        colors = SliderDefaults.colors(
            thumbColor = StudioPalette.Accent,
            activeTrackColor = StudioPalette.Accent,
            inactiveTrackColor = StudioPalette.InputBg,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
            disabledThumbColor = StudioPalette.TextMuted,
            disabledActiveTrackColor = StudioPalette.Border,
            disabledInactiveTrackColor = StudioPalette.InputBg
        )
    )
}

@Composable
fun StudioSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = StudioPalette.OnAccent,
            checkedTrackColor = StudioPalette.Accent,
            checkedBorderColor = StudioPalette.Accent,
            uncheckedThumbColor = StudioPalette.TextSecondary,
            uncheckedTrackColor = StudioPalette.InputBg,
            uncheckedBorderColor = StudioPalette.Border
        )
    )
}

@Composable
fun StudioChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(8.dp)
    val tint = when {
        !enabled -> StudioPalette.TextMuted.copy(alpha = 0.6f)
        selected -> StudioPalette.Accent
        else -> StudioPalette.TextSecondary
    }
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) StudioPalette.AccentSubtleBg else StudioPalette.InputBg)
            .border(1.dp, if (selected) StudioPalette.SelectedBorder else StudioPalette.Border, shape)
            .clickable(enabled = enabled, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text = text, style = AppText.Label, color = tint, maxLines = 1)
    }
}

@Composable
fun StudioSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(StudioPalette.InputBg)
            .border(1.dp, StudioPalette.Border, RoundedCornerShape(10.dp))
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (selected) StudioPalette.AccentSubtleBg else Color.Transparent)
                    .clickable(enabled = enabled, role = Role.Tab, onClick = { onSelect(index) })
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = AppText.Label,
                    color = if (selected) StudioPalette.Accent else StudioPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun StudioSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = AppText.SectionTitle,
            color = StudioPalette.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) trailing()
    }
}

@Composable
fun StudioBadge(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = StudioPalette.Accent
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(text = text, style = AppText.Metadata, color = color, maxLines = 1)
    }
}

@Composable
fun StudioEmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = modifier.padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(StudioPalette.CardPanel)
                .border(1.dp, StudioPalette.Border, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = StudioPalette.Accent, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(text = title, style = AppText.SectionTitle, color = StudioPalette.TextPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            text = message,
            style = AppText.Secondary,
            color = StudioPalette.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 320.dp)
        )
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            StudioButton(text = actionText, onClick = onAction, style = StudioButtonStyle.Secondary)
        }
    }
}

@Composable
fun StudioTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(StudioPalette.CardPanel)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            StudioIconButton(
                icon = com.example.ui.icons.ChromeIcons.Back,
                contentDescription = "Back",
                onClick = onBack
            )
        } else {
            Spacer(Modifier.width(10.dp))
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
        ) {
            Text(
                text = title,
                style = AppText.ScreenTitle,
                color = StudioPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = AppText.Secondary,
                    color = StudioPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

@Composable
fun StudioProgressBar(progress: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(StudioPalette.InputBg)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(StudioPalette.Accent)
        )
    }
}

/**
 * Centered modal panel. Uses the strict palette and avoids platform-default dialog chrome.
 */
@Composable
fun StudioDialog(
    onDismissRequest: () -> Unit,
    title: String,
    confirmText: String = "Done",
    onConfirm: (() -> Unit)? = null,
    dismissText: String? = null,
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioPalette.Scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(StudioPalette.SecondaryPanel)
                    .border(1.dp, StudioPalette.Border, RoundedCornerShape(16.dp))
                    // Swallow taps inside the panel so they do not dismiss the dialog.
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(18.dp)
            ) {
                Text(text = title, style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
                Spacer(Modifier.height(12.dp))
                content()
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (dismissText != null) {
                        StudioButton(
                            text = dismissText,
                            onClick = onDismissRequest,
                            style = StudioButtonStyle.Ghost
                        )
                    }
                    if (onConfirm != null) {
                        StudioButton(
                            text = confirmText,
                            onClick = onConfirm,
                            enabled = confirmEnabled,
                            style = if (destructive) StudioButtonStyle.Danger else StudioButtonStyle.Primary
                        )
                    } else if (dismissText == null) {
                        StudioButton(text = confirmText, onClick = onDismissRequest, style = StudioButtonStyle.Secondary)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        containerColor = StudioPalette.SecondaryPanel,
        contentColor = StudioPalette.TextPrimary,
        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 8.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(StudioPalette.Border)
            )
        },
        content = content
    )
}

data class StudioMenuItem(
    val label: String,
    val icon: ImageVector? = null,
    val onClick: () -> Unit,
    val tint: Color = StudioPalette.TextPrimary,
    val enabled: Boolean = true
)

/** Lightweight anchored overflow menu styled with the strict palette. */
@Composable
fun StudioDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<StudioMenuItem>,
    modifier: Modifier = Modifier
) {
    if (!expanded) return
    Popup(
        alignment = Alignment.TopEnd,
        offset = IntOffset(0, 4),
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true)
    ) {
        Column(
            modifier = modifier
                .widthIn(min = 190.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(StudioPalette.Elevated)
                .border(1.dp, StudioPalette.Border, RoundedCornerShape(12.dp))
                .padding(6.dp)
        ) {
            items.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            enabled = item.enabled,
                            role = Role.Button,
                            onClick = {
                                onDismissRequest()
                                item.onClick()
                            }
                        )
                        .alpha(if (item.enabled) 1f else 0.45f)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.icon != null) {
                        Icon(item.icon, contentDescription = null, tint = item.tint, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(text = item.label, style = AppText.Body, color = item.tint, maxLines = 1)
                }
            }
        }
    }
}

/** Small status toast pill used for global non-blocking messages. */
@Composable
fun StudioToast(message: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .widthIn(max = 360.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(StudioPalette.Elevated)
            .border(1.dp, StudioPalette.Border, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 11.dp)
    ) {
        Text(text = message, style = AppText.Body, color = StudioPalette.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun StudioScreenBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier = modifier.fillMaxSize().background(StudioPalette.MainBg), content = content)
}

@Suppress("unused")
private val StudioTextWeights = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold)
