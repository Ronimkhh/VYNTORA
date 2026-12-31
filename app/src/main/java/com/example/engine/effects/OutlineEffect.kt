package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ============================================================
// 1. EFFECT CATALOG DEFINITION
// Add to EffectCatalogPart1.kt or EffectCatalogPart2.kt
// ============================================================
/*

EffectDefinition(
    id = "outline",
    name = "Outline",
    category = EffectCategory.DRAWING_EDGE,

    description = "Draws a solid outline of Color around the outside of the layer's shape, Width pixels wide.",

    params = listOf(

        FloatParam(
            "radius",
            "Width",
            0f,
            400f,
            5f,
            "px"
        ),

        ColorParam(
            "color",
            "Color",
            0xFF000000L
        ),

        EnumParam(
            "style",
            "Style",
            listOf(
                "Outline",
                "Fill",
                "Bands"
            ),
            "Outline"
        ),

        FloatParam(
            "opacity",
            "Opacity",
            0f,
            1f,
            1f
        ),

        FloatParam(
            "softness",
            "Edge Softness",
            0f,
            1f,
            0.15f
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
    "id": "outline_001",
    "effectId": "outline",
    "displayName": "Outline",
    "enabled": true,
    "params": {
        "radius": {
            "kind": "float",
            "value": 5.0
        },
        "color": {
            "kind": "color",
            "argb": -16777216
        },
        "style": {
            "kind": "enum",
            "value": "Outline"
        },
        "opacity": {
            "kind": "float",
            "value": 1.0
        },
        "softness": {
            "kind": "float",
            "value": 0.15
        }
    }
}

*/

// ============================================================
// 3. OUTLINE PROCESSOR
// ============================================================
internal object OutlineEffect {

    private const val REFERENCE_EDGE = 1080f

    // Distance units: 1024 = 1 pixel. Diagonal step = 1024 * sqrt(2).
    private const val UNIT = 1024
    private const val DIAG = 1448
    private const val INF = 1 shl 29

    private class Scratch {

        var dist = IntArray(0)

        var distIn = IntArray(0)

        var rowBuf = IntArray(0)

        fun ensure(
            pixels: Int,
            width: Int,
            needInner: Boolean
        ) {

            if (dist.size < pixels) {

                dist = IntArray(pixels)
            }

            if (needInner && distIn.size < pixels) {

                distIn = IntArray(pixels)
            }

            if (rowBuf.size < width) {

                rowBuf = IntArray(width)
            }
        }

        fun release() {

            dist = IntArray(0)

            distIn = IntArray(0)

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

    private fun ringCoverage(
        edgeDistancePx: Float,
        widthPx: Float,
        feather: Float
    ): Float {

        if (edgeDistancePx >= widthPx + feather * 0.5f) {

            return 0f
        }

        if (edgeDistancePx <= widthPx - feather * 0.5f) {

            return 1f
        }

        val x = (
            widthPx + feather * 0.5f - edgeDistancePx
        ) / feather

        return smoothStep01(x)
    }

    /**
     * Two-pass 8-neighbour chamfer distance transform.
     * Zero-valued pixels are the sources; INF pixels receive the
     * distance to the nearest source in 1/1024 px units.
     */
    private fun chamfer(
        d: IntArray,
        w: Int,
        h: Int
    ) {

        // Forward pass: left, up-left, up, up-right.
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

        // Backward pass: right, down-right, down, down-left.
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
            p, "radius", 5f, 0f, 400f
        ) * refScale

        // Enum index: 0 = Outline, 1 = Fill, 2 = Bands.
        val style = pf(
            p, "style", 0f, 0f, 2f
        ).roundToInt().coerceIn(0, 2)

        val opacity = pf(
            p, "opacity", 1f, 0f, 1f
        )

        val softness = pf(
            p, "softness", 0.15f, 0f, 1f
        )

        val color = pc(
            c, "color", 0xFF000000.toInt()
        )

        val colorA = (color ushr 24) and 255

        if (
            widthPx <= 0.01f ||
            opacity <= 0.001f ||
            colorA == 0
        ) {

            return src
        }

        val feather = (
            0.75f + softness * widthPx * 0.5f
        ).coerceAtLeast(0.25f)

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        val needInner = style == 2

        val pixels = w * h

        scratch.ensure(
            pixels = pixels,
            width = w,
            needInner = needInner
        )

        val dist = scratch.dist

        val rowBuf = scratch.rowBuf

        val distIn = scratch.distIn

        // 1) Build binary alpha mask into distance arrays.
        var y = 0

        while (y < h) {

            src.getPixels(rowBuf, 0, w, 0, y, w, 1)

            val base = y * w

            var x = 0

            while (x < w) {

                val a = rowBuf[x] ushr 24

                val opaque = a >= 128

                dist[base + x] = if (opaque) {

                    0

                } else {

                    INF
                }

                if (needInner) {

                    distIn[base + x] = if (opaque) {

                        INF

                    } else {

                        0
                    }
                }

                x++
            }

            y++
        }

        // 2) Distance transforms.
        chamfer(dist, w, h)

        if (needInner) {

            chamfer(distIn, w, h)
        }

        // 3) Build the backing layer (outline or expanded fill).
        val under = Bitmap.createBitmap(
            w, h, Bitmap.Config.ARGB_8888
        )

        under.density = src.density

        val rgbMask = color and 0x00FFFFFF

        val baseAlpha = colorA * opacity / 255f

        y = 0

        while (y < h) {

            val base = y * w

            var x = 0

            while (x < w) {

                val d = dist[base + x]

                var cov = 0f

                if (d == 0) {

                    if (style == 1) {

                        cov = 1f
                    }

                } else {

                    val edgeDist = (
                        d.toFloat() / UNIT
                    ) - 0.5f

                    cov = ringCoverage(
                        edgeDist, widthPx, feather
                    )
                }

                if (cov <= 0.0001f) {

                    rowBuf[x] = 0

                } else {

                    val la = (
                        baseAlpha * cov
                    ).roundToInt().coerceIn(0, 255)

                    rowBuf[x] = (
                        (la shl 24) or rgbMask
                    )
                }

                x++
            }

            under.setPixels(
                rowBuf, 0, w, 0, y, w, 1
            )

            y++
        }

        // 4) Composite: backing first, then the untouched source layer.
        val out = Bitmap.createBitmap(
            w, h, Bitmap.Config.ARGB_8888
        )

        out.density = src.density

        val canvas = Canvas(out)

        canvas.drawBitmap(under, 0f, 0f, null)

        canvas.drawBitmap(src, 0f, 0f, null)

        under.recycle()

        // 5) Bands style: matching inner rim drawn over opaque pixels.
        if (needInner) {

            val rimStrength = opacity * (colorA / 255f)

            y = 0

            while (y < h) {

                val base = y * w

                out.getPixels(rowBuf, 0, w, 0, y, w, 1)

                var x = 0

                while (x < w) {

                    val sa = rowBuf[x] ushr 24

                    if (sa > 0) {

                        val dIn = distIn[base + x]

                        if (dIn > 0) {

                            val edgeDist = (
                                dIn.toFloat() / UNIT
                            ) - 0.5f

                            val cov = ringCoverage(
                                edgeDist, widthPx, feather
                            )

                            if (cov > 0.0001f) {

                                val px = rowBuf[x]

                                var r = ((px ushr 16) and 255).toFloat()

                                var g = ((px ushr 8) and 255).toFloat()

                                var b = (px and 255).toFloat()

                                val mix = (
                                    cov * rimStrength
                                ).coerceIn(0f, 1f)

                                r += (
                                    (color ushr 16 and 255) - r
                                ) * mix

                                g += (
                                    (color ushr 8 and 255) - g
                                ) * mix

                                b += (
                                    (color and 255) - b
                                ) * mix

                                rowBuf[x] = (
                                    (sa shl 24) or
                                    (r.roundToInt().coerceIn(0, 255) shl 16) or
                                    (g.roundToInt().coerceIn(0, 255) shl 8) or
                                    b.roundToInt().coerceIn(0, 255)
                                )
                            }
                        }
                    }

                    x++
                }

                out.setPixels(rowBuf, 0, w, 0, y, w, 1)

                y++
            }
        }

        return out
    }
}
