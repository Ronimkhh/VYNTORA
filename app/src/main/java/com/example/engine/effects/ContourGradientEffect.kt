package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

// ============================================================
// 1. EFFECT CATALOG DEFINITION
// Add to EffectCatalogPart1.kt or EffectCatalogPart2.kt
// ============================================================
/*

EffectDefinition(
    id = "contour_gradient",
    name = "Contour Gradient",
    category = EffectCategory.GLOW_LIGHT,

    description = "Draws a two colour gradient halo extending outward from the layer's edges.",

    params = listOf(

        ColorParam(
            "color1",
            "Inner Color",
            0xFFFF3C6EL
        ),

        ColorParam(
            "color2",
            "Outer Color",
            0xFF3CC8FFL
        ),

        FloatParam(
            "blur",
            "Width",
            1f,
            300f,
            25f,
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
            "Core Fill",
            0f,
            1f,
            1f
        ),

        BoolParam(
            "fade",
            "Fade Out",
            false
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
        ),

        FloatParam(
            "power",
            "Falloff",
            0.25f,
            4f,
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
    "id": "contour_gradient_001",
    "effectId": "contour_gradient",
    "displayName": "Contour Gradient",
    "enabled": true,
    "params": {
        "color1": {
            "kind": "color",
            "argb": -50066
        },
        "color2": {
            "kind": "color",
            "argb": -12793601
        },
        "blur": {
            "kind": "float",
            "value": 25.0
        },
        "alpha": {
            "kind": "float",
            "value": 1.0
        },
        "fill": {
            "kind": "float",
            "value": 1.0
        },
        "fade": {
            "kind": "bool",
            "value": false
        },
        "spread": {
            "kind": "enum",
            "value": "Distance"
        },
        "offset": {
            "kind": "float",
            "value": 0.0
        },
        "power": {
            "kind": "float",
            "value": 1.0
        }
    }
}

*/

// ============================================================
// 3. CONTOUR GRADIENT PROCESSOR
// ============================================================
internal object ContourGradientEffect {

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

    private fun pb(
        b: Map<String, Boolean>,
        key: String,
        def: Boolean
    ): Boolean {

        return b[key] ?: def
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
        c: Map<String, Int>,
        b: Map<String, Boolean>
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
            p, "blur", 25f, 1f, 300f
        ) * refScale

        val offsetPx = pf(
            p, "offset", 0f, 0f, 2000f
        ) * refScale

        val alphaParam = pf(
            p, "alpha", 1f, 0f, 1f
        )

        val fill = pf(
            p, "fill", 1f, 0f, 1f
        )

        val fade = pb(
            b, "fade", false
        )

        // Enum index: 0 = Distance (linear), 1 = Blur (smoothstep).
        val spread = pf(
            p, "spread", 0f, 0f, 1f
        ).roundToInt().coerceIn(0, 1)

        val power = pf(
            p, "power", 1f, 0.25f, 4f
        )

        val color1 = pc(
            c, "color1", 0xFFFF3C6E.toInt()
        )

        val color2 = pc(
            c, "color2", 0xFF3CC8FF.toInt()
        )

        val a1 = (color1 ushr 24) and 255

        val a2 = (color2 ushr 24) and 255

        if (
            alphaParam <= 0.001f ||
            widthPx <= 0.01f ||
            (a1 == 0 && a2 == 0)
        ) {

            return src
        }

        val r1 = (color1 ushr 16) and 255

        val g1 = (color1 ushr 8) and 255

        val b1 = color1 and 255

        val r2 = (color2 ushr 16) and 255

        val g2 = (color2 ushr 8) and 255

        val b2 = color2 and 255

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        scratch.ensure(
            pixels = w * h,
            width = w
        )

        val dist = scratch.dist

        val rowBuf = scratch.rowBuf

        // 1) Source silhouette distance field.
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

        chamfer(dist, w, h)

        // 2) Build gradient halo backing bitmap.
        val under = Bitmap.createBitmap(
            w, h, Bitmap.Config.ARGB_8888
        )

        under.density = src.density

        val invWidth = 1f / widthPx

        val aaSpan = 2.5f / widthPx

        val outerLimit = offsetPx + widthPx

        y = 0

        while (y < h) {

            val base = y * w

            var x = 0

            while (x < w) {

                val d = dist[base + x]

                if (d == 0) {

                    rowBuf[x] = 0

                    x++

                    continue

                }

                val edgeDist = (
                    d.toFloat() / UNIT
                ) - 0.5f

                if (edgeDist < offsetPx || edgeDist >= outerLimit) {

                    rowBuf[x] = 0

                    x++

                    continue
                }

                val t = (edgeDist - offsetPx) * invWidth

                val tt = if (spread == 1) {

                    smoothStep01(t)

                } else {

                    t
                }

                var fall = (1f - t).coerceAtLeast(0f).pow(power)

                if (!fade) {

                    fall = fill + (1f - fill) * fall
                }

                // Anti-aliased envelope at both radial boundaries.
                val envIn = (t / aaSpan).coerceIn(0f, 1f)

                val envOut = ((1f - t) / aaSpan).coerceIn(0f, 1f)

                val cover = fall * envIn * envOut

                if (cover <= 0.0005f) {

                    rowBuf[x] = 0

                    x++

                    continue
                }

                val cr = r1 + (r2 - r1) * tt

                val cg = g1 + (g2 - g1) * tt

                val cb = b1 + (b2 - b1) * tt

                val ca = a1 + (a2 - a1) * tt

                val la = (
                    alphaParam *
                    cover *
                    ca
                ).roundToInt().coerceIn(0, 255)

                if (la == 0) {

                    rowBuf[x] = 0

                } else {

                    rowBuf[x] = (
                        (la shl 24) or
                        (cr.roundToInt().coerceIn(0, 255) shl 16) or
                        (cg.roundToInt().coerceIn(0, 255) shl 8) or
                        cb.roundToInt().coerceIn(0, 255)
                    )
                }

                x++
            }

            under.setPixels(
                rowBuf, 0, w, 0, y, w, 1
            )

            y++
        }

        // 3) Composite halo behind the untouched source.
        val out = Bitmap.createBitmap(
            w, h, Bitmap.Config.ARGB_8888
        )

        out.density = src.density

        val canvas = Canvas(out)

        canvas.drawBitmap(under, 0f, 0f, null)

        canvas.drawBitmap(src, 0f, 0f, null)

        under.recycle()

        return out
    }
}
