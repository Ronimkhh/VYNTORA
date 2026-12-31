package com.example.engine

import android.graphics.Bitmap
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import com.example.model.EffectParamValue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object EffectKernelsWarpProcedural3D {

    fun applyEffect(
        src: Bitmap,
        effectId: String,
        params: Map<String, EffectParamValue>,
        timeMs: Long,
        fastPreview: Boolean
    ): Bitmap? {
        val w = src.width
        val h = src.height
        val tSec = timeMs / 1000f

        return when (effectId) {
            // ==================== GLASS & DISTORTION / WARP ====================
            "glass", "liquid_glass", "omino_glass" -> {
                val dist = if (effectId == "omino_glass") params.f("amount", 0.6f) else params.f("distortion", 0.45f)
                val gloss = params.f("gloss", 0.65f).coerceIn(0f, 1f)
                val refraction = params.f("refraction", 1.0f)
                val flow = if (effectId == "liquid_glass") params.f("flow", 1.0f) * tSec * 3.2f else 0f
                val tint = params.c("tint", 0xFF9BE7FF)
                val amp = dist * min(w, h) * 0.055f
                val warped = warpPixelsBilinear(src) { x, y ->
                    val u = x / max(1f, w.toFloat())
                    val v = y / max(1f, h.toFloat())
                    val rippleX = sin(v * 11f + flow) * cos(u * 7f - flow * 0.6f)
                    val rippleY = cos(u * 10f + flow) * sin(v * 8f + flow * 0.5f)
                    (x + rippleX * amp) to (y + rippleY * amp)
                }
                val out = if (effectId == "omino_glass") {
                    EffectKernelsColor.applyColorOrMatteEffect(
                        warped, "rgb_split",
                        mapOf(
                            "amount" to EffectParamValue.FloatVal(dist * refraction * 14f),
                            "direction" to EffectParamValue.FloatVal(28f)
                        ),
                        timeMs, 0L, 5000L, null
                    )?.also { if (it !== warped) warped.recycle() } ?: warped
                } else warped

                val c = Canvas(out)
                // Glossy curved Fresnel highlight & inner specular reflection clipped inside shape
                val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, w.toFloat(), h.toFloat(),
                        intArrayOf(
                            Color.argb((gloss * 150).toInt().coerceIn(0, 220), 255, 255, 255),
                            Color.argb((gloss * 38).toInt().coerceIn(0, 120), 255, 255, 255),
                            Color.TRANSPARENT,
                            Color.argb((gloss * 115).toInt().coerceIn(0, 200), Color.red(tint), Color.green(tint), Color.blue(tint))
                        ),
                        floatArrayOf(0f, 0.28f, 0.55f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), sheenPaint)
                out
            }
            "wave_warp" -> {
                val amp = params.f("amplitude", 16f)
                val freq = params.f("frequency", 3f)
                val speed = params.f("speed", 1f)
                warpPixelsBilinear(src) { x, y ->
                    val dy = sin((x / max(1f, w.toFloat())) * freq * 2f * PI.toFloat() + tSec * speed * 4f) * amp
                    x to (y + dy)
                }
            }
            "circular_ripple" -> {
                val (cx, cy) = params.pt("centre")
                val amp = params.f("amplitude", 14f)
                val freq = params.f("frequency", 8f)
                val ox = cx * w; val oy = cy * h
                warpPixelsBilinear(src) { x, y ->
                    val dx = x - ox; val dy = y - oy
                    val d = hypot(dx, dy).coerceAtLeast(1f)
                    val falloff = (1f - (d / (max(w, h) * 0.7f))).coerceIn(0.2f, 1f)
                    val offset = sin(d / max(6f, 220f / freq) - tSec * 6f) * amp * falloff
                    (x + (dx / d) * offset) to (y + (dy / d) * offset)
                }
            }
            "swirl" -> {
                val (cx, cy) = params.pt("centre")
                val angleRad = Math.toRadians(params.f("angle", 120f).toDouble()).toFloat()
                val ox = cx * w; val oy = cy * h
                val maxR = min(w, h) * 0.48f
                warpPixelsBilinear(src) { x, y ->
                    val dx = x - ox; val dy = y - oy
                    val d = hypot(dx, dy)
                    if (d >= maxR) x to y else {
                        val t = 1f - d / maxR
                        val theta = angleRad * t * t
                        val cs = cos(theta); val sn = sin(theta)
                        (ox + dx * cs - dy * sn) to (oy + dx * sn + dy * cs)
                    }
                }
            }
            "pinch_bulge", "inner_pinch_bulge", "spherize", "magnify_background" -> {
                val (cx, cy) = if (effectId == "spherize" || effectId == "magnify_background") 0.5f to 0.5f else params.pt("centre")
                val amt = when (effectId) {
                    "magnify_background" -> (params.f("amount", 1.6f) - 1f) * 0.65f
                    else -> params.f("amount", 0.5f)
                }
                val ox = cx * w; val oy = cy * h
                val maxR = (min(w, h) * 0.48f) * (if (effectId == "magnify_background") params.f("radius", 0.45f) * 2f else 1f)
                warpPixelsBilinear(src) { x, y ->
                    val dx = x - ox; val dy = y - oy
                    val d = hypot(dx, dy)
                    if (d >= maxR || d < 0.001f) x to y else {
                        val rn = d / maxR
                        val factor = if (amt >= 0f) rn.pow(1f + amt * 1.45f) else rn.pow(1f / (1f - amt * 1.45f))
                        val nd = factor * maxR
                        (ox + (dx / d) * nd) to (oy + (dy / d) * nd)
                    }
                }
            }
            "bend" -> {
                val angle = params.f("angle", 35f) * 0.015f
                val dirRad = Math.toRadians(params.f("direction", 0f).toDouble())
                val cs = cos(dirRad).toFloat(); val sn = sin(dirRad).toFloat()
                val ox = w * 0.5f; val oy = h * 0.5f
                warpPixelsBilinear(src) { x, y ->
                    val dx = x - ox; val dy = y - oy
                    val rx = dx * cs + dy * sn
                    val ry = -dx * sn + dy * cs
                    val nx = rx / max(1f, w.toFloat())
                    val curvedRy = ry + nx * nx * angle * h * 0.85f
                    (ox + rx * cs - curvedRy * sn) to (oy + rx * sn + curvedRy * cs)
                }
            }
            "curl" -> {
                val amt = params.f("amount", 0.45f)
                val rad = Math.toRadians(params.f("angle", 45f).toDouble())
                val nx = cos(rad).toFloat(); val ny = sin(rad).toFloat()
                warpPixelsBilinear(src) { x, y ->
                    val u = x / max(1f, w.toFloat()); val v = y / max(1f, h.toFloat())
                    val proj = u * nx + v * ny
                    val fold = (proj - (1f - amt)).coerceAtLeast(0f)
                    (x - nx * fold * w * 0.78f) to (y - ny * fold * h * 0.78f)
                }
            }
            "squeeze" -> {
                val amt = params.f("amount", 0.45f)
                val horiz = params.e("axis", "Horizontal") == "Horizontal"
                warpPixelsBilinear(src) { x, y ->
                    if (horiz) {
                        val ny = (y / max(1f, h.toFloat())) - 0.5f
                        val pinch = 1f + amt * (1f - 4f * ny * ny)
                        (w * 0.5f + (x - w * 0.5f) * pinch.coerceIn(0.25f, 3f)) to y
                    } else {
                        val nx = (x / max(1f, w.toFloat())) - 0.5f
                        val pinch = 1f + amt * (1f - 4f * nx * nx)
                        x to (h * 0.5f + (y - h * 0.5f) * pinch.coerceIn(0.25f, 3f))
                    }
                }
            }
            "stretch_axis" -> {
                val amt = params.f("amount", 1.5f).coerceIn(0.2f, 3f)
                val horiz = params.e("axis", "Horizontal") == "Horizontal"
                warpPixelsBilinear(src) { x, y ->
                    if (horiz) (w * 0.5f + (x - w * 0.5f) / amt) to y
                    else x to (h * 0.5f + (y - h * 0.5f) / amt)
                }
            }
            "stretch_segment" -> {
                val amt = params.f("amount", 0.45f)
                val pos = params.f("position", 0.5f) * w
                warpPixelsBilinear(src) { x, y ->
                    val dist = x - pos
                    val sx = if (abs(dist) < w * 0.22f) pos + dist * (1f - amt * 0.65f) else x
                    sx to y
                }
            }
            "polar_coordinates" -> {
                val amt = params.f("amount", 0.85f).coerceIn(0f, 1f)
                val ox = w * 0.5f; val oy = h * 0.5f
                val maxR = min(ox, oy).coerceAtLeast(1f)
                warpPixelsBilinear(src) { x, y ->
                    val dx = x - ox; val dy = y - oy
                    val r = hypot(dx, dy) / maxR
                    val theta = ((atan2(dy.toDouble(), dx.toDouble()) + PI) / (2.0 * PI)).toFloat()
                    val px = theta * w
                    val py = (1f - r.coerceIn(0f, 1f)) * h
                    (x + (px - x) * amt) to (y + (py - y) * amt)
                }
            }
            "polar_displacement_map" -> {
                val str = params.f("strength", 20f)
                val (cx, cy) = params.pt("centre")
                val ox = cx * w; val oy = cy * h
                warpPixelsBilinear(src) { x, y ->
                    val dx = x - ox; val dy = y - oy
                    val a = atan2(dy.toDouble(), dx.toDouble())
                    val disp = sin(a * 6.0).toFloat() * str
                    (x + cos(a).toFloat() * disp) to (y + sin(a).toFloat() * disp)
                }
            }
            "displacement_map" -> {
                val mapKind = params.e("map", "Waves")
                val str = params.f("strength", 24f)
                warpPixelsBilinear(src) { x, y ->
                    val u = x / max(1f, w.toFloat()); val v = y / max(1f, h.toFloat())
                    val (dx, dy) = when (mapKind) {
                        "Rings" -> {
                            val d = hypot(u - 0.5f, v - 0.5f)
                            val s = sin(d * 34f) * str
                            cos(d * 20f) * s * 0.5f to sin(d * 20f) * s * 0.5f
                        }
                        "Diagonal" -> {
                            val s = sin((u + v) * 22f) * str * 0.7f
                            s to s
                        }
                        "Noise" -> {
                            val n = smoothNoise2D(u * 10f, v * 10f) - 0.5f
                            val n2 = smoothNoise2D(u * 10f + 5.2f, v * 10f + 1.3f) - 0.5f
                            n * str * 1.4f to n2 * str * 1.4f
                        }
                        else -> {
                            sin(v * 18f) * str * 0.75f to cos(u * 18f) * str * 0.75f
                        }
                    }
                    (x + dx) to (y + dy)
                }
            }
            "fractal_ridges", "fractal_warp", "turbulence", "turbulent_displace", "random_displacement", "roughen_edges" -> {
                val amt = params.f("amount", 18f)
                val scale = params.f("scale", 1.4f).coerceIn(0.2f, 5f)
                val speed = params.f("speed", 0.8f) * tSec * 1.8f
                warpPixelsBilinear(src) { x, y ->
                    val u = (x / max(1f, w.toFloat())) * 5.5f * scale + speed
                    val v = (y / max(1f, h.toFloat())) * 5.5f * scale + speed * 0.7f
                    val n1 = fbmNoise(u, v) - 0.5f
                    val n2 = fbmNoise(u + 7.1f, v + 3.7f) - 0.5f
                    val boost = if (effectId == "fractal_ridges") 1.8f * abs(n1) else n1 * 1.6f
                    (x + boost * amt) to (y + n2 * 1.6f * amt)
                }
            }
            "voronoi_cells" -> {
                val cellSize = params.f("scale", 18f).coerceIn(4f, 64f)
                val amt = params.f("amount", 0.7f).coerceIn(0f, 1f)
                warpPixelsBilinear(src) { x, y ->
                    val gx = floor(x / cellSize).toInt()
                    val gy = floor(y / cellSize).toInt()
                    var bestDist = Float.MAX_VALUE
                    var bestCx = x; var bestCy = y
                    for (oy in -1..1) {
                        for (ox in -1..1) {
                            val cx = gx + ox; val cy = gy + oy
                            val seedX = cellHash(cx, cy, 11)
                            val seedY = cellHash(cx, cy, 73)
                            val px = (cx + 0.15f + 0.7f * seedX) * cellSize
                            val py = (cy + 0.15f + 0.7f * seedY) * cellSize
                            val d = (x - px) * (x - px) + (y - py) * (y - py)
                            if (d < bestDist) {
                                bestDist = d
                                bestCx = px; bestCy = py
                            }
                        }
                    }
                    (x + (bestCx - x) * amt) to (y + (bestCy - y) * amt)
                }
            }

            // ==================== DRAWING & EDGE ====================
            "find_edges", "electric_edges" -> {
                val isElectric = effectId == "electric_edges"
                val col = params.c("color", 0xFF45E3FF)
                val amt = if (isElectric) params.f("intensity", 1.5f) else params.f("amount", 0.85f)
                val px = IntArray(w * h); val out = IntArray(w * h)
                src.getPixels(px, 0, w, 0, 0, w, h)
                val cr = Color.red(col); val cg = Color.green(col); val cb = Color.blue(col)
                fun lumaAt(ix: Int, iy: Int): Float {
                    val p = px[iy * w + ix]
                    val a = Color.alpha(p) / 255f
                    return (0.299f * Color.red(p) + 0.587f * Color.green(p) + 0.114f * Color.blue(p)) * a + a * 80f
                }
                for (y in 1 until h - 1) {
                    for (x in 1 until w - 1) {
                        val c = px[y * w + x]
                        val a = Color.alpha(c)
                        val tl = lumaAt(x - 1, y - 1); val tc = lumaAt(x, y - 1); val tr = lumaAt(x + 1, y - 1)
                        val ml = lumaAt(x - 1, y); val mr = lumaAt(x + 1, y)
                        val bl = lumaAt(x - 1, y + 1); val bc = lumaAt(x, y + 1); val br = lumaAt(x + 1, y + 1)
                        val gx = -tl - 2f * ml - bl + tr + 2f * mr + br
                        val gy = -tl - 2f * tc - tr + bl + 2f * bc + br
                        val mag = (sqrt(gx * gx + gy * gy) * 0.4f * amt).roundToInt().coerceIn(0, 255)
                        out[y * w + x] = if (isElectric) {
                            if (mag > 22) {
                                val coreBoost = if (mag > 160) 0.55f else 0f
                                val er = EffectKernelsColor.lerpInt(cr, 255, coreBoost)
                                val eg = EffectKernelsColor.lerpInt(cg, 255, coreBoost)
                                val eb = EffectKernelsColor.lerpInt(cb, 255, coreBoost)
                                Color.argb(max(a, mag), er, eg, eb)
                            } else c
                        } else {
                            Color.argb(max(a, mag), mag, mag, mag)
                        }
                    }
                }
                val res = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
                if (isElectric) {
                    // Add subtle bloom on electric edges
                    val halo = EffectKernelsBlurGlow.fastBoxBlur(res, if (fastPreview) 4 else 8, 1)
                    val finalBmp = res.copy(Bitmap.Config.ARGB_8888, true)
                    Canvas(finalBmp).drawBitmap(halo, 0f, 0f, Paint().apply {
                        alpha = 140
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
                    })
                    halo.recycle()
                    res.recycle()
                    finalBmp
                } else res
            }
            "smooth_edges", "feather" -> {
                val amt = if (effectId == "feather") params.f("amount", 18f) else params.f("amount", 0.65f) * 10f
                val alphaOnly = src.extractAlpha()
                val blurredMask = EffectKernelsBlurGlow.fastBoxBlur(alphaOnly, amt.roundToInt().coerceIn(1, 44), 2)
                alphaOnly.recycle()
                val sPx = IntArray(w * h); val mPx = IntArray(w * h)
                src.getPixels(sPx, 0, w, 0, 0, w, h)
                blurredMask.getPixels(mPx, 0, w, 0, 0, w, h)
                blurredMask.recycle()
                for (i in sPx.indices) {
                    val ma = Color.alpha(mPx[i])
                    val sa = Color.alpha(sPx[i])
                    val na = min(sa, ma)
                    sPx[i] = (na shl 24) or (sPx[i] and 0x00FFFFFF)
                }
                Bitmap.createBitmap(sPx, w, h, Bitmap.Config.ARGB_8888)
            }
            "stroke_color", "stroke_taper" -> {
                val col = params.c("color", 0xFFE9CC68)
                val sw = (if (effectId == "stroke_taper") 8f * (1f - params.f("amount", 0.6f) * 0.5f) else params.f("width", 6f)).coerceIn(1f, 34f)
                // Smooth Euclidean/blurred alpha dilation for jagged-free crisp anti-aliased outline
                val blurredAlpha = EffectKernelsBlurGlow.fastBoxBlur(src, sw.roundToInt().coerceIn(1, 32), passes = 2)
                val bPx = IntArray(w * h)
                val sPx = IntArray(w * h)
                blurredAlpha.getPixels(bPx, 0, w, 0, 0, w, h)
                blurredAlpha.recycle()
                src.getPixels(sPx, 0, w, 0, 0, w, h)
                val sr = Color.red(col); val sg = Color.green(col); val sb = Color.blue(col)
                for (i in bPx.indices) {
                    val ba = Color.alpha(bPx[i])
                    val sa = Color.alpha(sPx[i])
                    val dilatedA = (ba * 4.5f).roundToInt().coerceIn(0, 255)
                    if (sa > 240) {
                        bPx[i] = sPx[i]
                    } else if (dilatedA > sa) {
                        val outline = Color.argb(dilatedA, sr, sg, sb)
                        if (sa == 0) {
                            bPx[i] = outline
                        } else {
                            val f = sa / 255f
                            bPx[i] = Color.argb(
                                max(sa, dilatedA),
                                EffectKernelsColor.lerpInt(sr, Color.red(sPx[i]), f),
                                EffectKernelsColor.lerpInt(sg, Color.green(sPx[i]), f),
                                EffectKernelsColor.lerpInt(sb, Color.blue(sPx[i]), f)
                            )
                        }
                    } else {
                        bPx[i] = sPx[i]
                    }
                }
                Bitmap.createBitmap(bPx, w, h, Bitmap.Config.ARGB_8888)
            }
            "drawing_progress" -> {
                val start = params.f("start", 0f).coerceIn(0f, 1f)
                val end = params.f("end", 0.75f).coerceIn(0f, 1f)
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(out)
                val clipPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
                c.drawRect(0f, 0f, w * start, h.toFloat(), clipPaint)
                c.drawRect(w * end, 0f, w.toFloat(), h.toFloat(), clipPaint)
                out
            }
            "bump_map" -> {
                val amt = params.f("amount", 1f)
                val angle = Math.toRadians(params.f("light_angle", 45f).toDouble())
                val lx = cos(angle).toFloat(); val ly = sin(angle).toFloat()
                val px = IntArray(w * h); val out = IntArray(w * h)
                src.getPixels(px, 0, w, 0, 0, w, h)
                fun hAt(ix: Int, iy: Int): Float {
                    val p = px[iy * w + ix]
                    val lum = 0.299f * Color.red(p) + 0.587f * Color.green(p) + 0.114f * Color.blue(p)
                    return lum * (Color.alpha(p) / 255f)
                }
                for (y in 1 until h - 1) {
                    for (x in 1 until w - 1) {
                        val c = px[y * w + x]
                        val a = Color.alpha(c)
                        if (a == 0) continue
                        val gx = (-hAt(x - 1, y - 1) - 2f * hAt(x - 1, y) - hAt(x - 1, y + 1) +
                            hAt(x + 1, y - 1) + 2f * hAt(x + 1, y) + hAt(x + 1, y + 1)) * 0.25f
                        val gy = (-hAt(x - 1, y - 1) - 2f * hAt(x, y - 1) - hAt(x + 1, y - 1) +
                            hAt(x - 1, y + 1) + 2f * hAt(x, y + 1) + hAt(x + 1, y + 1)) * 0.25f
                        val shade = ((gx * lx + gy * ly) * amt * 0.75f).roundToInt()
                        out[y * w + x] = Color.argb(
                            a,
                            (Color.red(c) + shade).coerceIn(0, 255),
                            (Color.green(c) + shade).coerceIn(0, 255),
                            (Color.blue(c) + shade).coerceIn(0, 255)
                        )
                    }
                }
                Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
            }

            // ==================== PROCEDURAL ====================
            "block_dissolve" -> {
                val amt = params.f("amount", 0.35f).coerceIn(0f, 1f)
                val bs = params.f("block_size", 16f).roundToInt().coerceIn(4, 64)
                val px = IntArray(w * h)
                src.getPixels(px, 0, w, 0, 0, w, h)
                for (y in 0 until h) {
                    val by = y / bs
                    for (x in 0 until w) {
                        val bx = x / bs
                        val hVal = (((bx * 73856093 xor by * 19349663) and 0xFFFF) / 65535f)
                        if (hVal < amt) px[y * w + x] = Color.TRANSPARENT
                    }
                }
                Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            }
            "block_noise" -> {
                val amt = params.f("amount", 0.45f).coerceIn(0f, 1f)
                val bs = params.f("scale", 16f).roundToInt().coerceIn(4, 64)
                val px = IntArray(w * h)
                src.getPixels(px, 0, w, 0, 0, w, h)
                val seed = (timeMs / 90L).toInt()
                for (y in 0 until h) {
                    val by = y / bs
                    for (x in 0 until w) {
                        val i = y * w + x
                        val a = Color.alpha(px[i])
                        if (a == 0) continue
                        val bx = x / bs
                        val n = (((bx * 374761393 + by * 668265263 + seed * 982451653) and 0xFF) - 128) * amt
                        px[i] = Color.argb(
                            a,
                            (Color.red(px[i]) + n).toInt().coerceIn(0, 255),
                            (Color.green(px[i]) + n).toInt().coerceIn(0, 255),
                            (Color.blue(px[i]) + n).toInt().coerceIn(0, 255)
                        )
                    }
                }
                Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            }
            "checker" -> {
                val cA = params.c("color_a", 0xFFFFFFFF); val cB = params.c("color_b", 0xFF202332)
                val size = params.f("size", 28f).roundToInt().coerceIn(4, 120)
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(out)
                val p = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }
                for (y in 0 until h step size) {
                    for (x in 0 until w step size) {
                        p.color = if (((x / size) + (y / size)) % 2 == 0) cA else cB
                        p.alpha = 180
                        c.drawRect(x.toFloat(), y.toFloat(), (x + size).toFloat(), (y + size).toFloat(), p)
                    }
                }
                out
            }
            "clouds" -> {
                val scale = params.f("scale", 1.2f)
                val shift = tSec * params.f("speed", 0.8f) * 1.4f
                val px = IntArray(w * h)
                src.getPixels(px, 0, w, 0, 0, w, h)
                val invW = 1f / max(1, w)
                val invH = 1f / max(1, h)
                for (y in 0 until h) {
                    val v = y * invH * 4.5f * scale - shift * 0.4f
                    for (x in 0 until w) {
                        val i = y * w + x
                        val a = Color.alpha(px[i])
                        if (a == 0) continue
                        val u = x * invW * 4.5f * scale + shift
                        val n = fbmNoise(u, v)
                        val boost = ((n - 0.35f) * 145f).roundToInt()
                        px[i] = Color.argb(
                            a,
                            (Color.red(px[i]) + boost).coerceIn(0, 255),
                            (Color.green(px[i]) + boost).coerceIn(0, 255),
                            (Color.blue(px[i]) + boost).coerceIn(0, 255)
                        )
                    }
                }
                Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            }
            "dots" -> {
                val size = params.f("size", 8f)
                val spacing = params.f("spacing", 24f).coerceAtLeast(6f)
                val col = params.c("color", 0xFFE9CC68)
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(out)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = col; xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                var y = spacing * 0.5f
                while (y < h) {
                    var x = spacing * 0.5f
                    while (x < w) {
                        c.drawCircle(x, y, size * 0.5f, p)
                        x += spacing
                    }
                    y += spacing
                }
                out
            }
            "grid" -> {
                val lw = params.f("line_width", 2f)
                val col = params.c("color", 0xFF45B0C0)
                val sp = params.f("spacing", 32f).coerceAtLeast(8f)
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(out)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = col; strokeWidth = lw; xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                var x = 0f; while (x < w) { c.drawLine(x, 0f, x, h.toFloat(), p); x += sp }
                var y = 0f; while (y < h) { c.drawLine(0f, y, w.toFloat(), y, p); y += sp }
                out
            }
            "halftone_dots", "halftone_lines", "cmyk_halftone" -> {
                val step = params.f("dot_size", params.f("line_width", 10f)).roundToInt().coerceIn(4, 32)
                val angle = params.f("angle", 25f)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                val px = IntArray(w * h)
                src.getPixels(px, 0, w, 0, 0, w, h)
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                c.save()
                if (effectId != "cmyk_halftone") {
                    for (y in 0 until h step step) {
                        for (x in 0 until w step step) {
                            val sx = min(w - 1, x + step / 2); val sy = min(h - 1, y + step / 2)
                            val sample = px[sy * w + sx]
                            val a = Color.alpha(sample)
                            if (a < 10) continue
                            val lum = (0.299f * Color.red(sample) + 0.587f * Color.green(sample) + 0.114f * Color.blue(sample)) / 255f
                            p.color = sample
                            if (effectId == "halftone_lines") {
                                p.strokeWidth = (step * 0.8f * lum).coerceAtLeast(1f)
                                val rad = Math.toRadians(angle.toDouble())
                                val dx = cos(rad).toFloat() * step * 0.5f
                                val dy = sin(rad).toFloat() * step * 0.5f
                                c.drawLine(sx - dx, sy - dy, sx + dx, sy + dy, p)
                            } else {
                                c.drawCircle(sx.toFloat(), sy.toFloat(), step * 0.52f * lum, p)
                            }
                        }
                    }
                } else {
                    for (y in 0 until h step step) {
                        for (x in 0 until w step step) {
                            val sx = min(w - 1, x + step / 2); val sy = min(h - 1, y + step / 2)
                            val sample = px[sy * w + sx]
                            val a = Color.alpha(sample)
                            if (a < 10) continue
                            val r = Color.red(sample) / 255f
                            val g = Color.green(sample) / 255f
                            val b = Color.blue(sample) / 255f
                            p.color = Color.argb(a, Color.red(sample), 0, 0)
                            c.drawCircle(sx - step * 0.12f, sy - step * 0.12f, step * 0.44f * r, p)
                            p.color = Color.argb(a, 0, Color.green(sample), 0)
                            c.drawCircle(sx + step * 0.12f, sy - step * 0.1f, step * 0.44f * g, p)
                            p.color = Color.argb(a, 0, 0, Color.blue(sample))
                            c.drawCircle(sx.toFloat(), sy + step * 0.14f, step * 0.44f * b, p)
                        }
                    }
                }
                c.restore()
                out
            }
            "noise" -> {
                val amt = params.f("amount", 0.35f).coerceIn(0f, 1f)
                val px = IntArray(w * h)
                src.getPixels(px, 0, w, 0, 0, w, h)
                var state = ((timeMs / 40L).toInt() + 1337)
                for (i in px.indices) {
                    val a = Color.alpha(px[i])
                    if (a == 0) continue
                    state = state * 1664525 + 1013904223
                    val n = (((state ushr 24) and 0xFF) - 128) * amt * 0.85f
                    px[i] = Color.argb(
                        a,
                        (Color.red(px[i]) + n).toInt().coerceIn(0, 255),
                        (Color.green(px[i]) + n).toInt().coerceIn(0, 255),
                        (Color.blue(px[i]) + n).toInt().coerceIn(0, 255)
                    )
                }
                Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            }
            "stripes" -> {
                val sw = params.f("width", 16f).coerceAtLeast(4f)
                val cA = params.c("color_a", 0xFFE9CC68)
                val cB = params.c("color_b", 0xFF242635)
                val rad = Math.toRadians(params.f("angle", 45f).toDouble())
                val nx = cos(rad).toFloat(); val ny = sin(rad).toFloat()
                val px = IntArray(w * h)
                src.getPixels(px, 0, w, 0, 0, w, h)
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val i = y * w + x
                        val a = Color.alpha(px[i])
                        if (a == 0) continue
                        val d = x * nx + y * ny
                        val stripe = if (floor(d / sw).toInt() % 2 == 0) cA else cB
                        px[i] = Color.argb(
                            a,
                            EffectKernelsColor.lerpInt(Color.red(px[i]), Color.red(stripe), 0.58f),
                            EffectKernelsColor.lerpInt(Color.green(px[i]), Color.green(stripe), 0.58f),
                            EffectKernelsColor.lerpInt(Color.blue(px[i]), Color.blue(stripe), 0.58f)
                        )
                    }
                }
                Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            }
            "starfield", "simple_starfield" -> {
                val density = params.f("density", 0.5f).coerceIn(0.05f, 1f)
                val size = params.f("size", 3f)
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(out)
                val count = (density * 90).roundToInt()
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                for (i in 0 until count) {
                    val sx = ((i * 7919 + 104729) % w).toFloat()
                    val sy = ((i * 65537 + 31337) % h).toFloat()
                    val twinkle = if (effectId == "starfield") 0.5f + 0.5f * sin(tSec * 4f + i) else 1f
                    p.alpha = (twinkle * 255).toInt()
                    c.drawCircle(sx, sy, size * (0.4f + 0.6f * (i % 3) / 2f), p)
                }
                out
            }
            "flicker" -> {
                val speed = params.f("speed", 10f)
                val amt = params.f("amount", 0.65f).coerceIn(0f, 1f)
                val wave = (0.5f + 0.5f * sin(tSec * speed * 2f * PI.toFloat()))
                val alphaMul = 1f - amt * (1f - wave)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Canvas(out).drawBitmap(src, 0f, 0f, Paint().apply { alpha = (alphaMul * 255).toInt() })
                out
            }

            // ==================== 3D (PROJECTED & EXTRUDE) ====================
            "flip_layer" -> {
                val angle = params.f("angle", 35f)
                val isY = params.e("axis", "Y (Horizontal)").startsWith("Y")
                apply3dCameraTransform(src, if (isY) 0f else angle, if (isY) angle else 0f, 0f)
            }
            "raster_extrude" -> {
                val depth = params.f("depth", 18f).roundToInt().coerceIn(2, 60)
                val rad = Math.toRadians(params.f("angle", 45f).toDouble())
                val dx = cos(rad).toFloat(); val dy = sin(rad).toFloat()
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                val shadePaint = Paint(Paint.FILTER_BITMAP_FLAG)
                for (step in depth downTo 1) {
                    val fade = 1f - (step.toFloat() / depth) * 0.55f
                    shadePaint.colorFilter = android.graphics.PorterDuffColorFilter(
                        Color.argb((180 * fade).roundToInt(), 16, 20, 32),
                        PorterDuff.Mode.DARKEN
                    )
                    c.drawBitmap(src, dx * step * 0.7f, dy * step * 0.7f, shadePaint)
                }
                c.drawBitmap(src, 0f, 0f, null)
                out
            }
            "smooth_bevel" -> {
                val depth = params.f("depth", 10f).coerceIn(1f, 30f)
                val rad = Math.toRadians(params.f("light", 45f).toDouble())
                val lx = cos(rad).toFloat(); val ly = sin(rad).toFloat()
                val blurredAlpha = EffectKernelsBlurGlow.fastBoxBlur(src, depth.roundToInt().coerceIn(1, 24), 2)
                val sPx = IntArray(w * h); val bPx = IntArray(w * h)
                src.getPixels(sPx, 0, w, 0, 0, w, h)
                blurredAlpha.getPixels(bPx, 0, w, 0, 0, w, h)
                blurredAlpha.recycle()
                for (y in 1 until h - 1) {
                    for (x in 1 until w - 1) {
                        val idx = y * w + x
                        val sa = Color.alpha(sPx[idx])
                        if (sa < 20) continue
                        val gx = Color.alpha(bPx[idx + 1]) - Color.alpha(bPx[idx - 1])
                        val gy = Color.alpha(bPx[idx + w]) - Color.alpha(bPx[idx - w])
                        val ndotl = ((gx * lx + gy * ly) / 255f) * 185f
                        sPx[idx] = Color.argb(
                            sa,
                            (Color.red(sPx[idx]) + ndotl).roundToInt().coerceIn(0, 255),
                            (Color.green(sPx[idx]) + ndotl).roundToInt().coerceIn(0, 255),
                            (Color.blue(sPx[idx]) + ndotl).roundToInt().coerceIn(0, 255)
                        )
                    }
                }
                Bitmap.createBitmap(sPx, w, h, Bitmap.Config.ARGB_8888)
            }
            "box_3d", "cube_3d", "cylinder_3d", "ellipsoid_3d", "heart_3d", "hex_prism_3d",
            "hollow_box_3d", "octahedron_3d", "pyramid_3d", "star_3d", "star_polyhedron_3d",
            "star_prism_3d", "three_axis_cross_3d", "torus_3d", "tunnel_3d",
            "reorient_sphere_360", "viewer_360" -> {
                val rot = params.f("rotation", 25f)
                val scale = params.f("size", params.f("scale", params.f("zoom", 1.0f))).coerceIn(0.4f, 2f)
                if (effectId == "tunnel_3d") {
                    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val c = Canvas(out)
                    val offset = (tSec * params.f("speed", 1.2f)) % 1f
                    for (ring in 5 downTo 0) {
                        val s = ((ring + offset) / 5.5f).coerceIn(0.15f, 1.4f)
                        c.save()
                        c.scale(s, s, w * 0.5f, h * 0.5f)
                        c.drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (s * 220).toInt().coerceIn(30, 255) })
                        c.restore()
                    }
                    out
                } else if (effectId == "torus_3d" || effectId == "hollow_box_3d") {
                    val tilted = apply3dCameraTransform(src, rot * 0.6f, rot, 0f, scale)
                    val c = Canvas(tilted)
                    val hole = Path().apply { addCircle(w * 0.5f, h * 0.5f, min(w, h) * 0.16f, Path.Direction.CW) }
                    c.drawPath(hole, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
                    tilted
                } else {
                    val tilted = apply3dCameraTransform(src, rot * 0.55f, rot, 0f, scale)
                    val c = Canvas(tilted)
                    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
                        shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0x44FFFFFF, 0x55000000, Shader.TileMode.CLAMP)
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                    })
                    tilted
                }
            }

            // ==================== MOVE / TRANSFORM ====================
            "auto_shake" -> {
                val amt = params.f("amount", 18f)
                val sp = params.f("speed", 3.5f)
                val dx = sin(tSec * sp * 7.3f) * amt
                val dy = cos(tSec * sp * 5.9f) * amt
                translateBitmap(src, dx, dy)
            }
            "blink" -> {
                val sp = params.f("speed", 3f)
                val duty = params.f("timing", 0.5f)
                val phase = (tSec * sp) % 1f
                if (phase < duty) src else Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            }
            "move_along_path" -> {
                val sp = params.f("speed", 1f)
                val p = params.e("path", "Circle")
                val ang = tSec * sp * 2f * PI.toFloat()
                val r = min(w, h) * 0.15f
                val (dx, dy) = when (p) {
                    "Figure-8" -> (sin(ang) * r) to (sin(ang * 2f) * r * 0.6f)
                    "Wave" -> (sin(ang) * r) to (cos(ang * 2f) * r * 0.4f)
                    else -> (cos(ang) * r) to (sin(ang) * r)
                }
                translateBitmap(src, dx, dy)
            }
            "offset" -> translateBitmap(src, params.f("x", 40f), params.f("y", 0f))
            "oscillate" -> {
                val amp = params.f("amplitude", 32f)
                val freq = params.f("frequency", 1.5f)
                translateBitmap(src, sin(tSec * freq * 2f * PI.toFloat()) * amp, 0f)
            }
            "spin" -> {
                val deg = tSec * params.f("speed", 90f) + params.f("angle", 0f)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                c.rotate(deg, w * 0.5f, h * 0.5f)
                c.drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                out
            }
            "swing" -> {
                val deg = sin(tSec * params.f("speed", 1.5f) * 2f * PI.toFloat()) * params.f("amount", 25f)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                c.rotate(deg, w * 0.5f, h * 0.15f)
                c.drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                out
            }
            "random_jitter" -> {
                val amt = params.f("amount", 12f)
                val step = (tSec * params.f("speed", 12f)).toInt()
                val dx = (((step * 1103515245) % 100) / 50f - 1f) * amt
                val dy = (((step * 214013 + 2531011) % 100) / 50f - 1f) * amt
                translateBitmap(src, dx, dy)
            }
            "repeat_along_path" -> {
                val count = params.f("count", 5f).roundToInt().coerceIn(2, 12)
                val pathType = params.e("path", "Arc")
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                for (i in 0 until count) {
                    val t = i.toFloat() / max(1, count - 1) - 0.5f
                    val (dx, dy) = when (pathType) {
                        "Wave" -> (t * w * 0.4f) to (sin(t * 2f * PI.toFloat()) * h * 0.14f)
                        "Circle" -> {
                            val a = (i.toFloat() / count) * 2f * PI.toFloat()
                            (cos(a) * w * 0.18f) to (sin(a) * h * 0.18f)
                        }
                        else -> (t * w * 0.36f) to (-cos(t * PI.toFloat()) * h * 0.14f + h * 0.06f)
                    }
                    c.drawBitmap(src, dx, dy, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 195 })
                }
                out
            }

            // ==================== REPEAT ====================
            "mosaic" -> {
                val tile = params.f("tile_size", 18f).roundToInt().coerceIn(4, 64)
                val sw = max(2, w / tile); val sh = max(2, h / tile)
                val small = Bitmap.createScaledBitmap(src, sw, sh, false)
                val res = Bitmap.createScaledBitmap(small, w, h, false)
                small.recycle()
                res
            }
            "mirror" -> {
                val axis = params.e("axis", "Horizontal")
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                c.drawBitmap(src, 0f, 0f, null)
                if (axis == "Horizontal" || axis == "Both") {
                    c.save(); c.scale(-1f, 1f, w * 0.5f, h * 0.5f); c.drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 195 }); c.restore()
                }
                if (axis == "Vertical" || axis == "Both") {
                    c.save(); c.scale(1f, -1f, w * 0.5f, h * 0.5f); c.drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 195 }); c.restore()
                }
                out
            }
            "kaleidoscope" -> {
                val segs = params.f("segments", 6f).roundToInt().coerceIn(3, 16)
                val baseAngle = params.f("angle", 0f)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                val step = 360f / segs
                val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (255 / max(2, segs / 2)).coerceIn(75, 225) }
                for (i in 0 until segs) {
                    c.save()
                    c.rotate(baseAngle + i * step, w * 0.5f, h * 0.5f)
                    if (i % 2 == 1) c.scale(-1f, 1f, w * 0.5f, h * 0.5f)
                    c.drawBitmap(src, 0f, 0f, p)
                    c.restore()
                }
                out
            }
            "grid_repeat", "repeat", "tiles", "hexagon_array", "hexagon_tiling", "hexagon_tile_rotate", "hexagon_tile_shift", "tile_rotate", "tile_shift" -> {
                val cols = params.f("columns", params.f("count", 2f)).roundToInt().coerceIn(1, 6)
                val rows = params.f("rows", params.f("count", 2f)).roundToInt().coerceIn(1, 6)
                val mirror = params.b("mirror", false)
                val rot = params.f("angle", 0f)
                val shift = params.f("amount", 0f)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                val cw = w.toFloat() / cols; val ch = h.toFloat() / rows
                val tileBmp = Bitmap.createScaledBitmap(src, max(8, cw.roundToInt()), max(8, ch.roundToInt()), true)
                for (r in 0 until rows) {
                    for (col in 0 until cols) {
                        c.save()
                        val ox = col * cw + (if (r % 2 == 1) shift * cw * 0.5f else 0f)
                        val oy = r * ch
                        c.translate(ox + cw * 0.5f, oy + ch * 0.5f)
                        if (mirror && (col + r) % 2 == 1) c.scale(-1f, 1f)
                        if (rot != 0f) c.rotate(rot)
                        c.drawBitmap(tileBmp, -cw * 0.5f, -ch * 0.5f, Paint(Paint.FILTER_BITMAP_FLAG))
                        c.restore()
                    }
                }
                tileBmp.recycle()
                out
            }
            "linear_repeat", "linear_streaks" -> {
                val count = params.f("count", 4f).roundToInt().coerceIn(2, 12)
                val spacing = params.f("spacing", params.f("length", 48f)) / max(1, count - 1)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                for (i in 0 until count) {
                    val dx = (i - (count - 1) * 0.5f) * spacing
                    c.drawBitmap(src, dx, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (255 - i * 14).coerceIn(60, 255) })
                }
                out
            }
            "radial_repeat" -> {
                val count = params.f("count", 6f).roundToInt().coerceIn(3, 16)
                val radius = params.f("radius", 90f)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                val small = Bitmap.createScaledBitmap(src, max(8, (w * 0.45f).toInt()), max(8, (h * 0.45f).toInt()), true)
                for (i in 0 until count) {
                    val ang = i * 2.0 * PI / count
                    val x = w * 0.5f + cos(ang).toFloat() * radius - small.width * 0.5f
                    val y = h * 0.5f + sin(ang).toFloat() * radius - small.height * 0.5f
                    c.drawBitmap(small, x, y, Paint(Paint.FILTER_BITMAP_FLAG))
                }
                small.recycle()
                out
            }
            "scatter_repeat" -> {
                val count = params.f("count", 6f).roundToInt().coerceIn(2, 16)
                val spread = params.f("spread", 90f)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                for (i in 0 until count) {
                    val dx = (((i * 37) % 100) / 50f - 1f) * spread
                    val dy = (((i * 73) % 100) / 50f - 1f) * spread
                    c.drawBitmap(src, dx, dy, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 210 })
                }
                out
            }

            // ==================== OPACITY / VISIBILITY ====================
            "pulse_opacity" -> {
                val sp = params.f("speed", 2f)
                val amt = params.f("amount", 0.7f).coerceIn(0f, 1f)
                val wave = 0.5f + 0.5f * sin(tSec * sp * 2f * PI.toFloat())
                val mul = 1f - amt * (1f - wave)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Canvas(out).drawBitmap(src, 0f, 0f, Paint().apply { alpha = (mul * 255).toInt() })
                out
            }
            "pulse_size" -> {
                val sp = params.f("speed", 2f)
                val amt = params.f("amount", 0.25f)
                val scale = 1f + sin(tSec * sp * 2f * PI.toFloat()) * amt
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                c.scale(scale, scale, w * 0.5f, h * 0.5f)
                c.drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                out
            }
            else -> null
        }
    }

    /**
     * Smooth bilinear pixel sampling warp so distortions and liquid glass never look pixelated.
     */
    private inline fun warpPixelsBilinear(
        src: Bitmap,
        sampleAt: (x: Float, y: Float) -> Pair<Float, Float>
    ): Bitmap {
        val w = src.width; val h = src.height
        val sPx = IntArray(w * h); val dPx = IntArray(w * h)
        src.getPixels(sPx, 0, w, 0, 0, w, h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val (sx, sy) = sampleAt(x.toFloat(), y.toFloat())
                val x0 = floor(sx).toInt()
                val y0 = floor(sy).toInt()
                if (x0 < -1 || y0 < -1 || x0 >= w || y0 >= h) continue
                val tx = sx - x0
                val ty = sy - y0
                val c00 = if (x0 in 0 until w && y0 in 0 until h) sPx[y0 * w + x0] else 0
                val c10 = if (x0 + 1 in 0 until w && y0 in 0 until h) sPx[y0 * w + x0 + 1] else 0
                val c01 = if (x0 in 0 until w && y0 + 1 in 0 until h) sPx[(y0 + 1) * w + x0] else 0
                val c11 = if (x0 + 1 in 0 until w && y0 + 1 in 0 until h) sPx[(y0 + 1) * w + x0 + 1] else 0
                if ((c00 or c10 or c01 or c11) == 0) continue

                val a00 = (c00 ushr 24) and 0xFF; val a10 = (c10 ushr 24) and 0xFF
                val a01 = (c01 ushr 24) and 0xFF; val a11 = (c11 ushr 24) and 0xFF
                val aTop = a00 + (a10 - a00) * tx
                val aBot = a01 + (a11 - a01) * tx
                val aNorm = max(1f, aTop + (aBot - aTop) * ty)
                val a = (aTop + (aBot - aTop) * ty).roundToInt().coerceIn(0, 255)
                if (a == 0) continue

                val rTop = ((c00 ushr 16) and 0xFF) * a00 + (((c10 ushr 16) and 0xFF) * a10 - ((c00 ushr 16) and 0xFF) * a00) * tx
                val rBot = ((c01 ushr 16) and 0xFF) * a01 + (((c11 ushr 16) and 0xFF) * a11 - ((c01 ushr 16) and 0xFF) * a01) * tx
                val r = ((rTop + (rBot - rTop) * ty) / aNorm).roundToInt().coerceIn(0, 255)

                val gTop = ((c00 ushr 8) and 0xFF) * a00 + (((c10 ushr 8) and 0xFF) * a10 - ((c00 ushr 8) and 0xFF) * a00) * tx
                val gBot = ((c01 ushr 8) and 0xFF) * a01 + (((c11 ushr 8) and 0xFF) * a11 - ((c01 ushr 8) and 0xFF) * a01) * tx
                val g = ((gTop + (gBot - gTop) * ty) / aNorm).roundToInt().coerceIn(0, 255)

                val bTop = (c00 and 0xFF) * a00 + ((c10 and 0xFF) * a10 - (c00 and 0xFF) * a00) * tx
                val bBot = (c01 and 0xFF) * a01 + ((c11 and 0xFF) * a11 - (c01 and 0xFF) * a01) * tx
                val b = ((bTop + (bBot - bTop) * ty) / aNorm).roundToInt().coerceIn(0, 255)

                dPx[y * w + x] = Color.argb(a, r, g, b)
            }
        }
        return Bitmap.createBitmap(dPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun cellHash(x: Int, y: Int, salt: Int): Float {
        var h = x * 374761393 + y * 668265263 + salt * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
    }

    private fun smoothNoise2D(x: Float, y: Float): Float {
        val ix = floor(x).toInt(); val iy = floor(y).toInt()
        val fx = x - ix; val fy = y - iy
        val ux = fx * fx * (3f - 2f * fx)
        val uy = fy * fy * (3f - 2f * fy)
        val n00 = cellHash(ix, iy, 17); val n10 = cellHash(ix + 1, iy, 17)
        val n01 = cellHash(ix, iy + 1, 17); val n11 = cellHash(ix + 1, iy + 1, 17)
        val top = n00 + (n10 - n00) * ux
        val bot = n01 + (n11 - n01) * ux
        return top + (bot - top) * uy
    }

    private fun fbmNoise(x: Float, y: Float): Float {
        var sum = 0f
        var amp = 0.55f
        var freq = 1f
        repeat(3) {
            sum += smoothNoise2D(x * freq, y * freq) * amp
            freq *= 2.05f
            amp *= 0.45f
        }
        return sum.coerceIn(0f, 1f)
    }

    private fun translateBitmap(src: Bitmap, dx: Float, dy: Float): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, dx, dy, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun apply3dCameraTransform(
        src: Bitmap,
        rotX: Float,
        rotY: Float,
        rotZ: Float,
        scale: Float = 1f
    ): Bitmap {
        val w = src.width; val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val cam = Camera()
        val m = Matrix()
        cam.save()
        cam.rotateX(rotX)
        cam.rotateY(rotY)
        cam.rotateZ(rotZ)
        cam.getMatrix(m)
        cam.restore()
        m.preTranslate(-w * 0.5f, -h * 0.5f)
        m.postScale(scale, scale)
        m.postTranslate(w * 0.5f, h * 0.5f)
        c.drawBitmap(src, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }
}
