package com.example.engine.effects

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ============================================================
// 1. EFFECT CATALOG DEFINITION
// Add to EffectCatalogPart1.kt or EffectCatalogPart2.kt
// ============================================================
/*

EffectDefinition(
    id = "stroke_color",
    name = "Stroke Color",
    category = EffectCategory.DRAWING_EDGE,

    description = "Recolours all strokes of a shape, text or drawing layer into one colour.",

    params = listOf(

        ColorParam(
            "color",
            "Stroke Color",
            0xFF2D1EF6L
        ),

        FloatParam(
            "width",
            "Stroke Width",
            0f,
            400f,
            8f,
            "px"
        ),

        FloatParam(
            "threshold",
            "Alpha Threshold",
            0f,
            1f,
            0.5f
        ),

        FloatParam(
            "opacity",
            "Amount",
            0f,
            1f,
            1f
        )
    ),

    isNew = true,
    supportLevel = EffectSupportLevel.FULL
)

*/

// ============================================================
// 2. RUNTIME EFFECT INSTANCE JSON REFERENCE
// ============================================================
/*

{
    "id": "stroke_color_001",
    "effectId": "stroke_color",
    "displayName": "Stroke Color",
    "enabled": true,
    "params": {
        "color": {
            "kind": "color",
            "argb": -13820170
        },
        "width": {
            "kind": "float",
            "value": 8.0
        },
        "threshold": {
            "kind": "float",
            "value": 0.5
        },
        "opacity": {
            "kind": "float",
            "value": 1.0
        }
    }
}

*/

// ============================================================
// 3. STROKE COLOR PROCESSOR
// ============================================================
internal object StrokeColorEffect {

    private const val REFERENCE_EDGE = 1080f

    private const val TILE_ROWS = 64

    private const val UNIT = 1024
    private const val DIAG = 1448
    private const val INF = 1 shl 29

    private class Scratch {

        var dist = IntArray(0)

        var rowBuf = IntArray(0)

        var tileIn = IntArray(0)

        var tileOut = IntArray(0)

        fun ensure(
            pixels: Int,
            width: Int,
            tileSize: Int
        ) {

            if (dist.size < pixels) {

                dist = IntArray(pixels)
            }

            if (rowBuf.size < width) {

                rowBuf = IntArray(width)
            }

            if (tileIn.size < tileSize) {

                tileIn = IntArray(tileSize)

                tileOut = IntArray(tileSize)
            }
        }

        fun release() {

            dist = IntArray(0)

            rowBuf = IntArray(0)

            tileIn = IntArray(0)

            tileOut = IntArray(0)
        }
    }

    private val scratchLocal =
        object : ThreadLocal<Scratch>() {

            override fun initialValue(): Scratch {

                return Scratch()
            }
        }

    fun releaseCurrentThread() {

        scratchLocal.get()?.release()

        scratchLocal.remove()
    }

    private fun pf(
        p: Map<String, Float>,
        key: String,
        def: Float,
        minimum: Float,
        maximum: Float
    ): Float {

        val v = p[key] ?: def

        return if (v.isFinite()) {

            v.coerceIn(minimum, maximum)

        } else {

            def
        }
    }

    private fun pc(
        c: Map<String, Int>,
        key: String,
        def: Int
    ): Int {

        return c[key] ?: def
    }

    private fun smoothStep01(
        x: Float
    ): Float {

        val t = x.coerceIn(0f, 1f)

        return t * t * (3f - 2f * t)
    }

    private fun chamfer(
        d: IntArray,
        w: Int,
        h: Int
    ) {

        var y = 0

        while (y < h) {

            val base = y * w

            val upBase = base - w

            var x = 0

            while (x < w) {

                val i = base + x

                var best = d[i]

                if (best != 0) {

                    if (x > 0) {

                        val v = d[i - 1] + UNIT

                        if (v < best) best = v
                    }

                    if (y > 0) {

                        val up = upBase + x

                        var v = d[up] + UNIT

                        if (v < best) best = v

                        if (x > 0) {

                            v = d[up - 1] + DIAG

                            if (v < best) best = v
                        }

                        if (x < w - 1) {

                            v = d[up + 1] + DIAG

                            if (v < best) best = v
                        }
                    }

                    d[i] = best
                }

                x++
            }

            y++
        }

        y = h - 1

        while (y >= 0) {

            val base = y * w

            val downBase = base + w

            var x = w - 1

            while (x >= 0) {

                val i = base + x

                var best = d[i]

                if (best != 0) {

                    if (x < w - 1) {

                        val v = d[i + 1] + UNIT

                        if (v < best) best = v
                    }

                    if (y < h - 1) {

                        val down = downBase + x

                        var v = d[down] + UNIT

                        if (v < best) best = v

                        if (x < w - 1) {

                            v = d[down + 1] + DIAG

                            if (v < best) best = v
                        }

                        if (x > 0) {

                            v = d[down - 1] + DIAG

                            if (v < best) best = v
                        }
                    }

                    d[i] = best
                }

                x--
            }

            y--
        }
    }

    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        c: Map<String, Int>
    ): Bitmap {

        if (
            src.isRecycled ||
            src.width <= 0 ||
            src.height <= 0
        ) {

            return src
        }

        val w = src.width

        val h = src.height

        val refScale = (
            max(w, h) / REFERENCE_EDGE
        ).coerceAtLeast(0.25f)

        val widthPx = pf(
            p, "width", 8f, 0f, 400f
        ) * refScale

        val threshold = pf(
            p, "threshold", 0.5f, 0f, 1f
        )

        val opacity = pf(
            p, "opacity", 1f, 0f, 1f
        )

        val color = pc(
            c, "color", 0xFF2D1EF6.toInt()
        )

        val colorA = (color ushr 24) and 255

        val blendBase = opacity * (colorA / 255f)

        if (blendBase <= 0.001f) {

            return src
        }

        val targetR = (color ushr 16) and 255

        val targetG = (color ushr 8) and 255

        val targetB = color and 255

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        val bandCap = min(h, TILE_ROWS) * w

        scratch.ensure(
            pixels = w * h,
            width = w,
            tileSize = bandCap
        )

        val rowBuf = scratch.rowBuf

        val tileIn = scratch.tileIn

        val tileOut = scratch.tileOut

        val out = Bitmap.createBitmap(
            w, h, Bitmap.Config.ARGB_8888
        )

        out.density = src.density

        // ----------------------------------------------------
        // Mode A: Width = 0 -> recolour the whole layer ink.
        // ----------------------------------------------------
        if (widthPx <= 0.01f) {

            var y0 = 0

            while (y0 < h) {

                val y1 = min(h, y0 + TILE_ROWS)

                val bandH = y1 - y0

                src.getPixels(
                    tileIn, 0, w, 0, y0, w, bandH
                )

                val count = bandH * w

                var idx = 0

                while (idx < count) {

                    val sp = tileIn[idx]

                    val sa = sp ushr 24

                    if (sa == 0) {

                        tileOut[idx] = 0

                    } else {

                        val r = (sp ushr 16) and 255

                        val g = (sp ushr 8) and 255

                        val b = sp and 255

                        val nr = (
                            r + (targetR - r) * blendBase
                        ).roundToInt().coerceIn(0, 255)

                        val ng = (
                            g + (targetG - g) * blendBase
                        ).roundToInt().coerceIn(0, 255)

                        val nb = (
                            b + (targetB - b) * blendBase
                        ).roundToInt().coerceIn(0, 255)

                        tileOut[idx] = (
                            (sa shl 24) or
                            (nr shl 16) or
                            (ng shl 8) or
                            nb
                        )
                    }

                    idx++
                }

                out.setPixels(
                    tileOut, 0, w, 0, y0, w, bandH
                )

                y0 += TILE_ROWS
            }

            return out
        }

        // ----------------------------------------------------
        // Mode B: Width > 0 -> inward stroke band recolour.
        // ----------------------------------------------------

        // 1) Find max alpha for relative mask thresholding.
        var maxAlpha = 0

        var y = 0

        while (y < h) {

            src.getPixels(rowBuf, 0, w, 0, y, w, 1)

            var x = 0

            while (x < w) {

                val a = rowBuf[x] ushr 24

                if (a > maxAlpha) maxAlpha = a

                x++
            }

            y++
        }

        if (maxAlpha == 0) {

            return out
        }

        val thresholdAbs = max(
            1f,
            maxAlpha * threshold
        ).roundToInt().coerceIn(1, 255)

        // 2) Build distance field to the nearest non-mask pixel.
        val dist = scratch.dist

        y = 0

        while (y < h) {

            src.getPixels(rowBuf, 0, w, 0, y, w, 1)

            val base = y * w

            var x = 0

            while (x < w) {

                val a = rowBuf[x] ushr 24

                dist[base + x] = if (a >= thresholdAbs) {

                    INF

                } else {

                    0
                }

                x++
            }

            y++
        }

        chamfer(dist, w, h)

        // 3) Recolour inward band in row bands.
        val feather = 0.75f

        val outerLimit = widthPx + feather * 0.5f

        var y0 = 0

        while (y0 < h) {

            val y1 = min(h, y0 + TILE_ROWS)

            val bandH = y1 - y0

            src.getPixels(
                tileIn, 0, w, 0, y0, w, bandH
            )

            var j = 0

            while (j < bandH) {

                val base = (y0 + j) * w

                val rowBase = j * w

                var x = 0

                while (x < w) {

                    val sp = tileIn[rowBase + x]

                    val sa = sp ushr 24

                    if (sa == 0) {

                        tileOut[rowBase + x] = 0

                        x++

                        continue
                    }

                    val d = dist[base + x]

                    var cov = 0f

                    if (d > 0) {

                        val edgeDist = (
                            d.toFloat() / UNIT
                        ) - 0.5f

                        if (edgeDist < outerLimit) {

                            cov = smoothStep01(
                                (
                                    widthPx +
                                    feather * 0.5f -
                                    edgeDist
                                ) / feather
                            )
                        }

                    } else {

                        // Semi-transparent fringe below the mask
                        // threshold belongs to the outer stroke edge.
                        cov = 1f
                    }

                    if (cov <= 0.0005f) {

                        tileOut[rowBase + x] = sp

                    } else {

                        val mix = (
                            cov * blendBase
                        ).coerceIn(0f, 1f)

                        val r = (sp ushr 16) and 255

                        val g = (sp ushr 8) and 255

                        val b = sp and 255

                        val nr = (
                            r + (targetR - r) * mix
                        ).roundToInt().coerceIn(0, 255)

                        val ng = (
                            g + (targetG - g) * mix
                        ).roundToInt().coerceIn(0, 255)

                        val nb = (
                            b + (targetB - b) * mix
                        ).roundToInt().coerceIn(0, 255)

                        tileOut[rowBase + x] = (
                            (sa shl 24) or
                            (nr shl 16) or
                            (ng shl 8) or
                            nb
                        )
                    }

                    x++
                }

                j++
            }

            out.setPixels(
                tileOut, 0, w, 0, y0, w, bandH
            )

            y0 += TILE_ROWS
        }

        return out
    }
}
