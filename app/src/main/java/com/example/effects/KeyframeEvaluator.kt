package com.example.effects

import android.graphics.Color
import com.example.model.EasingPreset
import com.example.model.EasingSpec
import com.example.model.EffectInstance
import com.example.model.EffectParamValue
import com.example.model.Keyframe
import com.example.model.KeyframeValue
import com.example.model.LayerNode
import com.example.model.PropertyKeys
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class EvaluatedLayerState(
    val x: Float,
    val y: Float,
    val z: Float,
    val width: Float,
    val height: Float,
    val rotationX: Float,
    val rotationY: Float,
    val rotationZ: Float,
    val scaleX: Float,
    val scaleY: Float,
    val skewX: Float,
    val skewY: Float,
    val opacity: Float,
    val fillColorArgb: Long,
    val strokeColorArgb: Long,
    val strokeWidth: Float,
    val strokeTrimEnd: Float,
    val cornerRadius: Float,
    val velocityX: Float,
    val velocityY: Float,
    val velocityScale: Float,
    val velocityAngle: Float
)

object KeyframeEvaluator {

    fun evaluateLayer(layer: LayerNode, timeMs: Long, allLayers: List<LayerNode> = emptyList()): EvaluatedLayerState {
        val t = timeMs.coerceAtLeast(0L)
        val localX = evalFloat(layer.keyframes, PropertyKeys.X, t, layer.x)
        val localY = evalFloat(layer.keyframes, PropertyKeys.Y, t, layer.y)
        val localZ = evalFloat(layer.keyframes, PropertyKeys.Z, t, layer.z)
        val w = evalFloat(layer.keyframes, PropertyKeys.WIDTH, t, layer.width).coerceAtLeast(2f)
        val h = evalFloat(layer.keyframes, PropertyKeys.HEIGHT, t, layer.height).coerceAtLeast(2f)
        val rx = evalFloat(layer.keyframes, PropertyKeys.ROTATION_X, t, layer.rotationX)
        val ry = evalFloat(layer.keyframes, PropertyKeys.ROTATION_Y, t, layer.rotationY)
        val rz = evalFloat(layer.keyframes, PropertyKeys.ROTATION_Z, t, layer.rotationZ)
        val sx = evalFloat(layer.keyframes, PropertyKeys.SCALE_X, t, layer.scaleX).coerceIn(-10f, 10f)
        val sy = evalFloat(layer.keyframes, PropertyKeys.SCALE_Y, t, layer.scaleY).coerceIn(-10f, 10f)
        val skx = evalFloat(layer.keyframes, PropertyKeys.SKEW_X, t, layer.skewX)
        val sky = evalFloat(layer.keyframes, PropertyKeys.SKEW_Y, t, layer.skewY)
        val op = evalFloat(layer.keyframes, PropertyKeys.OPACITY, t, layer.opacity).coerceIn(0f, 1f)
        val fillCol = evalColor(layer.keyframes, PropertyKeys.FILL_COLOR, t, layer.fill.solidColorArgb)
        val strokeCol = evalColor(layer.keyframes, PropertyKeys.STROKE_COLOR, t, layer.stroke.colorArgb)
        val strokeW = evalFloat(layer.keyframes, PropertyKeys.STROKE_WIDTH, t, layer.stroke.width).coerceAtLeast(0f)
        val trimEnd = evalFloat(layer.keyframes, PropertyKeys.STROKE_TRIM_END, t, layer.stroke.trimEnd).coerceIn(0f, 1f)
        val cornerR = evalFloat(layer.keyframes, PropertyKeys.CORNER_RADIUS, t, layer.shape.cornerRadius).coerceAtLeast(0f)

        // Resolve parent chain (up to 16 levels, cycle-safe)
        var worldX = localX
        var worldY = localY
        var worldZ = localZ
        var worldRz = rz
        var worldSx = sx
        var worldSy = sy
        var worldOp = op

        if (layer.parentId != null && allLayers.isNotEmpty()) {
            val layerMap = allLayers.associateBy { it.id }
            val visited = mutableSetOf(layer.id)
            var curParentId = layer.parentId
            var depth = 0
            while (curParentId != null && depth < 16 && visited.add(curParentId)) {
                val p = layerMap[curParentId] ?: break
                val px = evalFloat(p.keyframes, PropertyKeys.X, t, p.x)
                val py = evalFloat(p.keyframes, PropertyKeys.Y, t, p.y)
                val pz = evalFloat(p.keyframes, PropertyKeys.Z, t, p.z)
                val prz = evalFloat(p.keyframes, PropertyKeys.ROTATION_Z, t, p.rotationZ)
                val psx = evalFloat(p.keyframes, PropertyKeys.SCALE_X, t, p.scaleX)
                val psy = evalFloat(p.keyframes, PropertyKeys.SCALE_Y, t, p.scaleY)
                val pop = evalFloat(p.keyframes, PropertyKeys.OPACITY, t, p.opacity)

                // Parent transform relative to canvas center (540, 960) or delta from parent origin
                val rad = Math.toRadians(prz.toDouble())
                val dx = (worldX - 540f) * psx
                val dy = (worldY - 960f) * psy
                val rotDx = (dx * cos(rad) - dy * sin(rad)).toFloat()
                val rotDy = (dx * sin(rad) + dy * cos(rad)).toFloat()

                worldX = px + rotDx
                worldY = py + rotDy
                worldZ += pz
                worldRz += prz
                worldSx *= psx
                worldSy *= psy
                worldOp *= pop
                curParentId = p.parentId
                depth++
            }
        }

        // Compute velocity over a 33ms frame window for Motion Blur
        val dtMs = 33L
        val tPrev = (t - dtMs).coerceAtLeast(0L)
        val prevX = evalFloat(layer.keyframes, PropertyKeys.X, tPrev, layer.x)
        val prevY = evalFloat(layer.keyframes, PropertyKeys.Y, tPrev, layer.y)
        val prevSx = evalFloat(layer.keyframes, PropertyKeys.SCALE_X, tPrev, layer.scaleX)
        val prevRz = evalFloat(layer.keyframes, PropertyKeys.ROTATION_Z, tPrev, layer.rotationZ)

        return EvaluatedLayerState(
            x = worldX,
            y = worldY,
            z = worldZ,
            width = w,
            height = h,
            rotationX = rx,
            rotationY = ry,
            rotationZ = worldRz,
            scaleX = worldSx,
            scaleY = worldSy,
            skewX = skx,
            skewY = sky,
            opacity = worldOp.coerceIn(0f, 1f),
            fillColorArgb = fillCol,
            strokeColorArgb = strokeCol,
            strokeWidth = strokeW,
            strokeTrimEnd = trimEnd,
            cornerRadius = cornerR,
            velocityX = localX - prevX,
            velocityY = localY - prevY,
            velocityScale = sx - prevSx,
            velocityAngle = rz - prevRz
        )
    }

    fun evaluateEffectParams(
        layer: LayerNode,
        effect: EffectInstance,
        timeMs: Long
    ): Map<String, EffectParamValue> {
        val result = effect.params.toMutableMap()
        val defs = EffectCatalog.paramsFor(effect.effectId).associateBy { it.id }
        for ((paramId, value) in effect.params) {
            val key = PropertyKeys.effectParam(effect.id, paramId)
            val hasKf = layer.keyframes.any { it.propertyKey == key }
            if (!hasKf) continue
            when (value) {
                is EffectParamValue.FloatVal -> {
                    val v = evalFloat(layer.keyframes, key, timeMs, value.value)
                    val def = defs[paramId] as? EffectParamDef.FloatParam
                    result[paramId] = EffectParamValue.FloatVal(
                        if (def != null) v.coerceIn(def.min, def.max) else v
                    )
                }
                is EffectParamValue.ColorVal -> {
                    result[paramId] = EffectParamValue.ColorVal(
                        evalColor(layer.keyframes, key, timeMs, value.argb)
                    )
                }
                else -> Unit
            }
        }
        return result
    }

    fun evalFloat(
        keyframes: List<Keyframe>,
        propertyKey: String,
        timeMs: Long,
        defaultValue: Float
    ): Float {
        val list = keyframes
            .filter { it.propertyKey == propertyKey }
            .sortedBy { it.timeMs }
        if (list.isEmpty()) return defaultValue
        if (timeMs <= list.first().timeMs) {
            return (list.first().value as? KeyframeValue.NumberValue)?.value ?: defaultValue
        }
        if (timeMs >= list.last().timeMs) {
            return (list.last().value as? KeyframeValue.NumberValue)?.value ?: defaultValue
        }
        for (i in 0 until list.size - 1) {
            val a = list[i]
            val b = list[i + 1]
            if (timeMs in a.timeMs..b.timeMs) {
                val span = (b.timeMs - a.timeMs).coerceAtLeast(1L)
                val rawT = (timeMs - a.timeMs).toFloat() / span.toFloat()
                val eased = sampleEasing(a.easing, rawT)
                val va = (a.value as? KeyframeValue.NumberValue)?.value ?: defaultValue
                val vb = (b.value as? KeyframeValue.NumberValue)?.value ?: defaultValue
                return va + (vb - va) * eased
            }
        }
        return defaultValue
    }

    fun evalColor(
        keyframes: List<Keyframe>,
        propertyKey: String,
        timeMs: Long,
        defaultArgb: Long
    ): Long {
        val list = keyframes
            .filter { it.propertyKey == propertyKey }
            .sortedBy { it.timeMs }
        if (list.isEmpty()) return defaultArgb
        if (timeMs <= list.first().timeMs) {
            return (list.first().value as? KeyframeValue.ColorValue)?.argb ?: defaultArgb
        }
        if (timeMs >= list.last().timeMs) {
            return (list.last().value as? KeyframeValue.ColorValue)?.argb ?: defaultArgb
        }
        for (i in 0 until list.size - 1) {
            val a = list[i]
            val b = list[i + 1]
            if (timeMs in a.timeMs..b.timeMs) {
                val span = (b.timeMs - a.timeMs).coerceAtLeast(1L)
                val rawT = (timeMs - a.timeMs).toFloat() / span.toFloat()
                val eased = sampleEasing(a.easing, rawT).coerceIn(0f, 1f)
                val ca = ((a.value as? KeyframeValue.ColorValue)?.argb ?: defaultArgb).toInt()
                val cb = ((b.value as? KeyframeValue.ColorValue)?.argb ?: defaultArgb).toInt()
                val r = (Color.red(ca) + (Color.red(cb) - Color.red(ca)) * eased).toInt().coerceIn(0, 255)
                val g = (Color.green(ca) + (Color.green(cb) - Color.green(ca)) * eased).toInt().coerceIn(0, 255)
                val bl = (Color.blue(ca) + (Color.blue(cb) - Color.blue(ca)) * eased).toInt().coerceIn(0, 255)
                val al = (Color.alpha(ca) + (Color.alpha(cb) - Color.alpha(ca)) * eased).toInt().coerceIn(0, 255)
                return Color.argb(al, r, g, bl).toLong() and 0xFFFFFFFFL
            }
        }
        return defaultArgb
    }

    fun sampleEasing(spec: EasingSpec, tIn: Float): Float {
        val t = tIn.coerceIn(0f, 1f)
        return when (spec.preset) {
            EasingPreset.LINEAR -> t
            EasingPreset.EASE_IN -> t * t * t
            EasingPreset.EASE_OUT -> 1f - (1f - t).pow(3)
            EasingPreset.EASE_IN_OUT -> if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).pow(3) / 2f
            EasingPreset.BOUNCE -> bounceOut(t)
            EasingPreset.ELASTIC -> elasticOut(t)
            EasingPreset.CYCLIC -> {
                val cycles = spec.paramA.coerceIn(1f, 8f)
                (0.5f - 0.5f * cos(t * 2f * PI.toFloat() * cycles))
            }
            EasingPreset.STEPS -> {
                val steps = spec.paramB.coerceIn(2f, 24f).toInt()
                (kotlin.math.floor(t * steps) / steps.toFloat()).coerceIn(0f, 1f)
            }
            EasingPreset.OVERSHOOT -> {
                val s = 1.70158f * spec.paramA.coerceIn(0.5f, 3f)
                val u = t - 1f
                u * u * ((s + 1f) * u + s) + 1f
            }
            EasingPreset.CUSTOM -> cubicBezierY(spec.x1, spec.y1, spec.x2, spec.y2, t)
        }
    }

    private fun bounceOut(x: Float): Float {
        val n1 = 7.5625f
        val d1 = 2.75f
        return when {
            x < 1f / d1 -> n1 * x * x
            x < 2f / d1 -> {
                val u = x - 1.5f / d1
                n1 * u * u + 0.75f
            }
            x < 2.5f / d1 -> {
                val u = x - 2.25f / d1
                n1 * u * u + 0.9375f
            }
            else -> {
                val u = x - 2.625f / d1
                n1 * u * u + 0.984375f
            }
        }
    }

    private fun elasticOut(x: Float): Float {
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f
        val c4 = (2f * PI.toFloat()) / 3f
        return (2f.pow(-10f * x) * sin((x * 10f - 0.75f) * c4) + 1f)
    }

    private fun cubicBezierY(x1: Float, y1: Float, x2: Float, y2: Float, targetX: Float): Float {
        var lo = 0f
        var hi = 1f
        var u = targetX
        repeat(14) {
            u = (lo + hi) * 0.5f
            val x = bezier(u, x1, x2)
            if (x < targetX) lo = u else hi = u
        }
        return bezier(u, y1, y2)
    }

    private fun bezier(t: Float, p1: Float, p2: Float): Float {
        val inv = 1f - t
        return 3f * inv * inv * t * p1 + 3f * inv * t * t * p2 + t * t * t
    }

    fun isNearBeat(timeMs: Long, beatTimes: List<Long>, windowMs: Long = 160L): Float {
        if (beatTimes.isEmpty()) {
            // Subtle synthetic 120 BPM fallback pulse if no explicit beat markers exist
            val phase = (timeMs % 500L) / 500f
            return (1f - phase).coerceIn(0f, 1f) * 0.6f
        }
        var best = 0f
        for (bt in beatTimes) {
            val d = abs(timeMs - bt)
            if (d <= windowMs) {
                best = maxOf(best, 1f - d.toFloat() / windowMs.toFloat())
            }
        }
        return best
    }
}
