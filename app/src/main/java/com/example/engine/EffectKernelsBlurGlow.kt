package com.example.engine

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import com.example.effects.EvaluatedLayerState
import com.example.effects.KeyframeEvaluator
import com.example.model.EffectParamValue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object EffectKernelsBlurGlow {

    fun applyBlurOrGlowEffect(
        src: Bitmap,
        effectId: String,
        params: Map<String, EffectParamValue>,
        layerState: EvaluatedLayerState,
        timeMs: Long,
        beatTimes: List<Long>,
        fastPreview: Boolean
    ): Bitmap? {
        val w = src.width
        val h = src.height
        val scaleDown = if (fastPreview) 0.55f else 0.72f

        return when (effectId) {
            "box_blur", "gaussian_blur", "mask_blur" -> {
                val radius = params.f("radius", 16f) * scaleDown
                val passes = if (effectId == "gaussian_blur") 3 else if (effectId == "mask_blur") 2 else 1
                fastBoxBlur(src, radius.roundToInt().coerceIn(0, 80), passes = passes)
            }
            "precise_box_blur" -> {
                val radius = params.f("radius", 12f) * scaleDown
                val edgeKeep = params.f("edge", 0.5f).coerceIn(0f, 1f)
                val blurred = fastBoxBlur(src, radius.roundToInt().coerceIn(0, 70), passes = 2)
                if (edgeKeep <= 0.05f || blurred === src) return blurred
                val sPx = IntArray(w * h); val bPx = IntArray(w * h)
                src.getPixels(sPx, 0, w, 0, 0, w, h)
                blurred.getPixels(bPx, 0, w, 0, 0, w, h)
                for (i in sPx.indices) {
                    val sa = Color.alpha(sPx[i])
                    val ba = Color.alpha(bPx[i])
                    val dr = abs(Color.red(sPx[i]) - Color.red(bPx[i]))
                    val dg = abs(Color.green(sPx[i]) - Color.green(bPx[i]))
                    val db = abs(Color.blue(sPx[i]) - Color.blue(bPx[i]))
                    val edgeStrength = ((dr + dg + db) / 255f * edgeKeep * 1.4f).coerceIn(0f, 1f)
                    val outA = EffectKernelsColor.lerpInt(ba, sa, edgeStrength)
                    val outR = EffectKernelsColor.lerpInt(Color.red(bPx[i]), Color.red(sPx[i]), edgeStrength)
                    val outG = EffectKernelsColor.lerpInt(Color.green(bPx[i]), Color.green(sPx[i]), edgeStrength)
                    val outB = EffectKernelsColor.lerpInt(Color.blue(bPx[i]), Color.blue(sPx[i]), edgeStrength)
                    bPx[i] = Color.argb(outA, outR, outG, outB)
                }
                if (blurred !== src) blurred.recycle()
                Bitmap.createBitmap(bPx, w, h, Bitmap.Config.ARGB_8888)
            }
            "lens_blur" -> {
                val radius = params.f("radius", 16f) * scaleDown
                val blurred = fastBoxBlur(src, radius.roundToInt().coerceIn(0, 70), passes = 3)
                if (blurred === src) return src
                // Subtle specular highlight bloom typical of camera aperture bokeh
                val sPx = IntArray(w * h); val bPx = IntArray(w * h)
                src.getPixels(sPx, 0, w, 0, 0, w, h)
                blurred.getPixels(bPx, 0, w, 0, 0, w, h)
                for (i in bPx.indices) {
                    val a = Color.alpha(bPx[i])
                    if (a == 0) continue
                    val r = Color.red(bPx[i]); val g = Color.green(bPx[i]); val b = Color.blue(bPx[i])
                    val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    if (lum > 0.72f) {
                        val boost = ((lum - 0.72f) * 85f).roundToInt()
                        bPx[i] = Color.argb(a, min(255, r + boost), min(255, g + boost), min(255, b + boost))
                    }
                }
                blurred.setPixels(bPx, 0, w, 0, 0, w, h)
                blurred
            }
            "inner_blur" -> {
                val radius = (params.f("radius", 14f) * scaleDown).roundToInt().coerceIn(1, 55)
                val blurred = fastBoxBlur(src, radius, 2)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                c.drawBitmap(src, 0f, 0f, null)
                c.drawBitmap(blurred, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                })
                if (blurred !== src) blurred.recycle()
                out
            }
            "directional_blur" -> {
                val angle = params.f("angle", 0f)
                val length = params.f("length", 24f) * scaleDown
                directionalSmear(src, angle, length, steps = if (fastPreview) 11 else 17)
            }
            "motion_blur" -> {
                val tune = params.f("tune", 1.0f)
                val usePos = params.b("position", true)
                val useScale = params.b("scale", true)
                val useAngle = params.b("angle", true)
                val vx = if (usePos) layerState.velocityX else 0f
                val vy = if (usePos) layerState.velocityY else 0f
                val speed = sqrt(vx * vx + vy * vy) * tune * 0.45f
                val angle = Math.toDegrees(atan2(vy.toDouble(), vx.toDouble())).toFloat()
                var cur = if (speed > 0.8f) {
                    directionalSmear(src, angle, speed.coerceAtMost(58f), steps = if (fastPreview) 10 else 15)
                } else src
                if (useScale && abs(layerState.velocityScale) > 0.005f) {
                    val zoomed = radialZoomSmear(cur, 0.5f, 0.5f, (abs(layerState.velocityScale) * 2.5f * tune).coerceAtMost(0.55f), fastPreview)
                    if (cur !== src) cur.recycle()
                    cur = zoomed
                }
                if (useAngle && abs(layerState.velocityAngle) > 0.25f) {
                    val spun = spinSmear(cur, 0.5f, 0.5f, (abs(layerState.velocityAngle) * 0.03f * tune).coerceAtMost(0.5f), fastPreview)
                    if (cur !== src) cur.recycle()
                    cur = spun
                }
                cur
            }
            "zoom_blur", "zoom_streaks" -> {
                val (cx, cy) = params.pt("centre")
                val amt = if (effectId == "zoom_streaks") params.f("length", 0.55f) else params.f("amount", 0.45f)
                radialZoomSmear(src, cx, cy, amt * 0.65f, fastPreview, boostStreaks = effectId == "zoom_streaks")
            }
            "spin_blur", "spin_streaks" -> {
                val (cx, cy) = params.pt("centre")
                val amt = if (effectId == "spin_streaks") params.f("length", 0.55f) else params.f("amount", 0.45f)
                spinSmear(src, cx, cy, amt * 0.65f, fastPreview, boostStreaks = effectId == "spin_streaks")
            }
            "omino_diffusion" -> {
                val amt = params.f("amount", 0.5f).coerceIn(0f, 1f)
                val glow = params.f("glow", 0.8f).coerceIn(0f, 2f)
                val blurred = fastBoxBlur(src, if (fastPreview) 10 else 18, 3)
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(out)
                c.drawBitmap(blurred, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = (amt * 215).toInt().coerceIn(0, 255)
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                    colorFilter = PorterDuffColorFilter(
                        Color.argb((min(1f, glow * 0.7f) * 200).toInt().coerceIn(20, 220), 255, 240, 224),
                        PorterDuff.Mode.SRC_ATOP
                    )
                })
                if (blurred !== src) blurred.recycle()
                out
            }
            "sharpen", "unsharp_mask" -> {
                val amt = params.f("amount", 1.0f).coerceIn(0f, 3f)
                val r = if (effectId == "unsharp_mask") params.f("radius", 3f).roundToInt().coerceIn(1, 14) else 2
                applySharpen(src, amt, r)
            }
            "glow", "deep_glow", "beat_glow", "warm_glow", "light_glow", "soft_glow" -> {
                val baseRadius = params.f("radius", 28f)
                val baseIntensity = params.f("intensity", 1.2f)
                val threshold = params.f("threshold", if (effectId == "light_glow") 0.3f else 0.08f)
                val spread = params.f("spread", if (effectId == "deep_glow") 1.25f else 1.0f).coerceIn(0.4f, 2.2f)
                val glowColor = when (effectId) {
                    "warm_glow" -> params.c("color", 0xFFFF9E44)
                    "deep_glow" -> params.c("color", 0xFF45B0C0)
                    "soft_glow" -> params.c("color", 0xFFFFFFFF)
                    else -> params.c("color", 0xFFE9CC68)
                }
                val beatPulse = if (effectId == "beat_glow") {
                    1f + params.f("beat_amount", 0.9f) * KeyframeEvaluator.isNearBeat(timeMs, beatTimes)
                } else 1f
                val isDeep = effectId == "deep_glow" || effectId == "beat_glow"
                applyProBloomGlow(
                    src = src,
                    radius = (baseRadius * scaleDown).coerceIn(1f, 110f),
                    intensity = (baseIntensity * beatPulse).coerceIn(0f, 4f),
                    glowColor = glowColor,
                    spread = spread,
                    threshold = threshold,
                    exponentialThreeTier = isDeep || effectId == "warm_glow",
                    additive = true
                )
            }
            "dark_glow" -> {
                val radius = (params.f("radius", 26f) * scaleDown).coerceIn(1f, 100f)
                val intensity = params.f("intensity", 1.3f).coerceIn(0f, 3f)
                val distance = params.f("distance", 6f) * scaleDown
                val col = params.c("color", 0xFF0A0C12)
                applyProBloomGlow(
                    src = src,
                    radius = radius,
                    intensity = intensity,
                    glowColor = col,
                    spread = 1.05f,
                    threshold = 0f,
                    exponentialThreeTier = false,
                    additive = false,
                    offsetX = distance * 0.7f,
                    offsetY = distance * 0.7f
                )
            }
            "edge_glow" -> {
                val radius = (params.f("radius", 18f) * scaleDown).coerceIn(1f, 70f)
                val intensity = params.f("intensity", 1.5f).coerceIn(0f, 3f)
                val col = params.c("color", 0xFF5CE1E6)
                val edges = extractAlphaEdges(src, col)
                val innerHalo = fastBoxBlur(edges, (radius * 0.35f).roundToInt().coerceIn(1, 24), 2)
                val outerHalo = fastBoxBlur(edges, (radius * 0.85f).roundToInt().coerceIn(2, 48), 3)
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(out)
                c.drawBitmap(outerHalo, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = (min(1f, intensity * 0.48f) * 255).toInt()
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
                })
                c.drawBitmap(innerHalo, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = (min(1f, intensity * 0.65f) * 255).toInt()
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
                })
                edges.recycle()
                if (innerHalo !== edges) innerHalo.recycle()
                if (outerHalo !== edges) outerHalo.recycle()
                out
            }
            "inner_glow" -> {
                val radius = (params.f("radius", 20f) * scaleDown).coerceIn(1f, 65f)
                val intensity = params.f("intensity", 1.2f).coerceIn(0f, 3f)
                val col = params.c("color", 0xFFFFFFFF)
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(out)
                val rim = extractAlphaEdges(src, col)
                val blurred = fastBoxBlur(rim, (radius * 0.55f).roundToInt().coerceIn(2, 32), 2)
                c.drawBitmap(blurred, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = (min(1f, intensity * 0.8f) * 255).toInt()
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                })
                rim.recycle()
                if (blurred !== rim) blurred.recycle()
                out
            }
            "glow_scan" -> {
                val speed = params.f("speed", 1.2f)
                val bandW = params.f("width", 0.18f) * w
                val col = params.c("color", 0xFFE9CC68)
                val scanX = (((timeMs / 1000f) * speed * 0.6f) % 1.4f - 0.2f) * w
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(out)
                val cr = Color.red(col); val cg = Color.green(col); val cb = Color.blue(col)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        scanX - bandW, 0f, scanX + bandW, 0f,
                        intArrayOf(
                            Color.TRANSPARENT,
                            Color.argb(140, cr, cg, cb),
                            Color.argb(245, 255, 255, 255),
                            Color.argb(140, cr, cg, cb),
                            Color.TRANSPARENT
                        ),
                        floatArrayOf(0f, 0.35f, 0.5f, 0.65f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                out
            }
            "lens_flare" -> {
                val (cx, cy) = params.pt("position", 0.35f, 0.35f)
                val intensity = params.f("intensity", 1f).coerceIn(0f, 2f)
                val scale = params.f("scale", 1f).coerceIn(0.2f, 2.5f)
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(out)
                val fx = cx * w; val fy = cy * h
                val mx = w * 0.5f; val my = h * 0.5f
                val r = min(w, h) * 0.32f * scale
                // Core sunburst halo
                val flarePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        fx, fy, r.coerceAtLeast(10f),
                        intArrayOf(
                            Color.argb((min(1f, intensity) * 245).toInt(), 255, 252, 240),
                            Color.argb((min(1f, intensity) * 145).toInt(), 255, 210, 120),
                            Color.argb((min(1f, intensity) * 45).toInt(), 90, 200, 255),
                            Color.TRANSPARENT
                        ),
                        floatArrayOf(0f, 0.2f, 0.55f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                }
                c.drawCircle(fx, fy, r, flarePaint)

                // Anamorphic horizontal streak
                val streakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        fx - r * 2.2f, fy, fx + r * 2.2f, fy,
                        intArrayOf(
                            Color.TRANSPARENT,
                            Color.argb((min(1f, intensity) * 150).toInt(), 110, 220, 255),
                            Color.argb((min(1f, intensity) * 230).toInt(), 255, 255, 255),
                            Color.argb((min(1f, intensity) * 150).toInt(), 110, 220, 255),
                            Color.TRANSPARENT
                        ),
                        floatArrayOf(0f, 0.35f, 0.5f, 0.65f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    strokeWidth = 7f * scale
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                }
                c.drawLine(fx - r * 2.2f, fy, fx + r * 2.2f, fy, streakPaint)

                // Optical iris ghosts opposite center
                val ghostStops = listOf(-0.45f to 0.24f, -0.9f to 0.38f, -1.35f to 0.18f)
                ghostStops.forEachIndexed { idx, (t, radMul) ->
                    val gx = mx + (fx - mx) * t
                    val gy = my + (fy - my) * t
                    val gr = r * radMul
                    val col = when (idx) {
                        0 -> Color.argb((min(1f, intensity) * 75).toInt(), 120, 240, 220)
                        1 -> Color.argb((min(1f, intensity) * 55).toInt(), 255, 180, 110)
                        else -> Color.argb((min(1f, intensity) * 65).toInt(), 180, 140, 255)
                    }
                    c.drawCircle(gx, gy, gr, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = col
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                    })
                }
                out
            }
            "rays", "radial_rays" -> {
                val (cx, cy) = if (effectId == "radial_rays") params.pt("centre") else 0.5f to 0.35f
                val length = params.f("length", 0.45f)
                val intensity = params.f("intensity", 1.0f).coerceIn(0f, 2f)
                val tintCol = params.c("color", 0xFFE9CC68)
                val zoomed = radialZoomSmear(src, cx, cy, length * 0.85f, fastPreview, boostStreaks = true)
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                Canvas(out).drawBitmap(zoomed, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = (min(1f, intensity * 0.8f) * 255).toInt()
                    colorFilter = if (effectId == "rays") PorterDuffColorFilter(tintCol, PorterDuff.Mode.SRC_ATOP) else null
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                })
                if (zoomed !== src) zoomed.recycle()
                out
            }
            "lightning" -> {
                val branches = params.f("branches", 4f).roundToInt().coerceIn(1, 10)
                val col = params.c("color", 0xFF7BE8FF)
                val speed = params.f("speed", 1.5f)
                val seed = ((timeMs / 75L) * speed).toInt()
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(out)
                val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = col
                    strokeWidth = 9f
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    maskFilter = BlurMaskFilter(9f, BlurMaskFilter.Blur.NORMAL)
                }
                val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    strokeWidth = 2.6f
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                }
                for (b in 0 until branches) {
                    val path = Path()
                    var px = w * (0.18f + 0.64f * ((b + 0.5f) / branches))
                    var py = h * 0.08f
                    path.moveTo(px, py)
                    val segs = 12
                    val stepY = (h * 0.84f) / segs
                    for (seg in 1..segs) {
                        val hBits = ((seed + 1) * 73856093 xor b * 19349663 xor seg * 83492791)
                        val jitter = ((hBits and 0xFF) / 127.5f - 1f) * (w * 0.08f)
                        val nx = (px + jitter).coerceIn(w * 0.06f, w * 0.94f)
                        val ny = h * 0.08f + seg * stepY
                        path.lineTo(nx, ny)
                        px = nx; py = ny
                    }
                    c.drawPath(path, glowPaint)
                    c.drawPath(path, corePaint)
                }
                out
            }
            "long_shadow" -> {
                val length = (params.f("length", 48f) * scaleDown).roundToInt().coerceIn(4, 200)
                val angle = Math.toRadians(params.f("angle", 45f).toDouble())
                val col = params.c("color", 0xFF0A0C12)
                val op = params.f("opacity", 0.65f).coerceIn(0f, 1f)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                val dx = cos(angle).toFloat(); val dy = sin(angle).toFloat()
                val stepSize = if (fastPreview) 3 else 2
                val tintPaint = Paint(Paint.FILTER_BITMAP_FLAG)
                var step = length
                while (step >= 1) {
                    val fade = 1f - (step.toFloat() / max(1, length)) * 0.72f
                    tintPaint.colorFilter = PorterDuffColorFilter(col, PorterDuff.Mode.SRC_IN)
                    tintPaint.alpha = (op * fade * 155f).roundToInt().coerceIn(10, 220)
                    c.drawBitmap(src, dx * step, dy * step, tintPaint)
                    step -= stepSize
                }
                c.drawBitmap(src, 0f, 0f, null)
                out
            }
            "radial_shadow" -> {
                val radius = (params.f("radius", 32f) * scaleDown).coerceIn(1f, 100f)
                val op = params.f("opacity", 0.7f).coerceIn(0f, 1f)
                val col = params.c("color", 0xFF000000)
                applyProBloomGlow(
                    src = src,
                    radius = radius,
                    intensity = op * 1.6f,
                    glowColor = col,
                    spread = 1.15f,
                    threshold = 0f,
                    exponentialThreeTier = false,
                    additive = false
                )
            }
            else -> null
        }
    }

    /**
     * Multi-tier exponential bloom without rectangular edge clipping.
     * Uses zero-padded separable blur (rather than BlurMaskFilter) so large glow radii fade smoothly to 0 alpha.
     */
    private fun applyProBloomGlow(
        src: Bitmap,
        radius: Float,
        intensity: Float,
        glowColor: Int,
        spread: Float = 1f,
        threshold: Float = 0.08f,
        exponentialThreeTier: Boolean = true,
        additive: Boolean = true,
        offsetX: Float = 0f,
        offsetY: Float = 0f
    ): Bitmap {
        if (radius < 0.8f || intensity < 0.02f) return src
        val w = src.width; val h = src.height
        val sPx = IntArray(w * h)
        src.getPixels(sPx, 0, w, 0, 0, w, h)

        val gr = Color.red(glowColor)
        val gg = Color.green(glowColor)
        val gb = Color.blue(glowColor)

        val maskPx = IntArray(w * h)
        for (i in sPx.indices) {
            val a = Color.alpha(sPx[i])
            if (a == 0) continue
            val lum = (0.299f * Color.red(sPx[i]) + 0.587f * Color.green(sPx[i]) + 0.114f * Color.blue(sPx[i])) / 255f
            val maskFactor = if (threshold <= 0.02f) {
                1f
            } else {
                ((lum - threshold * 0.65f) / max(0.15f, 1f - threshold * 0.65f)).coerceIn(0.25f, 1f)
            }
            val na = (a * maskFactor).roundToInt().coerceIn(0, 255)
            maskPx[i] = Color.argb(na, gr, gg, gb)
        }
        val coloredMask = Bitmap.createBitmap(maskPx, w, h, Bitmap.Config.ARGB_8888)

        // Wide + mid + inner blurs via zero-padded fastBoxBlur so alpha reaches 0 naturally
        val rMid = (radius * spread * 0.65f).roundToInt().coerceIn(1, 75)
        val midHalo = fastBoxBlur(coloredMask, rMid, passes = 2)

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)

        if (exponentialThreeTier) {
            val rWide = (radius * spread * 1.28f).roundToInt().coerceIn(2, 110)
            val wideHalo = fastBoxBlur(coloredMask, rWide, passes = 2)
            val wideAlpha = (min(1f, intensity * 0.42f) * 255).roundToInt().coerceIn(10, 240)
            c.drawBitmap(wideHalo, offsetX, offsetY, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = wideAlpha })
            if (wideHalo !== coloredMask) wideHalo.recycle()
        }

        val midPasses = (intensity * 0.85f).roundToInt().coerceIn(1, 3)
        val midAlpha = (min(1f, (intensity / midPasses) * 0.85f) * 255).roundToInt().coerceIn(15, 255)
        val midPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = midAlpha }
        repeat(midPasses) {
            c.drawBitmap(midHalo, offsetX, offsetY, midPaint)
        }

        // Source layer on top
        c.drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))

        // Inner luminous bloom wrap for glowing neon feel
        if (additive && exponentialThreeTier) {
            val rHot = max(2, (radius * 0.25f).roundToInt())
            val hotHalo = fastBoxBlur(coloredMask, rHot, passes = 2)
            c.drawBitmap(hotHalo, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (min(0.65f, intensity * 0.28f) * 255).roundToInt()
                xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
            })
            if (hotHalo !== coloredMask) hotHalo.recycle()
        } else if (additive) {
            c.drawBitmap(midHalo, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (min(0.42f, intensity * 0.22f) * 255).roundToInt()
                xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
            })
        }

        coloredMask.recycle()
        if (midHalo !== coloredMask) midHalo.recycle()
        return out
    }

    private fun extractAlphaEdges(src: Bitmap, edgeColor: Int): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        val out = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val r = Color.red(edgeColor); val g = Color.green(edgeColor); val b = Color.blue(edgeColor)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val aL = Color.alpha(px[y * w + x - 1])
                val aR = Color.alpha(px[y * w + x + 1])
                val aT = Color.alpha(px[(y - 1) * w + x])
                val aB = Color.alpha(px[(y + 1) * w + x])
                val gx = aR - aL
                val gy = aB - aT
                val edge = sqrt((gx * gx + gy * gy).toFloat()).roundToInt()
                if (edge > 12) {
                    out[y * w + x] = Color.argb(edge.coerceIn(0, 255), r, g, b)
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Zero-padded separable box blur (multiple passes approximate smooth Gaussian blur).
     * Out-of-bounds pixels are treated as transparent (0), eliminating rectangular edge clamping artifacts.
     */
    fun fastBoxBlur(src: Bitmap, radius: Int, passes: Int = 1): Bitmap {
        if (radius <= 0) return src
        val w = src.width; val h = src.height
        val scale = when {
            radius > 42 -> 0.35f
            radius > 14 -> 0.5f
            else -> 1f
        }
        val sw = max(4, (w * scale).roundToInt())
        val sh = max(4, (h * scale).roundToInt())
        val work = if (scale < 1f) Bitmap.createScaledBitmap(src, sw, sh, true) else src.copy(Bitmap.Config.ARGB_8888, true)
        val r = max(1, (radius * scale).roundToInt())
        val px = IntArray(sw * sh)
        val tmp = IntArray(sw * sh)
        work.getPixels(px, 0, sw, 0, 0, sw, sh)
        // Premultiply alpha before blur to prevent dark fringing, then un-premultiply cleanly
        for (i in px.indices) {
            val a = (px[i] ushr 24) and 0xFF
            if (a == 0) {
                px[i] = 0
            } else if (a < 255) {
                val pr = ((px[i] ushr 16) and 0xFF) * a / 255
                val pg = ((px[i] ushr 8) and 0xFF) * a / 255
                val pb = (px[i] and 0xFF) * a / 255
                px[i] = (a shl 24) or (pr shl 16) or (pg shl 8) or pb
            }
        }
        repeat(passes) {
            boxBlurHZeroPadded(px, tmp, sw, sh, r)
            boxBlurVZeroPadded(tmp, px, sw, sh, r)
        }
        for (i in px.indices) {
            val a = (px[i] ushr 24) and 0xFF
            if (a == 0) {
                px[i] = 0
            } else if (a < 255) {
                val ur = (((px[i] ushr 16) and 0xFF) * 255 / a).coerceIn(0, 255)
                val ug = (((px[i] ushr 8) and 0xFF) * 255 / a).coerceIn(0, 255)
                val ub = ((px[i] and 0xFF) * 255 / a).coerceIn(0, 255)
                px[i] = (a shl 24) or (ur shl 16) or (ug shl 8) or ub
            }
        }
        work.setPixels(px, 0, sw, 0, 0, sw, sh)
        return if (scale < 1f) {
            val res = Bitmap.createScaledBitmap(work, w, h, true)
            work.recycle()
            res
        } else work
    }

    private fun boxBlurHZeroPadded(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = r * 2 + 1
        for (y in 0 until h) {
            val row = y * w
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                if (i in 0 until w) {
                    val p = src[row + i]
                    sa += (p ushr 24) and 0xFF
                    sr += (p ushr 16) and 0xFF
                    sg += (p ushr 8) and 0xFF
                    sb += p and 0xFF
                }
            }
            for (x in 0 until w) {
                dst[row + x] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val addIdx = x + r + 1
                val remIdx = x - r
                if (addIdx < w) {
                    val add = src[row + addIdx]
                    sa += (add ushr 24) and 0xFF
                    sr += (add ushr 16) and 0xFF
                    sg += (add ushr 8) and 0xFF
                    sb += add and 0xFF
                }
                if (remIdx >= 0) {
                    val rem = src[row + remIdx]
                    sa -= (rem ushr 24) and 0xFF
                    sr -= (rem ushr 16) and 0xFF
                    sg -= (rem ushr 8) and 0xFF
                    sb -= rem and 0xFF
                }
            }
        }
    }

    private fun boxBlurVZeroPadded(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = r * 2 + 1
        for (x in 0 until w) {
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                if (i in 0 until h) {
                    val p = src[i * w + x]
                    sa += (p ushr 24) and 0xFF
                    sr += (p ushr 16) and 0xFF
                    sg += (p ushr 8) and 0xFF
                    sb += p and 0xFF
                }
            }
            for (y in 0 until h) {
                dst[y * w + x] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val addIdx = y + r + 1
                val remIdx = y - r
                if (addIdx < h) {
                    val add = src[addIdx * w + x]
                    sa += (add ushr 24) and 0xFF
                    sr += (add ushr 16) and 0xFF
                    sg += (add ushr 8) and 0xFF
                    sb += add and 0xFF
                }
                if (remIdx >= 0) {
                    val rem = src[remIdx * w + x]
                    sa -= (rem ushr 24) and 0xFF
                    sr -= (rem ushr 16) and 0xFF
                    sg -= (rem ushr 8) and 0xFF
                    sb -= rem and 0xFF
                }
            }
        }
    }

    private fun directionalSmear(src: Bitmap, angleDeg: Float, length: Float, steps: Int): Bitmap {
        if (length < 1f) return src
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val rad = Math.toRadians(angleDeg.toDouble())
        val dx = cos(rad).toFloat(); val dy = sin(rad).toFloat()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        for (i in 0 until steps) {
            val t = (i.toFloat() / max(1, steps - 1)) - 0.5f
            val bell = 1f - abs(t) * 1.15f
            paint.alpha = ((bell.coerceIn(0.25f, 1f) * 255f) / (steps * 0.65f)).roundToInt().coerceIn(14, 255)
            c.drawBitmap(src, dx * length * t, dy * length * t, paint)
        }
        return out
    }

    private fun radialZoomSmear(
        src: Bitmap,
        cx: Float,
        cy: Float,
        strength: Float,
        fastPreview: Boolean,
        boostStreaks: Boolean = false
    ): Bitmap {
        val w = src.width; val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val px = cx * w; val py = cy * h
        val steps = if (fastPreview) 10 else 16
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        if (boostStreaks) {
            c.drawBitmap(src, 0f, 0f, null)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
        for (i in 0 until steps) {
            val f = i.toFloat() / max(1, steps - 1)
            val s = 1f + f * strength * 0.55f
            val weight = (1f - f * 0.6f)
            paint.alpha = if (boostStreaks) (weight * 95f).roundToInt().coerceIn(12, 160) else (255 / (steps * 0.7f)).roundToInt().coerceIn(18, 255)
            c.save()
            c.scale(s, s, px, py)
            c.drawBitmap(src, 0f, 0f, paint)
            c.restore()
        }
        return out
    }

    private fun spinSmear(
        src: Bitmap,
        cx: Float,
        cy: Float,
        strength: Float,
        fastPreview: Boolean,
        boostStreaks: Boolean = false
    ): Bitmap {
        val w = src.width; val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val px = cx * w; val py = cy * h
        val steps = if (fastPreview) 10 else 16
        val maxDeg = strength * 32f
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        if (boostStreaks) {
            c.drawBitmap(src, 0f, 0f, null)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
        for (i in 0 until steps) {
            val t = (i.toFloat() / max(1, steps - 1)) - 0.5f
            val deg = t * maxDeg
            paint.alpha = if (boostStreaks) ((1f - abs(t)) * 110f).roundToInt().coerceIn(14, 180) else (255 / (steps * 0.7f)).roundToInt().coerceIn(18, 255)
            c.save()
            c.rotate(deg, px, py)
            c.drawBitmap(src, 0f, 0f, paint)
            c.restore()
        }
        return out
    }

    private fun applySharpen(src: Bitmap, amount: Float, radius: Int): Bitmap {
        val blurred = fastBoxBlur(src, radius, 1)
        val w = src.width; val h = src.height
        val sPx = IntArray(w * h); val bPx = IntArray(w * h)
        src.getPixels(sPx, 0, w, 0, 0, w, h)
        blurred.getPixels(bPx, 0, w, 0, 0, w, h)
        if (blurred !== src) blurred.recycle()
        for (i in sPx.indices) {
            val a = Color.alpha(sPx[i])
            if (a == 0) continue
            val r = (Color.red(sPx[i]) + (Color.red(sPx[i]) - Color.red(bPx[i])) * amount).roundToInt().coerceIn(0, 255)
            val g = (Color.green(sPx[i]) + (Color.green(sPx[i]) - Color.green(bPx[i])) * amount).roundToInt().coerceIn(0, 255)
            val b = (Color.blue(sPx[i]) + (Color.blue(sPx[i]) - Color.blue(bPx[i])) * amount).roundToInt().coerceIn(0, 255)
            sPx[i] = Color.argb(a, r, g, b)
        }
        return Bitmap.createBitmap(sPx, w, h, Bitmap.Config.ARGB_8888)
    }
}
