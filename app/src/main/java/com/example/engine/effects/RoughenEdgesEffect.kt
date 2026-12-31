package com.example.engine.effects

import android.graphics.Bitmap
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ============================================================
// 1. EFFECT CATALOG DEFINITION
// Add to EffectCatalogPart1.kt or EffectCatalogPart2.kt
// ============================================================
/*

EffectDefinition(
    id = "roughen_edges",
    name = "Roughen Edges",
    category = EffectCategory.DRAWING_EDGE,

    description = "Eats into the opaque edges with animated noise for a torn, worn or burnt outline.",

    params = listOf(

        FloatParam(
            "strength",
            "Strength",
            0f,
            2f,
            0.5f
        ),

        FloatParam(
            "evolution",
            "Evolution",
            -50f,
            50f,
            0f
        ),

        FloatParam(
            "detail",
            "Detail",
            0.01f,
            50f,
            1f
        ),

        FloatParam(
            "seed",
            "Seed",
            0f,
            5f,
            0f
        ),

        FloatParam(
            "octaves",
            "Octaves",
            1f,
            9f,
            6f
        ),

        FloatParam(
            "blur",
            "Border",
            0f,
            300f,
            12f,
            "px"
        ),

        FloatParam(
            "burn",
            "Burn",
            0f,
            1f,
            0.35f
        ),

        ColorParam(
            "burn_color",
            "Burn Color",
            0xFF2A1408L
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
    "id": "roughen_edges_001",
    "effectId": "roughen_edges",
    "displayName": "Roughen Edges",
    "enabled": true,
    "params": {
        "strength": {
            "kind": "float",
            "value": 0.5
        },
        "evolution": {
            "kind": "float",
            "value": 0.0
        },
        "detail": {
            "kind": "float",
            "value": 1.0
        },
        "seed": {
            "kind": "float",
            "value": 0.0
        },
        "octaves": {
            "kind": "float",
            "value": 6.0
        },
        "blur": {
            "kind": "float",
            "value": 12.0
        },
        "burn": {
            "kind": "float",
            "value": 0.35
        },
        "burn_color": {
            "kind": "color",
            "argb": -14019576
        }
    }
}

*/

// ============================================================
// 3. ROUGHEN EDGES PROCESSOR
// ============================================================
internal object RoughenEdgesEffect {

    private const val REFERENCE_EDGE = 1080f

    private const val TILE_ROWS = 64

    private const val UNIT = 1024
    private const val DIAG = 1448
    private const val INF = 1 shl 29

    private const val NOISE_N = 256
    private const val NOISE_MASK = 255

    private class Scratch {

        var dist = IntArray(0)

        var tileIn = IntArray(0)

        var tileOut = IntArray(0)

        var rowBuf = IntArray(0)

        val noise = IntArray(NOISE_N * NOISE_N)

        var noiseSeedKey = Int.MIN_VALUE

        var noiseOctKey = -1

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

            tileIn = IntArray(0)

            tileOut = IntArray(0)

            rowBuf = IntArray(0)

            noiseSeedKey = Int.MIN_VALUE

            noiseOctKey = -1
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

    private fun lattice(
        ix: Int,
        iy: Int,
        seed: Int
    ): Float {

        var n = (
            ix * 374761393 +
            iy * 668265263 +
            seed * 1442695041
        )

        n = (n xor (n ushr 13)) * 1274126177

        n = n xor (n ushr 16)

        return (n and 0xFFFFFF) / 16777216f
    }

    /**
     * Builds a tileable 256x256 multi-octave value-noise table.
     * Octave 0 has a single lattice cell over the whole table, so the
     * pattern is periodic with period 512 reference pixels. Each next
     * octave doubles the lattice frequency and halves the amplitude.
     * Values are stored as fixed-point 0..4096.
     */
    private fun buildNoise(
        noise: IntArray,
        seed: Int,
        octaves: Int
    ) {

        val oct = octaves.coerceIn(1, 8)

        var ty = 0

        while (ty < NOISE_N) {

            var tx = 0

            while (tx < NOISE_N) {

                var sum = 0f

                var amp = 1f

                var norm = 0f

                var cells = 1

                var k = 0

                while (k < oct) {

                    val u = (
                        tx.toFloat() / NOISE_N
                    ) * cells

                    val v = (
                        ty.toFloat() / NOISE_N
                    ) * cells

                    val iu = floor(u).toInt()

                    val iv = floor(v).toInt()

                    val fu = u - iu

                    val fv = v - iv

                    val su = fu * fu * (3f - 2f * fu)

                    val sv = fv * fv * (3f - 2f * fv)

                    val x0 = iu % cells

                    val x1 = if (x0 + 1 < cells) x0 + 1 else 0

                    val y0 = iv % cells

                    val y1 = if (y0 + 1 < cells) y0 + 1 else 0

                    val s = seed + k * 7919

                    val a = lattice(x0, y0, s)

                    val b = lattice(x1, y0, s)

                    val c0 = lattice(x0, y1, s)

                    val d = lattice(x1, y1, s)

                    val top = a + (b - a) * su

                    val bot = c0 + (d - c0) * su

                    sum += (top + (bot - top) * sv) * amp

                    norm += amp

                    amp *= 0.5f

                    cells = cells shl 1

                    k++
                }

                noise[ty * NOISE_N + tx] = (
                    (sum / norm) * 4096f
                ).toInt().coerceIn(0, 4096)

                tx++
            }

            ty++
        }
    }

    private fun sampleNoise(
        noise: IntArray,
        u: Float,
        v: Float
    ): Float {

        val fu = floor(u)

        val fv = floor(v)

        val iu = fu.toInt()

        val iv = fv.toInt()

        val tx = u - fu

        val ty = v - fv

        val x0 = iu and NOISE_MASK

        val x1 = (iu + 1) and NOISE_MASK

        val y0 = (iv and NOISE_MASK) * NOISE_N

        val y1 = ((iv + 1) and NOISE_MASK) * NOISE_N

        val a = noise[y0 + x0]

        val b = noise[y0 + x1]

        val c0 = noise[y1 + x0]

        val d = noise[y1 + x1]

        val top = a + (b - a) * tx

        val bot = c0 + (d - c0) * tx

        return (
            top + (bot - top) * ty
        ) * (1f / 4096f)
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

        val strength = pf(
            p, "strength", 0.5f, 0f, 2f
        )

        val evolution = pf(
            p, "evolution", 0f, -50f, 50f
        )

        val detail = pf(
            p, "detail", 1f, 0.01f, 50f
        )

        val seed = pf(
            p, "seed", 0f, 0f, 5f
        )

        val octaves = pf(
            p, "octaves", 6f, 1f, 9f
        ).roundToInt().coerceIn(1, 9)

        val refScale = (
            max(w, h) / REFERENCE_EDGE
        ).coerceAtLeast(0.25f)

        val borderPx = pf(
            p, "blur", 12f, 0f, 300f
        ) * refScale

        val burn = pf(
            p, "burn", 0.35f, 0f, 1f
        )

        val burnColor = pc(
            c, "burn_color", 0xFF2A1408.toInt()
        )

        if (
            strength <= 0.001f ||
            borderPx <= 0.01f
        ) {

            return src
        }

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        val rowBuf = scratch.rowBuf

        if (rowBuf.size < w) {

            scratch.ensure(
                pixels = w * h,
                width = w,
                tileSize = TILE_ROWS * w
            )
        }

        val rbuf = scratch.rowBuf

        // 1) Find maximum alpha so reduced layer opacity still works.
        var maxAlpha = 0

        var y = 0

        while (y < h) {

            src.getPixels(rbuf, 0, w, 0, y, w, 1)

            var x = 0

            while (x < w) {

                val a = rbuf[x] ushr 24

                if (a > maxAlpha) maxAlpha = a

                x++
            }

            y++
        }

        if (maxAlpha == 0) {

            return src
        }

        val maskThreshold = max(12, maxAlpha / 2)

        val bandSize = min(h, TILE_ROWS) * w

        scratch.ensure(
            pixels = w * h,
            width = w,
            tileSize = bandSize
        )

        val dist = scratch.dist

        val tileIn = scratch.tileIn

        val tileOut = scratch.tileOut

        // 2) Build relative alpha mask distance field.
        y = 0

        while (y < h) {

            src.getPixels(rbuf, 0, w, 0, y, w, 1)

            val base = y * w

            var x = 0

            while (x < w) {

                val a = rbuf[x] ushr 24

                dist[base + x] = if (a >= maskThreshold) {

                    INF

                } else {

                    0
                }

                x++
            }

            y++
        }

        chamfer(dist, w, h)

        // 3) Prepare deterministic noise table (cached by seed+octaves).
        val seedInt = (
            seed * 997f
        ).roundToInt() + 17

        val noiseSeed = if (octaves >= 8) {

            seedInt + 1013

        } else {

            seedInt
        }

        if (
            scratch.noiseSeedKey != noiseSeed ||
            scratch.noiseOctKey != octaves
        ) {

            buildNoise(
                scratch.noise,
                noiseSeed,
                octaves
            )

            scratch.noiseSeedKey = noiseSeed

            scratch.noiseOctKey = octaves
        }

        val noise = scratch.noise

        // Spatial controls.
        val maxCut = strength * borderPx

        val burnBand = (
            borderPx * 0.35f
        ).coerceAtLeast(1.5f)

        val deepLimit = maxCut + burnBand + 2f

        // Texels per pixel: base noise pattern spans 512 reference px.
        val texelScale = (
            0.5f * detail / refScale
        )

        val shiftX = evolution * 7.31f

        val shiftY = evolution * 3.17f

        val burnR = (burnColor ushr 16) and 255

        val burnG = (burnColor ushr 8) and 255

        val burnB = burnColor and 255

        val burnA = (burnColor ushr 24) and 255

        val burnStrength = burn * (burnA / 255f)

        val out = Bitmap.createBitmap(
            w, h, Bitmap.Config.ARGB_8888
        )

        out.density = src.density

        // 4) Erode + burn in row bands.
        var y0 = 0

        while (y0 < h) {

            val y1 = min(h, y0 + TILE_ROWS)

            val bandH = y1 - y0

            var r = 0

            while (r < bandH) {

                src.getPixels(
                    tileIn,
                    r * w,
                    w,
                    0,
                    y0 + r,
                    w,
                    1
                )

                r++
            }

            r = 0

            while (r < bandH) {

                val yCoord = (y0 + r).toFloat()

                val dBase = (y0 + r) * w

                val tBase = r * w

                val vNoise = yCoord * texelScale + shiftY

                var x = 0

                while (x < w) {

                    val sp = tileIn[tBase + x]

                    val sa = sp ushr 24

                    if (sa < maskThreshold) {

                        tileOut[tBase + x] = 0

                        x++

                        continue
                    }

                    val dPx = dist[dBase + x] / UNIT.toFloat()

                    if (dPx > deepLimit) {

                        tileOut[tBase + x] = sp

                        x++

                        continue
                    }

                    val n01 = sampleNoise(
                        noise,
                        x * texelScale + shiftX,
                        vNoise
                    )

                    val cut = n01 * maxCut

                    val newDist = dPx - cut

                    if (newDist <= -0.5f) {

                        tileOut[tBase + x] = 0

                        x++

                        continue
                    }

                    val cov = smoothStep01(
                        newDist + 0.5f
                    )

                    val outA = (
                        sa * cov
                    ).roundToInt().coerceIn(0, 255)

                    if (outA == 0) {

                        tileOut[tBase + x] = 0

                        x++

                        continue
                    }

                    var rr = (sp ushr 16) and 255

                    var gg = (sp ushr 8) and 255

                    var bb = sp and 255

                    if (
                        burnStrength > 0.001f &&
                        newDist < burnBand
                    ) {

                        val burnF = (
                            1f - newDist / burnBand
                        ).coerceIn(0f, 1f)

                        val mix = burnStrength * burnF * burnF

                        rr = (
                            rr + (burnR - rr) * mix
                        ).roundToInt().coerceIn(0, 255)

                        gg = (
                            gg + (burnG - gg) * mix
                        ).roundToInt().coerceIn(0, 255)

                        bb = (
                            bb + (burnB - bb) * mix
                        ).roundToInt().coerceIn(0, 255)
                    }

                    tileOut[tBase + x] = (
                        (outA shl 24) or
                        (rr shl 16) or
                        (gg shl 8) or
                        bb
                    )

                    x++
                }

                r++
            }

            out.setPixels(
                tileOut,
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
