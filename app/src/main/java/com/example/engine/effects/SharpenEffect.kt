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
// AI MOTION PRO — EFFECT 20: Sharpen
// ID: sharpen | CATEGORY: BLUR | MIN SDK: 24
// DEPENDENCY: None (Pure Kotlin CPU, Multithreaded Band Engine)
//
// DESCRIPTION:
// Luma-only unsharp mask with smooth fractional radius, soft-knee noise threshold, and local 3x3 halo suppression.
//
// PIPELINE:
// HARDWARE-safe ARGB -> tiled luma*alpha + alpha 3-pass fractional blur -> soft-knee threshold LUT -> 3x3 min/max halo clamp -> RGB delta add
// ============================================================

internal object SharpenEffect {

    private const val REFERENCE_EDGE = 1080f
    private const val POOL_SIZE = 4

    private val pool = Executors.newFixedThreadPool(
        min(POOL_SIZE, max(1, Runtime.getRuntime().availableProcessors()))
    ) { r ->
        Thread(r, "SharpenEffect-Worker").apply { isDaemon = true }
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
    private const val MAX_PASS_RADIUS = 24f

    private class BandScratch {
        var pxBuf = IntArray(0)
        var lumaBuf = IntArray(0)
        var laA = IntArray(0); var laB = IntArray(0)
        var aA = IntArray(0); var aB = IntArray(0)
        var colSum = IntArray(0)

        fun ensure(pixelCount: Int, width: Int) {
            if (pxBuf.size < pixelCount) {
                pxBuf = IntArray(pixelCount); lumaBuf = IntArray(pixelCount)
                laA = IntArray(pixelCount); laB = IntArray(pixelCount)
                aA = IntArray(pixelCount); aB = IntArray(pixelCount)
            }
            if (colSum.size < width) colSum = IntArray(width)
        }

        fun release() {
            pxBuf = IntArray(0); lumaBuf = IntArray(0)
            laA = IntArray(0); laB = IntArray(0)
            aA = IntArray(0); aB = IntArray(0); colSum = IntArray(0)
        }
    }

    private val scratchLocal = object : ThreadLocal<BandScratch>() {
        override fun initialValue(): BandScratch = BandScratch()
    }

    fun releaseCurrentThread() {
        scratchLocal.get()?.release()
        scratchLocal.remove()
    }

    private fun buildThreshLut(threshold: Float): IntArray {
        val lut = IntArray(256)
        if (threshold <= 0.0001f) { lut.fill(4096); return lut }
        val tCenter = threshold * 255f
        val lo = tCenter * 0.5f
        val hi = max(tCenter * 1.5f, lo + 1f)
        val invSpan = 1f / (hi - lo)
        for (d in 0..255) {
            val u = ((d - lo) * invSpan).coerceIn(0f, 1f)
            val s = u * u * (3f - 2f * u)
            lut[d] = (s * 4096f + 0.5f).toInt().coerceIn(0, 4096)
        }
        return lut
    }

    private fun blurH(src: IntArray, dst: IntArray, w: Int, h: Int, k: Int, fQ8: Int) {
        val win = 2 * k + 1; val totalW = (win shl 8) + 2 * fQ8; val halfW = totalW ushr 1; val wMax = w - 1
        var y = 0
        while (y < h) {
            val base = y * w; var sum = 0; var i = -k
            while (i <= k) { sum += src[base + i.coerceIn(0, wMax)]; i++ }
            var x = 0
            while (x < w) {
                dst[base + x] = if (fQ8 == 0) (sum + k) / win else {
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
        val win = 2 * k + 1; val totalW = (win shl 8) + 2 * fQ8; val halfW = totalW ushr 1; val hMax = h - 1
        var x = 0; while (x < w) { colSum[x] = 0; x++ }
        var i = -k
        while (i <= k) {
            val rb = i.coerceIn(0, hMax) * w; x = 0; while (x < w) { colSum[x] += src[rb + x]; x++ }; i++
        }
        var y = 0
        while (y < h) {
            val db = y * w; val remB = (y - k).coerceIn(0, hMax) * w; val addB = (y + k + 1).coerceIn(0, hMax) * w
            if (fQ8 == 0) {
                x = 0; while (x < w) { dst[db + x] = (colSum[x] + k) / win; colSum[x] += src[addB + x] - src[remB + x]; x++ }
            } else {
                val topB = (y - k - 1).coerceIn(0, hMax) * w; val botB = (y + k + 1).coerceIn(0, hMax) * w
                x = 0; while (x < w) {
                    dst[db + x] = ((colSum[x] shl 8) + fQ8 * (src[topB + x] + src[botB + x]) + halfW) / totalW
                    colSum[x] += src[addB + x] - src[remB + x]; x++
                }
            }
            y++
        }
    }

    fun apply(src: Bitmap, p: Map<String, Float>, c: Map<String, Int>): Bitmap {
        if (src.isRecycled || src.width <= 0 || src.height <= 0) return src
        val strength = readParam(p, "strength", 1.0f, 0f, 5f)
        val opacity = readParam(p, "opacity", 1.0f, 0f, 1f)
        if (strength <= 0.0001f || opacity <= 0.0001f) return src

        val radius = readParam(p, "radius", 1.5f, 0.5f, 8f)
        val threshold = readParam(p, "threshold", 0.04f, 0f, 1f)
        val halo = readParam(p, "halo", 0.7f, 0f, 1f)

        val workSrc = ensureReadable(src) ?: return src
        try {
            val w = workSrc.width; val h = workSrc.height; val wMax = w - 1; val hMax = h - 1
            val refScale = (max(w, h) / REFERENCE_EDGE).coerceAtLeast(0.25f)
            val rPass = (radius * refScale * 0.57735027f).coerceAtMost(MAX_PASS_RADIUS)
            val k = floor(rPass).toInt()
            val fQ8 = ((rPass - k) * 256f + 0.5f).toInt().coerceIn(0, 255)
            val kEff = if (fQ8 > 0) k + 1 else k
            val haloRows = max(3 * kEff, 1)

            val strengthQ8 = (strength * 256f + 0.5f).toInt()
            val overshoot = ((1f - halo) * 64f + 0.5f).toInt().coerceIn(0, 64)
            val opacityQ12 = (opacity * 4096f + 0.5f).toInt().coerceIn(0, 4096)
            val threshLut = buildThreshLut(threshold)

            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.density = src.density

            runBands(h, w, TILE_ROWS) { yStart, yEnd ->
                val s = checkNotNull(scratchLocal.get())
                var tileY = yStart
                while (tileY < yEnd) {
                    val tileH = min(TILE_ROWS, yEnd - tileY)
                    val readH = tileH + 2 * haloRows
                    s.ensure(readH * w, w)
                    var row = 0
                    while (row < readH) {
                        val sy = (tileY - haloRows + row).coerceIn(0, hMax)
                        val base = row * w
                        workSrc.getPixels(s.pxBuf, base, w, 0, sy, w, 1)
                        var x = 0
                        while (x < w) {
                            val px = s.pxBuf[base + x]; val a = px ushr 24
                            if (a == 0) { s.lumaBuf[base + x] = 0; s.laA[base + x] = 0; s.aA[base + x] = 0 }
                            else {
                                val lum = (54 * ((px ushr 16) and 255) + 183 * ((px ushr 8) and 255) + 19 * (px and 255) + 128) ushr 8
                                s.lumaBuf[base + x] = lum; s.laA[base + x] = lum * a; s.aA[base + x] = a
                            }
                            x++
                        }
                        row++
                    }
                    if (k > 0 || fQ8 > 0) {
                        var pass = 0
                        while (pass < 3) {
                            blurH(s.laA, s.laB, w, readH, k, fQ8); blurV(s.laB, s.laA, s.colSum, w, readH, k, fQ8)
                            blurH(s.aA, s.aB, w, readH, k, fQ8); blurV(s.aB, s.aA, s.colSum, w, readH, k, fQ8)
                            pass++
                        }
                    }
                    var j = 0
                    while (j < tileH) {
                        val rMid = haloRows + j; val rPrev = (rMid - 1) * w; val rCurr = rMid * w; val rNext = (rMid + 1) * w
                        val outBase = j * w
                        var x = 0
                        while (x < w) {
                            val idx = rCurr + x; val px = s.pxBuf[idx]; val a = px ushr 24
                            if (a == 0) s.pxBuf[outBase + x] = 0
                            else {
                                val luma = s.lumaBuf[idx]; val ba = s.aA[idx]
                                val bLuma = if (ba > 0) (s.laA[idx] + (ba ushr 1)) / ba else luma
                                val detail = luma - bLuma
                                val tGain = threshLut[abs(detail).coerceAtMost(255)]
                                if (tGain == 0 || detail == 0) s.pxBuf[outBase + x] = px
                                else {
                                    val xm = if (x > 0) x - 1 else 0; val xp = if (x < wMax) x + 1 else wMax
                                    var minL = luma; var maxL = luma
                                    val l0 = s.lumaBuf[rPrev + xm]; if (l0 < minL) minL = l0; if (l0 > maxL) maxL = l0
                                    val l1 = s.lumaBuf[rPrev + x];  if (l1 < minL) minL = l1; if (l1 > maxL) maxL = l1
                                    val l2 = s.lumaBuf[rPrev + xp]; if (l2 < minL) minL = l2; if (l2 > maxL) maxL = l2
                                    val l3 = s.lumaBuf[rCurr + xm]; if (l3 < minL) minL = l3; if (l3 > maxL) maxL = l3
                                    val l5 = s.lumaBuf[rCurr + xp]; if (l5 < minL) minL = l5; if (l5 > maxL) maxL = l5
                                    val l6 = s.lumaBuf[rNext + xm]; if (l6 < minL) minL = l6; if (l6 > maxL) maxL = l6
                                    val l7 = s.lumaBuf[rNext + x];  if (l7 < minL) minL = l7; if (l7 > maxL) maxL = l7
                                    val l8 = s.lumaBuf[rNext + xp]; if (l8 < minL) minL = l8; if (l8 > maxL) maxL = l8

                                    val rawDelta = (detail * strengthQ8 * tGain) / 1048576
                                    val targetL = (luma + rawDelta).coerceIn(max(0, minL - overshoot), min(255, maxL + overshoot))
                                    val cDelta = targetL - luma
                                    val fDelta = if (opacityQ12 == 4096) cDelta else (cDelta * opacityQ12) / 4096
                                    val nr = (((px ushr 16) and 255) + fDelta).coerceIn(0, 255)
                                    val ng = (((px ushr 8) and 255) + fDelta).coerceIn(0, 255)
                                    val nb = ((px and 255) + fDelta).coerceIn(0, 255)
                                    s.pxBuf[outBase + x] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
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
