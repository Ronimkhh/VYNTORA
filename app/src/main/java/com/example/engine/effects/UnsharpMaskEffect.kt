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
// AI MOTION PRO — EFFECT 21: Unsharp Mask
// ID: unsharp_mask | CATEGORY: BLUR | MIN SDK: 24
// DEPENDENCY: None (Pure Kotlin CPU, Multithreaded Band Engine)
//
// DESCRIPTION:
// Professional RGB unsharp mask with smooth fractional radius and soft-knee threshold gating.
//
// PIPELINE:
// HARDWARE-safe ARGB -> tiled premultiplied 3-pass fractional blur -> soft-knee thresholded RGB high-pass add -> Q12 opacity mix
// ============================================================

internal object UnsharpMaskEffect {

    private const val REFERENCE_EDGE = 1080f
    private const val POOL_SIZE = 4

    private val pool = Executors.newFixedThreadPool(
        min(POOL_SIZE, max(1, Runtime.getRuntime().availableProcessors()))
    ) { r ->
        Thread(r, "UnsharpMaskEffect-Worker").apply { isDaemon = true }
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


    private const val TILE_ROWS = 64

    private class BandScratch {
        var pxBuf = IntArray(0)
        var aA = IntArray(0); var aB = IntArray(0)
        var rA = IntArray(0); var rB = IntArray(0)
        var gA = IntArray(0); var gB = IntArray(0)
        var bA = IntArray(0); var bB = IntArray(0)
        var colSum = IntArray(0)

        fun ensure(count: Int, w: Int) {
            if (pxBuf.size < count) {
                pxBuf = IntArray(count)
                aA = IntArray(count); aB = IntArray(count)
                rA = IntArray(count); rB = IntArray(count)
                gA = IntArray(count); gB = IntArray(count)
                bA = IntArray(count); bB = IntArray(count)
            }
            if (colSum.size < w) colSum = IntArray(w)
        }

        fun release() {
            pxBuf = IntArray(0)
            aA = IntArray(0); aB = IntArray(0)
            rA = IntArray(0); rB = IntArray(0)
            gA = IntArray(0); gB = IntArray(0)
            bA = IntArray(0); bB = IntArray(0)
            colSum = IntArray(0)
        }
    }

    private val scratchLocal = object : ThreadLocal<BandScratch>() {
        override fun initialValue(): BandScratch = BandScratch()
    }

    fun releaseCurrentThread() {
        scratchLocal.get()?.release()
        scratchLocal.remove()
    }

    private fun blurH(src: IntArray, dst: IntArray, w: Int, h: Int, k: Int, fQ8: Int) {
        val win = 2 * k + 1
        val totalW = (win shl 8) + 2 * fQ8
        val halfW = totalW ushr 1
        val wMax = w - 1
        var y = 0
        while (y < h) {
            val base = y * w
            var sum = 0
            var i = -k
            while (i <= k) { sum += src[base + i.coerceIn(0, wMax)]; i++ }
            var x = 0
            while (x < w) {
                dst[base + x] = if (fQ8 == 0) {
                    (sum + k) / win
                } else {
                    val l = src[base + (x - k - 1).coerceIn(0, wMax)]
                    val r = src[base + (x + k + 1).coerceIn(0, wMax)]
                    ((sum shl 8) + fQ8 * (l + r) + halfW) / totalW
                }
                sum += src[base + (x + k + 1).coerceIn(0, wMax)] - src[base + (x - k).coerceIn(0, wMax)]
                x++
            }
            y++
        }
    }

    private fun blurV(src: IntArray, dst: IntArray, colSum: IntArray, w: Int, h: Int, k: Int, fQ8: Int) {
        val win = 2 * k + 1
        val totalW = (win shl 8) + 2 * fQ8
        val halfW = totalW ushr 1
        val hMax = h - 1
        var x = 0; while (x < w) { colSum[x] = 0; x++ }
        var i = -k
        while (i <= k) {
            val rb = i.coerceIn(0, hMax) * w
            x = 0; while (x < w) { colSum[x] += src[rb + x]; x++ }
            i++
        }
        var y = 0
        while (y < h) {
            val db = y * w
            val remB = (y - k).coerceIn(0, hMax) * w
            val addB = (y + k + 1).coerceIn(0, hMax) * w
            if (fQ8 == 0) {
                x = 0
                while (x < w) {
                    dst[db + x] = (colSum[x] + k) / win
                    colSum[x] += src[addB + x] - src[remB + x]
                    x++
                }
            } else {
                val topB = (y - k - 1).coerceIn(0, hMax) * w
                val botB = (y + k + 1).coerceIn(0, hMax) * w
                x = 0
                while (x < w) {
                    dst[db + x] = ((colSum[x] shl 8) + fQ8 * (src[topB + x] + src[botB + x]) + halfW) / totalW
                    colSum[x] += src[addB + x] - src[remB + x]
                    x++
                }
            }
            y++
        }
    }

    private fun blurPremulTile(s: BandScratch, w: Int, readH: Int, k: Int, fQ8: Int, passes: Int) {
        if (k == 0 && fQ8 == 0) return
        var p = 0
        while (p < passes) {
            blurH(s.aA, s.aB, w, readH, k, fQ8); blurV(s.aB, s.aA, s.colSum, w, readH, k, fQ8)
            blurH(s.rA, s.rB, w, readH, k, fQ8); blurV(s.rB, s.rA, s.colSum, w, readH, k, fQ8)
            blurH(s.gA, s.gB, w, readH, k, fQ8); blurV(s.gB, s.gA, s.colSum, w, readH, k, fQ8)
            blurH(s.bA, s.bB, w, readH, k, fQ8); blurV(s.bB, s.bA, s.colSum, w, readH, k, fQ8)
            p++
        }
    }

    private fun loadTilePremul(src: Bitmap, s: BandScratch, tileY: Int, readH: Int, haloRows: Int, w: Int, hMax: Int) {
        var row = 0
        while (row < readH) {
            val sy = (tileY - haloRows + row).coerceIn(0, hMax)
            val base = row * w
            src.getPixels(s.pxBuf, base, w, 0, sy, w, 1)
            var x = 0
            while (x < w) {
                val px = s.pxBuf[base + x]
                val a = px ushr 24
                if (a == 0) {
                    s.aA[base + x] = 0; s.rA[base + x] = 0; s.gA[base + x] = 0; s.bA[base + x] = 0
                } else {
                    s.aA[base + x] = a
                    s.rA[base + x] = ((px ushr 16) and 255) * a
                    s.gA[base + x] = ((px ushr 8) and 255) * a
                    s.bA[base + x] = (px and 255) * a
                }
                x++
            }
            row++
        }
    }

    fun apply(src: Bitmap, p: Map<String, Float>, c: Map<String, Int>): Bitmap {
        if (src.isRecycled || src.width <= 0 || src.height <= 0) return src
        val amount = readParam(p, "amount", 1.2f, 0f, 5f)
        val radiusPx = readParam(p, "radius", 3f, 0.5f, 40f)
        val threshold = readParam(p, "threshold", 5f, 0f, 100f)
        val opacity = readParam(p, "opacity", 1f, 0f, 1f)
        if (opacity <= 0.0001f || amount <= 0.001f) return src

        val workSrc = ensureReadable(src) ?: return src
        try {
            val w = workSrc.width; val h = workSrc.height; val hMax = h - 1
            val refScale = (max(w, h) / REFERENCE_EDGE).coerceAtLeast(0.25f)
            val rPass = (radiusPx * refScale * 0.57735027f).coerceAtMost(32f)
            val k = floor(rPass).toInt()
            val fQ8 = ((rPass - k) * 256f + 0.5f).toInt().coerceIn(0, 255)
            val kEff = if (fQ8 > 0) k + 1 else k
            val haloRows = max(3 * kEff, 1)

            val effAmtQ8 = (amount * opacity * 256f + 0.5f).toInt()
            val tLut = IntArray(256)
            if (threshold <= 0.01f) tLut.fill(4096) else {
                val lo = threshold * 0.5f; val hi = max(threshold * 1.5f, lo + 1f); val inv = 1f / (hi - lo)
                for (d in 0..255) {
                    val u = ((d - lo) * inv).coerceIn(0f, 1f)
                    tLut[d] = (u * u * (3f - 2f * u) * 4096f + 0.5f).toInt().coerceIn(0, 4096)
                }
            }

            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.density = src.density

            runBands(h, w, TILE_ROWS) { yStart, yEnd ->
                val s = checkNotNull(scratchLocal.get())
                var tileY = yStart
                while (tileY < yEnd) {
                    val tileH = min(TILE_ROWS, yEnd - tileY)
                    val readH = tileH + 2 * haloRows
                    s.ensure(readH * w, w)
                    loadTilePremul(workSrc, s, tileY, readH, haloRows, w, hMax)
                    blurPremulTile(s, w, readH, k, fQ8, 3)

                    var j = 0
                    while (j < tileH) {
                        val srcBase = (haloRows + j) * w
                        val outBase = j * w
                        var x = 0
                        while (x < w) {
                            val idx = srcBase + x; val sp = s.pxBuf[idx]; val sa = sp ushr 24
                            if (sa == 0) s.pxBuf[outBase + x] = 0
                            else {
                                val ba = s.aA[idx]
                                if (ba <= 0) s.pxBuf[outBase + x] = sp
                                else {
                                    val half = ba ushr 1
                                    val sr = (sp ushr 16) and 255; val sg = (sp ushr 8) and 255; val sb = sp and 255
                                    val br = ((s.rA[idx] + half) / ba).coerceIn(0, 255)
                                    val bg = ((s.gA[idx] + half) / ba).coerceIn(0, 255)
                                    val bb = ((s.bA[idx] + half) / ba).coerceIn(0, 255)
                                    val dr = sr - br; val dg = sg - bg; val db = sb - bb
                                    val nr = (sr + (dr * effAmtQ8 * tLut[abs(dr)]) / 1048576).coerceIn(0, 255)
                                    val ng = (sg + (dg * effAmtQ8 * tLut[abs(dg)]) / 1048576).coerceIn(0, 255)
                                    val nb = (sb + (db * effAmtQ8 * tLut[abs(db)]) / 1048576).coerceIn(0, 255)
                                    s.pxBuf[outBase + x] = (sa shl 24) or (nr shl 16) or (ng shl 8) or nb
                                }
                            }
                            x++
                        }
                        j++
                    }
                    synchronized(out) { out.setPixels(s.pxBuf, 0, w, 0, tileY, w, tileH) }
                    tileY += tileH
                }
            }
            return out
        } finally {
            if (workSrc !== src) workSrc.recycle()
        }
    }
}
