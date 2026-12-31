package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ============================================================
// 1. EFFECT CATALOG DEFINITION
// Add to EffectCatalogPart1.kt or EffectCatalogPart2.kt
// ============================================================
/*

EffectDefinition(
    id = "contour_lines",
    name = "Contour Lines",
    category = EffectCategory.DRAWING_EDGE,

    description = "Draws outline rings around the opaque parts of the layer, for stacked sticker or neon outlines.",

    params = listOf(

        ColorParam(
            "color",
            "Color",
            0xFFFFFFFFL
        ),

        FloatParam(
            "blur",
            "Outset",
            1f,
            300f,
            20f,
            "px"
        ),

        FloatParam(
            "width",
            "Line Width",
            0f,
            100f,
            3f,
            "px"
        ),

        FloatParam(
            "alpha",
            "Opacity",
            0f,
            1f,
            1f
        ),

        FloatParam(
            "fill",
            "Fill",
            0f,
            1f,
            1f
        ),

        FloatParam(
            "count",
            "Count",
            1f,
            10f,
            1f
        ),

        FloatParam(
            "phase",
            "Phase",
            -999f,
            999f,
            0f
        ),

        EnumParam(
            "spread",
            "Spread",
            listOf(
                "Distance",
                "Blur"
            ),
            "Distance"
        ),

        FloatParam(
            "offset",
            "Start Offset",
            0f,
            2000f,
            0f,
            "px"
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
    "id": "contour_lines_001",
    "effectId": "contour_lines",
    "displayName": "Contour Lines",
    "enabled": true,
    "params": {
        "color": {
            "kind": "color",
            "argb": -1
        },
        "blur": {
            "kind": "float",
            "value": 20.0
        },
        "width": {
            "kind": "float",
            "value": 3.0
        },
        "alpha": {
            "kind": "float",
            "value": 1.0
        },
        "fill": {
            "kind": "float",
            "value": 1.0
        },
        "count": {
            "kind": "float",
            "value": 1.0
        },
        "phase": {
            "kind": "float",
            "value": 0.0
        },
        "spread": {
            "kind": "enum",
            "value": "Distance"
        },
        "offset": {
            "kind": "float",
            "value": 0.0
        }
    }
}

*/

// ============================================================
// 3. CONTOUR LINES PROCESSOR
// ============================================================
internal object ContourLinesEffect {

    private const val REFERENCE_EDGE = 1080f

    private const val UNIT = 1024
    private const val DIAG = 1448
    private const val INF = 1 shl 29

    private class Scratch {

        var dist = IntArray(0)

        var rowBuf = IntArray(0)

        fun ensure(
            pixels: Int,
            width: Int
        ) {

            if (dist.size < pixels) {

                dist = IntArray(pixels)
            }

            if (rowBuf.size < width) {

                rowBuf = IntArray(width)
            }
        }

        fun release() {

            dist = IntArray(0)

            rowBuf = IntArray(0)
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

        val outset = pf(
            p, "blur", 20f, 1f, 300f
        ) * refScale

        val widthPx = pf(
            p, "width", 3f, 0f, 100f
        ) * refScale

        val alpha = pf(
            p, "alpha", 1f, 0f, 1f
        )

        val fill = pf(
            p, "fill", 1f, 0f, 1f
        )

        val count = pf(
            p, "count", 1f, 1f, 10f
        ).roundToInt().coerceIn(1, 10)

        val phase = pf(
            p, "phase", 0f, -999f, 999f
        )

        // Enum index: 0 = Distance (hard), 1 = Blur (soft).
        val spread = pf(
            p, "spread", 0f, 0f, 1f
        ).roundToInt().coerceIn(0, 1)

        val offset = pf(
            p, "offset", 0f, 0f, 2000f
        ) * refScale

        val color = pc(
            c, "color", 0xFFFFFFFF.toInt()
        )

        val colorA = (color ushr 24) and 255

        val colorR = (color ushr 16) and 255

        val colorG = (color ushr 8) and 255

        val colorB = color and 255

        val inkBase = alpha * (colorA / 255f)

        val canDrawRings = (
            widthPx > 0.01f && inkBase > 0.001f
        )

        if (!canDrawRings && fill <= 0.001f) {

            return src
        }

        // Ring geometry.
        val spacing = if (count > 1) {

            (outset - offset) / (count - 1).toFloat()

        } else {

            0f
        }

        val phaseShift = phase * widthPx

        val halfW = widthPx * 0.5f

        val softFeather = if (spread == 1) {

            max(0.75f, widthPx * 0.75f)

        } else {

            0.75f
        }

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        scratch.ensure(
            pixels = w * h,
            width = w
        )

        val dist = scratch.dist

        val rowBuf = scratch.rowBuf

        val needDist = canDrawRings || fill > 0.001f

        // 1) Build source mask distance field.
        var y = 0

        while (y < h) {

            src.getPixels(rowBuf, 0, w, 0, y, w, 1)

            val base = y * w

            var x = 0

            while (x < w) {

                val a = rowBuf[x] ushr 24

                dist[base + x] = if (a >= 128) {

                    0

                } else {

                    INF
                }

                x++
            }

            y++
        }

        if (needDist) {

            chamfer(dist, w, h)
        }

        // 2) Build ring backing bitmap.
        val under = Bitmap.createBitmap(
            w, h, Bitmap.Config.ARGB_8888
        )

        under.density = src.density

        val rgbMask = color and 0x00FFFFFF

        y = 0

        while (y < h) {

            val base = y * w

            if (!canDrawRings) {

                rowBuf.fill(0)

            } else {

                var x = 0

                while (x < w) {

                    val d = dist[base + x]

                    var cov = 0f

                    if (d > 0) {

                        // Distance from silhouette boundary in px.
                        val edgeDist = (
                            d.toFloat() / UNIT
                        ) - 0.5f

                        if (edgeDist >= 0f) {

                            var diff: Float

                            if (count == 1) {

                                diff = abs(
                                    edgeDist -
                                    offset -
                                    phaseShift
                                )

                            } else if (abs(spacing) > 0.001f) {

                                val k = (
                                    (edgeDist - offset - phaseShift) /
                                    spacing
                                ).roundToInt().coerceIn(
                                    0, count - 1
                                )

                                diff = abs(
                                    edgeDist -
                                    (
                                        offset +
                                        k * spacing +
                                        phaseShift
                                    )
                                )

                            } else {

                                diff = 1e9f
                            }

                            if (diff < halfW + softFeather) {

                                cov = smoothStep01(
                                    (
                                        halfW +
                                        softFeather * 0.5f -
                                        diff
                                    ) / softFeather
                                )
                            }
                        }
                    }

                    if (cov <= 0.0001f) {

                        rowBuf[x] = 0

                    } else {

                        val la = (
                            inkBase * cov * 255f
                        ).roundToInt().coerceIn(0, 255)

                        rowBuf[x] = (
                            (la shl 24) or rgbMask
                        )
                    }

                    x++
                }
            }

            under.setPixels(
                rowBuf, 0, w, 0, y, w, 1
            )

            y++
        }

        // 3) Composite rings behind the untouched source.
        val out = Bitmap.createBitmap(
            w, h, Bitmap.Config.ARGB_8888
        )

        out.density = src.density

        val canvas = Canvas(out)

        canvas.drawBitmap(under, 0f, 0f, null)

        canvas.drawBitmap(src, 0f, 0f, null)

        under.recycle()

        // 4) Optional fill: recolour opaque silhouette toward ink color.
        if (fill > 0.001f && colorA > 0) {

            val mixBase = (
                fill * inkBase
            ).coerceIn(0f, 1f)

            y = 0

            while (y < h) {

                val base = y * w

                out.getPixels(rowBuf, 0, w, 0, y, w, 1)

                var touched = false

                var x = 0

                while (x < w) {

                    // dist == 0 marks the opaque source mask.
                    if (dist[base + x] == 0) {

                        val px = rowBuf[x]

                        val sa = px ushr 24

                        if (sa > 0) {

                            val r = (px ushr 16) and 255

                            val g = (px ushr 8) and 255

                            val b = px and 255

                            rowBuf[x] = (
                                (sa shl 24) or
                                (
                                    (
                                        r +
                                        (colorR - r) * mixBase
                                    ).roundToInt().coerceIn(0, 255) shl 16
                                ) or
                                (
                                    (
                                        g +
                                        (colorG - g) * mixBase
                                    ).roundToInt().coerceIn(0, 255) shl 8
                                ) or
                                (
                                    b +
                                    (colorB - b) * mixBase
                                ).roundToInt().coerceIn(0, 255)
                            )

                            touched = true
                        }
                    }

                    x++
                }

                if (touched) {

                    out.setPixels(
                        rowBuf, 0, w, 0, y, w, 1
                    )
                }

                y++
            }
        }

        return out
    }
}
