package com.example.engine.effects

import android.graphics.Bitmap
import kotlin.math.abs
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
    id = "halftone_lines",
    name = "Halftone Lines",
    category = EffectCategory.DRAWING_EDGE,

    description = "Draws printer lines whose thickness follows the local darkness.",

    params = listOf(

        FloatParam(
            "cell",
            "Line Spacing",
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

        ColorParam(
            "color1",
            "Line Color",
            0xFF113355L
        ),

        ColorParam(
            "color2",
            "Background Color",
            0xFFFFEEDDL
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
            0f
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
            "Line Softness",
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
    "id": "halftone_lines_001",
    "effectId": "halftone_lines",
    "displayName": "Halftone Lines",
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
        "color1": {
            "kind": "color",
            "argb": -15649963
        },
        "color2": {
            "kind": "color",
            "argb": -4387
        },
        "strength": {
            "kind": "float",
            "value": 0.5
        },
        "phase": {
            "kind": "float",
            "value": 0.0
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
// 3. HALFTONE LINES PROCESSOR
// ============================================================
internal object HalftoneLinesEffect {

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

        val strength = pf(
            p, "strength", 0.5f, 0f, 1f
        )

        val phase = pf(
            p, "phase", 0f, -1000f, 1000f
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

        val lineColor = pc(
            c, "color1", 0xFF113355.toInt()
        )

        val bgColor = pc(
            c, "color2", 0xFFFFEEDD.toInt()
        )

        val lineR = (lineColor ushr 16) and 255

        val lineG = (lineColor ushr 8) and 255

        val lineB = lineColor and 255

        val lineAlphaF = (
            (lineColor ushr 24) and 255
        ) / 255f

        val bgR = (bgColor ushr 16) and 255

        val bgG = (bgColor ushr 8) and 255

        val bgB = bgColor and 255

        val bgAlphaF = (
            (bgColor ushr 24) and 255
        ) / 255f

        val gain = strength * 2f

        val rad = angle * Math.PI / 180.0

        val cosA = cos(rad).toFloat()

        val sinA = sin(rad).toFloat()

        val cx = w * 0.5f

        val cy = h * 0.5f

        val invCell = 1f / cellPx

        val maxHalfW = cellPx * 0.5f

        val softPx = (
            0.5f + softness * cellPx * 0.35f
        ).coerceAtLeast(0.25f)

        val invSoft = 1f / softPx

        // 1) Small work bitmap for tone sampling.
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

        // 2) Per-pixel rotated line screen.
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

                    // u = along the lines, v = across the lines.
                    val u = dx * cosA + dy * sinA

                    val v = -dx * sinA + dy * cosA

                    val cu = v * invCell - phase

                    val k = floor(cu + 0.5f).toInt()

                    val localFromCenter = (
                        cu - k
                    ) * cellPx

                    // Tone is sampled on the band centre line at the
                    // point closest to the current pixel.
                    val vc = (
                        k + phase
                    ) * cellPx

                    val sx = cx + u * cosA - vc * sinA

                    val sy = cy + u * sinA + vc * cosA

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

                    var lineCov = 0f

                    if (cover > 0.0005f) {

                        val halfW = maxHalfW * cover

                        lineCov = smoothStep01(
                            (
                                halfW -
                                abs(localFromCenter)
                            ) * invSoft + 0.5f
                        )
                    }

                    val lineAlphaF = lineCov * lineAlphaF

                    // Line over background.
                    val outA = lineAlphaF +
                        bgAlphaF * (1f - lineAlphaF)

                    var resR = 0

                    var resG = 0

                    var resB = 0

                    var resA = 0

                    if (outA > 0.0005f) {

                        val invA = 1f / outA

                        val pr = (
                            lineR * lineAlphaF +
                            bgR * bgAlphaF * (1f - lineAlphaF)
                        ) * invA

                        val pg = (
                            lineG * lineAlphaF +
                            bgG * bgAlphaF * (1f - lineAlphaF)
                        ) * invA

                        val pb = (
                            lineB * lineAlphaF +
                            bgB * bgAlphaF * (1f - lineAlphaF)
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
