package com.example.engine.effects

import android.graphics.Bitmap

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin


/*
 * ============================================================
 * 3. HUE SHIFT PROCESSOR
 * ============================================================
 */

internal object HueShiftEffect {

    private const val TILE_ROWS = 32

    private const val EPSILON = 0.00001f

    private const val MAX_CHANNEL = 255f

    /*
     * Rec.709 luma coefficients for nonlinear RGB.
     *
     * Y' = 0.2126 R' + 0.7152 G' + 0.0722 B'
     */

    private const val KR = 0.2126f

    private const val KG = 0.7152f

    private const val KB = 0.0722f

    /*
     * Y'CbCr chroma reconstruction coefficients.
     *
     * R' = Y' + CR_SCALE * Cr
     * B' = Y' + CB_SCALE * Cb
     */

    private const val CR_SCALE = 1.5748f

    private const val CB_SCALE = 1.8556f

    private const val INV_KG = 1f / KG

    private const val RED_TO_GREEN = KR * INV_KG

    private const val BLUE_TO_GREEN = KB * INV_KG


    // --------------------------------------------------------
    // Reusable thread-local resources
    // --------------------------------------------------------

    private class Scratch {

        var pixels = IntArray(0)

        var lastHue = Float.NaN

        /*
         * Precomputed rotation coefficients.
         *
         * The RGB chroma deviations are:
         *
         * dr = R - Y
         * db = B - Y
         *
         * Rotated deviations:
         *
         * dr' = m00 * dr + m01 * db
         * db' = m10 * dr + m11 * db
         */

        var m00 = 1f

        var m01 = 0f

        var m10 = 0f

        var m11 = 1f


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


        fun prepareRotation(
            hue: Float
        ) {

            if (hue == lastHue) {

                return
            }

            val cosine: Float

            val sine: Float

            /*
             * Exact cardinal-angle coefficients avoid
             * floating-point trigonometric residuals.
             */

            when (hue) {

                90f -> {

                    cosine = 0f

                    sine = 1f
                }

                -90f -> {

                    cosine = 0f

                    sine = -1f
                }

                180f, -180f -> {

                    cosine = -1f

                    sine = 0f
                }

                0f -> {

                    cosine = 1f

                    sine = 0f
                }

                else -> {

                    val radians =
                        hue.toDouble() * PI / 180.0

                    cosine = cos(radians).toFloat()

                    sine = sin(radians).toFloat()
                }
            }

            /*
             * Cb = db / CB_SCALE
             * Cr = dr / CR_SCALE
             *
             * Rotate the normalized chroma coordinates.
             *
             * Positive controls follow the direction from
             * red toward yellow/green.
             *
             * Cr' = cos * Cr + sin * Cb
             * Cb' = cos * Cb - sin * Cr
             *
             * Fold normalization and reconstruction into
             * four reusable coefficients.
             */

            m00 = cosine

            m01 = sine * (CR_SCALE / CB_SCALE)

            m10 = -sine * (CB_SCALE / CR_SCALE)

            m11 = cosine

            lastHue = hue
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
     * Invoke on the owning render thread at teardown.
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
    // Angle normalization
    // --------------------------------------------------------

    private fun normalizeHue(
        degrees: Float
    ): Float {

        /*
         * Input range is already constrained to [-360, 360].
         *
         * Normalize into [-180, 180].
         *
         * This preserves full-circle keyframe animation
         * while removing redundant periodic rotations.
         */

        return when {

            degrees > 180f -> degrees - 360f

            degrees < -180f -> degrees + 360f

            else -> degrees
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

        /*
         * Gamut mapping has already constrained RGB.
         *
         * Final clamping guards against rounding error.
         */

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
    // Hue rotation and constant-luma gamut mapping
    // --------------------------------------------------------

    private fun processTile(
        pixels: IntArray,
        count: Int,
        scratch: Scratch,
        opacity: Float
    ) {

        /*
         * Resolve coefficients once outside the pixel loop.
         */

        val m00 = scratch.m00

        val m01 = scratch.m01

        val m10 = scratch.m10

        val m11 = scratch.m11

        val fullOpacity = opacity >= 1f

        for (i in 0 until count) {

            val pixel = pixels[i]

            /*
             * Fully transparent pixels require no processing.
             */

            if ((pixel ushr 24) == 0) {

                continue
            }

            val r = (pixel ushr 16) and 255

            val g = (pixel ushr 8) and 255

            val b = pixel and 255

            /*
             * Exact neutral-axis preservation.
             *
             * Black, white and all grayscale colors
             * remain unmodified.
             */

            if (r == g && g == b) {

                continue
            }

            /*
             * Rec.709 encoded luma.
             *
             * Equivalent to:
             *
             * KR * R + KG * G + KB * B
             *
             * Rearranged using KR + KG + KB = 1
             * to reduce multiplication count.
             */

            val luma =
                g + (r - g) * KR + (b - g) * KB

            /*
             * Convert into chroma deviations.
             */

            val originalRedChroma = r - luma

            val originalBlueChroma = b - luma

            /*
             * Rotate chroma without changing luma.
             */

            val rotatedRed =
                m00 * originalRedChroma +
                    m01 * originalBlueChroma

            val rotatedBlue =
                m10 * originalRedChroma +
                    m11 * originalBlueChroma

            /*
             * Recover green chroma from the invariant:
             *
             * KR * dr + KG * dg + KB * db = 0
             *
             * Therefore:
             *
             * dg = -(KR * dr + KB * db) / KG
             */

            val rotatedGreen =
                -RED_TO_GREEN * rotatedRed -
                    BLUE_TO_GREEN * rotatedBlue

            /*
             * Determine the extrema of the rotated
             * chroma vector.
             */

            val maximum = max(
                rotatedRed,
                max(rotatedGreen, rotatedBlue)
            )

            val minimum = min(
                rotatedRed,
                min(rotatedGreen, rotatedBlue)
            )

            val upperHeadroom =
                MAX_CHANNEL - luma

            val lowerHeadroom =
                luma

            var gamutScale = 1f

            /*
             * Constant-luma gamut mapping.
             *
             * Direct RGB clipping would disturb brightness
             * and chroma direction.
             *
             * Instead, scale the entire chroma vector
             * toward the neutral axis while keeping Y fixed.
             *
             * In-gamut pixels need no division.
             */

            val exceedsUpper =
                maximum > upperHeadroom

            val exceedsLower =
                -minimum > lowerHeadroom

            if (exceedsUpper && exceedsLower) {

                /*
                 * Both limits are exceeded.
                 *
                 * Compare the candidate scale factors
                 * with cross multiplication.
                 *
                 * upperHeadroom / maximum
                 * versus
                 * lowerHeadroom / -minimum
                 *
                 * This requires only one division.
                 */

                val upperProduct =
                    upperHeadroom * -minimum

                val lowerProduct =
                    lowerHeadroom * maximum

                gamutScale = if (
                    upperProduct < lowerProduct
                ) {

                    upperHeadroom / maximum

                } else {

                    lowerHeadroom / -minimum
                }

            } else if (exceedsUpper) {

                gamutScale =
                    upperHeadroom / maximum

            } else if (exceedsLower) {

                gamutScale =
                    lowerHeadroom / -minimum
            }

            /*
             * Reconstruct legal RGB around original luma.
             */

            val outR =
                luma + rotatedRed * gamutScale

            val outG =
                luma + rotatedGreen * gamutScale

            val outB =
                luma + rotatedBlue * gamutScale

            /*
             * RGB interpolation between two colors sharing
             * the same luma also preserves that luma,
             * subject to final 8-bit rounding.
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

        /*
         * Allocation-free inactive path.
         */

        if (opacity <= EPSILON) {

            return src
        }

        val rawHue = parameter(
            p,
            "hue",
            45f,
            -360f,
            360f
        )

        val hue = normalizeHue(rawHue)

        /*
         * 0, +360 and -360 degrees are identity rotations.
         */

        if (abs(hue) <= EPSILON) {

            return src
        }

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        scratch.ensureCapacity(
            width,
            height
        )

        /*
         * Trigonometric functions are evaluated only
         * when the normalized angle changes.
         */

        scratch.prepareRotation(hue)

        val pixels = scratch.pixels

        /*
         * Allocate only the final full-resolution result.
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
             * Bulk read.
             * No individual Bitmap.getPixel() calls.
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

            processTile(
                pixels = pixels,
                count = count,
                scratch = scratch,
                opacity = opacity
            )

            /*
             * Bulk write.
             * No individual Bitmap.setPixel() calls.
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
