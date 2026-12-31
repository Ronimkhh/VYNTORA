package com.example.engine.effects

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.cos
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
    id = "light_sweep",
    name = "Light Sweep",
    category = EffectCategory.GLOW_LIGHT,

    description = "Sweeps a soft band of light across the layer.",

    params = listOf(

        FloatParam(
            "angle",
            "Angle",
            -360f,
            360f,
            25f,
            "°"
        ),

        FloatParam(
            "width",
            "Band Width",
            1f,
            1000f,
            120f,
            "px"
        ),

        FloatParam(
            "softness",
            "Softness",
            0f,
            600f,
            90f,
            "px"
        ),

        FloatParam(
            "intensity",
            "Intensity",
            0f,
            4f,
            1f
        ),

        FloatParam(
            "position",
            "Position",
            -1f,
            1f,
            0f
        ),

        FloatParam(
            "speed",
            "Speed",
            0f,
            10f,
            0.5f
        ),

        ColorParam(
            "color",
            "Light Color",
            0xFFFFFFFFL
        ),

        EnumParam(
            "blend_mode",
            "Blend Mode",
            listOf(
                "Screen",
                "Add",
                "Normal"
            ),
            "Screen"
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
    "id": "light_sweep_001",
    "effectId": "light_sweep",
    "displayName": "Light Sweep",
    "enabled": true,
    "params": {
        "angle": {
            "kind": "float",
            "value": 25.0
        },
        "width": {
            "kind": "float",
            "value": 120.0
        },
        "softness": {
            "kind": "float",
            "value": 90.0
        },
        "intensity": {
            "kind": "float",
            "value": 1.0
        },
        "position": {
            "kind": "float",
            "value": 0.0
        },
        "speed": {
            "kind": "float",
            "value": 0.5
        },
        "color": {
            "kind": "color",
            "argb": -1
        },
        "blend_mode": {
            "kind": "enum",
            "value": "Screen"
        },
        "opacity": {
            "kind": "float",
            "value": 1.0
        }
    }
}

*/

// ============================================================
// 3. LIGHT SWEEP PROCESSOR
// ============================================================
internal object LightSweepEffect {

    private const val REFERENCE_EDGE = 1080f

    private const val TILE_ROWS = 64

    private class Scratch {

        var tileIn = IntArray(0)

        var tileOut = IntArray(0)

        fun ensure(size: Int) {

            if (tileIn.size < size) {

                tileIn = IntArray(size)

                tileOut = IntArray(size)
            }
        }

        fun release() {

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
        c: Map<String, Int>,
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

        val angle = pf(
            p, "angle", 25f, -360f, 360f
        )

        val intensity = pf(
            p, "intensity", 1f, 0f, 4f
        )

        val position = pf(
            p, "position", 0f, -1f, 1f
        )

        val speed = pf(
            p, "speed", 0.5f, 0f, 10f
        )

        val softness = pf(
            p, "softness", 90f, 0f, 600f
        )

        val opacity = pf(
            p, "opacity", 1f, 0f, 1f
        )

        // Enum index: 0 Screen, 1 Add, 2 Normal.
        val blendMode = pf(
            p, "blend_mode", 0f, 0f, 2f
        ).roundToInt().coerceIn(0, 2)

        val color = pc(
            c, "color", 0xFFFFFFFF.toInt()
        )

        val colorR = (color ushr 16) and 255

        val colorG = (color ushr 8) and 255

        val colorB = color and 255

        val colorA = ((color ushr 24) and 255) / 255f

        val strength = intensity * opacity * colorA

        if (strength <= 0.001f) {

            return src
        }

        val refScale = (
            max(w, h) / REFERENCE_EDGE
        ).coerceAtLeast(0.25f)

        val widthPx = max(
            0.5f,
            pf(p, "width", 120f, 1f, 1000f) * refScale
        )

        val softPx = (
            softness * refScale
        ).coerceAtLeast(0f)

        // Travel direction (screen coordinates, y is down).
        val rad = angle * Math.PI / 180.0

        val dirX = cos(rad).toFloat()

        val dirY = sin(rad).toFloat()

        val cx = w * 0.5f

        val cy = h * 0.5f

        // Half extent of the bitmap projected onto the travel axis
        // so normalized position -1..1 always crosses the layer.
        val halfExtent = (
            abs(dirX) * w * 0.5f +
            abs(dirY) * h * 0.5f
        ).coerceAtLeast(1f)

        // Normalized sweep centre including automatic looping travel.
        var pos: Float

        if (speed > 0.001f) {

            val timeSec = timeMs * 0.001f

            var u = (
                (position + 1f) +
                2f * speed * timeSec
            ) % 2f

            if (u < 0f) u += 2f

            pos = u - 1f

        } else {

            pos = position
        }

        val centerPx = pos * halfExtent

        val halfCore = widthPx * 0.5f

        val outerEdge = halfCore + softPx

        val invSoft = if (softPx > 0.001f) {

            1f / softPx

        } else {

            0f
        }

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

            val cap = bandH * w

            scratch.ensure(cap)

            val tileIn = scratch.tileIn

            val tileOut = scratch.tileOut

            src.getPixels(
                tileIn, 0, w, 0, y0, w, bandH
            )

            var j = 0

            while (j < bandH) {

                val y = y0 + j

                // coordPx(x) = x * dirX + rowConst
                val rowConst = (
                    (y - cy) * dirY -
                    centerPx -
                    cx * dirX
                )

                val rowBase = j * w

                var x = 0

                while (x < w) {

                    val sp = tileIn[rowBase + x]

                    val sa = sp ushr 24

                    if (sa == 0) {

                        tileOut[rowBase + x] = 0

                        x++

                        continue
                    }

                    val coord = x * dirX + rowConst

                    val d = abs(coord)

                    if (d >= outerEdge) {

                        tileOut[rowBase + x] = sp

                        x++

                        continue
                    }

                    var profile: Float

                    if (d <= halfCore) {

                        profile = 1f

                    } else if (softPx > 0.001f) {

                        profile = smoothStep01(
                            (
                                outerEdge - d
                            ) * invSoft
                        )

                    } else {

                        profile = 0f
                    }

                    val a = profile * strength

                    if (a <= 0.0005f) {

                        tileOut[rowBase + x] = sp

                        x++

                        continue
                    }

                    val sr = (sp ushr 16) and 255

                    val sg = (sp ushr 8) and 255

                    val sb = sp and 255

                    val nr: Int

                    val ng: Int

                    val nb: Int

                    if (blendMode == 0) {

                        // Screen: brightens without blowing out.
                        val litR = sr + (
                            colorR * (255 - sr)
                        ) * a / 255f

                        val litG = sg + (
                            colorG * (255 - sg)
                        ) * a / 255f

                        val litB = sb + (
                            colorB * (255 - sb)
                        ) * a / 255f

                        nr = litR.roundToInt().coerceIn(0, 255)

                        ng = litG.roundToInt().coerceIn(0, 255)

                        nb = litB.roundToInt().coerceIn(0, 255)

                    } else if (blendMode == 1) {

                        // Add: linear light addition, clamped.
                        nr = (
                            sr + colorR * a
                        ).roundToInt().coerceIn(0, 255)

                        ng = (
                            sg + colorG * a
                        ).roundToInt().coerceIn(0, 255)

                        nb = (
                            sb + colorB * a
                        ).roundToInt().coerceIn(0, 255)

                    } else {

                        // Normal: alpha blend toward light colour.
                        val mix = a.coerceIn(0f, 1f)

                        nr = (
                            sr + (colorR - sr) * mix
                        ).roundToInt().coerceIn(0, 255)

                        ng = (
                            sg + (colorG - sg) * mix
                        ).roundToInt().coerceIn(0, 255)

                        nb = (
                            sb + (colorB - sb) * mix
                        ).roundToInt().coerceIn(0, 255)
                    }

                    tileOut[rowBase + x] = (
                        (sa shl 24) or
                        (nr shl 16) or
                        (ng shl 8) or
                        nb
                    )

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
