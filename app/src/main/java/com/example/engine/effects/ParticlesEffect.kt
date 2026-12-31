package com.example.engine.effects

import android.graphics.Bitmap
import android.os.Build
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ============================================================
// AI MOTION PRO — EFFECT 19: Particles
// ID: particles | CATEGORY: PROCEDURAL | MIN SDK: 24
// DEPENDENCY: None (Pure Kotlin CPU, 4-Thread Band Engine)
//
// DESCRIPTION:
// Emits snow, sparks, confetti, bubbles, dust, hearts, stars, or petals with gravity, wind, swirl, and beat reactivity.
//
// PIPELINE:
// HARDWARE-safe ARGB -> deterministic particle physics -> bounding-box rasterizer (shapes + glow) -> Q12 opacity mix
// ============================================================

internal object ParticlesEffect {

    private const val REFERENCE_EDGE = 1080f
    private const val POOL_SIZE = 4

    private val pool = Executors.newFixedThreadPool(
        min(POOL_SIZE, max(1, Runtime.getRuntime().availableProcessors()))
    ) { r ->
        Thread(r, "ParticlesEffect-Worker").apply { isDaemon = true }
    }

    private class FrameScratch {
        var srcBuf = IntArray(0)
        var outBuf = IntArray(0)

        fun ensure(total: Int) {
            if (srcBuf.size < total) {
                srcBuf = IntArray(total)
                outBuf = IntArray(total)
            }
        }

        fun release() {
            srcBuf = IntArray(0)
            outBuf = IntArray(0)
        }
    }

    private val scratchLocal = object : ThreadLocal<FrameScratch>() {
        override fun initialValue(): FrameScratch = FrameScratch()
    }

    fun releaseCurrentThread() {
        scratchLocal.get()?.release()
        scratchLocal.remove()
    }

    private fun readParam(p: Map<String, Float>, key: String, def: Float, minVal: Float, maxVal: Float): Float {
        val v = p[key] ?: return def
        return if (v.isFinite()) v.coerceIn(minVal, maxVal) else def
    }

    private fun readColor(c: Map<String, Int>, key: String, def: Int): Int = c[key] ?: def

    private fun ensureReadable(src: Bitmap): Bitmap? {
        return if (Build.VERSION.SDK_INT >= 26 && src.config == Bitmap.Config.HARDWARE) {
            src.copy(Bitmap.Config.ARGB_8888, false)
        } else src
    }

    private fun mixPixelQ12(srcPx: Int, dstPx: Int, opQ12: Int): Int {
        if (opQ12 >= 4096) return dstPx
        val inv = 4096 - opQ12
        val oa = ((srcPx ushr 24) * inv + (dstPx ushr 24) * opQ12 + 2048) ushr 12
        if (oa == 0) return 0
        val or = (((srcPx ushr 16) and 255) * inv + ((dstPx ushr 16) and 255) * opQ12 + 2048) ushr 12
        val og = (((srcPx ushr 8) and 255) * inv + ((dstPx ushr 8) and 255) * opQ12 + 2048) ushr 12
        val ob = ((srcPx and 255) * inv + (dstPx and 255) * opQ12 + 2048) ushr 12
        return (oa shl 24) or (or shl 16) or (og shl 8) or ob
    }

    private fun addColor(srcPx: Int, ar: Int, ag: Int, ab: Int): Int {
        val a = srcPx ushr 24
        val r = (((srcPx ushr 16) and 255) + ar).coerceIn(0, 255)
        val g = (((srcPx ushr 8) and 255) + ag).coerceIn(0, 255)
        val b = ((srcPx and 255) + ab).coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun runBands(h: Int, w: Int, task: (Int, Int) -> Unit) {
        val bands = if (h < 64 || w * h < 65536) 1 else min(POOL_SIZE, max(1, h / 64))
        if (bands <= 1) { task(0, h); return }
        val bandH = (h + bands - 1) / bands
        val calls = ArrayList<Callable<Unit>>(bands)
        var y0 = 0
        while (y0 < h) {
            val start = y0; val end = min(h, start + bandH)
            calls.add(Callable { task(start, end) })
            y0 = end
        }
        val futures = pool.invokeAll(calls)
        for (f in futures) f.get()
    }

    private fun hash2(ix: Int, iy: Int, seed: Int): Float {
        var n = ix * 374761393 + iy * 668265263 + seed * 1442695041
        n = (n xor (n ushr 13)) * 1274126177
        return ((n xor (n ushr 16)) and 0x7FFFFFFF) * 4.6566129E-10f
    }

    private fun valueNoise(x: Float, y: Float, seed: Int): Float {
        val ix = floor(x).toInt(); val iy = floor(y).toInt()
        val fx = x - ix; val fy = y - iy
        val ux = fx * fx * (3f - 2f * fx); val uy = fy * fy * (3f - 2f * fy)
        val a = hash2(ix, iy, seed); val b = hash2(ix + 1, iy, seed)
        val c = hash2(ix, iy + 1, seed); val d = hash2(ix + 1, iy + 1, seed)
        return (a + (b - a) * ux) + ((c + (d - c) * ux) - (a + (b - a) * ux)) * uy
    }

    private fun fbm(x: Float, y: Float, octaves: Int, seed: Int): Float {
        var sum = 0f; var amp = 0.5f; var freq = 1f; var norm = 0f
        var o = 0
        while (o < octaves) {
            sum += valueNoise(x * freq, y * freq, seed + o * 31) * amp
            norm += amp; amp *= 0.5f; freq *= 2f; o++
        }
        return sum / norm
    }

    private fun smoothStep01(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }


    fun apply(src: Bitmap, p: Map<String, Float>, c: Map<String, Int>): Bitmap {
        if (src.isRecycled || src.width <= 0 || src.height <= 0) return src
        val type = readParam(p, "type", 0f, 0f, 7f).roundToInt()
        val count = readParam(p, "count", 80f, 10f, 250f).roundToInt()
        val size = readParam(p, "size", 10f, 2f, 40f)
        val time = readParam(p, "time", 2.5f, 0f, 1000f)
        val gravity = readParam(p, "gravity", 0.5f, -2f, 2f)
        val wind = readParam(p, "wind", 0.2f, -2f, 2f)
        val swirl = readParam(p, "swirl", 0.4f, 0f, 2f)
        val beat = readParam(p, "beat", 0f, 0f, 1f)
        val baseCol = readColor(c, "color", 0xFFFFFFFF.toInt())
        val opQ12 = (readParam(p, "opacity", 1f, 0f, 1f) * 4096f + 0.5f).toInt().coerceIn(0, 4096)
        if (opQ12 == 0) return src

        val workSrc = ensureReadable(src) ?: return src
        try {
            val w = workSrc.width; val h = workSrc.height; val total = w * h
            val refScale = (max(w, h) / REFERENCE_EDGE).coerceAtLeast(0.25f)
            val baseR = size * refScale * (1f + beat * 0.45f)
            val br = (baseCol ushr 16) and 255; val bg = (baseCol ushr 8) and 255; val bb = baseCol and 255

            val fs = checkNotNull(scratchLocal.get()); fs.ensure(total)
            workSrc.getPixels(fs.srcBuf, 0, w, 0, 0, w, h)
            System.arraycopy(fs.srcBuf, 0, fs.outBuf, 0, total)

            val confettiCols = intArrayOf(0xFFF43F5E.toInt(), 0xFF38BDF8.toInt(), 0xFFFACC15.toInt(), 0xFF4ADE80.toInt(), 0xFFC084FC.toInt())

            var i = 0
            while (i < count) {
                val r1 = hash2(i, 1, 13); val r2 = hash2(i, 2, 29); val r3 = hash2(i, 3, 47); val r4 = hash2(i, 4, 71)
                val speed = 0.4f + r3 * 1.1f
                var px = r1 * w + (wind * 180f * time * speed + sin(time * 2.2f + r4 * 6.28f) * 45f * swirl) * refScale
                var py = r2 * h + (gravity * 220f * time * speed + cos(time * 1.8f + r3 * 6.28f) * 35f * swirl) * refScale
                px = ((px % w) + w) % w
                py = ((py % h) + h) % h
                val pr = (baseR * (0.45f + r4 * 0.85f)).coerceAtLeast(1.5f)
                val radInt = (pr + 2f).toInt()
                val x0 = max(0, px.toInt() - radInt); val x1 = min(w - 1, px.toInt() + radInt)
                val y0 = max(0, py.toInt() - radInt); val y1 = min(h - 1, py.toInt() + radInt)
                val pCol = if (type == 2) confettiCols[i % confettiCols.size] else baseCol
                val prC = (pCol ushr 16) and 255; val pgC = (pCol ushr 8) and 255; val pbC = pCol and 255
                val rot = time * 2f * (r3 - 0.5f) + r4 * 6.28f
                val ca = cos(rot); val sa = sin(rot)

                var y = y0
                while (y <= y1) {
                    val row = y * w; val dy = (y - py) / pr
                    var x = x0
                    while (x <= x1) {
                        val dx = (x - px) / pr
                        val rx = dx * ca - dy * sa; val ry = dx * sa + dy * ca
                        val d = sqrt(dx * dx + dy * dy)
                        val alpha = when (type) {
                            0 -> smoothStep01(1f - d) // Snow
                            1 -> exp(-d * d * 3.5f) // Sparks
                            2 -> if (abs(rx) < 0.85f && abs(ry) < 0.45f) 1f else 0f // Confetti
                            3 -> if (d < 1f) (smoothStep01((d - 0.65f) / 0.25f) * 0.85f + 0.12f) else 0f // Bubbles
                            4 -> smoothStep01(1f - d) * 0.45f // Dust
                            5 -> { // Heart
                                val hx = abs(rx); val hy = -ry - 0.15f
                                val hEq = (hx * hx + hy * hy - 0.45f)
                                if (hEq * hEq * hEq - hx * hx * hy * hy * hy < 0f) 1f else 0f
                            }
                            6 -> { // Star
                                val ang = atan2(ry, rx)
                                val starR = 0.55f + 0.45f * cos(ang * 5f)
                                smoothStep01((starR - d) * 4f)
                            }
                            else -> if (abs(rx) < 0.45f && abs(ry) < 0.9f && d < 0.95f) 0.9f else 0f // Petals
                        }
                        if (alpha > 0.01f) {
                            val sp = fs.outBuf[row + x]
                            val dstPx = if (type == 1) addColor(sp, (prC * alpha).roundToInt(), (pgC * alpha).roundToInt(), (pbC * alpha).roundToInt())
                            else mixPixelQ12(sp, (255 shl 24) or (prC shl 16) or (pgC shl 8) or pbC, (alpha * opQ12).roundToInt())
                            fs.outBuf[row + x] = dstPx
                        }
                        x++
                    }
                    y++
                }
                i++
            }
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.density = src.density; out.setPixels(fs.outBuf, 0, w, 0, 0, w, h)
            return out
        } finally { if (workSrc !== src) workSrc.recycle() }
    }
}
