package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import com.example.model.EffectParamValue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal fun Map<String, EffectParamValue>.f(key: String, default: Float): Float =
    (this[key] as? EffectParamValue.FloatVal)?.value ?: default

internal fun Map<String, EffectParamValue>.c(key: String, default: Long): Int =
    ((this[key] as? EffectParamValue.ColorVal)?.argb ?: default).toInt()

internal fun Map<String, EffectParamValue>.b(key: String, default: Boolean): Boolean =
    (this[key] as? EffectParamValue.BoolVal)?.value ?: default

internal fun Map<String, EffectParamValue>.e(key: String, default: String): String =
    (this[key] as? EffectParamValue.EnumVal)?.value ?: default

internal fun Map<String, EffectParamValue>.pt(key: String, dx: Float = 0.5f, dy: Float = 0.5f): Pair<Float, Float> {
    val p = this[key] as? EffectParamValue.PointVal
    return if (p != null) p.x to p.y else dx to dy
}

object EffectKernelsColor {

    fun applyColorOrMatteEffect(
        src: Bitmap,
        effectId: String,
        params: Map<String, EffectParamValue>,
        timeMs: Long,
        layerStartMs: Long,
        layerEndMs: Long,
        backdrop: Bitmap?
    ): Bitmap? {
        val w = src.width
        val h = src.height
        return when (effectId) {
            "brightness_contrast" -> {
                val b = params.f("brightness", 0f) * 255f
                val c = (1f + params.f("contrast", 0f)).coerceAtLeast(0.05f)
                val t = 128f * (1f - c) + b
                applyColorMatrix(src, floatArrayOf(
                    c, 0f, 0f, 0f, t,
                    0f, c, 0f, 0f, t,
                    0f, 0f, c, 0f, t,
                    0f, 0f, 0f, 1f, 0f
                ))
            }
            "color_temperature" -> {
                val temp = params.f("temperature", 0f) / 100f
                val tint = params.f("tint", 0f) / 100f
                val r = 1f + temp * 0.35f
                val g = 1f - tint * 0.25f
                val b = 1f - temp * 0.35f
                applyColorMatrix(src, floatArrayOf(
                    r, 0f, 0f, 0f, temp * 24f,
                    0f, g, 0f, 0f, -tint * 18f,
                    0f, 0f, b, 0f, -temp * 24f,
                    0f, 0f, 0f, 1f, 0f
                ))
            }
            "color_tune" -> {
                val hue = params.f("hue", 0f)
                val sat = (1f + params.f("saturation", 0f)).coerceIn(0f, 3f)
                val br = params.f("brightness", 0f) * 255f
                val cm = ColorMatrix()
                cm.setSaturation(sat)
                val hueCm = hueRotationMatrix(hue)
                cm.postConcat(hueCm)
                val arr = cm.array
                arr[4] += br
                arr[9] += br
                arr[14] += br
                applyColorMatrix(src, arr)
            }
            "hue_shift" -> {
                val deg = params.f("shift", 90f)
                applyColorMatrix(src, hueRotationMatrix(deg).array)
            }
            "saturation_vibrance" -> {
                val sat = (1f + params.f("saturation", 0.3f) + params.f("vibrance", 0.3f) * 0.6f).coerceIn(0f, 3f)
                val cm = ColorMatrix().apply { setSaturation(sat) }
                applyColorMatrix(src, cm.array)
            }
            "invert" -> {
                val amt = params.f("amount", 1f).coerceIn(0f, 1f)
                val s = 1f - 2f * amt
                val o = 255f * amt
                applyColorMatrix(src, floatArrayOf(
                    s, 0f, 0f, 0f, o,
                    0f, s, 0f, 0f, o,
                    0f, 0f, s, 0f, o,
                    0f, 0f, 0f, 1f, 0f
                ))
            }
            "exposure_gamma" -> {
                val exp = 2f.pow(params.f("exposure", 0.4f))
                val gamma = params.f("gamma", 1f).coerceIn(0.2f, 3f)
                mapPixels(src) { r, g, b, a ->
                    val nr = (255f * ((r / 255f) * exp).coerceIn(0f, 1f).pow(1f / gamma)).toInt().coerceIn(0, 255)
                    val ng = (255f * ((g / 255f) * exp).coerceIn(0f, 1f).pow(1f / gamma)).toInt().coerceIn(0, 255)
                    val nb = (255f * ((b / 255f) * exp).coerceIn(0f, 1f).pow(1f / gamma)).toInt().coerceIn(0, 255)
                    Color.argb(a, nr, ng, nb)
                }
            }
            "colorize" -> {
                val col = params.c("color", 0xFFE9CC68)
                val amt = params.f("amount", 0.7f).coerceIn(0f, 1f)
                val tr = Color.red(col); val tg = Color.green(col); val tb = Color.blue(col)
                mapPixels(src) { r, g, b, a ->
                    val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    val cr = (tr * lum).toInt()
                    val cg = (tg * lum).toInt()
                    val cb = (tb * lum).toInt()
                    Color.argb(
                        a,
                        lerpInt(r, cr, amt),
                        lerpInt(g, cg, amt),
                        lerpInt(b, cb, amt)
                    )
                }
            }
            "solid_color" -> {
                val col = params.c("color", 0xFFE9CC68)
                val op = params.f("opacity", 0.8f).coerceIn(0f, 1f)
                val tr = Color.red(col); val tg = Color.green(col); val tb = Color.blue(col)
                mapPixels(src) { r, g, b, a ->
                    Color.argb(a, lerpInt(r, tr, op), lerpInt(g, tg, op), lerpInt(b, tb, op))
                }
            }
            "highlights_shadows" -> {
                val hi = params.f("highlights", -0.25f)
                val sh = params.f("shadows", 0.35f)
                mapPixels(src) { r, g, b, a ->
                    val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    val delta = (sh * (1f - lum) * 110f) + (hi * lum * 110f)
                    Color.argb(
                        a,
                        (r + delta).toInt().coerceIn(0, 255),
                        (g + delta).toInt().coerceIn(0, 255),
                        (b + delta).toInt().coerceIn(0, 255)
                    )
                }
            }
            "hot_color" -> {
                val amt = params.f("amount", 0.7f).coerceIn(0f, 1f)
                val col = params.c("color", 0xFFFF5722)
                val tr = Color.red(col); val tg = Color.green(col); val tb = Color.blue(col)
                mapPixels(src) { r, g, b, a ->
                    val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    val boost = (lum * lum * amt).coerceIn(0f, 1f)
                    Color.argb(
                        a,
                        lerpInt(r, min(255, tr + 40), boost),
                        lerpInt(g, tg, boost),
                        lerpInt(b, tb, boost)
                    )
                }
            }
            "posterize" -> {
                val levels = params.f("levels", 5f).coerceIn(2f, 24f)
                val step = 255f / (levels - 1f)
                mapPixels(src) { r, g, b, a ->
                    Color.argb(
                        a,
                        (floor(r / step + 0.5f) * step).toInt().coerceIn(0, 255),
                        (floor(g / step + 0.5f) * step).toInt().coerceIn(0, 255),
                        (floor(b / step + 0.5f) * step).toInt().coerceIn(0, 255)
                    )
                }
            }
            "threshold" -> {
                val thr = (params.f("threshold", 0.5f) * 255f).toInt()
                mapPixels(src) { r, g, b, a ->
                    val lum = (0.299f * r + 0.587f * g + 0.114f * b).toInt()
                    val v = if (lum >= thr) 255 else 0
                    Color.argb(a, v, v, v)
                }
            }
            "gradient_map" -> {
                val c0 = params.c("shadow", 0xFF1B1F3B)
                val c1 = params.c("highlight", 0xFFE9CC68)
                val amt = params.f("amount", 0.85f).coerceIn(0f, 1f)
                mapPixels(src) { r, g, b, a ->
                    val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    val mr = lerpInt(Color.red(c0), Color.red(c1), lum)
                    val mg = lerpInt(Color.green(c0), Color.green(c1), lum)
                    val mb = lerpInt(Color.blue(c0), Color.blue(c1), lum)
                    Color.argb(a, lerpInt(r, mr, amt), lerpInt(g, mg, amt), lerpInt(b, mb, amt))
                }
            }
            "spectral_map" -> {
                val amt = params.f("amount", 0.85f).coerceIn(0f, 1f)
                val hsv = FloatArray(3)
                mapPixels(src) { r, g, b, a ->
                    val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    hsv[0] = lum * 320f; hsv[1] = 0.9f; hsv[2] = max(0.35f, lum)
                    val spec = Color.HSVToColor(hsv)
                    Color.argb(a, lerpInt(r, Color.red(spec), amt), lerpInt(g, Color.green(spec), amt), lerpInt(b, Color.blue(spec), amt))
                }
            }
            "contour_gradient" -> {
                val c0 = params.c("color_low", 0xFF1A237E)
                val c1 = params.c("color_high", 0xFFE9CC68)
                val steps = params.f("steps", 6f).coerceIn(2f, 24f)
                mapPixels(src) { r, g, b, a ->
                    val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    val band = (floor(lum * steps) / steps).coerceIn(0f, 1f)
                    Color.argb(
                        a,
                        lerpInt(Color.red(c0), Color.red(c1), band),
                        lerpInt(Color.green(c0), Color.green(c1), band),
                        lerpInt(Color.blue(c0), Color.blue(c1), band)
                    )
                }
            }
            "contour_strips" -> {
                val c0 = params.c("color_a", 0xFF282D40)
                val c1 = params.c("color_b", 0xFFE9CC68)
                val steps = params.f("steps", 5f).coerceIn(2f, 20f)
                mapPixels(src) { r, g, b, a ->
                    val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    val idx = floor(lum * steps).toInt()
                    val col = if (idx % 2 == 0) c0 else c1
                    Color.argb(a, Color.red(col), Color.green(col), Color.blue(col))
                }
            }
            "contour_lines" -> {
                val lineCol = params.c("line_color", 0xFF45B0C0)
                val density = params.f("density", 10f).coerceIn(2f, 32f)
                mapPixels(src) { r, g, b, a ->
                    val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    val frac = (lum * density) % 1f
                    if (frac < 0.14f) Color.argb(a, Color.red(lineCol), Color.green(lineCol), Color.blue(lineCol))
                    else Color.argb(a, (r * 0.4f).toInt(), (g * 0.4f).toInt(), (b * 0.4f).toInt())
                }
            }
            "palette_map" -> {
                val palName = params.e("palette", "Cyberpunk")
                val amt = params.f("amount", 0.85f).coerceIn(0f, 1f)
                val palette = when (palName) {
                    "Sunset" -> intArrayOf(0xFF1A1423.toInt(), 0xFF6B2D5C.toInt(), 0xFFE25822.toInt(), 0xFFFFD166.toInt())
                    "Gameboy" -> intArrayOf(0xFF0F380F.toInt(), 0xFF306230.toInt(), 0xFF8BAC0F.toInt(), 0xFF9BBC0F.toInt())
                    "Gold Noir" -> intArrayOf(0xFF0B0D12.toInt(), 0xFF282D40.toInt(), 0xFF9E8438.toInt(), 0xFFE9CC68.toInt())
                    else -> intArrayOf(0xFF0D0221.toInt(), 0xFF541388.toInt(), 0xFFFF2E63.toInt(), 0xFF08D9D6.toInt())
                }
                mapPixels(src) { r, g, b, a ->
                    val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    val idx = (lum * (palette.size - 1)).roundToInt().coerceIn(0, palette.lastIndex)
                    val p = palette[idx]
                    Color.argb(a, lerpInt(r, Color.red(p), amt), lerpInt(g, Color.green(p), amt), lerpInt(b, Color.blue(p), amt))
                }
            }
            "replace_color" -> {
                val from = params.c("from_color", 0xFFC56F8D)
                val to = params.c("to_color", 0xFF45B0C0)
                val tol = params.f("tolerance", 0.35f) * 441f
                val fr = Color.red(from); val fg = Color.green(from); val fb = Color.blue(from)
                val tr = Color.red(to); val tg = Color.green(to); val tb = Color.blue(to)
                mapPixels(src) { r, g, b, a ->
                    val dist = sqrt(((r - fr) * (r - fr) + (g - fg) * (g - fg) + (b - fb) * (b - fb)).toFloat())
                    if (dist <= tol) {
                        val k = (1f - dist / tol).coerceIn(0f, 1f)
                        Color.argb(a, lerpInt(r, tr, k), lerpInt(g, tg, k), lerpInt(b, tb, k))
                    } else Color.argb(a, r, g, b)
                }
            }
            "spot_color" -> {
                val keep = params.c("color", 0xFFC56F8D)
                val tol = params.f("tolerance", 0.3f) * 441f
                val kr = Color.red(keep); val kg = Color.green(keep); val kb = Color.blue(keep)
                mapPixels(src) { r, g, b, a ->
                    val dist = sqrt(((r - kr) * (r - kr) + (g - kg) * (g - kg) + (b - kb) * (b - kb)).toFloat())
                    if (dist <= tol) Color.argb(a, r, g, b)
                    else {
                        val lum = (0.299f * r + 0.587f * g + 0.114f * b).toInt()
                        Color.argb(a, lum, lum, lum)
                    }
                }
            }
            "gradient_overlay" -> {
                val cA = params.c("color_a", 0xFFFF5E8E)
                val cB = params.c("color_b", 0xFF45B0C0)
                val angle = Math.toRadians(params.f("angle", 45f).toDouble())
                val op = params.f("opacity", 0.65f).coerceIn(0f, 1f)
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(out)
                val dx = (cos(angle) * w * 0.5f).toFloat()
                val dy = (sin(angle) * h * 0.5f).toFloat()
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(w * 0.5f - dx, h * 0.5f - dy, w * 0.5f + dx, h * 0.5f + dy, cA, cB, Shader.TileMode.CLAMP)
                    alpha = (op * 255).toInt()
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                out
            }
            "four_color_gradient" -> {
                val tl = params.c("tl", 0xFFFF5E8E); val tr = params.c("tr", 0xFF45B0C0)
                val bl = params.c("bl", 0xFFE9CC68); val br = params.c("br", 0xFF6B5BFF)
                val blend = params.f("blend", 0.75f).coerceIn(0f, 1f)
                val px = IntArray(w * h)
                src.getPixels(px, 0, w, 0, 0, w, h)
                for (y in 0 until h) {
                    val v = y.toFloat() / max(1, h - 1)
                    for (x in 0 until w) {
                        val u = x.toFloat() / max(1, w - 1)
                        val i = y * w + x
                        val a = Color.alpha(px[i])
                        if (a == 0) continue
                        val topR = lerpInt(Color.red(tl), Color.red(tr), u)
                        val topG = lerpInt(Color.green(tl), Color.green(tr), u)
                        val topB = lerpInt(Color.blue(tl), Color.blue(tr), u)
                        val botR = lerpInt(Color.red(bl), Color.red(br), u)
                        val botG = lerpInt(Color.green(bl), Color.green(br), u)
                        val botB = lerpInt(Color.blue(bl), Color.blue(br), u)
                        val gr = lerpInt(topR, botR, v)
                        val gg = lerpInt(topG, botG, v)
                        val gb = lerpInt(topB, botB, v)
                        px[i] = Color.argb(
                            a,
                            lerpInt(Color.red(px[i]), gr, blend),
                            lerpInt(Color.green(px[i]), gg, blend),
                            lerpInt(Color.blue(px[i]), gb, blend)
                        )
                    }
                }
                Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            }
            "channel_remap_hsv" -> {
                val dh = params.f("hue", 0.2f) * 360f
                val ds = params.f("saturation", 1.2f)
                val dv = params.f("value", 1.0f)
                val hsv = FloatArray(3)
                mapPixels(src) { r, g, b, a ->
                    Color.RGBToHSV(r, g, b, hsv)
                    hsv[0] = ((hsv[0] + dh) % 360f + 360f) % 360f
                    hsv[1] = (hsv[1] * ds).coerceIn(0f, 1f)
                    hsv[2] = (hsv[2] * dv).coerceIn(0f, 1f)
                    val c = Color.HSVToColor(a, hsv)
                    c
                }
            }
            "channel_remap_rgb" -> {
                val rMap = params.e("red", "B")
                val gMap = params.e("green", "G")
                val bMap = params.e("blue", "R")
                fun pick(ch: String, r: Int, g: Int, b: Int): Int = when (ch) {
                    "R" -> r; "G" -> g; "B" -> b; else -> 0
                }
                mapPixels(src) { r, g, b, a ->
                    Color.argb(a, pick(rMap, r, g, b), pick(gMap, r, g, b), pick(bMap, r, g, b))
                }
            }
            "rgb_split" -> {
                val amt = params.f("amount", 14f).coerceIn(0f, 80f)
                val dir = Math.toRadians(params.f("direction", 0f).toDouble())
                val dx = (cos(dir) * amt).toFloat()
                val dy = (sin(dir) * amt).toFloat()
                val px = IntArray(w * h)
                val out = IntArray(w * h)
                src.getPixels(px, 0, w, 0, 0, w, h)
                fun sampleChannel(fx: Float, fy: Float): IntArray {
                    val x0 = floor(fx).toInt()
                    val y0 = floor(fy).toInt()
                    val tx = fx - x0
                    val ty = fy - y0
                    fun get(ix: Int, iy: Int): Int = if (ix in 0 until w && iy in 0 until h) px[iy * w + ix] else 0
                    val c00 = get(x0, y0); val c10 = get(x0 + 1, y0)
                    val c01 = get(x0, y0 + 1); val c11 = get(x0 + 1, y0 + 1)
                    fun interp(shift: Int): Int {
                        val v00 = (c00 ushr shift) and 0xFF; val v10 = (c10 ushr shift) and 0xFF
                        val v01 = (c01 ushr shift) and 0xFF; val v11 = (c11 ushr shift) and 0xFF
                        val top = v00 + (v10 - v00) * tx
                        val bot = v01 + (v11 - v01) * tx
                        return (top + (bot - top) * ty).roundToInt().coerceIn(0, 255)
                    }
                    return intArrayOf(interp(24), interp(16), interp(8), interp(0))
                }
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val rSamp = sampleChannel(x + dx, y + dy)
                        val gSamp = px[y * w + x]
                        val bSamp = sampleChannel(x - dx, y - dy)
                        val a = max(rSamp[0], max((gSamp ushr 24) and 0xFF, bSamp[0]))
                        if (a > 0) {
                            out[y * w + x] = Color.argb(a, rSamp[1], (gSamp ushr 8) and 0xFF, bSamp[3])
                        }
                    }
                }
                Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
            }
            "iridescence" -> {
                val amt = params.f("amount", 0.7f).coerceIn(0f, 1f)
                val phase = (timeMs / 1000f) * params.f("speed", 1.2f) * 120f
                val hsv = FloatArray(3)
                val px = IntArray(w * h)
                src.getPixels(px, 0, w, 0, 0, w, h)
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val i = y * w + x
                        val a = Color.alpha(px[i])
                        if (a == 0) continue
                        val r = Color.red(px[i]); val g = Color.green(px[i]); val b = Color.blue(px[i])
                        hsv[0] = ((x + y) * 0.9f + phase) % 360f
                        hsv[1] = 0.85f; hsv[2] = 0.95f
                        val ir = Color.HSVToColor(hsv)
                        px[i] = Color.argb(a, lerpInt(r, Color.red(ir), amt * 0.65f), lerpInt(g, Color.green(ir), amt * 0.65f), lerpInt(b, Color.blue(ir), amt * 0.65f))
                    }
                }
                Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            }
            "chroma_key" -> {
                val key = params.c("key_color", 0xFF00C853)
                val tol = params.f("tolerance", 0.32f) * 441f
                val soft = (params.f("softness", 0.12f) * 441f).coerceAtLeast(1f)
                val kr = Color.red(key); val kg = Color.green(key); val kb = Color.blue(key)
                mapPixels(src) { r, g, b, a ->
                    val dist = sqrt(((r - kr) * (r - kr) + (g - kg) * (g - kg) + (b - kb) * (b - kb)).toFloat())
                    val factor = ((dist - tol) / soft).coerceIn(0f, 1f)
                    Color.argb((a * factor).toInt(), r, g, b)
                }
            }
            "luma_key" -> {
                val thr = params.f("threshold", 0.25f) * 255f
                val soft = (params.f("softness", 0.1f) * 255f).coerceAtLeast(1f)
                mapPixels(src) { r, g, b, a ->
                    val lum = 0.299f * r + 0.587f * g + 0.114f * b
                    val factor = ((lum - thr) / soft).coerceIn(0f, 1f)
                    Color.argb((a * factor).toInt(), r, g, b)
                }
            }
            "vignette" -> {
                val amt = params.f("amount", 0.65f).coerceIn(0f, 1f)
                val rad = params.f("radius", 0.75f).coerceIn(0.2f, 1.4f)
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(out)
                val r = max(w, h) * 0.5f * rad
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        w * 0.5f, h * 0.5f, r,
                        intArrayOf(Color.TRANSPARENT, Color.argb((amt * 230).toInt(), 0, 0, 0)),
                        floatArrayOf(0.45f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                out
            }
            "wipe" -> {
                val angle = Math.toRadians(params.f("angle", 0f).toDouble())
                val amt = params.f("amount", 0.25f).coerceIn(0f, 1f)
                val nx = cos(angle).toFloat(); val ny = sin(angle).toFloat()
                val px = IntArray(w * h)
                src.getPixels(px, 0, w, 0, 0, w, h)
                for (y in 0 until h) {
                    val v = (y.toFloat() / max(1, h - 1)) - 0.5f
                    for (x in 0 until w) {
                        val u = (x.toFloat() / max(1, w - 1)) - 0.5f
                        val proj = u * nx + v * ny + 0.5f
                        if (proj < amt) px[y * w + x] = Color.TRANSPARENT
                    }
                }
                Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            }
            "radial_wipe" -> {
                val (cx, cy) = params.pt("centre")
                val amt = params.f("amount", 0.25f).coerceIn(0f, 1f)
                val cutAngle = amt * 360f
                val ox = cx * w; val oy = cy * h
                val px = IntArray(w * h)
                src.getPixels(px, 0, w, 0, 0, w, h)
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val deg = ((Math.toDegrees(kotlin.math.atan2((y - oy).toDouble(), (x - ox).toDouble())) + 450.0) % 360.0).toFloat()
                        if (deg < cutAngle) px[y * w + x] = Color.TRANSPARENT
                    }
                }
                Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            }
            "dissolve" -> {
                val amt = params.f("amount", 0.35f).coerceIn(0f, 1f)
                val px = IntArray(w * h)
                src.getPixels(px, 0, w, 0, 0, w, h)
                for (i in px.indices) {
                    val hash = ((i * 2654435761L) and 0xFFFFL) / 65535f
                    if (hash < amt) px[i] = Color.TRANSPARENT
                }
                Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            }
            "fade_in_out" -> {
                val fi = params.f("fade_in", 500f).coerceAtLeast(1f)
                val fo = params.f("fade_out", 500f).coerceAtLeast(1f)
                val inAlpha = ((timeMs - layerStartMs).toFloat() / fi).coerceIn(0f, 1f)
                val outAlpha = ((layerEndMs - timeMs).toFloat() / fo).coerceIn(0f, 1f)
                val mul = min(inAlpha, outAlpha)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Canvas(out).drawBitmap(src, 0f, 0f, Paint().apply { alpha = (mul * 255).toInt() })
                out
            }
            "fill_behind", "solid_matte" -> {
                val col = params.c("color", 0xFF282D40)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                c.drawColor(col)
                c.drawBitmap(src, 0f, 0f, null)
                out
            }
            "copy_background" -> {
                if (backdrop == null) return src
                val amt = params.f("amount", 0.8f).coerceIn(0f, 1f)
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(out)
                c.drawBitmap(backdrop, 0f, 0f, Paint().apply { alpha = (amt * 180).toInt() })
                out
            }
            "matte_choker" -> {
                val amt = params.f("amount", 0.35f)
                val thr = if (amt >= 0f) (128 + amt * 110).toInt() else (128 + amt * 110).toInt()
                mapPixels(src) { r, g, b, a ->
                    val na = if (a > thr) 255 else if (a < thr - 32) 0 else a
                    Color.argb(na, r, g, b)
                }
            }
            else -> null
        }
    }

    internal inline fun mapPixels(
        src: Bitmap,
        crossinline fn: (r: Int, g: Int, b: Int, a: Int) -> Int
    ): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val p = px[i]
            val a = Color.alpha(p)
            if (a == 0) continue
            px[i] = fn(Color.red(p), Color.green(p), Color.blue(p), a)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyColorMatrix(src: Bitmap, matrix: FloatArray): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix(matrix))
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun hueRotationMatrix(degrees: Float): ColorMatrix {
        val rad = Math.toRadians(degrees.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val lumR = 0.213f; val lumG = 0.715f; val lumB = 0.072f
        return ColorMatrix(
            floatArrayOf(
                lumR + cosA * (1 - lumR) + sinA * (-lumR), lumG + cosA * (-lumG) + sinA * (-lumG), lumB + cosA * (-lumB) + sinA * (1 - lumB), 0f, 0f,
                lumR + cosA * (-lumR) + sinA * 0.143f, lumG + cosA * (1 - lumG) + sinA * 0.140f, lumB + cosA * (-lumB) + sinA * (-0.283f), 0f, 0f,
                lumR + cosA * (-lumR) + sinA * (-(1 - lumR)), lumG + cosA * (-lumG) + sinA * lumG, lumB + cosA * (1 - lumB) + sinA * lumB, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    internal fun lerpInt(a: Int, b: Int, t: Float): Int =
        (a + (b - a) * t).roundToInt().coerceIn(0, 255)
}
