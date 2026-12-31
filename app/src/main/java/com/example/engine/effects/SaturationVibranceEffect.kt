package com.example.engine.effects

import android.graphics.Bitmap

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min


/*
 * ============================================================
 * 4. SATURATION / VIBRANCE PROCESSOR
 * ============================================================
 */

internal object SaturationVibranceEffect {

    private const val TILE_ROWS = 32

    private const val EPSILON = 0.00001f

    private const val CHANNEL_MAX = 255f

    /*
     * Rec.709 encoded RGB luma coefficients.
     *
     * Y' = 0.2126 R' + 0.7152 G' + 0.0722 B'
     */

    private const val KR = 0.2126f

    private const val KB = 0.0722f


    // --------------------------------------------------------
    // Immutable lookup tables
    // --------------------------------------------------------

    /*
     * Reciprocal table for integer chroma and HSL range.
     *
     * Avoids repeated division when estimating saturation
     * and warm-hue position.
     */

    private val INVERSE = FloatArray(256).apply {

        this[0] = 0f

        for (i in 1..255) {

            this[i] = 1f / i.toFloat()
        }
    }


    // --------------------------------------------------------
    // Thread-local reusable scratch resources
    // --------------------------------------------------------

    private class Scratch {

        var pixels = IntArray(0)

        /*
         * Adaptive vibrance gain table.
         *
         * Input: normalized saturation sampled at 256 points.
         * Output: relative chroma multiplier.
         */

        val vibranceGain = FloatArray(256)

        var lastVibrance = Float.NaN


        fun ensureCapacity(
            width: Int,
            height: Int
        ) {

            val rowCount = min(
                TILE_ROWS,
                height
            )

            val required = width * rowCount

            if (pixels.size < required) {

                pixels = IntArray(required)
            }
        }


        fun prepareVibrance(
            vibrance: Float
        ) {

            if (vibrance == lastVibrance) {

                return
            }

            /*
             * Vibrance response:
             *
             * weight = (1 - S)^2
             *
             * gain = 1 + V * weight
             *
             * S = normalized HSL saturation.
             * V = normalized vibrance in [-1, 1].
             *
             * This response emphasizes muted colors while
             * progressively protecting saturated colors.
             */

            for (i in 0..255) {

                val saturation = i / 255f

                val remaining = 1f - saturation

                val adaptiveWeight =
                    remaining * remaining

                vibranceGain[i] = (
                    1f + vibrance * adaptiveWeight
                ).coerceIn(0f, 2f)
            }

            lastVibrance = vibrance
        }
    }


    private val scratchLocal =
        object : ThreadLocal<Scratch>() {

            override fun initialValue(): Scratch {

                return Scratch()
            }
        }


    /*
     * Optional cleanup.
     * Call only from the owning render thread.
     */

    fun releaseCurrentThread() {

        scratchLocal.remove()
    }


    // --------------------------------------------------------
    // Parameter safety
    // --------------------------------------------------------

    private fun parameter(
        params: Map<String, Float>,
        key: String,
        defaultValue: Float,
        minimum: Float,
        maximum: Float
    ): Float {

        val value = params[key] ?: return defaultValue

        return if (value.isFinite()) {

            value.coerceIn(minimum, maximum)

        } else {

            defaultValue
        }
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
    // Smooth interpolation helper
    // --------------------------------------------------------

    private fun smoothstep(
        value: Float
    ): Float {

        val t = value.coerceIn(0f, 1f)

        return t * t * (3f - 2f * t)
    }


    // --------------------------------------------------------
    // Skin-tone range protection
    // --------------------------------------------------------

    private fun skinToneWeight(
        red: Int,
        green: Int,
        blue: Int,
        chroma: Int,
        saturation: Float
    ): Float {

        /*
         * This is a warm-color range heuristic.
         * It does not perform face or person detection.
         *
         * It can also protect similarly colored objects,
         * including wood, sand and warm clothing.
         */

        if (chroma < 3) {

            return 0f
        }

        /*
         * Restrict to the red-dominant warm hue region.
         */

        if (red < green || red < blue) {

            return 0f
        }

        /*
         * Signed hue sector around red.
         *
         * Hue degrees = 60 * (G - B) / chroma
         */

        val hue =
            (green - blue) *
                INVERSE[chroma] * 60f

        /*
         * Soft hue window:
         *
         * Starts:  -8 degrees
         * Full:    12 degrees
         * Full:    35 degrees
         * Ends:    55 degrees
         */

        if (hue <= -8f || hue >= 55f) {

            return 0f
        }

        val hueWeight = when {

            hue < 12f -> {

                smoothstep(
                    (hue + 8f) * 0.05f
                )
            }

            hue > 35f -> {

                smoothstep(
                    (55f - hue) * 0.05f
                )
            }

            else -> {

                1f
            }
        }

        /*
         * Fade protection near neutrals and extremely
         * saturated warm colors.
         *
         * Avoid classifying every pure red/orange pixel
         * as skin-like.
         */

        val neutralWeight = smoothstep(
            (saturation - 0.03f) * 10f
        )

        val saturationWeight = smoothstep(
            (0.95f - saturation) * 4f
        )

        return (
            hueWeight *
                neutralWeight *
                saturationWeight
        ).coerceIn(0f, 1f)
    }


    // --------------------------------------------------------
    // Constant-luma gamut protection
    // --------------------------------------------------------

    private fun limitGainToGamut(
        requestedGain: Float,
        luma: Float,
        maximum: Int,
        minimum: Int
    ): Float {

        /*
         * Reducing chroma always moves RGB toward neutral.
         * Such a transformation cannot leave the RGB gamut.
         */

        if (requestedGain <= 1f) {

            return requestedGain
        }

        /*
         * Maximum and minimum RGB deviations from luma.
         */

        val positiveDeviation =
            maximum - luma

        val negativeDeviation =
            luma - minimum

        val upperHeadroom =
            CHANNEL_MAX - luma

        val lowerHeadroom =
            luma

        /*
         * Check whether the requested enhancement fits
         * without clipping.
         */

        val exceedsUpper =
            positiveDeviation *
                requestedGain > upperHeadroom

        val exceedsLower =
            negativeDeviation *
                requestedGain > lowerHeadroom

        if (!exceedsUpper && !exceedsLower) {

            return requestedGain
        }

        /*
         * Preserve the original chroma direction by limiting
         * a single gain shared by all three channels.
         *
         * At most one floating-point division is required.
         */

        val safeGain = when {

            exceedsUpper && exceedsLower -> {

                val upperProduct =
                    upperHeadroom * negativeDeviation

                val lowerProduct =
                    lowerHeadroom * positiveDeviation

                if (upperProduct < lowerProduct) {

                    upperHeadroom / positiveDeviation

                } else {

                    lowerHeadroom / negativeDeviation
                }
            }

            exceedsUpper -> {

                upperHeadroom / positiveDeviation
            }

            else -> {

                lowerHeadroom / negativeDeviation
            }
        }

        return safeGain.coerceIn(
            1f,
            requestedGain
        )
    }


    // --------------------------------------------------------
    // Fast path: complete grayscale conversion
    // --------------------------------------------------------

    private fun processGrayscale(
        pixels: IntArray,
        count: Int
    ) {

        /*
         * Fixed-point Rec.709 approximation.
         *
         * 13933 + 46871 + 4732 = 65536
         *
         * Coefficients sum exactly to one in Q16 form.
         */

        for (i in 0 until count) {

            val pixel = pixels[i]

            if ((pixel ushr 24) == 0) {

                continue
            }

            val red = (pixel ushr 16) and 255

            val green = (pixel ushr 8) and 255

            val blue = pixel and 255

            if (red == green && green == blue) {

                continue
            }

            val gray = (
                red * 13933 +
                    green * 46871 +
                    blue * 4732 +
                    32768
            ) ushr 16

            pixels[i] = (
                (pixel and -0x1000000) or
                    (gray shl 16) or
                    (gray shl 8) or
                    gray
            )
        }
    }


    // --------------------------------------------------------
    // Fast path: uniform chroma reduction
    // --------------------------------------------------------

    private fun processReduction(
        pixels: IntArray,
        count: Int,
        gain: Float
    ) {

        /*
         * This branch requires:
         *
         * - No vibrance processing
         * - No skin-tone classification
         * - No gamut mapping
         * - No maximum/minimum calculation
         */

        for (i in 0 until count) {

            val pixel = pixels[i]

            if ((pixel ushr 24) == 0) {

                continue
            }

            val red = (pixel ushr 16) and 255

            val green = (pixel ushr 8) and 255

            val blue = pixel and 255

            if (red == green && green == blue) {

                continue
            }

            val luma =
                green +
                    (red - green) * KR +
                    (blue - green) * KB

            val outR =
                luma + (red - luma) * gain

            val outG =
                luma + (green - luma) * gain

            val outB =
                luma + (blue - luma) * gain

            pixels[i] = packRgb(
                original = pixel,
                red = outR,
                green = outG,
                blue = outB
            )
        }
    }


    // --------------------------------------------------------
    // Main adaptive color processing path
    // --------------------------------------------------------

    private fun processAdaptive(
        pixels: IntArray,
        count: Int,
        saturationGain: Float,
        vibranceLut: FloatArray,
        vibranceEnabled: Boolean,
        skinProtection: Float,
        opacity: Float
    ) {

        val inverse = INVERSE

        val protectSkin =
            skinProtection > EPSILON

        val estimateSaturation =
            vibranceEnabled || protectSkin

        for (i in 0 until count) {

            val pixel = pixels[i]

            /*
             * Preserve transparent coverage.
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

            val chroma =
                maximum - minimum

            /*
             * Neutral colors have no chroma to enhance.
             */

            if (chroma == 0) {

                continue
            }

            /*
             * Encoded Rec.709 luma.
             */

            val luma =
                green +
                    (red - green) * KR +
                    (blue - green) * KB

            var requestedGain = saturationGain

            if (estimateSaturation) {

                /*
                 * HSL saturation is used only as the
                 * adaptive selectivity metric.
                 *
                 * The final RGB transformation is performed
                 * around Rec.709 luma.
                 */

                val range =
                    255 - abs(maximum + minimum - 255)

                val saturation = (
                    chroma * inverse[range]
                ).coerceIn(0f, 1f)

                /*
                 * Adaptive vibrance LUT lookup.
                 */

                if (vibranceEnabled) {

                    val index = (
                        saturation * 255f + 0.5f
                    ).toInt().coerceIn(0, 255)

                    requestedGain *=
                        vibranceLut[index]
                }

                /*
                 * Skin protection affects only positive
                 * enhancement, never intentional desaturation.
                 */

                if (
                    protectSkin &&
                    requestedGain > 1f
                ) {

                    val skinWeight = skinToneWeight(
                        red = red,
                        green = green,
                        blue = blue,
                        chroma = chroma,
                        saturation = saturation
                    )

                    if (skinWeight > EPSILON) {

                        val protection =
                            skinWeight * skinProtection

                        requestedGain = (
                            1f +
                                (requestedGain - 1f) *
                                (1f - protection)
                        )
                    }
                }
            }

            if (abs(requestedGain - 1f) <= EPSILON) {

                continue
            }

            /*
             * Keep the transformed color within the
             * valid 8-bit RGB gamut.
             */

            val mappedGain = limitGainToGamut(
                requestedGain = requestedGain,
                luma = luma,
                maximum = maximum,
                minimum = minimum
            )

            /*
             * Merge opacity into the final gain.
             *
             * Mathematically equivalent to interpolating
             * between the input and transformed RGB colors.
             */

            val finalGain =
                1f + (mappedGain - 1f) * opacity

            if (abs(finalGain - 1f) <= EPSILON) {

                continue
            }

            /*
             * Expand or contract the RGB chroma vector
             * around the original luma.
             */

            val outR =
                luma + (red - luma) * finalGain

            val outG =
                luma + (green - luma) * finalGain

            val outB =
                luma + (blue - luma) * finalGain

            pixels[i] = packRgb(
                original = pixel,
                red = outR,
                green = outG,
                blue = outB
            )
        }
    }


    // --------------------------------------------------------
    // Main entry point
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

        val opacity = parameter(
            p,
            "opacity",
            1f,
            0f,
            1f
        )

        if (opacity <= EPSILON) {

            return src
        }

        val saturation = parameter(
            p,
            "saturation",
            10f,
            -100f,
            100f
        )

        val vibrance = parameter(
            p,
            "vibrance",
            30f,
            -100f,
            100f
        )

        /*
         * Identity path.
         */

        if (
            abs(saturation) <= EPSILON &&
            abs(vibrance) <= EPSILON
        ) {

            return src
        }

        val saturationGain = (
            1f + saturation * 0.01f
        ).coerceIn(0f, 2f)

        val normalizedVibrance =
            vibrance * 0.01f

        val vibranceEnabled =
            abs(normalizedVibrance) > EPSILON

        /*
         * Complete desaturation overrides vibrance.
         *
         * Zero saturation gain remains zero regardless
         * of the vibrance multiplier.
         */

        val removeAllChroma =
            saturation <= -100f

        val grayscale =
            removeAllChroma && opacity >= 1f

        /*
         * Negative uniform saturation cannot exceed gamut.
         * The full adaptive pipeline is unnecessary.
         */

        val uniformReduction =
            removeAllChroma ||
                (
                    !vibranceEnabled &&
                        saturationGain <= 1f
                )

        val reductionGain =
            1f + (saturationGain - 1f) * opacity

        val skinProtection = if (uniformReduction) {

            0f

        } else {

            parameter(
                p,
                "skin_protection",
                0.5f,
                0f,
                1f
            )
        }

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        scratch.ensureCapacity(
            width,
            height
        )

        if (
            vibranceEnabled &&
            !uniformReduction
        ) {

            scratch.prepareVibrance(
                normalizedVibrance
            )
        }

        val pixels = scratch.pixels

        /*
         * Only full-resolution Bitmap allocation.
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
             * Bulk source read.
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
             * Choose the appropriate processing path
             * once per tile, not once per pixel.
             */

            when {

                grayscale -> {

                    processGrayscale(
                        pixels = pixels,
                        count = count
                    )
                }

                uniformReduction -> {

                    processReduction(
                        pixels = pixels,
                        count = count,
                        gain = reductionGain
                    )
                }

                else -> {

                    processAdaptive(
                        pixels = pixels,
                        count = count,
                        saturationGain = saturationGain,
                        vibranceLut = scratch.vibranceGain,
                        vibranceEnabled = vibranceEnabled,
                        skinProtection = skinProtection,
                        opacity = opacity
                    )
                }
            }

            /*
             * Bulk output write.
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
