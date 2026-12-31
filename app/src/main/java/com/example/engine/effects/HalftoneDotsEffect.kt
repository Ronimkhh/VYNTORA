package com.example.engine.effects

import android.graphics.Bitmap
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ============================================================
// 1. EFFECT CATALOG DEFINITION
// Add to EffectCatalogPart1.kt or EffectCatalogPart2.kt
// ============================================================
/*

EffectDefinition(
    id = "halftone_dots",
    name = "Halftone Dots",
    category = EffectCategory.DRAWING_EDGE,

    description = "Rebuilds the image from printer dots on a rotated grid; the darker the area, the bigger the dot.",

    params = listOf(

        FloatParam(
            "cell",
            "Cell Size",
            2f,
            200f,
            10f,
            "px"
        ),

        FloatParam(
            "angle",
            "Angle",
            -360f,
            360f,
            45f,
            "°"
        ),

        BoolParam(
            "colored",
            "Source Color Dots",
            true
        ),

        ColorParam(
            "ink",
            "Ink Color",
            0xFF103152L
        ),

        ColorParam(
            "paper",
            "Paper Color",
            0xFFFCECDAL
        ),

        FloatParam(
            "strength",
            "Strength",
            0f,
            1f,
            0.5f
        ),

        FloatParam(
            "phase",
            "Phase",
            -1000f,
            1000f,
            0.5f
        ),

        FloatParam(
            "contrast",
            "Contrast",
            0.25f,
            4f,
            1f
        ),

        FloatParam(
            "softness",
            "Dot Softness",
            0f,
            1f,
            0.15f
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
    "id": "halftone_dots_001",
    "effectId": "halftone_dots",
    "displayName": "Halftone Dots",
    "enabled": true,
    "params": {
        "cell": {
            "kind": "float",
            "value": 10.0
        },
        "angle": {
            "kind": "float",
            "value": 45.0
        },
        "colored": {
            "kind": "bool",
            "value": true
        },
        "ink": {
            "kind": "color",
            "argb": -15716014
        },
        "paper": {
            "kind": "color",
            "argb": -201510
        },
        "strength": {
            "kind": "float",
            "value": 0.5
        },
        "phase": {
            "kind": "float",
            "value": 0.5
        },
        "contrast": {
            "kind": "float",
            "value": 1.0
        },
        "softness": {
            "kind": "float",
            "value": 0.15
        },
        "opacity": {
            "kind": "float",
            "value": 1.0
        }
    }
}

*/

// ============================================================
// 3. HALFTONE DOTS PROCESSOR
// ============================================================
internal object HalftoneDotsEffect {

    private const val REFERENCE_EDGE = 1080f

    private const val TILE_ROWS = 64

    private const val WORK_MAX_EDGE = 256

    private class Scratch {

        var work = IntArray(0)

        var tileIn = IntArray(0)

        var tileOut = IntArray(0)

        fun ensureWork(size: Int) {

            if (work.size < size) {

                work = IntArray(size)
            }
        }

        fun ensureTiles(size: Int) {

            if (tileIn.size < size) {

                tileIn = IntArray(size)

                tileOut = IntArray(size)
            }
        }

        fun release() {

            work = IntArray(0)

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

        val cellPx = max(
            1f,
            pf(p, "cell", 10f, 2f, 200f) * refScale
        )

        val angle = pf(
            p, "angle", 45f, -360f, 360f
        )

        val colored = pb(
            b, "colored", true
        )

        val ink = pc(
            c, "ink", 0xFF103152.toInt()
        )

        val paper = pc(
            c, "paper", 0xFFFCECDA.toInt()
        )

        val strength = pf(
            p, "strength", 0.5f, 0f, 1f
        )

        val phase = pf(
            p, "phase", 0.5f, -1000f, 1000f
        )

        val contrast = pf(
            p, "contrast", 1f, 0.25f, 4f
        )

        val softness = pf(
            p, "softness", 0.15f, 0f, 1f
        )

        val opacity = pf(
            p, "opacity", 1f, 0f, 1f
        )

        if (
            strength <= 0.001f ||
            opacity <= 0.001f
        ) {

            return src
        }

        val inkR = (ink ushr 16) and 255

        val inkG = (ink ushr 8) and 255

        val inkB = ink and 255

        val inkAlphaF = ((ink ushr 24) and 255) / 255f

        val paperR = (paper ushr 16) and 255

        val paperG = (paper ushr 8) and 255

        val paperB = paper and 255

        val paperAlphaF = ((paper ushr 24) and 255) / 255f

        val gain = strength * 2f

        val rad = angle * Math.PI / 180.0

        val cosA = cos(rad).toFloat()

        val sinA = sin(rad).toFloat()

        val cx = w * 0.5f

        val cy = h * 0.5f

        val invCell = 1f / cellPx

        val maxDotR = cellPx * 0.72f

        val softPx = (
            0.5f + softness * cellPx * 0.35f
        ).coerceAtLeast(0.25f)

        val invSoft = 1f / softPx

        // 1) Small work bitmap for per-cell tone / colour sampling.
        val workScale = min(
            1f,
            WORK_MAX_EDGE.toFloat() / max(w, h)
        )

        val ww = max(
            1, (w * workScale).roundToInt()
        )

        val wh = max(
            1, (h * workScale).roundToInt()
        )

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        scratch.ensureWork(ww * wh)

        val workPixels = scratch.work

        val scaled = if (ww == w && wh == h) {

            src

        } else {

            Bitmap.createScaledBitmap(
                src, ww, wh, true
            )
        }

        scaled.getPixels(
            workPixels, 0, ww, 0, 0, ww, wh
        )

        if (scaled !== src) {

            scaled.recycle()
        }

        val scaleX = ww.toFloat() / w

        val scaleY = wh.toFloat() / h

        val out = Bitmap.createBitmap(
            w, h, Bitmap.Config.ARGB_8888
        )

        out.density = src.density

        val bandCap = min(h, TILE_ROWS) * w

        scratch.ensureTiles(bandCap)

        val tileIn = scratch.tileIn

        val tileOut = scratch.tileOut

        // 2) Per-pixel rotated halftone screen.
        var y0 = 0

        while (y0 < h) {

            val y1 = min(h, y0 + TILE_ROWS)

            val bandH = y1 - y0

            src.getPixels(
                tileIn, 0, w, 0, y0, w, bandH
            )

            var j = 0

            while (j < bandH) {

                val y = y0 + j

                val dy = y - cy

                val outBase = j * w

                var x = 0

                while (x < w) {

                    val sp = tileIn[outBase + x]

                    val srcA = sp ushr 24

                    if (srcA == 0) {

                        tileOut[outBase + x] = 0

                        x++

                        continue
                    }

                    val dx = x - cx

                    val u = dx * cosA + dy * sinA

                    val v = -dx * sinA + dy * cosA

                    val cu = u * invCell + phase

                    val cv = v * invCell + phase

                    val iu = floor(cu).toInt()

                    val iv = floor(cv).toInt()

                    // Cell centre in image space.
                    val uc = (
                        iu + 0.5f - phase
                    ) * cellPx

                    val vc = (
                        iv + 0.5f - phase
                    ) * cellPx

                    val sx = cx + uc * cosA - vc * sinA

                    val sy = cy + uc * sinA + vc * cosA

                    val wx = (
                        sx * scaleX
                    ).toInt().coerceIn(0, ww - 1)

                    val wy = (
                        sy * scaleY
                    ).toInt().coerceIn(0, wh - 1)

                    val wp = workPixels[wy * ww + wx]

                    val wa = wp ushr 24

                    var darkness = 0f

                    if (wa > 0) {

                        val lum = (
                            77 * ((wp ushr 16) and 255) +
                            150 * ((wp ushr 8) and 255) +
                            29 * (wp and 255)
                        ) ushr 8

                        val luma = lum * wa / 255

                        darkness = 1f - luma / 255f
                    }

                    val d = (
                        (darkness - 0.5f) * contrast + 0.5f
                    ).coerceIn(0f, 1f)

                    val cover = (
                        d * gain
                    ).coerceIn(0f, 1f)

                    var dotCov = 0f

                    if (cover > 0.0005f) {

                        val dotR = (
                            maxDotR * sqrt(cover)
                        )

                        val fu = (
                            cu - floor(cu) - 0.5f
                        ) * cellPx

                        val fv = (
                            cv - floor(cv) - 0.5f
                        ) * cellPx

                        val dist = sqrt(
                            fu * fu + fv * fv
                        )

                        dotCov = smoothStep01(
                            (
                                dotR - dist
                            ) * invSoft + 0.5f
                        )
                    }

                    // Ink colour for this cell.
                    val dr: Int

                    val dg: Int

                    val db: Int

                    if (colored) {

                        dr = (wp ushr 16) and 255

                        dg = (wp ushr 8) and 255

                        db = wp and 255

                    } else {

                        dr = inkR

                        dg = inkG

                        db = inkB
                    }

                    val dotAlphaF = if (colored) {

                        dotCov

                    } else {

                        dotCov * inkAlphaF
                    }

                    // Ink over paper (premultiplied composite).
                    val outA = dotAlphaF +
                        paperAlphaF * (1f - dotAlphaF)

                    var resR = 0

                    var resG = 0

                    var resB = 0

                    var resA = 0

                    if (outA > 0.0005f) {

                        val invA = 1f / outA

                        val pr = (
                            dr * dotAlphaF +
                            paperR * paperAlphaF * (1f - dotAlphaF)
                        ) * invA

                        val pg = (
                            dg * dotAlphaF +
                            paperG * paperAlphaF * (1f - dotAlphaF)
                        ) * invA

                        val pb = (
                            db * dotAlphaF +
                            paperB * paperAlphaF * (1f - dotAlphaF)
                        ) * invA

                        val maskA = srcA / 255f

                        resA = (
                            outA * maskA * 255f
                        ).roundToInt().coerceIn(0, 255)

                        resR = pr.roundToInt().coerceIn(0, 255)

                        resG = pg.roundToInt().coerceIn(0, 255)

                        resB = pb.roundToInt().coerceIn(0, 255)
                    }

                    if (opacity < 0.999f) {

                        // Premultiplied lerp between source and result.
                        val sa = srcA / 255f

                        val ra = resA / 255f

                        val outAf = sa + (ra - sa) * opacity

                        if (outAf <= 0.0005f) {

                            tileOut[outBase + x] = 0

                        } else {

                            val inv = 1f / outAf

                            val sR = (sp ushr 16) and 255

                            val sG = (sp ushr 8) and 255

                            val sB = sp and 255

                            val mixR = (
                                sR * sa +
                                (resR * ra - sR * sa) * opacity
                            ) * inv

                            val mixG = (
                                sG * sa +
                                (resG * ra - sG * sa) * opacity
                            ) * inv

                            val mixB = (
                                sB * sa +
                                (resB * ra - sB * sa) * opacity
                            ) * inv

                            tileOut[outBase + x] = (
                                (
                                    outAf * 255f
                                ).roundToInt().coerceIn(0, 255) shl 24
                            ) or (
                                mixR.roundToInt().coerceIn(0, 255) shl 16
                            ) or (
                                mixG.roundToInt().coerceIn(0, 255) shl 8
                            ) or (
                                mixB.roundToInt().coerceIn(0, 255)
                            )
                        }

                    } else {

                        tileOut[outBase + x] = if (resA == 0) {

                            0

                        } else {

                            (resA shl 24) or
                            (resR shl 16) or
                            (resG shl 8) or
                            resB
                        }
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
