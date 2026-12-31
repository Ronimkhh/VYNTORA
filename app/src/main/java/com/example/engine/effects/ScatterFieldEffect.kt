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
// AI MOTION PRO — EFFECT 09: Scatter Field
// ID: scatter_field | CATEGORY: REPEAT | MIN SDK: 24
// DEPENDENCY: None (Pure Kotlin CPU, 4-Thread Band Engine)
//
// DESCRIPTION:
// Scatters copies of the layer across an infinite 3D perspective field with keyframeable X/Y/Z camera travel.
//
// PIPELINE:
// HARDWARE-safe ARGB -> 3D perspective depth-sorted field -> 4-thread Q8 bilinear compositor -> Q12 opacity mix
// ============================================================

internal object ScatterFieldEffect {

    private const val REFERENCE_EDGE = 1080f
    private const val POOL_SIZE = 4

    private val pool = Executors.newFixedThreadPool(
        min(POOL_SIZE, max(1, Runtime.getRuntime().availableProcessors()))
    ) { r ->
        Thread(r, "ScatterFieldEffect-Worker").apply { isDaemon = true }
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

    private fun blendOver(dstPx: Int, srcPx: Int, srcAlphaScale: Float = 1f): Int {
        val sa = (((srcPx ushr 24) * srcAlphaScale).roundToInt()).coerceIn(0, 255)
        if (sa == 0) return dstPx
        if (sa == 255) return (255 shl 24) or (srcPx and 0x00FFFFFF)
        val da = dstPx ushr 24
        val invSa = 255 - sa
        val outA = sa + (da * invSa + 127) / 255
        if (outA == 0) return 0
        val sr = (srcPx ushr 16) and 255; val sg = (srcPx ushr 8) and 255; val sb = srcPx and 255
        val dr = (dstPx ushr 16) and 255; val dg = (dstPx ushr 8) and 255; val db = dstPx and 255
        val outR = ((sr * sa + dr * da * invSa / 255) / outA).coerceIn(0, 255)
        val outG = ((sg * sa + dg * da * invSa / 255) / outA).coerceIn(0, 255)
        val outB = ((sb * sa + db * da * invSa / 255) / outA).coerceIn(0, 255)
        return (outA shl 24) or (outR shl 16) or (outG shl 8) or outB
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

    private fun sampleBilinearQ8(buf: IntArray, w: Int, h: Int, fx: Float, fy: Float, transparentOutside: Boolean = true): Int {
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

    private fun smoothStep01(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }


    fun apply(src: Bitmap, p: Map<String, Float>, c: Map<String, Int>): Bitmap {
        if (src.isRecycled || src.width <= 0 || src.height <= 0) return src
        val count = readParam(p, "count", 18f, 4f, 36f).roundToInt()
        val camX = readParam(p, "cam_x", 0f, -2000f, 2000f)
        val camY = readParam(p, "cam_y", 0f, -2000f, 2000f)
        val camZ = readParam(p, "cam_z", 0f, -100f, 100f)
        val sc = readParam(p, "scale", 0.32f, 0.1f, 1f)
        val seed = readParam(p, "seed", 1f, 0f, 100f).toInt()
        val opQ12 = (readParam(p, "opacity", 1f, 0f, 1f) * 4096f + 0.5f).toInt().coerceIn(0, 4096)
        if (opQ12 == 0) return src

        val workSrc = ensureReadable(src) ?: return src
        try {
            val w = workSrc.width; val h = workSrc.height; val total = w * h
            val cx = w * 0.5f; val cy = h * 0.5f
            val order = Array(count) { it }
            val zArr = FloatArray(count); val sxA = FloatArray(count); val syA = FloatArray(count)
            val invScA = FloatArray(count); val fadeA = FloatArray(count)
            for (i in 0 until count) {
                var z = (hash2(i, seed, 13) - camZ * 0.2f) % 1f
                if (z < 0f) z += 1f
                zArr[i] = 0.25f + z * 2.2f
            }
            order.sortByDescending { zArr[it] }
            for (k in 0 until count) {
                val i = order[k]; val z = zArr[i]; val persp = 1f / z
                val wx = (hash2(i, seed, 37) - 0.5f) * w * 1.8f - camX * 0.5f
                val wy = (hash2(i, seed, 73) - 0.5f) * h * 1.8f - camY * 0.5f
                sxA[k] = wx * persp; syA[k] = wy * persp
                invScA[k] = 1f / (sc * persp).coerceAtLeast(0.05f)
                fadeA[k] = (1f - ((z - 0.25f) / 2.2f)).coerceIn(0.15f, 1f)
            }
            val fs = checkNotNull(scratchLocal.get()); fs.ensure(total)
            workSrc.getPixels(fs.srcBuf, 0, w, 0, 0, w, h)
            runBands(h, w) { y0, y1 ->
                var y = y0
                while (y < y1) {
                    val row = y * w
                    var x = 0
                    while (x < w) {
                        var acc = 0
                        var k = 0
                        while (k < count) {
                            val px = sampleBilinearQ8(fs.srcBuf, w, h, (x - cx - sxA[k]) * invScA[k] + cx, (y - cy - syA[k]) * invScA[k] + cy, true)
                            if ((px ushr 24) > 0) acc = blendOver(acc, px, fadeA[k])
                            k++
                        }
                        fs.outBuf[row + x] = mixPixelQ12(fs.srcBuf[row + x], acc, opQ12)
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
