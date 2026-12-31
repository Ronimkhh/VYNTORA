/*
 * Icon primitives adapted from AbsentMotion (Apache License 2.0).
 * See THIRD_PARTY_NOTICES.md at the repository root.
 */
package com.example.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke

@Composable
fun MediaGridIcon(modifier: Modifier, color: Color = Color.White) = Canvas(modifier) {
    val unit = size.width / 24
    for (y in 0..1) for (x in 0..2) {
        drawRoundRect(color, Offset((1 + x * 8) * unit, (5 + y * 8) * unit), Size(6 * unit, 6 * unit), CornerRadius(1.2f * unit))
    }
}

@Composable
fun MediaAlbumArrow(modifier: Modifier, color: Color = Color.White) = Canvas(modifier) {
    val path = Path().apply {
        moveTo(size.width * 0.12f, size.height * 0.3f)
        lineTo(size.width * 0.5f, size.height * 0.72f)
        lineTo(size.width * 0.88f, size.height * 0.3f)
    }
    drawPath(path, color, style = Stroke(size.width * 0.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable
fun MediaPlayIcon(modifier: Modifier, color: Color = Color.White) = Canvas(modifier) {
    val inset = size.width * 0.1f
    val path = Path().apply {
        moveTo(inset, inset)
        lineTo(size.width - inset, size.height / 2)
        lineTo(inset, size.height - inset)
        close()
    }
    drawPath(path, color)
    drawPath(path, color, style = Stroke(inset * 1.6f, join = StrokeJoin.Round, cap = StrokeCap.Round))
}
