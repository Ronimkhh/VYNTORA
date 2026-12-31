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
// AI MOTION PRO — EFFECT 19: Mosaic
// ID: mosaic | CATEGORY: BLUR | MIN SDK: 24
// DEPENDENCY: None (Pure Kotlin CPU, Multithreaded Band Engine)
//
// DESCRIPTION:
// Divides the layer into square or rectangular tiles and fills each with its alpha-weighted average color.
//
// PIPELINE:
// HARDWARE-safe ARGB -> 4-thread block-aligned area summation -> Q12 opacity mix
// ============================================================

internal object MosaicEffect {

    private const val REFERENCE_EDGE = 1080f
    private const val POOL_SIZE = 4

    private val pool = Executors.newFixedThreadPool(
        min(POOL_SIZE, max(1, Runtime.getRuntime().availableProcessors()))
    ) { r ->
        Thread(r, "MosaicEffect-Worker").apply { isDaemon = true }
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
        val blockSize = readParam(p, "block_size", 16f, 1f, 200f)
        val aspect = readParam(p, "aspect", 1f, 0.25f, 4f)
        val opacity = readParam(p, "opacity", 1f, 0f, 1f)
        val opQ12 = (opacity * 4096f + 0.5f).toInt().coerceIn(0, 4096)
        val w = src.width; val h = src.height; val total = w * h
        val refScale = (max(w, h) / REFERENCE_EDGE).coerceAtLeast(0.25f)
        val bw = (blockSize * refScale * aspect).roundToInt().coerceIn(1, w)
        val bh = (blockSize * refScale).roundToInt().coerceIn(1, h)
        if (opQ12 == 0 || (bw <= 1 && bh <= 1)) return src

        val workSrc = ensureReadable(src) ?: return src
        try {
            val fs = checkNotNull(scratchLocal.get())
            fs.ensure(total, false)
            workSrc.getPixels(fs.srcBuf, 0, w, 0, 0, w, h)

            val blockRows = (h + bh - 1) / bh
            runBands(blockRows, w, 4) { brStart, brEnd ->
                var br = brStart
                while (br < brEnd) {
                    val by = br * bh
                    val yEnd = min(by + bh, h)
                    var bx = 0
                    while (bx < w) {
                        val xEnd = min(bx + bw, w)
                        var sa = 0L; var sr = 0L; var sg = 0L; var sb = 0L; var cnt = 0L
                        var y = by
                        while (y < yEnd) {
                            val row = y * w
                            var x = bx
                            while (x < xEnd) {
                                val px = fs.srcBuf[row + x]
                                val a = px ushr 24
                                sa += a
                                sr += ((px ushr 16) and 255) * a
                                sg += ((px ushr 8) and 255) * a
                                sb += (px and 255) * a
                                cnt++
                                x++
                            }
                            y++
                        }
                        val avgPx = if (sa == 0L) 0 else {
                            val oa = (sa / cnt).toInt().coerceIn(0, 255)
                            val or = (sr / sa).toInt().coerceIn(0, 255)
                            val og = (sg / sa).toInt().coerceIn(0, 255)
                            val ob = (sb / sa).toInt().coerceIn(0, 255)
                            (oa shl 24) or (or shl 16) or (og shl 8) or ob
                        }
                        var y2 = by
                        while (y2 < yEnd) {
                            val row = y2 * w
                            var x2 = bx
                            while (x2 < xEnd) {
                                fs.outBuf[row + x2] = mixPixelQ12(fs.srcBuf[row + x2], avgPx, opQ12)
                                x2++
                            }
                            y2++
                        }
                        bx += bw
                    }
                    br++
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
