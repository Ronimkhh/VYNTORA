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
    id = "cmyk_halftone_dots",
    name = "CMYK Halftone Dots",
    category = EffectCategory.DRAWING_EDGE,

    description = "Prints the image like a magazine with separate cyan, magenta, yellow and black dot screens.",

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
            "Screen Angle",
            -360f,
            360f,
            0f,
            "°"
        ),

        FloatParam(
            "strength",
            "Strength",
            0f,
            1f,
            0.5f
        ),

        FloatParam(
            "black",
            "Black Boost",
            0f,
            1f,
            0f
        ),

        FloatParam(
            "phase",
            "Phase",
            -1000f,
            1000f,
            0.5f
        ),

        FloatParam(
            "softness",
            "Dot Softness",
            0f,
            1f,
            0.15f
        ),

        ColorParam(
            "paper",
            "Paper Color",
            0xFFFFFFFFL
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
    "id": "cmyk_halftone_dots_001",
    "effectId": "cmyk_halftone_dots",
    "displayName": "CMYK Halftone Dots",
    "enabled": true,
    "params": {
        "cell": {
            "kind": "float",
            "value": 10.0
        },
        "angle": {
            "kind": "float",
            "value": 0.0
        },
        "strength": {
            "kind": "float",
            "value": 0.5
        },
        "black": {
            "kind": "float",
            "value": 0.0
        },
        "phase": {
            "kind": "float",
            "value": 0.5
        },
        "softness": {
            "kind": "float",
            "value": 0.15
        },
        "paper": {
            "kind": "color",
            "argb": -1
        },
        "opacity": {
            "kind": "float",
            "value": 1.0
        }
    }
}

*/

// ============================================================
// 3. CMYK HALFTONE DOTS PROCESSOR
// ============================================================
internal object CmykHalftoneDotsEffect {

    private const val REFERENCE_EDGE = 1080f

    private const val TILE_ROWS = 64

    private const val WORK_MAX_EDGE = 256

    // Standard process screen angles in degrees.
    private val SCREEN_ANGLES = floatArrayOf(
        15f, 75f, 0f, 45f
    )

    private class Scratch {

        var work = IntArray(0)

        var cInk = ByteArray(0)

        var mInk = ByteArray(0)

        var yInk = ByteArray(0)

        var kInk = ByteArray(0)

        var tileIn = IntArray(0)

        var tileOut = IntArray(0)

        fun ensureWork(size: Int) {

            if (work.size < size) {

                work = IntArray(size)

                cInk = ByteArray(size)

                mInk = ByteArray(size)

                yInk = ByteArray(size)

                kInk = ByteArray(size)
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

            cInk = ByteArray(0)

            mInk = ByteArray(0)

            yInk = ByteArray(0)

            kInk = ByteArray(0)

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

        val globalAngle = pf(
            p, "angle", 0f, -360f, 360f
        )

        val strength = pf(
            p, "strength", 0.5f, 0f, 1f
        )

        val blackBoost = pf(
            p, "black", 0f, 0f, 1f
        )

        val phase = pf(
            p, "phase", 0.5f, -1000f, 1000f
        )

        val softness = pf(
            p, "softness", 0.15f, 0f, 1f
        )

        val opacity = pf(
            p, "opacity", 1f, 0f, 1f
        )

        val paper = pc(
            c, "paper", 0xFFFFFFFF.toInt()
        )

        if (
            strength <= 0.001f ||
            opacity <= 0.001f
        ) {

            return src
        }

        val paperR = (paper ushr 16) and 255

        val paperG = (paper ushr 8) and 255

        val paperB = paper and 255

        val paperAlphaF = (
            (paper ushr 24) and 255
        ) / 255f

        val gain = strength * 2f

        val kBoost = 1f + 1.5f * blackBoost

        val cx = w * 0.5f

        val cy = h * 0.5f

        val invCell = 1f / cellPx

        val maxDotR = cellPx * 0.72f

        val softPx = (
            0.5f + softness * cellPx * 0.35f
        ).coerceAtLeast(0.25f)

        val invSoft = 1f / softPx

        // Precomputed per-screen rotation.
        val cs = FloatArray(4)

        val sn = FloatArray(4)

        var s = 0

        while (s < 4) {

            val rad = (
                SCREEN_ANGLES[s] + globalAngle
            ) * Math.PI / 180.0

            cs[s] = cos(rad).toFloat()

            sn[s] = sin(rad).toFloat()

            s++
        }

        // 1) Work bitmap + CMYK ink maps.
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

        val cInk = scratch.cInk

        val mInk = scratch.mInk

        val yInk = scratch.yInk

        val kInk = scratch.kInk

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

        var i = 0

        val workCount = ww * wh

        while (i < workCount) {

            val px = workPixels[i]

            val a = px ushr 24

            if (a == 0) {

                cInk[i] = 0

                mInk[i] = 0

                yInk[i] = 0

                kInk[i] = 0

                i++

                continue
            }

            val rN = ((px ushr 16) and 255) / 255f

            val gN = ((px ushr 8) and 255) / 255f

            val bN = (px and 255) / 255f

            val maxC = max(rN, max(gN, bN))

            var k = 1f - maxC

            var cAmt = 0f

            var mAmt = 0f

            var yAmt = 0f

            if (k < 0.9995f) {

                val inv = 1f / (1f - k)

                cAmt = (
                    (1f - rN - k) * inv
                ).coerceIn(0f, 1f)

                mAmt = (
                    (1f - gN - k) * inv
                ).coerceIn(0f, 1f)

                yAmt = (
                    (1f - bN - k) * inv
                ).coerceIn(0f, 1f)
            }

            k = (k * kBoost).coerceIn(0f, 1f)

            cInk[i] = (
                cAmt * 255f
            ).roundToInt().coerceIn(0, 255).toByte()

            mInk[i] = (
                mAmt * 255f
            ).roundToInt().coerceIn(0, 255).toByte()

            yInk[i] = (
                yAmt * 255f
            ).roundToInt().coerceIn(0, 255).toByte()

            kInk[i] = (
                k * 255f
            ).roundToInt().coerceIn(0, 255).toByte()

            i++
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

        val dots = FloatArray(4)

        // 2) Four halftone screens per pixel.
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

                    dots[0] = 0f

                    dots[1] = 0f

                    dots[2] = 0f

                    dots[3] = 0f

                    var sc = 0

                    while (sc < 4) {

                        val ca = cs[sc]

                        val sa = sn[sc]

                        val u = dx * ca + dy * sa

                        val v = -dx * sa + dy * ca

                        val cu = u * invCell + phase

                        val cv = v * invCell + phase

                        val iu = floor(cu).toInt()

                        val iv = floor(cv).toInt()

                        val fu = cu - iu - 0.5f

                        val fv = cv - iv - 0.5f

                        val dist2 = (
                            fu * fu + fv * fv
                        ) * cellPx * cellPx

                        // Cell centre in image space.
                        val uc = (
                            iu + 0.5f - phase
                        ) * cellPx

                        val vc = (
                            iv + 0.5f - phase
                        ) * cellPx

                        val sx = cx + uc * ca - vc * sa

                        val sy = cy + uc * sa + vc * ca

                        val wx = (
                            sx * scaleX
                        ).toInt().coerceIn(0, ww - 1)

                        val wy = (
                            sy * scaleY
                        ).toInt().coerceIn(0, wh - 1)

                        val idx = wy * ww + wx

                        val inkByte: Int = when (sc) {

                            0 -> cInk[idx].toInt() and 255

                            1 -> mInk[idx].toInt() and 255

                            2 -> yInk[idx].toInt() and 255

                            else -> kInk[idx].toInt() and 255
                        }

                        if (inkByte > 0) {

                            val cover = (
                                (inkByte / 255f) * gain
                            ).coerceIn(0f, 1f)

                            if (cover > 0.0005f) {

                                val dotR = (
                                    maxDotR * sqrt(cover)
                                )

                                val dist = sqrt(dist2)

                                dots[sc] = smoothStep01(
                                    (
                                        dotR - dist
                                    ) * invSoft + 0.5f
                                )
                            }
                        }

                        sc++
                    }

                    // Subtractive over paper.
                    val dC = dots[0]

                    val dM = dots[1]

                    val dY = dots[2]

                    val dK = dots[3]

                    val keepK = 1f - dK

                    val resR = (
                        paperR * (1f - dC) * keepK
                    ).roundToInt().coerceIn(0, 255)

                    val resG = (
                        paperG * (1f - dM) * keepK
                    ).roundToInt().coerceIn(0, 255)

                    val resB = (
                        paperB * (1f - dY) * keepK
                    ).roundToInt().coerceIn(0, 255)

                    val resAf = (
                        srcA / 255f
                    ) * paperAlphaF

                    val resA = (
                        resAf * 255f
                    ).roundToInt().coerceIn(0, 255)

                    if (opacity < 0.999f) {

                        val sa = srcA / 255f

                        val outAf = sa + (
                            resAf - sa
                        ) * opacity

                        if (outAf <= 0.0005f) {

                            tileOut[outBase + x] = 0

                        } else {

                            val inv = 1f / outAf

                            val sR = (sp ushr 16) and 255

                            val sG = (sp ushr 8) and 255

                            val sB = sp and 255

                            val mixR = (
                                sR * sa +
                                (resR * resAf - sR * sa) * opacity
                            ) * inv

                            val mixG = (
                                sG * sa +
                                (resG * resAf - sG * sa) * opacity
                            ) * inv

                            val mixB = (
                                sB * sa +
                                (resB * resAf - sB * sa) * opacity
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
