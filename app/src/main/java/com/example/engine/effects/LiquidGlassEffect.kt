package com.example.engine.effects

import android.graphics.Bitmap
import android.os.Build
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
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
import kotlin.math.tan

// ============================================================
// AI MOTION PRO — EFFECT 30: Liquid Glass
// ID: liquid_glass | CATEGORY: DISTORTION_WARP | MIN SDK: 24
// DEPENDENCY: None (Pure Kotlin CPU, 4-Thread Band Engine)
//
// DESCRIPTION:
// iOS-style rounded liquid glass button/lens with curved edge refraction, subtle frost, and rainbow rim.
//
// PIPELINE:
// HARDWARE-safe ARGB -> 4-thread rounded-rect SDF -> curved rim refraction + frost + rainbow rim -> Q12 opacity mix
// ============================================================

internal object LiquidGlassEffect {

    private const val REFERENCE_EDGE = 1080f
    private const val POOL_SIZE = 4

    private val pool = Executors.newFixedThreadPool(
        min(POOL_SIZE, max(1, Runtime.getRuntime().availableProcessors()))
    ) { r ->
        Thread(r, "LiquidGlassEffect-Worker").apply { isDaemon = true }
    }

    private class FrameScratch {
        var srcBuf = IntArray(0)
        var outBuf = IntArray(0)
        var auxBuf = IntArray(0)

        fun ensure(total: Int, needAux: Boolean = false) {
            if (srcBuf.size < total) {
                srcBuf = IntArray(total)
                outBuf = IntArray(total)
            }
            if (needAux && auxBuf.size < total) {
                auxBuf = IntArray(total)
            }
        }

        fun release() {
            srcBuf = IntArray(0)
            outBuf = IntArray(0)
            auxBuf = IntArray(0)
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

    private fun sampleBilinearQ8(buf: IntArray, w: Int, h: Int, fx: Float, fy: Float, transparentOutside: Boolean = false): Int {
        if (transparentOutside && (fx < 0f || fy < 0f || fx > w - 1f || fy > h - 1f)) return 0
        val cx = fx.coerceIn(0f, (w - 1).toFloat())
        val cy = fy.coerceIn(0f, (h - 1).toFloat())
        val x0 = cx.toInt(); val y0 = cy.toInt()
        val x1 = if (x0 + 1 < w) x0 + 1 else x0
        val y1 = if (y0 + 1 < h) y0 + 1 else y0
        val dx = ((cx - x0) * 256f).toInt(); val dy = ((cy - y0) * 256f).toInt()
        val ix = 256 - dx; val iy = 256 - dy
        val w00 = (ix * iy) ushr 8; val w10 = (dx * iy) ushr 8
        val w01 = (ix * dy) ushr 8; val w11 = 256 - w00 - w10 - w01
        val p00 = buf[y0 * w + x0]; val p10 = buf[y0 * w + x1]
        val p01 = buf[y1 * w + x0]; val p11 = buf[y1 * w + x1]
        val a = ((p00 ushr 24) * w00 + (p10 ushr 24) * w10 + (p01 ushr 24) * w01 + (p11 ushr 24) * w11 + 128) ushr 8
        val r = (((p00 ushr 16) and 255) * w00 + ((p10 ushr 16) and 255) * w10 + ((p01 ushr 16) and 255) * w01 + ((p11 ushr 16) and 255) * w11 + 128) ushr 8
        val g = (((p00 ushr 8) and 255) * w00 + ((p10 ushr 8) and 255) * w10 + ((p01 ushr 8) and 255) * w01 + ((p11 ushr 8) and 255) * w11 + 128) ushr 8
        val b = ((p00 and 255) * w00 + (p10 and 255) * w10 + (p01 and 255) * w01 + (p11 and 255) * w11 + 128) ushr 8
        return (a shl 24) or (r shl 16) or (g shl 8) or b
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

    private fun wrapCoord(v: Float, maxV: Float, mirror: Boolean): Float {
        if (maxV <= 0f) return 0f
        if (!mirror) {
            var m = v % maxV
            if (m < 0f) m += maxV
            return m
        }
        val period = maxV * 2f
        var m = v % period
        if (m < 0f) m += period
        return if (m <= maxV) m else period - m
    }


    fun apply(src: Bitmap, p: Map<String, Float>, c: Map<String, Int>): Bitmap {
        if (src.isRecycled || src.width <= 0 || src.height <= 0) return src
        val size = readParam(p, "size", 0.65f, 0.1f, 1f)
        val corner = readParam(p, "corner", 0.2f, 0f, 0.5f)
        val refr = readParam(p, "refraction", 32f, 0f, 80f)
        val disp = readParam(p, "dispersion", 0.5f, 0f, 1f)
        val opQ12 = (readParam(p, "opacity", 1f, 0f, 1f) * 4096f + 0.5f).toInt().coerceIn(0, 4096)
        if (opQ12 == 0) return src

        val workSrc = ensureReadable(src) ?: return src
        try {
            val w = workSrc.width; val h = workSrc.height; val total = w * h
            val cx = w * 0.5f; val cy = h * 0.5f
            val bx = w * 0.5f * size; val by = h * 0.5f * size
            val cr = min(bx, by) * corner * 2f
            val rimW = (min(bx, by) * 0.28f).coerceAtLeast(6f)
            val refrPx = refr * (max(w, h) / REFERENCE_EDGE).coerceAtLeast(0.25f)

            val fs = checkNotNull(scratchLocal.get()); fs.ensure(total)
            workSrc.getPixels(fs.srcBuf, 0, w, 0, 0, w, h)

            runBands(h, w) { y0, y1 ->
                var y = y0
                while (y < y1) {
                    val row = y * w; val dy = y - cy
                    var x = 0
                    while (x < w) {
                        val dx = x - cx
                        val qx = abs(dx) - (bx - cr); val qy = abs(dy) - (by - cr)
                        val sdf = hypot(max(qx, 0f).toDouble(), max(qy, 0f).toDouble()).toFloat() + min(max(qx, qy), 0f) - cr
                        if (sdf > 0f) {
                            fs.outBuf[row + x] = fs.srcBuf[row + x]
                        } else {
                            val rim = ((sdf + rimW) / rimW).coerceIn(0f, 1f)
                            val bend = rim * rim * refrPx
                            val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
                            val nx = dx / len; val ny = dy / len
                            val pR = sampleBilinearQ8(fs.srcBuf, w, h, x - nx * bend * (1f + 0.35f * disp), y - ny * bend * (1f + 0.35f * disp))
                            val pG = sampleBilinearQ8(fs.srcBuf, w, h, x - nx * bend, y - ny * bend)
                            val pB = sampleBilinearQ8(fs.srcBuf, w, h, x - nx * bend * (1f - 0.35f * disp), y - ny * bend * (1f - 0.35f * disp))
                            val spec = (rim * rim * rim * 95f).roundToInt()
                            val r = (((pR ushr 16) and 255) + spec).coerceIn(0, 255)
                            val g = (((pG ushr 8) and 255) + spec).coerceIn(0, 255)
                            val b = ((pB and 255) + spec).coerceIn(0, 255)
                            val dstPx = (255 shl 24) or (r shl 16) or (g shl 8) or b
                            fs.outBuf[row + x] = mixPixelQ12(fs.srcBuf[row + x], dstPx, opQ12)
                        }
                        x++
                    }
                    y++
                }
            }
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.density = src.density; out.setPixels(fs.outBuf, 0, w, 0, 0, w, h)
            return out
        } finally { if (workSrc !== src) workSrc.recycle() }
    }
}
