package com.example.engine.effects

import android.graphics.Bitmap

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min


/*
 * ============================================================
 * 3. HUE & SATURATION PROCESSOR
 * ============================================================
 */

internal object HueAndSaturationEffect {

    /*
     * Fixed number of source rows processed at a time.
     *
     * Avoids allocating width * height IntArray buffers.
     */

    private const val TILE_ROWS = 32

    private const val EPSILON = 0.00001f

    private const val CHANNEL_MAX = 255

    private const val HUE_SECTOR_DEGREES = 60f

    private const val HUE_CIRCLE = 360f


    // --------------------------------------------------------
    // Shared read-only lookup tables
    // --------------------------------------------------------

    /*
     * HSL saturation:
     *
     * S = chroma / maximumAvailableChroma
     *
     * Precompute reciprocals for the 8-bit RGB domain.
     */

    private val INVERSE_RANGE = FloatArray(256).apply {

        this[0] = 0f

        for (i in 1..255) {

            this[i] = 1f / i.toFloat()
        }
    }


    // --------------------------------------------------------
    // Reusable per-thread scratch memory
    // --------------------------------------------------------

    private class Scratch {

        var pixels = IntArray(0)

        /*
         * Precomputed hue shift in chroma-relative units.
         *
         * Each possible 8-bit chroma has one entry.
         */

        val hueOffset = FloatArray(256)

        var lastHue = Float.NaN


        fun ensureCapacity(
            width: Int,
            height: Int
        ) {

            val rows = min(
                TILE_ROWS,
                height
            )

            val capacity = width * rows

            if (pixels.size < capacity) {

                pixels = IntArray(capacity)
            }
        }


        fun prepareHue(
            hueDegrees: Float
        ) {

            if (hueDegrees == lastHue) {

                return
            }

            /*
             * Normalize negative shifts into [0, 360).
             */

            val normalized = if (hueDegrees < 0f) {

                hueDegrees + HUE_CIRCLE

            } else {

                hueDegrees
            }

            val sectorShift =
                normalized / HUE_SECTOR_DEGREES

            for (chroma in 0..255) {

                hueOffset[chroma] =
                    chroma * sectorShift
            }

            lastHue = hueDegrees
        }
    }


    private val scratchLocal =
        object : ThreadLocal<Scratch>() {

            override fun initialValue(): Scratch {

                return Scratch()
            }
        }


    /*
     * Call only from the owning rendering thread.
     * Do not release scratch resources once per frame.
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
            .coerceIn(0, CHANNEL_MAX)

        val g = (green + 0.5f)
            .toInt()
            .coerceIn(0, CHANNEL_MAX)

        val b = (blue + 0.5f)
            .toInt()
            .coerceIn(0, CHANNEL_MAX)

        return (
            (original and -0x1000000) or
                (r shl 16) or
                (g shl 8) or
                b
        )
    }


    // --------------------------------------------------------
    // Fast HSL grayscale path
    // --------------------------------------------------------

    private fun processGrayscale(
        pixels: IntArray,
        count: Int,
        opacity: Float
    ) {

        /*
         * Saturation = -100 removes all HSL chroma.
         *
         * HSL lightness:
         * L = (maxRGB + minRGB) / 2
         *
         * This is intentionally not a Rec.709 grayscale
         * conversion; it implements HSL desaturation.
         */

        val fullOpacity = opacity >= 1f

        for (i in 0 until count) {

            val pixel = pixels[i]

            if ((pixel ushr 24) == 0) {

                continue
            }

            val r = (pixel ushr 16) and 255

            val g = (pixel ushr 8) and 255

            val b = pixel and 255

            val maximum = max(r, max(g, b))

            val minimum = min(r, min(g, b))

            if (maximum == minimum) {

                continue
            }

            val sum = maximum + minimum

            if (fullOpacity) {

                val gray = (sum + 1) ushr 1

                pixels[i] = (
                    (pixel and -0x1000000) or
                        (gray shl 16) or
                        (gray shl 8) or
                        gray
                )

            } else {

                val gray = sum * 0.5f

                pixels[i] = packRgb(
                    original = pixel,
                    red = r + (gray - r) * opacity,
                    green = g + (gray - g) * opacity,
                    blue = b + (gray - b) * opacity
                )
            }
        }
    }


    // --------------------------------------------------------
    // Optimized saturation and vibrance path
    // Used when hue rotation is disabled.
    // --------------------------------------------------------

    private fun processChromaOnly(
        pixels: IntArray,
        count: Int,
        saturationGain: Float,
        vibrance: Float,
        opacity: Float
    ) {

        val inverseRange = INVERSE_RANGE

        val vibranceEnabled =
            abs(vibrance) > EPSILON

        for (i in 0 until count) {

            val pixel = pixels[i]

            /*
             * Ignore fully transparent pixels.
             */

            if ((pixel ushr 24) == 0) {

                continue
            }

            val r = (pixel ushr 16) and 255

            val g = (pixel ushr 8) and 255

            val b = pixel and 255

            val maximum = max(r, max(g, b))

            val minimum = min(r, min(g, b))

            val chroma = maximum - minimum

            /*
             * Neutral colors have no defined hue.
             * Saturation amplification must not introduce
             * an arbitrary color cast.
             */

            if (chroma == 0) {

                continue
            }

            val sum = maximum + minimum

            /*
             * Maximum legal RGB chroma at this HSL lightness.
             *
             * range = 255 - abs(max + min - 255)
             */

            val range = 255 - abs(sum - 255)

            val maxGain =
                range * inverseRange[chroma]

            /*
             * Saturation gain cannot exceed available gamut.
             */

            var gain = min(
                saturationGain,
                maxGain
            )

            if (vibranceEnabled) {

                /*
                 * Normalized saturation after the explicit
                 * saturation adjustment.
                 */

                val saturation = (
                    chroma * gain * inverseRange[range]
                ).coerceIn(0f, 1f)

                /*
                 * Adaptive vibrance:
                 *
                 * S' = S + V * S * (1 - S)
                 *
                 * In gain form:
                 *
                 * gain' = gain * (1 + V * (1 - S))
                 *
                 * Muted colors receive a larger relative
                 * adjustment than saturated colors.
                 *
                 * Neutral colors remain neutral.
                 */

                gain *= (
                    1f + vibrance * (1f - saturation)
                )

                gain = gain.coerceIn(
                    0f,
                    maxGain
                )
            }

            /*
             * Blend the chroma gain directly.
             * Avoid computing a second RGB image.
             */

            val finalGain =
                1f + (gain - 1f) * opacity

            if (abs(finalGain - 1f) <= EPSILON) {

                continue
            }

            val lightness = sum * 0.5f

            val outR =
                lightness + (r - lightness) * finalGain

            val outG =
                lightness + (g - lightness) * finalGain

            val outB =
                lightness + (b - lightness) * finalGain

            pixels[i] = packRgb(
                original = pixel,
                red = outR,
                green = outG,
                blue = outB
            )
        }
    }


    // --------------------------------------------------------
    // Hue rotation + saturation + vibrance
    // --------------------------------------------------------

    private fun processHueAndChroma(
        pixels: IntArray,
        count: Int,
        hueOffset: FloatArray,
        saturationGain: Float,
        vibrance: Float,
        opacity: Float
    ) {

        val inverseRange = INVERSE_RANGE

        val vibranceEnabled =
            abs(vibrance) > EPSILON

        val adjustChroma =
            vibranceEnabled ||
                abs(saturationGain - 1f) > EPSILON

        val fullOpacity = opacity >= 1f

        for (i in 0 until count) {

            val pixel = pixels[i]

            if ((pixel ushr 24) == 0) {

                continue
            }

            val r = (pixel ushr 16) and 255

            val g = (pixel ushr 8) and 255

            val b = pixel and 255

            val maximum = max(r, max(g, b))

            val minimum = min(r, min(g, b))

            val chroma = maximum - minimum

            if (chroma == 0) {

                continue
            }

            val sum = maximum + minimum

            val d = chroma.toFloat()

            /*
             * Represent hue in chroma-relative sector units.
             *
             * Standard HSL hue:
             *
             * H = sector * 60 degrees
             *
             * Here:
             *
             * h = sector * chroma
             *
             * This representation eliminates per-pixel
             * division when calculating hue.
             */

            var h = when {

                maximum == r -> {

                    (g - b).toFloat()
                }

                maximum == g -> {

                    (b - r).toFloat() + 2f * d
                }

                else -> {

                    (r - g).toFloat() + 4f * d
                }
            }

            /*
             * Apply the precomputed hue offset.
             */

            h += hueOffset[chroma]

            val circle = 6f * d

            /*
             * Existing hue is in [-1, 5] sectors.
             * Offset is normalized into [0, 6) sectors.
             * At most one wrap is necessary.
             */

            if (h < 0f) {

                h += circle

            } else if (h >= circle) {

                h -= circle
            }

            var gain = 1f

            if (adjustChroma) {

                val range = 255 - abs(sum - 255)

                val maxGain =
                    range * inverseRange[chroma]

                gain = min(
                    saturationGain,
                    maxGain
                )

                if (vibranceEnabled) {

                    val saturation = (
                        d * gain * inverseRange[range]
                    ).coerceIn(0f, 1f)

                    gain *= (
                        1f +
                            vibrance * (1f - saturation)
                    )

                    gain = gain.coerceIn(
                        0f,
                        maxGain
                    )
                }
            }

            /*
             * Restore original HSL lightness.
             *
             * newMin = L - newChroma / 2
             * newMax = L + newChroma / 2
             */

            val newChroma = d * gain

            val low = (
                sum.toFloat() - newChroma
            ) * 0.5f

            val high = low + newChroma

            val outR: Float

            val outG: Float

            val outB: Float

            /*
             * Reconstruct RGB from the six hue sectors.
             *
             * No trigonometric functions.
             * No Color.HSVToColor().
             * No temporary HSV arrays.
             */

            when {

                h < d -> {

                    // Red -> Yellow

                    outR = high

                    outG = low + h * gain

                    outB = low
                }

                h < 2f * d -> {

                    // Yellow -> Green

                    outR = low + (2f * d - h) * gain

                    outG = high

                    outB = low
                }

                h < 3f * d -> {

                    // Green -> Cyan

                    outR = low

                    outG = high

                    outB = low + (h - 2f * d) * gain
                }

                h < 4f * d -> {

                    // Cyan -> Blue

                    outR = low

                    outG = low + (4f * d - h) * gain

                    outB = high
                }

                h < 5f * d -> {

                    // Blue -> Magenta

                    outR = low + (h - 4f * d) * gain

                    outG = low

                    outB = high
                }

                else -> {

                    // Magenta -> Red

                    outR = high

                    outG = low

                    outB = low + (6f * d - h) * gain
                }
            }

            /*
             * RGB opacity interpolation.
             *
             * Full opacity directly returns the transformed
             * color. Partial opacity mixes the original and
             * transformed RGB values.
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
                    red = r + (outR - r) * opacity,
                    green = g + (outG - g) * opacity,
                    blue = b + (outB - b) * opacity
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

        val hue = parameter(
            p,
            "hue",
            0f,
            -180f,
            180f
        )

        val saturation = parameter(
            p,
            "saturation",
            15f,
            -100f,
            100f
        )

        val vibrance = parameter(
            p,
            "vibrance",
            20f,
            -100f,
            100f
        )

        val rotateHue =
            abs(hue) > EPSILON

        /*
         * Identity fast path.
         */

        if (
            !rotateHue &&
            abs(saturation) <= EPSILON &&
            abs(vibrance) <= EPSILON
        ) {

            return src
        }

        /*
         * Precompute controls once per frame.
         */

        val saturationGain =
            1f + saturation * 0.01f

        val normalizedVibrance =
            vibrance * 0.01f

        val grayscale =
            saturation <= -100f

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        scratch.ensureCapacity(
            width,
            height
        )

        if (rotateHue && !grayscale) {

            scratch.prepareHue(hue)
        }

        val pixels = scratch.pixels

        /*
         * The only full-resolution Bitmap allocation.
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
             * Bulk pixel read.
             * Android exposes unpremultiplied ARGB values.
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
             * Select processing path once per tile.
             */

            when {

                grayscale -> {

                    processGrayscale(
                        pixels = pixels,
                        count = count,
                        opacity = opacity
                    )
                }

                !rotateHue -> {

                    processChromaOnly(
                        pixels = pixels,
                        count = count,
                        saturationGain = saturationGain,
                        vibrance = normalizedVibrance,
                        opacity = opacity
                    )
                }

                else -> {

                    processHueAndChroma(
                        pixels = pixels,
                        count = count,
                        hueOffset = scratch.hueOffset,
                        saturationGain = saturationGain,
                        vibrance = normalizedVibrance,
                        opacity = opacity
                    )
                }
            }

            /*
             * Bulk pixel write.
             * Preserves the original alpha channel.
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
