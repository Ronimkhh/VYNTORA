package com.example.engine.effects

import android.graphics.Bitmap
import android.os.Build
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.abs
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
// AI MOTION PRO — EFFECT 22: Denoise
// ID: denoise | CATEGORY: BLUR | MIN SDK: 24
// DEPENDENCY: None (Pure Kotlin CPU, Multithreaded Band Engine)
//
// DESCRIPTION:
// Edge-preserving multithreaded separable bilateral filter using precomputed exponential LUTs.
//
// PIPELINE:
// HARDWARE-safe ARGB -> 4-thread horizontal bilateral (LUT) -> 4-thread vertical bilateral (LUT) -> Q12 opacity mix
// ============================================================

internal object DenoiseEffect {

    private const val REFERENCE_EDGE = 1080f
    private const val POOL_SIZE = 4

    private val pool = Executors.newFixedThreadPool(
        min(POOL_SIZE, max(1, Runtime.getRuntime().availableProcessors()))
    ) { r ->
        Thread(r, "DenoiseEffect-Worker").apply { isDaemon = true }
    }

    private fun readParam(
        p: Map<String, Float>,
        key: String,
        def: Float,
        minVal: Float,
        maxVal: Float
    ): Float {
        val v = p[key] ?: return def
        return if (v.isFinite()) v.coerceIn(minVal, maxVal) else def
    }

    private fun ensureReadable(src: Bitmap): Bitmap? {
        return if (Build.VERSION.SDK_INT >= 26 && src.config == Bitmap.Config.HARDWARE) {
            src.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            src
        }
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

    private fun runBands(h: Int, w: Int, tileRows: Int, task: (Int, Int) -> Unit) {
        val bands = if (h < 64 || w * h < 65536) 1 else min(POOL_SIZE, max(1, h / tileRows))
        if (bands <= 1) {
            task(0, h)
            return
        }
        val bandH = (h + bands - 1) / bands
        val calls = ArrayList<Callable<Unit>>(bands)
        var y0 = 0
        while (y0 < h) {
            val start = y0
            val end = min(h, start + bandH)
            calls.add(Callable { task(start, end) })
            y0 = end
        }
        val futures = pool.invokeAll(calls)
        for (f in futures) f.get()
    }


    private class FrameScratch {
        var srcBuf = IntArray(0)
        var premulBuf = IntArray(0)
        var outBuf = IntArray(0)

        fun ensure(total: Int, needPremul: Boolean) {
            if (srcBuf.size < total) {
                srcBuf = IntArray(total)
                outBuf = IntArray(total)
            }
            if (needPremul && premulBuf.size < total) {
                premulBuf = IntArray(total)
            }
        }

        fun release() {
            srcBuf = IntArray(0)
            premulBuf = IntArray(0)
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

    private fun premultiplyBand(src: IntArray, dst: IntArray, startIdx: Int, endIdx: Int) {
        var i = startIdx
        while (i < endIdx) {
            val px = src[i]
            val a = px ushr 24
            if (a == 0) {
                dst[i] = 0
            } else if (a == 255) {
                dst[i] = px
            } else {
                val r = (((px ushr 16) and 255) * a + 127) / 255
                val g = (((px ushr 8) and 255) * a + 127) / 255
                val b = ((px and 255) * a + 127) / 255
                dst[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            i++
        }
    }

    private fun unpremultiplyPixel(a: Int, pr: Int, pg: Int, pb: Int): Int {
        if (a <= 0) return 0
        if (a >= 255) return (255 shl 24) or (pr.coerceIn(0, 255) shl 16) or (pg.coerceIn(0, 255) shl 8) or pb.coerceIn(0, 255)
        val half = a ushr 1
        val r = ((pr * 255 + half) / a).coerceIn(0, 255)
        val g = ((pg * 255 + half) / a).coerceIn(0, 255)
        val b = ((pb * 255 + half) / a).coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun sampleBilinearQ8(buf: IntArray, w: Int, h: Int, fx: Float, fy: Float): Int {
        val cx = fx.coerceIn(0f, (w - 1).toFloat())
        val cy = fy.coerceIn(0f, (h - 1).toFloat())
        val x0 = cx.toInt()
        val y0 = cy.toInt()
        val x1 = if (x0 + 1 < w) x0 + 1 else x0
        val y1 = if (y0 + 1 < h) y0 + 1 else y0
        val dx = ((cx - x0) * 256f).toInt()
        val dy = ((cy - y0) * 256f).toInt()
        val ix = 256 - dx
        val iy = 256 - dy
        val w00 = (ix * iy) ushr 8
        val w10 = (dx * iy) ushr 8
        val w01 = (ix * dy) ushr 8
        val w11 = 256 - w00 - w10 - w01

        val p00 = buf[y0 * w + x0]
        val p10 = buf[y0 * w + x1]
        val p01 = buf[y1 * w + x0]
        val p11 = buf[y1 * w + x1]

        val a = ((p00 ushr 24) * w00 + (p10 ushr 24) * w10 + (p01 ushr 24) * w01 + (p11 ushr 24) * w11 + 128) ushr 8
        val r = (((p00 ushr 16) and 255) * w00 + ((p10 ushr 16) and 255) * w10 + ((p01 ushr 16) and 255) * w01 + ((p11 ushr 16) and 255) * w11 + 128) ushr 8
        val g = (((p00 ushr 8) and 255) * w00 + ((p10 ushr 8) and 255) * w10 + ((p01 ushr 8) and 255) * w01 + ((p11 ushr 8) and 255) * w11 + 128) ushr 8
        val b = ((p00 and 255) * w00 + (p10 and 255) * w10 + (p01 and 255) * w01 + (p11 and 255) * w11 + 128) ushr 8
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun apply(src: Bitmap, p: Map<String, Float>, c: Map<String, Int>): Bitmap {
        if (src.isRecycled || src.width <= 0 || src.height <= 0) return src
        val radius = readParam(p, "radius", 3f, 1f, 8f).roundToInt()
        val sigmaColor = readParam(p, "sigma_color", 28f, 5f, 100f)
        val strength = readParam(p, "strength", 1f, 0f, 1f)
        val opacity = readParam(p, "opacity", 1f, 0f, 1f)
        val opQ12 = (strength * opacity * 4096f + 0.5f).toInt().coerceIn(0, 4096)
        if (opQ12 == 0) return src

        val workSrc = ensureReadable(src) ?: return src
        try {
            val w = workSrc.width; val h = workSrc.height; val total = w * h
            val fs = checkNotNull(scratchLocal.get())
            fs.ensure(total, true)
            workSrc.getPixels(fs.srcBuf, 0, w, 0, 0, w, h)

            // Precompute spatial & color-distance LUTs (zero exp() inside pixel loops!)
            val spatialLut = IntArray(radius + 1)
            val inv2SigS = 1f / (2f * radius * radius).coerceAtLeast(1f)
            for (k in 0..radius) spatialLut[k] = (exp(-(k * k) * inv2SigS) * 256f + 0.5f).toInt().coerceAtLeast(1)

            // Max Manhattan RGB diff = 765; LUT indexed by (|dr| + |dg| + |db|)
            val colorLut = IntArray(766)
            val inv2SigC = 1f / (2f * sigmaColor * sigmaColor * 3f)
            for (d in 0..765) colorLut[d] = (exp(-(d * d) * inv2SigC * 0.333333f) * 256f + 0.5f).toInt()

            val wMax = w - 1; val hMax = h - 1
            // Horizontal pass into premulBuf (reused as temp)
            runBands(h, w, 64) { y0, y1 ->
                var y = y0
                while (y < y1) {
                    val row = y * w
                    var x = 0
                    while (x < w) {
                        val cPx = fs.srcBuf[row + x]; val ca = cPx ushr 24
                        if (ca == 0) fs.premulBuf[row + x] = 0
                        else {
                            val cr = (cPx ushr 16) and 255; val cg = (cPx ushr 8) and 255; val cb = cPx and 255
                            var wSum = 65536; var sr = cr shl 16; var sg = cg shl 16; var sb = cb shl 16
                            var k = -radius
                            while (k <= radius) {
                                if (k != 0) {
                                    val nPx = fs.srcBuf[row + (x + k).coerceIn(0, wMax)]
                                    if ((nPx ushr 24) > 0) {
                                        val nr = (nPx ushr 16) and 255; val ng = (nPx ushr 8) and 255; val nb = nPx and 255
                                        val dist = abs(nr - cr) + abs(ng - cg) + abs(nb - cb)
                                        val wt = spatialLut[abs(k)] * colorLut[dist]
                                        sr += nr * wt; sg += ng * wt; sb += nb * wt; wSum += wt
                                    }
                                }
                                k++
                            }
                            val half = wSum ushr 1
                            fs.premulBuf[row + x] = (ca shl 24) or (((sr + half) / wSum) shl 16) or (((sg + half) / wSum) shl 8) or ((sb + half) / wSum)
                        }
                        x++
                    }
                    y++
                }
            }
            // Vertical pass into outBuf
            runBands(h, w, 64) { y0, y1 ->
                var y = y0
                while (y < y1) {
                    val row = y * w
                    var x = 0
                    while (x < w) {
                        val cPx = fs.premulBuf[row + x]; val ca = cPx ushr 24
                        if (ca == 0) fs.outBuf[row + x] = 0
                        else {
                            val cr = (cPx ushr 16) and 255; val cg = (cPx ushr 8) and 255; val cb = cPx and 255
                            var wSum = 65536; var sr = cr shl 16; var sg = cg shl 16; var sb = cb shl 16
                            var k = -radius
                            while (k <= radius) {
                                if (k != 0) {
                                    val nPx = fs.premulBuf[(y + k).coerceIn(0, hMax) * w + x]
                                    if ((nPx ushr 24) > 0) {
                                        val nr = (nPx ushr 16) and 255; val ng = (nPx ushr 8) and 255; val nb = nPx and 255
                                        val dist = abs(nr - cr) + abs(ng - cg) + abs(nb - cb)
                                        val wt = spatialLut[abs(k)] * colorLut[dist]
                                        sr += nr * wt; sg += ng * wt; sb += nb * wt; wSum += wt
                                    }
                                }
                                k++
                            }
                            val half = wSum ushr 1
                            val dstPx = (ca shl 24) or (((sr + half) / wSum) shl 16) or (((sg + half) / wSum) shl 8) or ((sb + half) / wSum)
                            fs.outBuf[row + x] = mixPixelQ12(fs.srcBuf[row + x], dstPx, opQ12)
                        }
                        x++
                    }
                    y++
                }
            }
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.density = src.density
            out.setPixels(fs.outBuf, 0, w, 0, 0, w, h)
            return out
        } finally {
            if (workSrc !== src) workSrc.recycle()
        }
    }
}
