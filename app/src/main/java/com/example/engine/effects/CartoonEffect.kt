package com.example.engine.effects

import android.graphics.Bitmap
import kotlin.math.abs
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
    id = "cartoon",
    name = "Cartoon",
    category = EffectCategory.DRAWING_EDGE,

    description = "Flattens colors into smooth flat bands and draws ink outlines along sharp edges. Strength sets how many edges get an outline.",

    params = listOf(

        FloatParam(
            "strength",
            "Strength",
            0f,
            100f,
            20f,
            "%"
        ),

        ColorParam(
            "color",
            "Outline Color",
            0xFF000000L
        ),

        FloatParam(
            "levels",
            "Color Levels",
            2f,
            16f,
            6f
        ),

        FloatParam(
            "smoothness",
            "Smoothness",
            0f,
            12f,
            2f,
            "px"
        ),

        FloatParam(
            "line_width",
            "Line Width",
            0.5f,
            8f,
            1.5f,
            "px"
        ),

        FloatParam(
            "softness",
            "Line Softness",
            0f,
            1f,
            0.35f
        ),

        FloatParam(
            "opacity",
            "Opacity",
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
    "id": "cartoon_001",
    "effectId": "cartoon",
    "displayName": "Cartoon",
    "enabled": true,
    "params": {
        "strength": {
            "kind": "float",
            "value": 20.0
        },
        "color": {
            "kind": "color",
            "argb": -16777216
        },
        "levels": {
            "kind": "float",
            "value": 6.0
        },
        "smoothness": {
            "kind": "float",
            "value": 2.0
        },
        "line_width": {
            "kind": "float",
            "value": 1.5
        },
        "softness": {
            "kind": "float",
            "value": 0.35
        },
        "opacity": {
            "kind": "float",
            "value": 1.0
        }
    }
}

*/

// ============================================================
// 3. CARTOON PROCESSOR
// ============================================================
internal object CartoonEffect {

    private const val TILE_ROWS = 48

    private const val REFERENCE_EDGE = 1080f

    private class Scratch {

        var readBuf = IntArray(0)

        var hBlur = IntArray(0)

        var vBlur = IntArray(0)

        var quant = IntArray(0)

        var luma = IntArray(0)

        var edgeH = IntArray(0)

        var edgeD = IntArray(0)

        var rowOut = IntArray(0)

        val lut = IntArray(256)

        var lutLevels = -1

        fun ensure(
            readSize: Int,
            hBlurSize: Int,
            vBlurSize: Int,
            vCount: Int,
            edgeSize: Int,
            rowOutSize: Int
        ) {

            if (readBuf.size < readSize) {

                readBuf = IntArray(readSize)

                hBlur = IntArray(hBlurSize)
            }

            if (vBlur.size < vBlurSize) {

                vBlur = IntArray(vBlurSize)

                quant = IntArray(vBlurSize)

                luma = IntArray(vBlurSize)
            }

            if (edgeH.size < edgeSize) {

                edgeH = IntArray(edgeSize)

                edgeD = IntArray(edgeSize)
            }

            if (rowOut.size < rowOutSize) {

                rowOut = IntArray(rowOutSize)
            }
        }

        fun updateLut(levels: Int) {

            if (lutLevels == levels) {

                return
            }

            lutLevels = levels

            val last = levels - 1

            var i = 0

            while (i < 256) {

                val band = (i * levels) / 256

                lut[i] = (
                    band * 255 / last
                ).coerceIn(0, 255)

                i++
            }
        }

        fun release() {

            readBuf = IntArray(0)

            hBlur = IntArray(0)

            vBlur = IntArray(0)

            quant = IntArray(0)

            luma = IntArray(0)

            edgeH = IntArray(0)

            edgeD = IntArray(0)

            rowOut = IntArray(0)

            lutLevels = -1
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

        val strength = pf(
            p, "strength", 20f, 0f, 100f
        )

        val levels = pf(
            p, "levels", 6f, 2f, 16f
        ).roundToInt().coerceIn(2, 16)

        val smoothness = pf(
            p, "smoothness", 2f, 0f, 12f
        )

        val lineWidth = pf(
            p, "line_width", 1.5f, 0.5f, 8f
        )

        val softness = pf(
            p, "softness", 0.35f, 0f, 1f
        )

        val opacity = pf(
            p, "opacity", 1f, 0f, 1f
        )

        if (opacity <= 0.0001f) {

            return src
        }

        val width = src.width

        val height = src.height

        val longestEdge = max(width, height)

        val refScale = (
            longestEdge / REFERENCE_EDGE
        ).coerceAtLeast(0.25f)

        val radius = ceil(
            smoothness * refScale
        ).toInt().coerceIn(0, 16)

        val linePx = max(
            1f,
            lineWidth * refScale
        )

        val dil = (
            (linePx - 1f) * 0.5f
        ).roundToInt().coerceIn(0, 6)

        val outline = pc(
            c, "color", 0xFF000000.toInt()
        )

        val outR = (outline ushr 16) and 255

        val outG = (outline ushr 8) and 255

        val outB = outline and 255

        val s01 = strength / 100f

        val outlinesEnabled = strength > 0.001f

        val edgeThreshold = (
            18f + 290f * (1f - s01) * (1f - s01)
        )

        val knee = (
            18f + softness * 110f
        ).coerceAtLeast(1f)

        val loEdge = edgeThreshold - knee

        val hiEdge = edgeThreshold + knee

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        scratch.updateLut(levels)

        val lut = scratch.lut

        val w = width

        val win = radius * 2 + 1

        val out = Bitmap.createBitmap(
            w,
            height,
            Bitmap.Config.ARGB_8888
        )

        out.density = src.density

        var y0 = 0

        while (y0 < height) {

            val y1 = min(height, y0 + TILE_ROWS)

            val bandH = y1 - y0

            val edgeCount = bandH + 2 * dil

            val vCount = edgeCount + 2

            val rCount = vCount + 2 * radius

            val vStart = y0 - dil - 1

            scratch.ensure(
                readSize = rCount * w,
                hBlurSize = rCount * w,
                vBlurSize = vCount * w,
                vCount = vCount,
                edgeSize = edgeCount * w,
                rowOutSize = bandH * w
            )

            val readBuf = scratch.readBuf

            val hBlur = scratch.hBlur

            // 1) Read logical rows (clamped) with vertical halo.
            var k = 0

            while (k < rCount) {

                val logicalY = vStart - radius + k

                val sy = logicalY.coerceIn(0, height - 1)

                src.getPixels(
                    readBuf,
                    k * w,
                    w,
                    0,
                    sy,
                    w,
                    1
                )

                // Convert this row to premultiplied ARGB in place.
                val base = k * w

                var x = 0

                while (x < w) {

                    val px = readBuf[base + x]

                    val a = px ushr 24

                    if (a == 0) {

                        readBuf[base + x] = 0

                    } else if (a < 255) {

                        val pr = (
                            ((px ushr 16) and 255) * a
                        ) / 255

                        val pg = (
                            ((px ushr 8) and 255) * a
                        ) / 255

                        val pb = (
                            (px and 255) * a
                        ) / 255

                        readBuf[base + x] = (
                            (a shl 24) or
                            (pr shl 16) or
                            (pg shl 8) or
                            pb
                        )
                    }

                    x++
                }

                k++
            }

            // 2) Horizontal box blur (edge-clamped sliding window).
            k = 0

            while (k < rCount) {

                val base = k * w

                if (radius == 0) {

                    System.arraycopy(
                        readBuf, base, hBlur, base, w
                    )

                } else {

                    var sa = 0

                    var sr = 0

                    var sg = 0

                    var sb = 0

                    var i = -radius

                    while (i <= radius) {

                        val cx = i.coerceIn(0, w - 1)

                        val px = readBuf[base + cx]

                        sa += px ushr 24

                        sr += (px ushr 16) and 255

                        sg += (px ushr 8) and 255

                        sb += px and 255

                        i++
                    }

                    var x = 0

                    while (x < w) {

                        hBlur[base + x] = (
                            ((sa / win) shl 24) or
                            ((sr / win) shl 16) or
                            ((sg / win) shl 8) or
                            (sb / win)
                        )

                        val addX = (
                            x + radius + 1
                        ).coerceIn(0, w - 1)

                        val remX = (
                            x - radius
                        ).coerceIn(0, w - 1)

                        val add = readBuf[base + addX]

                        val rem = readBuf[base + remX]

                        sa += (
                            (add ushr 24) - (rem ushr 24)
                        )

                        sr += (
                            ((add ushr 16) and 255) -
                            ((rem ushr 16) and 255)
                        )

                        sg += (
                            ((add ushr 8) and 255) -
                            ((rem ushr 8) and 255)
                        )

                        sb += (
                            (add and 255) - (rem and 255)
                        )

                        x++
                    }
                }

                k++
            }

            // 3) Vertical box blur into vBlur (vCount rows).
            val vBlur = scratch.vBlur

            if (radius == 0) {

                System.arraycopy(
                    hBlur, 0, vBlur, 0, vCount * w
                )

            } else {

                var x = 0

                while (x < w) {

                    var sa = 0

                    var sr = 0

                    var sg = 0

                    var sb = 0

                    var row = 0

                    while (row < win) {

                        val px = hBlur[row * w + x]

                        sa += px ushr 24

                        sr += (px ushr 16) and 255

                        sg += (px ushr 8) and 255

                        sb += px and 255

                        row++
                    }

                    var qy = 0

                    while (qy < vCount) {

                        vBlur[qy * w + x] = (
                            ((sa / win) shl 24) or
                            ((sr / win) shl 16) or
                            ((sg / win) shl 8) or
                            (sb / win)
                        )

                        val addRow = qy + win

                        if (addRow < rCount) {

                            val add = hBlur[addRow * w + x]

                            val rem = hBlur[qy * w + x]

                            sa += (
                                (add ushr 24) - (rem ushr 24)
                            )

                            sr += (
                                ((add ushr 16) and 255) -
                                ((rem ushr 16) and 255)
                            )

                            sg += (
                                ((add ushr 8) and 255) -
                                ((rem ushr 8) and 255)
                            )

                            sb += (
                                (add and 255) - (rem and 255)
                            )
                        }

                        qy++
                    }

                    x++
                }
            }

            // 4) Un-premultiply + quantize + alpha-weighted luma.
            val quant = scratch.quant

            val luma = scratch.luma

            var idx = 0

            val total = vCount * w

            while (idx < total) {

                val px = vBlur[idx]

                val a = px ushr 24

                if (a == 0) {

                    quant[idx] = 0

                    luma[idx] = 0

                } else {

                    var r = (
                        ((px ushr 16) and 255) * 255
                    ) / a

                    var g = (
                        ((px ushr 8) and 255) * 255
                    ) / a

                    var b = (
                        (px and 255) * 255
                    ) / a

                    if (r > 255) r = 255

                    if (g > 255) g = 255

                    if (b > 255) b = 255

                    val qr = lut[r]

                    val qg = lut[g]

                    val qb = lut[b]

                    quant[idx] = (
                        (a shl 24) or
                        (qr shl 16) or
                        (qg shl 8) or
                        qb
                    )

                    val lum = (
                        77 * qr + 150 * qg + 29 * qb
                    ) ushr 8

                    luma[idx] = lum * a / 255
                }

                idx++
            }

            // 5) Sobel magnitude on quantized luminance (edge rows).
            val edgeH = scratch.edgeH

            val edgeD = scratch.edgeD

            var e = 0

            while (e < edgeCount) {

                val r0 = e * w

                val r1 = (e + 1) * w

                val r2 = (e + 2) * w

                val eBase = e * w

                var x = 0

                while (x < w) {

                    val xm = if (x > 0) x - 1 else 0

                    val xp = if (x < w - 1) x + 1 else w - 1

                    val a = luma[r0 + xm]

                    val b = luma[r0 + x]

                    val c2 = luma[r0 + xp]

                    val d = luma[r1 + xm]

                    val f = luma[r1 + xp]

                    val g2 = luma[r2 + xm]

                    val h2 = luma[r2 + x]

                    val i2 = luma[r2 + xp]

                    val gx = (
                        c2 + 2 * f + i2
                    ) - (
                        a + 2 * d + g2
                    )

                    val gy = (
                        g2 + 2 * h2 + i2
                    ) - (
                        a + 2 * b + c2
                    )

                    val mag = (
                        abs(gx) + abs(gy)
                    ).coerceAtMost(1020)

                    var ea = 0

                    if (outlinesEnabled && mag > loEdge) {

                        ea = (
                            smoothStep01(
                                (mag - loEdge) / (hiEdge - loEdge)
                            ) * 255f
                        ).roundToInt().coerceIn(0, 255)
                    }

                    edgeH[eBase + x] = ea

                    x++
                }

                e++
            }

            // 6) Horizontal max-dilation by outline radius.
            if (dil == 0) {

                System.arraycopy(
                    edgeH, 0, edgeD, 0, edgeCount * w
                )

            } else {

                var row = 0

                while (row < edgeCount) {

                    val base = row * w

                    var x = 0

                    while (x < w) {

                        val xLo = (x - dil).coerceAtLeast(0)

                        val xHi = (x + dil).coerceAtMost(w - 1)

                        var m = 0

                        var kx = xLo

                        while (kx <= xHi) {

                            val v = edgeH[base + kx]

                            if (v > m) m = v

                            kx++
                        }

                        edgeD[base + x] = m

                        x++
                    }

                    row++
                }
            }

            // 7) Compose outline + opacity mix + write band rows.
            val rowOut = scratch.rowOut

            var j = 0

            while (j < bandH) {

                val outBase = j * w

                val qBase = (j + dil + 1) * w

                val srcBase = (
                    j + dil + 1 + radius
                ) * w

                val eFirst = j

                val eLast = (
                    j + 2 * dil
                ).coerceAtMost(edgeCount - 1)

                var x = 0

                while (x < w) {

                    val qp = quant[qBase + x]

                    val a = qp ushr 24

                    if (a == 0) {

                        rowOut[outBase + x] = 0

                    } else {

                        var rr = (qp ushr 16) and 255

                        var gg = (qp ushr 8) and 255

                        var bb = qp and 255

                        // Vertical dilation of edge alpha.
                        var ea = 0

                        if (dil == 0) {

                            ea = edgeD[eFirst * w + x]

                        } else {

                            var er = eFirst

                            while (er <= eLast) {

                                val v = edgeD[er * w + x]

                                if (v > ea) ea = v

                                er++
                            }
                        }

                        if (ea > 0) {

                            rr += (
                                (outR - rr) * ea + 128
                            ) shr 8

                            gg += (
                                (outG - gg) * ea + 128
                            ) shr 8

                            bb += (
                                (outB - bb) * ea + 128
                            ) shr 8

                            rr = rr.coerceIn(0, 255)

                            gg = gg.coerceIn(0, 255)

                            bb = bb.coerceIn(0, 255)
                        }

                        if (opacity < 0.999f) {

                            val sp = readBuf[srcBase + x]

                            val sa = sp ushr 24

                            if (sa > 0) {

                                val oa = if (sa == 255) {

                                    sp

                                } else {

                                    val ppx = sp

                                    val or = min(
                                        255,
                                        ((ppx ushr 16) and 255) * 255 / sa
                                    )

                                    val og = min(
                                        255,
                                        ((ppx ushr 8) and 255) * 255 / sa
                                    )

                                    val ob = min(
                                        255,
                                        (ppx and 255) * 255 / sa
                                    )

                                    (or shl 16) or (
                                        og shl 8
                                    ) or ob
                                }

                                val or = (oa ushr 16) and 255

                                val og = (oa ushr 8) and 255

                                val ob = oa and 255

                                rr = (
                                    or + (rr - or) * opacity
                                ).roundToInt().coerceIn(0, 255)

                                gg = (
                                    og + (gg - og) * opacity
                                ).roundToInt().coerceIn(0, 255)

                                bb = (
                                    ob + (bb - ob) * opacity
                                ).roundToInt().coerceIn(0, 255)
                            }
                        }

                        rowOut[outBase + x] = (
                            (a shl 24) or
                            (rr shl 16) or
                            (gg shl 8) or
                            bb
                        )
                    }

                    x++
                }

                j++
            }

            out.setPixels(
                rowOut,
                0,
                w,
                0,
                y0,
                w,
                bandH
            )

            y0 += TILE_ROWS
        }

        return out
    }
}
