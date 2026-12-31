package com.example.engine.effects

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// ============================================================
// 1. EFFECT CATALOG DEFINITION
// Add to EffectCatalogPart1.kt or EffectCatalogPart2.kt
// ============================================================
/*

EffectDefinition(
    id = "pixel_tiles",
    name = "Pixel Tiles",
    category = EffectCategory.DRAWING_EDGE,

    description = "Rebuilds the layer from a mosaic of small pixel-pattern tiles chosen by brightness; chaos breaks the grid with random tiles.",

    params = listOf(

        EnumParam(
            "pattern",
            "Pattern",
            listOf(
                "Dots",
                "Rings",
                "Horizontal Lines",
                "Vertical Lines",
                "Diagonal Left",
                "Diagonal Right",
                "Solid",
                "Grunge",
                "Numbers & Letters",
                "High Detail"
            ),
            "Dots"
        ),

        EnumParam(
            "tone",
            "Tone Source",
            listOf(
                "Luminance",
                "Average",
                "Red",
                "Green",
                "Blue"
            ),
            "Luminance"
        ),

        FloatParam(
            "tile",
            "Tile Size",
            2f,
            256f,
            16f,
            "px"
        ),

        FloatParam(
            "detail",
            "Detail",
            2f,
            16f,
            8f
        ),

        FloatParam(
            "levels",
            "Levels",
            2f,
            16f,
            8f
        ),

        FloatParam(
            "brightness",
            "Brightness",
            -1f,
            1f,
            0f
        ),

        FloatParam(
            "contrast",
            "Contrast",
            0f,
            4f,
            1f
        ),

        ColorParam(
            "foreground",
            "Pattern Color",
            0xFFFFFFFFL
        ),

        ColorParam(
            "background",
            "Background Color",
            0xFF000000L
        ),

        BoolParam(
            "original",
            "Use Original Color",
            false
        ),

        BoolParam(
            "transparent",
            "Transparent Background",
            false
        ),

        FloatParam(
            "offset_x",
            "Pattern Offset X",
            -1000f,
            1000f,
            0f,
            "px"
        ),

        FloatParam(
            "offset_y",
            "Pattern Offset Y",
            -1000f,
            1000f,
            0f,
            "px"
        ),

        BoolParam(
            "chaos",
            "Chaos",
            false
        ),

        FloatParam(
            "chaosAmount",
            "Chaos Amount",
            0f,
            1f,
            0.25f
        ),

        FloatParam(
            "seed",
            "Seed",
            0f,
            9999f,
            1f
        ),

        FloatParam(
            "chaosSpeed",
            "Chaos Speed",
            0f,
            30f,
            0f
        ),

        FloatParam(
            "alpha",
            "Mix",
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
    "id": "pixel_tiles_001",
    "effectId": "pixel_tiles",
    "displayName": "Pixel Tiles",
    "enabled": true,
    "params": {
        "pattern": {
            "kind": "enum",
            "value": "Dots"
        },
        "tone": {
            "kind": "enum",
            "value": "Luminance"
        },
        "tile": {
            "kind": "float",
            "value": 16.0
        },
        "detail": {
            "kind": "float",
            "value": 8.0
        },
        "levels": {
            "kind": "float",
            "value": 8.0
        },
        "brightness": {
            "kind": "float",
            "value": 0.0
        },
        "contrast": {
            "kind": "float",
            "value": 1.0
        },
        "foreground": {
            "kind": "color",
            "argb": -1
        },
        "background": {
            "kind": "color",
            "argb": -16777216
        },
        "original": {
            "kind": "bool",
            "value": false
        },
        "transparent": {
            "kind": "bool",
            "value": false
        },
        "offset_x": {
            "kind": "float",
            "value": 0.0
        },
        "offset_y": {
            "kind": "float",
            "value": 0.0
        },
        "chaos": {
            "kind": "bool",
            "value": false
        },
        "chaosAmount": {
            "kind": "float",
            "value": 0.25
        },
        "seed": {
            "kind": "float",
            "value": 1.0
        },
        "chaosSpeed": {
            "kind": "float",
            "value": 0.0
        },
        "alpha": {
            "kind": "float",
            "value": 1.0
        }
    }
}

*/

// ============================================================
// 3. PIXEL TILES PROCESSOR
// ============================================================
internal object PixelTilesEffect {

    private const val REFERENCE_EDGE = 1080f

    private const val TILE_ROWS = 64

    private const val WORK_MAX_EDGE = 256

    // 4x4 Bayer ordered dithering matrix (values 0..15).
    private val BAYER4 = intArrayOf(
        0, 8, 2, 10,
        12, 4, 14, 6,
        3, 11, 1, 9,
        15, 7, 13, 5
    )

    // 5x7 pixel glyphs for '0'..'9' and 'A'..'F' (bit 4 = left column).
    private val GLYPH_ROWS = intArrayOf(
        14, 17, 19, 21, 25, 17, 14, // 0
        4, 12, 4, 4, 4, 4, 14,      // 1
        14, 17, 1, 2, 4, 8, 31,     // 2
        30, 1, 1, 14, 1, 1, 30,     // 3
        2, 6, 10, 18, 31, 2, 2,     // 4
        31, 16, 16, 30, 1, 1, 30,   // 5
        14, 16, 16, 30, 17, 17, 14, // 6
        31, 1, 2, 4, 8, 8, 8,       // 7
        14, 17, 17, 14, 17, 17, 14, // 8
        14, 17, 17, 15, 1, 1, 14,   // 9
        14, 17, 17, 31, 17, 17, 17, // A
        30, 17, 17, 30, 17, 17, 30, // B
        14, 17, 16, 16, 16, 17, 14, // C
        30, 17, 17, 17, 17, 17, 30, // D
        31, 16, 16, 30, 16, 16, 31, // E
        31, 16, 16, 30, 16, 16, 16  // F
    )

    private class Scratch {

        var work = IntArray(0)

        var xTile = IntArray(0)

        var xSub = IntArray(0)

        var xWork = IntArray(0)

        var tileIn = IntArray(0)

        var tileOut = IntArray(0)

        fun ensureWork(
            workSize: Int,
            width: Int
        ) {

            if (work.size < workSize) {

                work = IntArray(workSize)
            }

            if (xTile.size < width) {

                xTile = IntArray(width)

                xSub = IntArray(width)

                xWork = IntArray(width)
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

            xTile = IntArray(0)

            xSub = IntArray(0)

            xWork = IntArray(0)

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

    private fun tileHash(
        tx: Int,
        ty: Int,
        seed: Int,
        tick: Int
    ): Int {

        var h = (
            tx * 668265261
        ) xor (
            ty * 374761393
        ) xor (
            seed * 0x9e3779b9.toInt()
        ) xor (
            tick * 0x85ebca6b.toInt()
        )

        h = (h xor (h ushr 15)) * 740216941

        h = (h xor (h ushr 12)) * 695731513

        h = h xor (h ushr 15)

        return h
    }

    private fun stripeThreshold(
        coord: Float
    ): Float {

        val band = (coord * 4f) % 1f

        return abs(band - 0.5f) * 2f
    }

    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        c: Map<String, Int>,
        b: Map<String, Boolean>,
        timeMs: Long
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

        val basePattern = pf(
            p, "pattern", 0f, 0f, 9f
        ).roundToInt().coerceIn(0, 9)

        val toneMode = pf(
            p, "tone", 0f, 0f, 4f
        ).roundToInt().coerceIn(0, 4)

        val tilePx = max(
            2f,
            pf(p, "tile", 16f, 2f, 256f) * refScale
        )

        val detailN = pf(
            p, "detail", 8f, 2f, 16f
        ).roundToInt().coerceIn(2, 16)

        val levelsN = pf(
            p, "levels", 8f, 2f, 16f
        ).roundToInt().coerceIn(2, 16)

        val brightness = pf(
            p, "brightness", 0f, -1f, 1f
        )

        val contrast = pf(
            p, "contrast", 1f, 0f, 4f
        )

        val offsetX = pf(
            p, "offset_x", 0f, -1000f, 1000f
        ) * refScale

        val offsetY = pf(
            p, "offset_y", 0f, -1000f, 1000f
        ) * refScale

        val chaos = pb(
            b, "chaos", false
        )

        val chaosAmount = pf(
            p, "chaosAmount", 0.25f, 0f, 1f
        )

        val seedInt = pf(
            p, "seed", 1f, 0f, 9999f
        ).roundToInt()

        val chaosSpeed = pf(
            p, "chaosSpeed", 0f, 0f, 30f
        )

        val mix = pf(
            p, "alpha", 1f, 0f, 1f
        )

        val foreground = pc(
            c, "foreground", 0xFFFFFFFF.toInt()
        )

        val background = pc(
            c, "background", 0xFF000000.toInt()
        )

        val original = pb(
            b, "original", false
        )

        val transparent = pb(
            b, "transparent", false
        )

        if (mix <= 0.001f) {

            return src
        }

        val fgR = (foreground ushr 16) and 255

        val fgG = (foreground ushr 8) and 255

        val fgB = foreground and 255

        val fgA = (foreground ushr 24) and 255

        val bgR = (background ushr 16) and 255

        val bgG = (background ushr 8) and 255

        val bgB = background and 255

        val bgA = if (transparent) {

            0
        } else {

            (background ushr 24) and 255
        }

        val tick = if (chaos && chaosSpeed > 0.001f) {

            floor(
                (timeMs * 0.001f) * chaosSpeed
            ).toInt()

        } else {

            0
        }

        // 1) Downscaled work bitmap for tile tone/colour.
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

        scratch.ensureWork(ww * wh, w)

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

        val invTile = 1f / tilePx

        val invDetail = 1f / detailN

        val dLast = detailN - 1

        val xTile = scratch.xTile

        val xSub = scratch.xSub

        val xWork = scratch.xWork

        // Precompute per-column tile index, subcell and work sample.
        var x = 0

        while (x < w) {

            val gxf = (x - offsetX) * invTile

            val txF = floor(gxf)

            val tx = txF.toInt()

            val fx = gxf - txF

            xTile[x] = tx

            xSub[x] = (
                fx * detailN
            ).toInt().coerceIn(0, dLast)

            val txCenter = (
                tx + 0.5f
            ) * tilePx + offsetX

            xWork[x] = (
                txCenter * scaleX
            ).toInt().coerceIn(0, ww - 1)

            x++
        }

        val out = Bitmap.createBitmap(
            w, h, Bitmap.Config.ARGB_8888
        )

        out.density = src.density

        val bandCap = min(h, TILE_ROWS) * w

        scratch.ensureTiles(bandCap)

        val tileIn = scratch.tileIn

        val tileOut = scratch.tileOut

        val invLevels = 1f / levelsN

        // 2) Render tile bands.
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

                val gyf = (y - offsetY) * invTile

                val tyF = floor(gyf)

                val ty = tyF.toInt()

                val fy = gyf - tyF

                val ySub = (
                    fy * detailN
                ).toInt().coerceIn(0, dLast)

                val tyCenter = (
                    ty + 0.5f
                ) * tilePx + offsetY

                val yWork = (
                    tyCenter * scaleY
                ).toInt().coerceIn(0, wh - 1)

                val rowBase = j * w

                // Row tile cache.
                var curTx = Int.MIN_VALUE

                var patUse = basePattern

                var flip = 0

                var rot = 0

                var tq = 0f

                var tileR = fgR

                var tileG = fgG

                var tileB = fgB

                var tileHasColor = false

                var hSel = 0

                var xx = 0

                while (xx < w) {

                    val sp = tileIn[rowBase + xx]

                    val srcA = sp ushr 24

                    if (srcA == 0) {

                        tileOut[rowBase + xx] = 0

                        xx++

                        continue
                    }

                    val tx = xTile[xx]

                    if (tx != curTx) {

                        curTx = tx

                        val hBase = tileHash(
                            tx, ty, seedInt, 17
                        )

                        val roll = (
                            (hBase ushr 8) and 0xFFFF
                        ) / 65536f

                        val chaotic = (
                            chaos && roll < chaosAmount
                        )

                        val hVar = if (
                            chaotic && tick != 0
                        ) {

                            tileHash(
                                tx, ty, seedInt + 733, tick
                            )

                        } else {

                            hBase
                        }

                        if (chaotic) {

                            flip = (hVar ushr 1) and 1

                            rot = (hVar ushr 2) and 3

                            patUse = (
                                ((hVar ushr 16) and 0xFF) % 10
                            )

                            hSel = hVar

                        } else {

                            flip = 0

                            rot = 0

                            patUse = basePattern

                            hSel = hBase
                        }

                        val wp = workPixels[
                            yWork * ww + xWork[xx]
                        ]

                        val wa = wp ushr 24

                        var tone = 0f

                        if (wa > 0) {

                            val rC = (wp ushr 16) and 255

                            val gC = (wp ushr 8) and 255

                            val bC = wp and 255

                            val raw: Float = when (toneMode) {

                                0 -> (
                                    (
                                        77 * rC + 150 * gC + 29 * bC
                                    ) ushr 8
                                ).toFloat()

                                1 -> (
                                    (rC + gC + bC) / 3
                                ).toFloat()

                                2 -> rC.toFloat()

                                3 -> gC.toFloat()

                                else -> bC.toFloat()
                            }

                            tone = (
                                raw * wa / 255f
                            ) / 255f
                        }

                        tone = (
                            (tone - 0.5f) * contrast + 0.5f +
                            brightness
                        ).coerceIn(0f, 1f)

                        val lv = floor(
                            tone * levelsN
                        ).toInt().coerceIn(0, levelsN)

                        tq = lv * invLevels

                        tileHasColor = original && wa > 0

                        if (tileHasColor) {

                            tileR = (wp ushr 16) and 255

                            tileG = (wp ushr 8) and 255

                            tileB = wp and 255
                        }
                    }

                    // Sub-cell coordinates with optional flip/rotation.
                    var sx = xSub[xx]

                    var sy = ySub

                    if (flip != 0) {

                        sx = dLast - sx
                    }

                    val rx: Int

                    val ry: Int

                    when (rot) {

                        1 -> {

                            rx = sy

                            ry = dLast - sx
                        }

                        2 -> {

                            rx = dLast - sx

                            ry = dLast - sy
                        }

                        3 -> {

                            rx = dLast - sy

                            ry = sx
                        }

                        else -> {

                            rx = sx

                            ry = sy
                        }
                    }

                    val u = (
                        rx + 0.5f
                    ) * invDetail

                    val v = (
                        ry + 0.5f
                    ) * invDetail

                    val cu = u - 0.5f

                    val cv = v - 0.5f

                    val th: Float = when (patUse) {

                        0 -> {

                            // Dots: radial growth from centre.
                            (
                                sqrt(cu * cu + cv * cv) *
                                1.41421356f
                            ).coerceAtMost(1f)
                        }

                        1 -> {

                            // Rings: concentric bands.
                            val rr = (
                                sqrt(cu * cu + cv * cv) *
                                1.41421356f
                            ).coerceAtMost(1f)

                            val band = (rr * 4f) % 1f

                            abs(band - 0.5f) * 2f
                        }

                        2 -> stripeThreshold(v)

                        3 -> stripeThreshold(u)

                        4 -> {

                            // Backslash diagonals.
                            stripeThreshold(
                                (u - v + 1f) * 0.5f
                            )
                        }

                        5 -> {

                            // Slash diagonals.
                            stripeThreshold(
                                (u + v) * 0.5f
                            )
                        }

                        6 -> 0f

                        7 -> {

                            // Grunge: random ordered thresholds.
                            val gh = tileHash(
                                curTx * 37 + rx,
                                ty * 53 + ry,
                                seedInt,
                                5
                            )

                            (
                                ((gh ushr 8) and 0xFFFF) /
                                65536f
                            )
                        }

                        8 -> {

                            // Numbers & Letters pixel glyphs.
                            val gxG = (
                                rx * 5
                            ) / detailN

                            val gyG = (
                                ry * 7
                            ) / detailN

                            val glyph = (
                                (hSel ushr 16) and 0xFF
                            ) % 16

                            val bits = GLYPH_ROWS[
                                glyph * 7 + gyG
                            ]

                            val bit = (
                                bits ushr (4 - gxG)
                            ) and 1

                            if (bit == 1) {

                                0.22f

                            } else {

                                0.95f
                            }
                        }

                        else -> {

                            // High Detail: 4x4 Bayer ordered dither.
                            val bx = (rx * 4) / detailN

                            val by = (ry * 4) / detailN

                            (
                                BAYER4[by * 4 + bx] + 0.5f
                            ) / 16f
                        }
                    }

                    val fgOn = tq > th

                    var colR = bgR

                    var colG = bgG

                    var colB = bgB

                    var colA = bgA

                    if (fgOn) {

                        if (tileHasColor) {

                            colR = tileR

                            colG = tileG

                            colB = tileB

                            colA = 255

                        } else {

                            colR = fgR

                            colG = fgG

                            colB = fgB

                            colA = fgA
                        }
                    }

                    val resAf = (
                        colA / 255f
                    ) * (srcA / 255f)

                    if (mix < 0.999f) {

                        val sa = srcA / 255f

                        val outAf = sa + (
                            resAf - sa
                        ) * mix

                        if (outAf <= 0.0005f) {

                            tileOut[rowBase + xx] = 0

                        } else {

                            val inv = 1f / outAf

                            val sR = (sp ushr 16) and 255

                            val sG = (sp ushr 8) and 255

                            val sB = sp and 255

                            val mixR = (
                                sR * sa + (
                                    colR * resAf - sR * sa
                                ) * mix
                            ) * inv

                            val mixG = (
                                sG * sa + (
                                    colG * resAf - sG * sa
                                ) * mix
                            ) * inv

                            val mixB = (
                                sB * sa + (
                                    colB * resAf - sB * sa
                                ) * mix
                            ) * inv

                            tileOut[rowBase + xx] = (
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

                        val ra = (
                            resAf * 255f
                        ).roundToInt().coerceIn(0, 255)

                        tileOut[rowBase + xx] = if (ra == 0) {

                            0

                        } else {

                            (ra shl 24) or
                            (colR shl 16) or
                            (colG shl 8) or
                            colB
                        }
                    }

                    xx++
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
