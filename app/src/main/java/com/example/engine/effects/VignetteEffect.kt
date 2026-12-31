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
// AI MOTION PRO — EFFECT 10: Vignette
// ID: vignette | CATEGORY: MATTE_MASK_KEY | MIN SDK: 24
// DEPENDENCY: None (Pure Kotlin CPU, 4-Thread Band Engine)
//
// DESCRIPTION:
// Darkens or punches transparent feathering around the outer edges of an oval or circular vignette.
//
// PIPELINE:
// HARDWARE-safe ARGB -> 4-thread oval/circle smoothstep falloff -> darken or alpha punch -> Q12 opacity mix
// ============================================================

internal object VignetteEffect {

    private const val REFERENCE_EDGE = 1080f
    private const val POOL_SIZE = 4

    private val pool = Executors.newFixedThreadPool(
        min(POOL_SIZE, max(1, Runtime.getRuntime().availableProcessors()))
    ) { r ->
        Thread(r, "VignetteEffect-Worker").apply { isDaemon = true }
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
        val size = readParam(p, "size", 0.75f, 0.1f, 1.5f)
        val feather = readParam(p, "feather", 0.45f, 0.05f, 1f)
        val strength = readParam(p, "strength", 0.75f, 0f, 1f)
        val round = readParam(p, "roundness", 0f, 0f, 1f)
        val punch = readParam(p, "punch_alpha", 0f, 0f, 1f) >= 0.5f
        val tint = readColor(c, "color", 0xFF000000.toInt())
        val opQ12 = (readParam(p, "opacity", 1f, 0f, 1f) * 4096f + 0.5f).toInt().coerceIn(0, 4096)
        if (opQ12 == 0 || strength <= 0.001f) return src

        val workSrc = ensureReadable(src) ?: return src
        try {
            val w = workSrc.width; val h = workSrc.height; val total = w * h
            val cx = w * 0.5f; val cy = h * 0.5f
            val rx = w * 0.5f; val ry = h * 0.5f
            val rMin = min(rx, ry)
            val effRx = rx + (rMin - rx) * round; val effRy = ry + (rMin - ry) * round
            val invRx = 1f / effRx.coerceAtLeast(1f); val invRy = 1f / effRy.coerceAtLeast(1f)
            val tr = (tint ushr 16) and 255; val tg = (tint ushr 8) and 255; val tb = tint and 255
            val fs = checkNotNull(scratchLocal.get()); fs.ensure(total)
            workSrc.getPixels(fs.srcBuf, 0, w, 0, 0, w, h)

            runBands(h, w) { y0, y1 ->
                var y = y0
                while (y < y1) {
                    val row = y * w; val ny = (y - cy) * invRy; val ny2 = ny * ny
                    var x = 0
                    while (x < w) {
                        val sp = fs.srcBuf[row + x]; val a = sp ushr 24
                        if (a == 0) fs.outBuf[row + x] = 0
                        else {
                            val nx = (x - cx) * invRx
                            val d = sqrt(nx * nx + ny2)
                            val vig = smoothStep01((d - size) / feather) * strength
                            val dstPx = if (punch) {
                                val outA = (a * (1f - vig)).roundToInt().coerceIn(0, 255)
                                if (outA == 0) 0 else (outA shl 24) or (sp and 0x00FFFFFF)
                            } else {
                                val sr = (sp ushr 16) and 255; val sg = (sp ushr 8) and 255; val sb = sp and 255
                                val nr = (sr + (tr - sr) * vig).roundToInt().coerceIn(0, 255)
                                val ng = (sg + (tg - sg) * vig).roundToInt().coerceIn(0, 255)
                                val nb = (sb + (tb - sb) * vig).roundToInt().coerceIn(0, 255)
                                (a shl 24) or (nr shl 16) or (ng shl 8) or nb
                            }
                            fs.outBuf[row + x] = mixPixelQ12(sp, dstPx, opQ12)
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
