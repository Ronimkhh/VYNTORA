package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.ProjectSummary
import com.example.model.ShapeType
import com.example.ui.components.StudioBadge
import com.example.ui.components.StudioDialog
import com.example.ui.components.StudioDivider
import com.example.ui.components.StudioDropdownMenu
import com.example.ui.components.StudioMenuItem
import com.example.ui.components.StudioTextField
import com.example.ui.icons.ChromeIcons
import com.example.ui.icons.PanelIcons
import com.example.ui.theme.AppText
import com.example.ui.theme.StudioPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun formatDurationShort(durationMs: Long): String {
    val totalSec = (durationMs.coerceAtLeast(0L) + 500L) / 1000L
    val minutes = totalSec / 60L
    val seconds = totalSec % 60L
    return "%d:%02d".format(minutes, seconds)
}

internal fun formatProjectDate(ms: Long): String {
    if (ms <= 0L) return "Not opened yet"
    return SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(ms))
}

internal fun formatProjectLastOpened(ms: Long): String {
    if (ms <= 0L) return "Not opened yet"
    val diff = (System.currentTimeMillis() - ms).coerceAtLeast(0L)
    val minutes = diff / 60000L
    val hours = diff / 3_600_000L
    val days = diff / 86_400_000L
    return when {
        minutes < 1L -> "Just now"
        minutes < 60L -> "$minutes min ago"
        hours < 24L -> "$hours h ago"
        days < 7L -> "$days d ago"
        else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(ms))
    }
}

/** Honest, palette-only project thumbnail placeholder drawn from real ProjectSummary data. */
@Composable
internal fun ProjectPreviewBox(
    project: ProjectSummary,
    modifier: Modifier = Modifier,
    corner: Dp = 8.dp
) {
    val frameColor = StudioPalette.TextPrimary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(Color(project.previewColorArgb.toInt()))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val aspect = project.width.toFloat() / project.height.coerceAtLeast(1).toFloat()
            val maxW = size.width * 0.56f
            val maxH = size.height * 0.68f
            val boxW = if (aspect >= 1f) minOf(maxW, maxH * aspect) else maxH * aspect
            val boxH = boxW / aspect
            val left = (size.width - boxW) / 2f
            val top = (size.height - boxH) / 2f
            val shape = project.previewShape
            val emblemColor = frameColor.copy(alpha = 0.82f)
            when (shape) {
                ShapeType.CIRCLE -> drawOval(emblemColor, Offset(left, top), Size(boxW, boxH))
                ShapeType.SQUARE, ShapeType.RECTANGLE, ShapeType.ROUNDED_SQUARE, ShapeType.ROUNDED_RECT, ShapeType.PILL ->
                    drawRoundRect(
                        emblemColor, Offset(left, top), Size(boxW, boxH),
                        CornerRadius(
                            if (shape == ShapeType.ROUNDED_SQUARE || shape == ShapeType.ROUNDED_RECT || shape == ShapeType.PILL) boxW * 0.18f else 2f
                        )
                    )
                else -> drawCircle(
                    emblemColor,
                    radius = minOf(boxW, boxH) * 0.42f,
                    center = Offset(size.width / 2f, size.height / 2f)
                )
            }
            val frameW = minOf(size.width * 0.7f, size.height * 0.78f * aspect)
            val frameH = frameW / aspect
            drawRoundRect(
                color = frameColor.copy(alpha = 0.28f),
                topLeft = Offset((size.width - frameW) / 2f, (size.height - frameH) / 2f),
                size = Size(frameW, frameH),
                cornerRadius = CornerRadius(4f, 4f),
                style = Stroke(width = 1.5f)
            )
        }
        if (project.pinned) {
            StudioBadge(
                text = "Pinned",
                color = StudioPalette.Warning,
                modifier = Modifier.padding(6.dp)
            )
        }
    }
}

@Composable
internal fun ProjectOverflowMenu(
    project: ProjectSummary,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onPin: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDetails: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    StudioDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        items = listOf(
            StudioMenuItem(label = "Open in editor", icon = ChromeIcons.Play, onClick = onOpen, tint = StudioPalette.Accent),
            StudioMenuItem(label = if (project.pinned) "Unpin" else "Pin to top", icon = PanelIcons.Pin, onClick = onPin),
            StudioMenuItem(label = "Rename", icon = ChromeIcons.Pencil, onClick = onRename),
            StudioMenuItem(label = "Duplicate", icon = ChromeIcons.Copy, onClick = onDuplicate),
            StudioMenuItem(label = "Details", icon = ChromeIcons.PreviewMode, onClick = onDetails),
            StudioMenuItem(label = "Share file", icon = ChromeIcons.Share, onClick = onShare),
            StudioMenuItem(label = "Delete", icon = ChromeIcons.Trash, onClick = onDelete, tint = StudioPalette.Error)
        )
    )
}

@Composable
internal fun ProjectRenameDialog(
    project: ProjectSummary,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit
) {
    var name by remember(project.id) { mutableStateOf(project.name) }
    StudioDialog(
        onDismissRequest = onDismiss,
        title = "Rename project",
        dismissText = "Cancel",
        confirmText = "Save",
        confirmEnabled = name.isNotBlank(),
        onConfirm = {
            onRename(name.trim())
            onDismiss()
        }
    ) {
        StudioTextField(
            value = name,
            onValueChange = { name = it },
            placeholder = "Project name",
            singleLine = true
        )
    }
}

@Composable
internal fun ProjectDeleteDialog(
    project: ProjectSummary,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    StudioDialog(
        onDismissRequest = onDismiss,
        title = "Delete '${project.name}'?",
        dismissText = "Cancel",
        confirmText = "Delete",
        destructive = true,
        onConfirm = {
            onDelete()
            onDismiss()
        }
    ) {
        Text(
            text = "This permanently removes the project file from this device. Shared copies are not affected.",
            style = AppText.Body,
            color = StudioPalette.TextSecondary
        )
    }
}

@Composable
internal fun ProjectDetailsDialog(
    project: ProjectSummary,
    onDismiss: () -> Unit
) {
    StudioDialog(
        onDismissRequest = onDismiss,
        title = "Project details",
        confirmText = "Close"
    ) {
        SettingInfoRow(title = "Name", value = project.name)
        StudioDivider()
        SettingInfoRow(title = "Canvas", value = "${project.width} × ${project.height} px")
        StudioDivider()
        SettingInfoRow(title = "Frame rate", value = "${project.fps} fps")
        StudioDivider()
        SettingInfoRow(title = "Duration", value = formatDurationShort(project.durationMs), mono = true)
        StudioDivider()
        SettingInfoRow(title = "Layers", value = project.layerCount.toString())
        StudioDivider()
        SettingInfoRow(title = "Last opened", value = formatProjectDate(project.lastOpenedAtMs))
        StudioDivider()
        SettingInfoRow(title = "Pinned", value = if (project.pinned) "Yes" else "No")
    }
}
