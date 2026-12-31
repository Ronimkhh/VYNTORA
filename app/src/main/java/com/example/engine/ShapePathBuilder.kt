package com.example.engine

import android.graphics.Path
import android.graphics.RectF
import com.example.model.ShapeType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

object ShapePathBuilder {

    fun buildPath(
        shapeType: ShapeType,
        w: Float,
        h: Float,
        cornerRadius: Float = 24f,
        points: Int = 5,
        innerRatio: Float = 0.48f
    ): Path {
        val hw = w * 0.5f
        val hh = h * 0.5f
        val path = Path()
        val rect = RectF(-hw, -hh, hw, hh)
        val r = cornerRadius.coerceIn(0f, min(hw, hh))

        when (shapeType) {
            ShapeType.CIRCLE -> path.addOval(rect, Path.Direction.CW)
            ShapeType.SQUARE, ShapeType.RECTANGLE -> path.addRect(rect, Path.Direction.CW)
            ShapeType.ROUNDED_SQUARE, ShapeType.ROUNDED_RECT ->
                path.addRoundRect(rect, r, r, Path.Direction.CW)
            ShapeType.PILL -> {
                val pillR = min(hw, hh)
                path.addRoundRect(rect, pillR, pillR, Path.Direction.CW)
            }
            ShapeType.PLUS -> {
                val armW = hw * 0.36f
                val armH = hh * 0.36f
                path.moveTo(-armW, -hh)
                path.lineTo(armW, -hh)
                path.lineTo(armW, -armH)
                path.lineTo(hw, -armH)
                path.lineTo(hw, armH)
                path.lineTo(armW, armH)
                path.lineTo(armW, hh)
                path.lineTo(-armW, hh)
                path.lineTo(-armW, armH)
                path.lineTo(-hw, armH)
                path.lineTo(-hw, -armH)
                path.lineTo(-armW, -armH)
                path.close()
            }
            ShapeType.ARC_RING, ShapeType.RING -> {
                val outerR = min(hw, hh)
                val innerR = outerR * 0.62f
                val outer = RectF(-outerR, -outerR, outerR, outerR)
                val inner = RectF(-innerR, -innerR, innerR, innerR)
                val sweep = if (shapeType == ShapeType.ARC_RING) 280f else 359.5f
                path.arcTo(outer, -90f, sweep, true)
                path.arcTo(inner, -90f + sweep, -sweep, false)
                path.close()
            }
            ShapeType.TRIANGLE -> {
                path.moveTo(0f, -hh)
                path.lineTo(hw, hh)
                path.lineTo(-hw, hh)
                path.close()
            }
            ShapeType.SPEECH_BUBBLE -> {
                val body = RectF(-hw, -hh, hw, hh * 0.72f)
                path.addRoundRect(body, r.coerceAtLeast(16f), r.coerceAtLeast(16f), Path.Direction.CW)
                path.moveTo(-hw * 0.25f, hh * 0.72f)
                path.lineTo(-hw * 0.42f, hh)
                path.lineTo(hw * 0.05f, hh * 0.72f)
                path.close()
            }
            ShapeType.PIE -> {
                path.moveTo(0f, 0f)
                path.arcTo(rect, -90f, 270f, false)
                path.close()
            }
            ShapeType.HEXAGON -> addPolygon(path, 6, hw, hh, -90f)
            ShapeType.PENTAGON -> addPolygon(path, 5, hw, hh, -90f)
            ShapeType.OCTAGON -> addPolygon(path, 8, hw, hh, -67.5f)
            ShapeType.DIAMOND -> addPolygon(path, 4, hw, hh, -90f)
            ShapeType.FLOWER -> {
                val petals = 5
                val outerR = min(hw, hh)
                val innerR = outerR * 0.42f
                for (i in 0 until petals) {
                    val a1 = (i * 2 * PI / petals) - PI / 2
                    val aMid = ((i + 0.5) * 2 * PI / petals) - PI / 2
                    val a2 = ((i + 1) * 2 * PI / petals) - PI / 2
                    val x1 = (cos(a1) * innerR).toFloat()
                    val y1 = (sin(a1) * innerR).toFloat()
                    val cx = (cos(aMid) * outerR * 1.25f).toFloat()
                    val cy = (sin(aMid) * outerR * 1.25f).toFloat()
                    val x2 = (cos(a2) * innerR).toFloat()
                    val y2 = (sin(a2) * innerR).toFloat()
                    if (i == 0) path.moveTo(x1, y1)
                    path.quadTo(cx, cy, x2, y2)
                }
                path.close()
            }
            ShapeType.ARROW, ShapeType.VECTOR_ARROW -> {
                path.moveTo(-hw, -hh * 0.35f)
                path.lineTo(hw * 0.15f, -hh * 0.35f)
                path.lineTo(hw * 0.15f, -hh * 0.85f)
                path.lineTo(hw, 0f)
                path.lineTo(hw * 0.15f, hh * 0.85f)
                path.lineTo(hw * 0.15f, hh * 0.35f)
                path.lineTo(-hw, hh * 0.35f)
                path.close()
            }
            ShapeType.TRAPEZOID -> {
                path.moveTo(-hw * 0.6f, -hh)
                path.lineTo(hw * 0.6f, -hh)
                path.lineTo(hw, hh)
                path.lineTo(-hw, hh)
                path.close()
            }
            ShapeType.PARALLELOGRAM -> {
                path.moveTo(-hw * 0.5f, -hh)
                path.lineTo(hw, -hh)
                path.lineTo(hw * 0.5f, hh)
                path.lineTo(-hw, hh)
                path.close()
            }
            ShapeType.CRESCENT -> {
                val outerR = min(hw, hh)
                path.addCircle(0f, 0f, outerR, Path.Direction.CW)
                val cut = Path().apply {
                    addCircle(outerR * 0.42f, -outerR * 0.1f, outerR * 0.85f, Path.Direction.CW)
                }
                path.op(cut, Path.Op.DIFFERENCE)
            }
            ShapeType.LINE -> {
                val bar = hh * 0.14f
                path.addRoundRect(-hw, -bar, hw, bar, bar, bar, Path.Direction.CW)
            }
            ShapeType.DIAGONAL_LINE -> {
                val thickness = min(hw, hh) * 0.16f
                path.moveTo(-hw + thickness, -hh)
                path.lineTo(hw, hh - thickness)
                path.lineTo(hw - thickness, hh)
                path.lineTo(-hw, -hh + thickness)
                path.close()
            }
            ShapeType.STAR -> addStar(path, points.coerceIn(4, 12), hw, hh, innerRatio)
            ShapeType.SUNBURST -> addStar(path, 12, hw, hh, 0.58f)
            ShapeType.L_SHAPE -> {
                path.moveTo(-hw, -hh)
                path.lineTo(-hw * 0.25f, -hh)
                path.lineTo(-hw * 0.25f, hh * 0.25f)
                path.lineTo(hw, hh * 0.25f)
                path.lineTo(hw, hh)
                path.lineTo(-hw, hh)
                path.close()
            }
            ShapeType.HEART -> {
                path.moveTo(0f, hh * 0.85f)
                path.cubicTo(-hw * 1.2f, hh * 0.1f, -hw * 0.9f, -hh * 0.95f, 0f, -hh * 0.35f)
                path.cubicTo(hw * 0.9f, -hh * 0.95f, hw * 1.2f, hh * 0.1f, 0f, hh * 0.85f)
                path.close()
            }
            ShapeType.CLOUD -> {
                path.addCircle(-hw * 0.4f, hh * 0.1f, min(hw, hh) * 0.45f, Path.Direction.CW)
                path.addCircle(0f, -hh * 0.2f, min(hw, hh) * 0.55f, Path.Direction.CW)
                path.addCircle(hw * 0.42f, hh * 0.12f, min(hw, hh) * 0.42f, Path.Direction.CW)
                path.addRoundRect(-hw * 0.72f, hh * 0.05f, hw * 0.72f, hh * 0.58f, 20f, 20f, Path.Direction.CW)
            }
            ShapeType.CROSS_OUTLINE -> {
                val t = min(hw, hh) * 0.22f
                path.addRect(-t, -hh, t, hh, Path.Direction.CW)
                path.addRect(-hw, -t, hw, t, Path.Direction.CW)
            }
            ShapeType.FRAME -> {
                path.addRect(rect, Path.Direction.CW)
                val inset = min(hw, hh) * 0.35f
                val inner = Path().apply {
                    addRect(-hw + inset, -hh + inset, hw - inset, hh - inset, Path.Direction.CW)
                }
                path.op(inner, Path.Op.DIFFERENCE)
            }
            ShapeType.WAVE -> {
                path.moveTo(-hw, 0f)
                path.cubicTo(-hw * 0.5f, -hh, 0f, hh, hw * 0.5f, -hh * 0.5f)
                path.lineTo(hw, 0f)
                path.lineTo(hw, hh)
                path.lineTo(-hw, hh)
                path.close()
            }
            ShapeType.GEAR -> addStar(path, 10, hw, hh, 0.72f)
            ShapeType.SPIRAL -> {
                val outerR = min(hw, hh)
                path.addCircle(0f, 0f, outerR, Path.Direction.CW)
                val inner = Path().apply { addCircle(0f, 0f, outerR * 0.42f, Path.Direction.CW) }
                path.op(inner, Path.Op.DIFFERENCE)
            }
            ShapeType.LIGHTNING -> {
                path.moveTo(hw * 0.15f, -hh)
                path.lineTo(-hw * 0.65f, hh * 0.1f)
                path.lineTo(-hw * 0.05f, hh * 0.1f)
                path.lineTo(-hw * 0.2f, hh)
                path.lineTo(hw * 0.65f, -hh * 0.1f)
                path.lineTo(hw * 0.05f, -hh * 0.1f)
                path.close()
            }
            ShapeType.SHIELD -> {
                path.moveTo(0f, -hh)
                path.lineTo(hw, -hh * 0.65f)
                path.quadTo(hw * 0.9f, hh * 0.45f, 0f, hh)
                path.quadTo(-hw * 0.9f, hh * 0.45f, -hw, -hh * 0.65f)
                path.close()
            }
            ShapeType.BADGE -> addStar(path, 8, hw, hh, 0.8f)
            ShapeType.SEMICIRCLE -> {
                path.arcTo(rect, 180f, 180f, true)
                path.close()
            }
            ShapeType.CHEVRON -> {
                path.moveTo(-hw, hh * 0.4f)
                path.lineTo(0f, -hh * 0.6f)
                path.lineTo(hw, hh * 0.4f)
                path.lineTo(hw * 0.65f, hh * 0.75f)
                path.lineTo(0f, 0.1f * hh)
                path.lineTo(-hw * 0.65f, hh * 0.75f)
                path.close()
            }
            ShapeType.DOUBLE_ARROW -> {
                path.moveTo(-hw, 0f)
                path.lineTo(-hw * 0.35f, -hh * 0.7f)
                path.lineTo(-hw * 0.35f, -hh * 0.3f)
                path.lineTo(hw * 0.35f, -hh * 0.3f)
                path.lineTo(hw * 0.35f, -hh * 0.7f)
                path.lineTo(hw, 0f)
                path.lineTo(hw * 0.35f, hh * 0.7f)
                path.lineTo(hw * 0.35f, hh * 0.3f)
                path.lineTo(-hw * 0.35f, hh * 0.3f)
                path.lineTo(-hw * 0.35f, hh * 0.7f)
                path.close()
            }
            ShapeType.LEAF -> {
                path.moveTo(0f, -hh)
                path.cubicTo(hw * 1.1f, -hh * 0.2f, hw * 0.8f, hh * 0.85f, 0f, hh)
                path.cubicTo(-hw * 0.8f, hh * 0.85f, -hw * 1.1f, -hh * 0.2f, 0f, -hh)
                path.close()
            }
            ShapeType.DROPLET -> {
                path.moveTo(0f, -hh)
                path.cubicTo(hw * 0.85f, -hh * 0.1f, hw * 0.95f, hh * 0.9f, 0f, hh)
                path.cubicTo(-hw * 0.95f, hh * 0.9f, -hw * 0.85f, -hh * 0.1f, 0f, -hh)
                path.close()
            }
        }
        return path
    }

    private fun addPolygon(path: Path, sides: Int, rx: Float, ry: Float, startAngleDeg: Float) {
        for (i in 0 until sides) {
            val angle = Math.toRadians(startAngleDeg + (360.0 * i / sides))
            val px = (cos(angle) * rx).toFloat()
            val py = (sin(angle) * ry).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
    }

    private fun addStar(path: Path, points: Int, rx: Float, ry: Float, innerRatio: Float) {
        val total = points * 2
        for (i in 0 until total) {
            val angle = Math.toRadians(-90.0 + (360.0 * i / total))
            val factor = if (i % 2 == 0) 1f else innerRatio
            val px = (cos(angle) * rx * factor).toFloat()
            val py = (sin(angle) * ry * factor).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
    }
}
