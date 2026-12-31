package com.example.engine.effects

import android.graphics.Bitmap

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min


/*
 * ============================================================
 * 3. HSL PROCESSOR
 * ============================================================
 */

internal object HSLEffect {

    private const val TILE_ROWS = 32

    private const val COLOR_RANGES = 8

    private const val CONTROL_COUNT = 24

    private const val EPSILON = 0.00001f

    /*
     * Six classic hue sectors.
     * Each sector contains 256 LUT samples.
     */

    private const val SECTOR_SIZE = 256

    private const val LUT_SIZE = 1536

    private const val LUT_SIZE_F = 1536f

    private const val INV_SECTOR_SIZE = 1f / 256f

    private const val DEGREE_TO_INDEX = 256f / 60f


    // --------------------------------------------------------
    // Stable catalog parameter IDs
    // --------------------------------------------------------

    private val PARAMETER_KEYS = arrayOf(

        "red_hue",
        "red_saturation",
        "red_lightness",

        "orange_hue",
        "orange_saturation",
        "orange_lightness",

        "yellow_hue",
        "yellow_saturation",
        "yellow_lightness",

        "green_hue",
        "green_saturation",
        "green_lightness",

        "aqua_hue",
        "aqua_saturation",
        "aqua_lightness",

        "blue_hue",
        "blue_saturation",
        "blue_lightness",

        "purple_hue",
        "purple_saturation",
        "purple_lightness",

        "magenta_hue",
        "magenta_saturation",
        "magenta_lightness"
    )


    /*
     * Original hue centers mapped into LUT coordinates.
     *
     * Red       0°   ->    0
     * Orange   30°   ->  128
     * Yellow   60°   ->  256
     * Green   120°   ->  512
     * Aqua    180°   ->  768
     * Blue    240°   -> 1024
     * Purple  270°   -> 1152
     * Magenta 300°   -> 1280
     * Red     360°   -> 1536
     */

    private val CENTERS = intArrayOf(
        0,
        128,
        256,
        512,
        768,
        1024,
        1152,
        1280,
        1536
    )


    /*
     * Shared immutable reciprocal table.
     */

    private val INVERSE = FloatArray(256).apply {

        this[0] = 0f

        for (i in 1..255) {

            this[i] = 1f / i.toFloat()
        }
    }


    /*
     * Shared immutable hue scaling table.
     *
     * 256 / chroma
     *
     * Avoids per-pixel hue division.
     */

    private val HUE_SCALE = FloatArray(256).apply {

        this[0] = 0f

        for (i in 1..255) {

            this[i] = SECTOR_SIZE.toFloat() / i
        }
    }


    // --------------------------------------------------------
    // Reusable thread-local resources
    // --------------------------------------------------------

    private class Scratch {

        var pixels = IntArray(0)

        /*
         * Last evaluated parameter values.
         */

        val controls = FloatArray(CONTROL_COUNT)

        /*
         * Adjustment tables include a final duplicate entry
         * for interpolation across the 360° boundary.
         */

        val hueLut = FloatArray(LUT_SIZE + 1)

        val saturationLut = FloatArray(LUT_SIZE + 1)

        val lightnessLut = FloatArray(LUT_SIZE + 1)

        var initialized = false

        var active = false

        var hasLightness = false

        var hasSaturation = false

        var hasHue = false


        fun ensureCapacity(
            width: Int,
            height: Int
        ) {

            val rows = min(
                TILE_ROWS,
                height
            )

            val required = width * rows

            if (pixels.size < required) {

                pixels = IntArray(required)
            }
        }


        // ----------------------------------------------------
        // Read and compare evaluated controls
        // ----------------------------------------------------

        fun updateControls(
            p: Map<String, Float>
        ) {

            var changed = !initialized

            var hueActive = false

            var saturationActive = false

            var lightnessActive = false

            var i = 0

            while (i < CONTROL_COUNT) {

                val rawHue =
                    p[PARAMETER_KEYS[i]] ?: 0f

                val rawSaturation =
                    p[PARAMETER_KEYS[i + 1]] ?: 0f

                val rawLightness =
                    p[PARAMETER_KEYS[i + 2]] ?: 0f

                val hue = if (rawHue.isFinite()) {

                    rawHue.coerceIn(-180f, 180f)

                } else {

                    0f
                }

                val saturation =
                    if (rawSaturation.isFinite()) {

                        rawSaturation.coerceIn(
                            -100f,
                            100f
                        )

                    } else {

                        0f
                    }

                val lightness =
                    if (rawLightness.isFinite()) {

                        rawLightness.coerceIn(
                            -100f,
                            100f
                        )

                    } else {

                        0f
                    }

                if (controls[i] != hue) {

                    controls[i] = hue

                    changed = true
                }

                if (controls[i + 1] != saturation) {

                    controls[i + 1] = saturation

                    changed = true
                }

                if (controls[i + 2] != lightness) {

                    controls[i + 2] = lightness

                    changed = true
                }

                if (abs(hue) > EPSILON) {

                    hueActive = true
                }

                if (abs(saturation) > EPSILON) {

                    saturationActive = true
                }

                if (abs(lightness) > EPSILON) {

                    lightnessActive = true
                }

                i += 3
            }

            hasHue = hueActive

            hasSaturation = saturationActive

            hasLightness = lightnessActive

            active =
                hueActive ||
                    saturationActive ||
                    lightnessActive

            initialized = true

            /*
             * No need to rebuild when all controls are zero.
             * Subsequent nonzero changes will rebuild.
             */

            if (!active || !changed) {

                return
            }

            rebuildLookupTables()
        }


        // ----------------------------------------------------
        // Compile eight color controls into three LUTs
        // ----------------------------------------------------

        private fun rebuildLookupTables() {

            for (range in 0 until COLOR_RANGES) {

                val nextRange = (range + 1) and 7

                val start = CENTERS[range]

                val end = CENTERS[range + 1]

                val left = range * 3

                val right = nextRange * 3

                val hueA =
                    controls[left] * DEGREE_TO_INDEX

                val hueB =
                    controls[right] * DEGREE_TO_INDEX

                val saturationA =
                    controls[left + 1] * 0.01f

                val saturationB =
                    controls[right + 1] * 0.01f

                val lightnessA =
                    controls[left + 2] * 0.01f

                val lightnessB =
                    controls[right + 2] * 0.01f

                val hueDelta =
                    hueB - hueA

                val saturationDelta =
                    saturationB - saturationA

                val lightnessDelta =
                    lightnessB - lightnessA

                val inverseSpan =
                    1f / (end - start).toFloat()

                /*
                 * Smoothstep interpolation.
                 *
                 * Adjacent influence weights always sum to 1.
                 * Endpoint slopes approach zero.
                 *
                 * Hue adjustments blend as signed slider
                 * offsets, not absolute output hue targets.
                 */

                for (index in start until end) {

                    val t =
                        (index - start) * inverseSpan

                    val weight =
                        t * t * (3f - 2f * t)

                    hueLut[index] =
                        hueA + hueDelta * weight

                    saturationLut[index] =
                        saturationA +
                            saturationDelta * weight

                    lightnessLut[index] =
                        lightnessA +
                            lightnessDelta * weight
                }
            }

            /*
             * Circular interpolation guard.
             */

            hueLut[LUT_SIZE] = hueLut[0]

            saturationLut[LUT_SIZE] =
                saturationLut[0]

            lightnessLut[LUT_SIZE] =
                lightnessLut[0]
        }
    }


    private val scratchLocal =
        object : ThreadLocal<Scratch>() {

            override fun initialValue(): Scratch {

                return Scratch()
            }
        }


    /*
     * Release on the owning rendering thread at teardown.
     */

    fun releaseCurrentThread() {

        scratchLocal.remove()
    }


    // --------------------------------------------------------
    // RGB packing
    // --------------------------------------------------------

    private fun packRgb(
        original: Int,
        red: Float,
        green: Float,
        blue: Float
    ): Int {

        val r = (red + 0.5f)
            .toInt()
            .coerceIn(0, 255)

        val g = (green + 0.5f)
            .toInt()
            .coerceIn(0, 255)

        val b = (blue + 0.5f)
            .toInt()
            .coerceIn(0, 255)

        return (
            (original and -0x1000000) or
                (r shl 16) or
                (g shl 8) or
                b
        )
    }


    // --------------------------------------------------------
    // Main selective HSL processing
    // --------------------------------------------------------

    private fun processTile(
        pixels: IntArray,
        count: Int,
        scratch: Scratch,
        opacity: Float
    ) {

        val hueLut = scratch.hueLut

        val saturationLut = scratch.saturationLut

        val lightnessLut = scratch.lightnessLut

        val hueScale = HUE_SCALE

        val inverse = INVERSE

        val hasHue = scratch.hasHue

        val hasSaturation = scratch.hasSaturation

        val hasLightness = scratch.hasLightness

        val fullOpacity = opacity >= 1f

        for (i in 0 until count) {

            val pixel = pixels[i]

            /*
             * Fully transparent pixels are not color sources.
             */

            if ((pixel ushr 24) == 0) {

                continue
            }

            val red = (pixel ushr 16) and 255

            val green = (pixel ushr 8) and 255

            val blue = pixel and 255

            val maximum = max(
                red,
                max(green, blue)
            )

            val minimum = min(
                red,
                min(green, blue)
            )

            val chroma = maximum - minimum

            /*
             * Neutral pixels have no defined hue.
             * Protect black, white and grayscale.
             */

            if (chroma == 0) {

                continue
            }

            /*
             * Compute original hue in LUT coordinates.
             *
             * Each 60-degree sector covers 256 entries.
             *
             * Selection is always based on original RGB.
             */

            val scale = hueScale[chroma]

            var originalHue = when {

                maximum == red -> {

                    (green - blue) * scale
                }

                maximum == green -> {

                    512f + (blue - red) * scale
                }

                else -> {

                    1024f + (red - green) * scale
                }
            }

            if (originalHue < 0f) {

                originalHue += LUT_SIZE_F
            }

            if (originalHue >= LUT_SIZE_F) {

                originalHue -= LUT_SIZE_F
            }

            /*
             * Fractional LUT interpolation.
             *
             * Avoid visible stepping caused by nearest-bin
             * selection when parameters are animated.
             */

            val index = originalHue
                .toInt()
                .coerceIn(0, LUT_SIZE - 1)

            val next = index + 1

            val fraction = originalHue - index

            val hueAdjustment = if (hasHue) {

                hueLut[index] +
                    (hueLut[next] - hueLut[index]) *
                    fraction

            } else {

                0f
            }

            val saturationAdjustment =
                if (hasSaturation) {

                    saturationLut[index] +
                        (
                            saturationLut[next] -
                                saturationLut[index]
                        ) * fraction

                } else {

                    0f
                }

            val lightnessAdjustment =
                if (hasLightness) {

                    lightnessLut[index] +
                        (
                            lightnessLut[next] -
                                lightnessLut[index]
                        ) * fraction

                } else {

                    0f
                }

            /*
             * If the original hue falls in an unaffected
             * region, preserve the original pixel exactly.
             */

            if (
                abs(hueAdjustment) <= EPSILON &&
                abs(saturationAdjustment) <= EPSILON &&
                abs(lightnessAdjustment) <= EPSILON
            ) {

                continue
            }

            val sum = maximum + minimum

            val originalLightness =
                sum * 0.5f

            /*
             * Soft protection for nearly neutral pixels.
             *
             * Lightness changes based on unstable hue
             * estimates can amplify compression noise.
             *
             * Fade selective adjustments across the first
             * few RGB chroma levels.
             */

            val neutralWeight = if (chroma < 8) {

                val t = chroma * 0.125f

                t * t * (3f - 2f * t)

            } else {

                1f
            }

            val hueChange =
                hueAdjustment * neutralWeight

            val saturationChange =
                saturationAdjustment * neutralWeight

            val lightnessChange =
                lightnessAdjustment * neutralWeight

            /*
             * Standard HSL lightness:
             *
             * L = (max + min) / 2
             *
             * Negative adjustment moves toward black.
             * Positive adjustment moves toward white.
             */

            val newLightness = when {

                lightnessChange > 0f -> {

                    originalLightness +
                        (255f - originalLightness) *
                        lightnessChange
                }

                lightnessChange < 0f -> {

                    originalLightness *
                        (1f + lightnessChange)
                }

                else -> {

                    originalLightness
                }
            }.coerceIn(0f, 255f)

            /*
             * Chroma calculation.
             *
             * If HSL lightness remains unchanged, original
             * chroma can be scaled directly.
             *
             * Otherwise, calculate original HSL saturation
             * and reconstruct chroma at the new lightness.
             */

            val newChroma: Float

            if (abs(lightnessChange) <= EPSILON) {

                val range =
                    255 - abs(sum - 255)

                newChroma = (
                    chroma * (1f + saturationChange)
                ).coerceIn(
                    0f,
                    range.toFloat()
                )

            } else {

                val originalRange =
                    255 - abs(sum - 255)

                val saturation = (
                    chroma * inverse[originalRange]
                ).coerceIn(0f, 1f)

                val newSaturation = (
                    saturation *
                        (1f + saturationChange)
                ).coerceIn(0f, 1f)

                val availableChroma =
                    255f - abs(
                        2f * newLightness - 255f
                    )

                newChroma =
                    availableChroma * newSaturation
            }

            /*
             * Handle complete desaturation and lightness
             * endpoints without reconstructing hue sectors.
             */

            if (newChroma <= EPSILON) {

                pixels[i] = if (fullOpacity) {

                    val gray = (
                        newLightness + 0.5f
                    ).toInt().coerceIn(0, 255)

                    (
                        (pixel and -0x1000000) or
                            (gray shl 16) or
                            (gray shl 8) or
                            gray
                    )

                } else {

                    packRgb(
                        original = pixel,
                        red = red +
                            (newLightness - red) * opacity,
                        green = green +
                            (newLightness - green) * opacity,
                        blue = blue +
                            (newLightness - blue) * opacity
                    )
                }

                continue
            }

            val outR: Float

            val outG: Float

            val outB: Float

            /*
             * Fast path for saturation/lightness-only edits.
             *
             * Preserve original hue by scaling RGB deviations
             * around the original HSL lightness.
             */

            if (abs(hueChange) <= EPSILON) {

                val gain =
                    newChroma * inverse[chroma]

                outR = newLightness +
                    (red - originalLightness) * gain

                outG = newLightness +
                    (green - originalLightness) * gain

                outB = newLightness +
                    (blue - originalLightness) * gain

            } else {

                /*
                 * Hue rotation, evaluated exactly once from
                 * the original color selection.
                 */

                var shiftedHue =
                    originalHue + hueChange

                if (shiftedHue < 0f) {

                    shiftedHue += LUT_SIZE_F

                } else if (shiftedHue >= LUT_SIZE_F) {

                    shiftedHue -= LUT_SIZE_F
                }

                val sectorHue =
                    shiftedHue * INV_SECTOR_SIZE

                val sector = sectorHue
                    .toInt()
                    .coerceIn(0, 5)

                val position = (
                    sectorHue - sector
                ).coerceIn(0f, 1f)

                val low =
                    newLightness - newChroma * 0.5f

                val high = low + newChroma

                val ascending =
                    low + newChroma * position

                val descending =
                    high - newChroma * position

                /*
                 * Standard six-sector HSL reconstruction.
                 */

                when (sector) {

                    0 -> {

                        // Red -> Yellow

                        outR = high

                        outG = ascending

                        outB = low
                    }

                    1 -> {

                        // Yellow -> Green

                        outR = descending

                        outG = high

                        outB = low
                    }

                    2 -> {

                        // Green -> Aqua

                        outR = low

                        outG = high

                        outB = ascending
                    }

                    3 -> {

                        // Aqua -> Blue

                        outR = low

                        outG = descending

                        outB = high
                    }

                    4 -> {

                        // Blue -> Magenta

                        outR = ascending

                        outG = low

                        outB = high
                    }

                    else -> {

                        // Magenta -> Red

                        outR = high

                        outG = low

                        outB = descending
                    }
                }
            }

            /*
             * Apply global effect opacity.
             */

            pixels[i] = if (fullOpacity) {

                packRgb(
                    original = pixel,
                    red = outR,
                    green = outG,
                    blue = outB
                )

            } else {

                packRgb(
                    original = pixel,
                    red = red +
                        (outR - red) * opacity,
                    green = green +
                        (outG - green) * opacity,
                    blue = blue +
                        (outB - blue) * opacity
                )
            }
        }
    }


    // --------------------------------------------------------
    // Main effect entry point
    // --------------------------------------------------------

    fun apply(
        src: Bitmap,
        p: Map<String, Float>
    ): Bitmap {

        if (src.isRecycled) {

            return src
        }

        val width = src.width

        val height = src.height

        if (width <= 0 || height <= 0) {

            return src
        }

        val rawOpacity = p["opacity"] ?: 1f

        val opacity = if (rawOpacity.isFinite()) {

            rawOpacity.coerceIn(0f, 1f)

        } else {

            1f
        }

        /*
         * Opacity identity path.
         */

        if (opacity <= EPSILON) {

            return src
        }

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        /*
         * Read 24 numeric controls once per frame.
         *
         * Rebuild LUTs only when at least one adjustment
         * has actually changed.
         */

        scratch.updateControls(p)

        /*
         * All-zero HSL controls are an identity operation.
         *
         * No output Bitmap.
         * No bulk pixel transfer.
         * No color processing.
         */

        if (!scratch.active) {

            return src
        }

        scratch.ensureCapacity(
            width,
            height
        )

        val pixels = scratch.pixels

        /*
         * Only full-resolution output allocation.
         */

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        var top = 0

        while (top < height) {

            val rows = min(
                TILE_ROWS,
                height - top
            )

            val count = width * rows

            /*
             * Read original pixels in bulk.
             */

            src.getPixels(
                pixels,
                0,
                width,
                0,
                top,
                width,
                rows
            )

            /*
             * Apply all eight color ranges in one pass.
             */

            processTile(
                pixels = pixels,
                count = count,
                scratch = scratch,
                opacity = opacity
            )

            /*
             * Write processed pixels in bulk.
             */

            output.setPixels(
                pixels,
                0,
                width,
                0,
                top,
                width,
                rows
            )

            top += rows
        }

        return output
    }
}
