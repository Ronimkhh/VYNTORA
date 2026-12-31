package com.example.ui.screens.editor

import android.content.Intent
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.ExportConfig
import com.example.engine.ExportOutcome
import com.example.engine.ExportProgress
import com.example.engine.ExportQuality
import com.example.engine.Mp4Exporter
import com.example.model.ProjectDocument
import com.example.ui.theme.LocalAiMotionColors
import com.example.ui.theme.TabularNumberStyle
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportMp4Sheet(
    project: ProjectDocument,
    playheadMs: Long,
    exportProgress: ExportProgress?,
    exportOutcome: ExportOutcome?,
    onStartExport: (ExportConfig) -> Unit,
    onCancelExport: () -> Unit,
    onClearOutcome: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalAiMotionColors.current
    val context = LocalContext.current

    val resChoices = listOf("Same", "720p", "1080p", "4K")
    var selectedRes by remember { mutableStateOf("Same") }
    val fpsChoices = listOf(0, 24, 30, 60) // 0 == Same
    var selectedFps by remember { mutableIntStateOf(0) }
    var selectedQuality by remember { mutableStateOf(ExportQuality.MEDIUM) }
    var includeAudio by remember { mutableStateOf(true) }
    var trimFromPlayhead by remember { mutableStateOf(false) }

    fun computeExportSize(): Pair<Int, Int> {
        val ratio = project.width.toFloat() / max(1, project.height)
        val shortEdge = when (selectedRes) {
            "720p" -> 720
            "1080p" -> 1080
            "4K" -> 2160
            else -> return project.width to project.height
        }
        return if (ratio >= 1f) {
            (((shortEdge * ratio).roundToInt() / 2) * 2) to ((shortEdge / 2) * 2)
        } else {
            ((shortEdge / 2) * 2) to (((shortEdge / ratio).roundToInt() / 2) * 2)
        }
    }

    val (outW, outH) = computeExportSize()
    val outFps = if (selectedFps == 0) project.fps else selectedFps
    val startRangeMs = if (trimFromPlayhead && playheadMs < project.durationMs - 500L) playheadMs else 0L
    val config = ExportConfig(
        width = outW,
        height = outH,
        fps = outFps,
        quality = selectedQuality,
        includeAudio = includeAudio,
        startMs = startRangeMs,
        endMs = project.durationMs
    )
    val estMb = Mp4Exporter.estimateSizeMb(config)
    val estSec = Mp4Exporter.estimateSeconds(config)

    ModalBottomSheet(
        onDismissRequest = {
            if (exportProgress == null) {
                onClearOutcome()
                onDismiss()
            }
        },
        containerColor = colors.panel,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Export Video (MP4)", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)

            when {
                exportProgress != null -> {
                    Text(exportProgress.statusText, color = colors.textSecondary, fontSize = 13.sp)
                    val frac = if (exportProgress.totalFrames > 0) {
                        exportProgress.currentFrame.toFloat() / exportProgress.totalFrames.toFloat()
                    } else 0f
                    LinearProgressIndicator(
                        progress = { frac.coerceIn(0f, 1f) },
                        color = colors.accent,
                        trackColor = colors.rail,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                    Text(
                        text = "${(frac * 100).roundToInt()}% (${exportProgress.currentFrame}/${exportProgress.totalFrames} frames)",
                        style = TabularNumberStyle,
                        color = colors.accent,
                        fontSize = 12.sp
                    )
                    OutlinedButton(
                        onClick = onCancelExport,
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        Text("Cancel Export", color = colors.dangerRed)
                    }
                }

                exportOutcome is ExportOutcome.Success -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = colors.rulerGreen, modifier = Modifier.size(28.dp))
                        Column {
                            Text("Saved to Movies/AI Motion", color = colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "${exportOutcome.fileName} (${"%.1f".format(exportOutcome.sizeBytes / (1024f * 1024f))} MB)",
                                style = TabularNumberStyle,
                                color = colors.textSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "video/mp4"
                                    putExtra(Intent.EXTRA_STREAM, exportOutcome.uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(send, "Share MP4"))
                            },
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share", color = colors.accent)
                        }
                        OutlinedButton(
                            onClick = {
                                val view = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(exportOutcome.uri, "video/mp4")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching { context.startActivity(view) }
                            },
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Icon(Icons.Outlined.OpenInNew, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open", color = colors.textPrimary)
                        }
                    }

                    Button(
                        onClick = { onClearOutcome(); onDismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Done", fontWeight = FontWeight.SemiBold)
                    }
                }

                exportOutcome is ExportOutcome.Failure -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = colors.dangerRed, modifier = Modifier.size(28.dp))
                        Text(exportOutcome.errorMessage, color = colors.dangerRed, fontSize = 13.sp)
                    }
                    Button(
                        onClick = { onStartExport(config) },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Retry Export", fontWeight = FontWeight.SemiBold)
                    }
                }

                else -> {
                    Text("Resolution", color = colors.textSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        resChoices.forEach { res ->
                            ExportChip(label = res, selected = selectedRes == res) { selectedRes = res }
                        }
                    }

                    Text("Frame Rate", color = colors.textSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        fpsChoices.forEach { fps ->
                            val lbl = if (fps == 0) "Same (${project.fps})" else "$fps fps"
                            ExportChip(label = lbl, selected = selectedFps == fps) { selectedFps = fps }
                        }
                    }

                    Text("Bitrate Quality", color = colors.textSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportQuality.entries.forEach { q ->
                            ExportChip(label = q.label, selected = selectedQuality == q) { selectedQuality = q }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Include Audio", color = colors.textPrimary, fontSize = 13.sp)
                        Switch(
                            checked = includeAudio,
                            onCheckedChange = { includeAudio = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = colors.accent)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Trim From Playhead (${startRangeMs / 1000f}s)", color = colors.textPrimary, fontSize = 13.sp)
                        Switch(
                            checked = trimFromPlayhead,
                            onCheckedChange = { trimFromPlayhead = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = colors.accent)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.rail,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${outW}×${outH} · ${outFps}fps", style = TabularNumberStyle, color = colors.textPrimary, fontSize = 12.sp)
                            Text("Est. ${"%.1f".format(estMb)} MB · ~${estSec}s", style = TabularNumberStyle, color = colors.accent, fontSize = 12.sp)
                        }
                    }

                    Button(
                        onClick = { onStartExport(config) },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("start_mp4_export_button")
                    ) {
                        Text("Export MP4", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ExportChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalAiMotionColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) colors.cardElevated else colors.rail,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, if (selected) colors.accent else colors.borderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = if (selected) colors.accent else colors.textPrimary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}
