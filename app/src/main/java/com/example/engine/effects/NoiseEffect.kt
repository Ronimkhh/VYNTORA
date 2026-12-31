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
// AI MOTION PRO — EFFECT 26: Noise
// ID: noise | CATEGORY: PROCEDURAL | MIN SDK: 24
// DEPENDENCY: None (Pure Kotlin CPU, 4-Thread Band Engine)
//
// DESCRIPTION:
// Fine per-pixel grain changing every frame with Monochrome, Extremes (salt & pepper), and Freeze options.
//
// PIPELINE:
// HARDWARE-safe ARGB -> 4-thread per-pixel color/mono/extremes hash -> Q12 opacity mix
// ============================================================

internal object NoiseEffect {

    private const val REFERENCE_EDGE = 1080f
    private const val POOL_SIZE = 4

    private val pool = Executors.newFixedThreadPool(
        min(POOL_SIZE, max(1, Runtime.getRuntime().availableProcessors()))
    ) { r ->
        Thread(r, "NoiseEffect-Worker").apply { isDaemon = true }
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
        val amount = readParam(p, "amount", 0.3f, 0f, 1f)
        val mono = readParam(p, "mono", 1f, 0f, 1f) >= 0.5f
        val extremes = readParam(p, "extremes", 0f, 0f, 1f) >= 0.5f
        val freeze = readParam(p, "freeze", 0f, 0f, 1f) >= 0.5f
        val seed = if (freeze) 99 else readParam(p, "time", 1f, 0f, 1000f).toInt()
        val opQ12 = (readParam(p, "opacity", 1f, 0f, 1f) * 4096f + 0.5f).toInt().coerceIn(0, 4096)
        if (opQ12 == 0 || amount <= 0.001f) return src

        val workSrc = ensureReadable(src) ?: return src
        try {
            val w = workSrc.width; val h = workSrc.height; val total = w * h
            val amp = amount * 220f
            val fs = checkNotNull(scratchLocal.get()); fs.ensure(total)
            workSrc.getPixels(fs.srcBuf, 0, w, 0, 0, w, h)

            runBands(h, w) { y0, y1 ->
                var y = y0
                while (y < y1) {
                    val row = y * w
                    var x = 0
                    while (x < w) {
                        val sp = fs.srcBuf[row + x]; val a = sp ushr 24
                        if (a == 0) fs.outBuf[row + x] = 0
                        else {
                            val sr = (sp ushr 16) and 255; val sg = (sp ushr 8) and 255; val sb = sp and 255
                            val nr: Int; val ng: Int; val nb: Int
                            if (extremes) {
                                val v = hash2(x, y, seed)
                                if (v < amount * 0.15f) { nr = 0; ng = 0; nb = 0 }
                                else if (v > 1f - amount * 0.15f) { nr = 255; ng = 255; nb = 255 }
                                else { nr = sr; ng = sg; nb = sb }
                            } else if (mono) {
                                val d = ((hash2(x, y, seed) - 0.5f) * amp).roundToInt()
                                nr = (sr + d).coerceIn(0, 255); ng = (sg + d).coerceIn(0, 255); nb = (sb + d).coerceIn(0, 255)
                            } else {
                                nr = (sr + ((hash2(x, y, seed) - 0.5f) * amp).roundToInt()).coerceIn(0, 255)
                                ng = (sg + ((hash2(x, y, seed + 31) - 0.5f) * amp).roundToInt()).coerceIn(0, 255)
                                nb = (sb + ((hash2(x, y, seed + 67) - 0.5f) * amp).roundToInt()).coerceIn(0, 255)
                            }
                            fs.outBuf[row + x] = mixPixelQ12(sp, (a shl 24) or (nr shl 16) or (ng shl 8) or nb, opQ12)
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
