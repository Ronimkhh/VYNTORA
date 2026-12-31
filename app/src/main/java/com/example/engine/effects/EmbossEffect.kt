package com.example.engine.effects

import android.graphics.Bitmap
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// ============================================================
// 1. EFFECT CATALOG DEFINITION
// Add to EffectCatalogPart1.kt or EffectCatalogPart2.kt
// ============================================================
/*

EffectDefinition(
    id = "emboss",
    name = "Emboss",
    category = EffectCategory.DRAWING_EDGE,

    description = "Adds a raised or lowered relief look using luminance gradients along a fixed light angle.",

    params = listOf(

        FloatParam(
            "angle",
            "Angle",
            0f,
            360f,
            45f,
            "°"
        ),

        FloatParam(
            "strength",
            "Strength",
            0f,
            4f,
            1f
        ),

        FloatParam(
            "depth",
            "Depth",
            0.5f,
            32f,
            3f,
            "px"
        ),

        BoolParam(
            "preserve_color",
            "Preserve Color",
            false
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
    "id": "emboss_001",
    "effectId": "emboss",
    "displayName": "Emboss",
    "enabled": true,
    "params": {
        "angle": {
            "kind": "float",
            "value": 45.0
        },
        "strength": {
            "kind": "float",
            "value": 1.0
        },
        "depth": {
            "kind": "float",
            "value": 3.0
        },
        "preserve_color": {
            "kind": "bool",
            "value": false
        },
        "opacity": {
            "kind": "float",
            "value": 1.0
        }
    }
}

*/

// ============================================================
// 3. EMBOSS PROCESSOR
// ============================================================
internal object EmbossEffect {

    private const val TILE_ROWS = 64

    private const val REFERENCE_EDGE = 1080f

    private class Scratch {

        var pixels = IntArray(0)

        var luma = IntArray(0)

        var rowOut = IntArray(0)

        fun ensure(
            tilePixels: Int,
            tileLuma: Int,
            outSize: Int
        ) {

            if (pixels.size < tilePixels) {

                pixels = IntArray(tilePixels)

                luma = IntArray(tileLuma)
            }

            if (rowOut.size < outSize) {

                rowOut = IntArray(outSize)
            }
        }

        fun release() {

            pixels = IntArray(0)

            luma = IntArray(0)

            rowOut = IntArray(0)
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

    private fun pb(
        b: Map<String, Boolean>,
        key: String,
        def: Boolean
    ): Boolean {

        return b[key] ?: def
    }

    private fun bilinearLuma(
        luma: IntArray,
        tileW: Int,
        tileRows: Int,
        logicalTop: Int,
        imgW: Int,
        imgH: Int,
        sx: Float,
        sy: Float
    ): Float {

        val cx = sx.coerceIn(0f, imgW - 1f)

        val cy = sy.coerceIn(0f, imgH - 1f)

        val x0 = floor(cx).toInt()

        val y0 = floor(cy).toInt()

        val x1 = if (x0 < imgW - 1) x0 + 1 else x0

        val y1 = if (y0 < imgH - 1) y0 + 1 else y0

        val fx = cx - x0

        val fy = cy - y0

        val r0 = (y0 - logicalTop) * tileW

        val r1 = (y1 - logicalTop) * tileW

        val l00 = luma[r0 + x0]

        val l10 = luma[r0 + x1]

        val l01 = luma[r1 + x0]

        val l11 = luma[r1 + x1]

        val top = l00 + (l10 - l00) * fx

        val bot = l01 + (l11 - l01) * fx

        return top + (bot - top) * fy
    }

    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        b: Map<String, Boolean>
    ): Bitmap {

        if (
            src.isRecycled ||
            src.width <= 0 ||
            src.height <= 0
        ) {

            return src
        }

        val angle = pf(
            p, "angle", 45f, 0f, 360f
        )

        val strength = pf(
            p, "strength", 1f, 0f, 4f
        )

        val depth = pf(
            p, "depth", 3f, 0.5f, 32f
        )

        val opacity = pf(
            p, "opacity", 1f, 0f, 1f
        )

        val preserveColor = pb(
            b, "preserve_color", false
        )

        if (
            strength <= 0.001f ||
            opacity <= 0.001f
        ) {

            return src
        }

        val w = src.width

        val h = src.height

        val refScale = (
            max(w, h) / REFERENCE_EDGE
        ).coerceAtLeast(0.25f)

        val depthPx = (
            depth * refScale
        ).coerceAtLeast(0.5f)

        // Light direction: 0° = from right, 90° = from top
        // (counter-clockwise, screen y is down).
        val rad = angle * Math.PI / 180.0

        val vx = (cos(rad) * depthPx).toFloat()

        val vy = (-sin(rad) * depthPx).toFloat()

        val halo = ceil(depthPx).toInt() + 2

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        val out = Bitmap.createBitmap(
            w, h, Bitmap.Config.ARGB_8888
        )

        out.density = src.density

        var y0 = 0

        while (y0 < h) {

            val y1 = min(h, y0 + TILE_ROWS)

            val bandH = y1 - y0

            val rows = bandH + 2 * halo

            val logicalTop = y0 - halo

            scratch.ensure(
                tilePixels = rows * w,
                tileLuma = rows * w,
                outSize = bandH * w
            )

            val tile = scratch.pixels

            val luma = scratch.luma

            // 1) Load tile rows (edge-clamped) and build luma tile.
            var r = 0

            while (r < rows) {

                val sy = (
                    logicalTop + r
                ).coerceIn(0, h - 1)

                src.getPixels(
                    tile,
                    r * w,
                    w,
                    0,
                    sy,
                    w,
                    1
                )

                val base = r * w

                var x = 0

                while (x < w) {

                    val px = tile[base + x]

                    val a = px ushr 24

                    if (a == 0) {

                        luma[base + x] = 0

                    } else {

                        val yl = (
                            77 * ((px ushr 16) and 255) +
                            150 * ((px ushr 8) and 255) +
                            29 * (px and 255)
                        ) ushr 8

                        luma[base + x] = (
                            yl * a + 127
                        ) / 255
                    }

                    x++
                }

                r++
            }

            // 2) Emboss each pixel in the band.
            val rowOut = scratch.rowOut

            var j = 0

            while (j < bandH) {

                val y = y0 + j

                val outBase = j * w

                val srcBase = (j + halo) * w

                var x = 0

                while (x < w) {

                    val sp = tile[srcBase + x]

                    val sa = sp ushr 24

                    if (sa == 0) {

                        rowOut[outBase + x] = 0

                        x++

                        continue
                    }

                    val lNear = bilinearLuma(
                        luma,
                        w,
                        rows,
                        logicalTop,
                        w,
                        h,
                        x + vx,
                        y + vy
                    )

                    val lFar = bilinearLuma(
                        luma,
                        w,
                        rows,
                        logicalTop,
                        w,
                        h,
                        x - vx,
                        y - vy
                    )

                    val s = (
                        (lNear - lFar) / 255f
                    ) * strength

                    val sr = (sp ushr 16) and 255

                    val sg = (sp ushr 8) and 255

                    val sb = sp and 255

                    var er: Int

                    var eg: Int

                    var eb: Int

                    if (preserveColor) {

                        val f = (
                            1f + s * 0.85f
                        ).coerceIn(0f, 2.2f)

                        er = (
                            sr * f
                        ).roundToInt().coerceIn(0, 255)

                        eg = (
                            sg * f
                        ).roundToInt().coerceIn(0, 255)

                        eb = (
                            sb * f
                        ).roundToInt().coerceIn(0, 255)

                    } else {

                        val gray = (
                            128f + s * 127f
                        ).roundToInt().coerceIn(0, 255)

                        er = gray

                        eg = gray

                        eb = gray
                    }

                    if (opacity < 0.999f) {

                        er = (
                            sr + (er - sr) * opacity
                        ).roundToInt().coerceIn(0, 255)

                        eg = (
                            sg + (eg - sg) * opacity
                        ).roundToInt().coerceIn(0, 255)

                        eb = (
                            sb + (eb - sb) * opacity
                        ).roundToInt().coerceIn(0, 255)
                    }

                    rowOut[outBase + x] = (
                        (sa shl 24) or
                        (er shl 16) or
                        (eg shl 8) or
                        eb
                    )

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
