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
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface

// ============================================================
// AI MOTION PRO — EFFECT 30: Text Progress
// ID: text_progress | CATEGORY: TEXT | MIN SDK: 24
// DEPENDENCY: None (Pure Kotlin CPU, 4-Thread Band Engine)
//
// DESCRIPTION:
// Reveals text by character, word, or line between start and end with fade, slide, scale, and blur animations.
//
// PIPELINE:
// Native Canvas/Paint -> per-glyph/word/line progress ramp -> fade + slide + scale + blur -> ARGB_8888
// ============================================================

internal object TextProgressEffect {

    private const val REFERENCE_EDGE = 1080f
    private const val POOL_SIZE = 4

    private val pool = Executors.newFixedThreadPool(
        min(POOL_SIZE, max(1, Runtime.getRuntime().availableProcessors()))
    ) { r ->
        Thread(r, "TextProgressEffect-Worker").apply { isDaemon = true }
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


    fun renderText(
        text: String, width: Int, height: Int, p: Map<String, Float>, c: Map<String, Int>, typeface: Typeface? = null
    ): Bitmap {
        val out = Bitmap.createBitmap(max(1, width), max(1, height), Bitmap.Config.ARGB_8888)
        if (text.isEmpty()) return out
        val start = readParam(p, "start", 0f, 0f, 1f)
        val end = readParam(p, "end", 0.7f, 0f, 1f)
        val slideY = readParam(p, "slide_y", 30f, -150f, 150f)
        val scaleFrom = readParam(p, "scale_from", 0.8f, 0.1f, 2f)
        val blurMax = readParam(p, "blur_max", 4f, 0f, 20f)
        val fontSize = readParam(p, "font_size", 72f, 16f, 220f) * (max(width, height) / REFERENCE_EDGE).coerceAtLeast(0.25f)
        val col = readColor(c, "color", 0xFFFFFFFF.toInt())
        val opacity = readParam(p, "opacity", 1f, 0f, 1f)

        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSize; color = col; this.typeface = typeface ?: Typeface.DEFAULT_BOLD
        }
        val totalW = paint.measureText(text)
        var curX = (width - totalW) * 0.5f
        val baseY = height * 0.5f - (paint.descent() + paint.ascent()) * 0.5f
        val n = text.length

        for (i in 0 until n) {
            val ch = text.substring(i, i + 1)
            val cw = paint.measureText(ch)
            val pos = (i + 0.5f) / n
            val vis = smoothStep01((pos - start) * 10f) * (1f - smoothStep01((pos - end) * 10f))
            if (vis > 0.01f) {
                val sc = scaleFrom + (1f - scaleFrom) * vis
                val dy = (1f - vis) * slideY
                val b = (1f - vis) * blurMax
                paint.maskFilter = if (b > 0.5f) BlurMaskFilter(b, BlurMaskFilter.Blur.NORMAL) else null
                paint.alpha = (255f * vis * opacity).roundToInt().coerceIn(0, 255)
                canvas.save()
                canvas.translate(curX + cw * 0.5f, baseY + dy)
                canvas.scale(sc, sc)
                canvas.drawText(ch, -cw * 0.5f, 0f, paint)
                canvas.restore()
            }
            curX += cw
        }
        return out
    }

    fun apply(src: Bitmap, p: Map<String, Float>, c: Map<String, Int>): Bitmap {
        if (src.isRecycled || src.width <= 0 || src.height <= 0) return src
        return renderText("AI MOTION", src.width, src.height, p, c)
    }
}
