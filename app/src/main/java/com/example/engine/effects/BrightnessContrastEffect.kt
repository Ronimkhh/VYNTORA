package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min


/*
 * ============================================================
 * 4. BRIGHTNESS / CONTRAST PROCESSOR
 * ============================================================
 */

internal object BrightnessContrastEffect {

    /*
     * Tiled processing limits scratch memory usage.
     */

    private const val TILE_ROWS = 32

    private const val EPSILON = 0.00001f

    private const val CHANNEL_MAX = 255f

    /*
     * Maximum tonal roll-off width.
     *
     * Limit protection to the outer portions of the
     * tonal range to avoid flattening the entire image.
     */

    private const val MAX_KNEE = 0.25f


    // --------------------------------------------------------
    // Thread-local reusable rendering resources
    // --------------------------------------------------------

    private class Scratch {

        var pixels = IntArray(0)

        /*
         * Single-channel tonal lookup table.
         *
         * The same curve is evaluated independently
         * for red, green and blue.
         */

        val lut = IntArray(256)

        /*
         * Native Canvas affine rendering resources.
         */

        val canvas = Canvas()

        val bounds = Rect()

        val colorMatrix = ColorMatrix()

        val matrixValues = FloatArray(20).apply {

            /*
             * Preserve input alpha.
             */

            this[18] = 1f
        }

        val paint = Paint().apply {

            isAntiAlias = false

            isFilterBitmap = false

            isDither = false
        }

        /*
         * Cache the last native color transformation.
         */

        var lastMatrixGain = Float.NaN

        var lastMatrixOffset = Float.NaN

        /*
         * Cache the last compiled tonal curve.
         */

        var lastLutGain = Float.NaN

        var lastLutOffset = Float.NaN

        var lastHighlightKnee = Float.NaN

        var lastShadowKnee = Float.NaN

        var lastOpacity = Float.NaN

        var lutIsIdentity = false


        // ----------------------------------------------------
        // Reusable tile allocation
        // ----------------------------------------------------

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
        // Native affine color filter preparation
        // ----------------------------------------------------

        fun prepareMatrix(
            gain: Float,
            offset: Float
        ) {

            if (
                gain == lastMatrixGain &&
                offset == lastMatrixOffset
            ) {

                return
            }

            /*
             * Android ColorMatrix operates on channel values
             * expressed using the 0..255 convention.
             *
             * R' = gain * R + offset
             * G' = gain * G + offset
             * B' = gain * B + offset
             * A' = A
             */

            matrixValues[0] = gain

            matrixValues[4] = offset

            matrixValues[6] = gain

            matrixValues[9] = offset

            matrixValues[12] = gain

            matrixValues[14] = offset

            colorMatrix.set(matrixValues)

            /*
             * ColorMatrixColorFilter copies the matrix.
             * Create a new filter only when its coefficients
             * change.
             */

            paint.colorFilter =
                ColorMatrixColorFilter(colorMatrix)

            lastMatrixGain = gain

            lastMatrixOffset = offset
        }


        // ----------------------------------------------------
        // Cached nonlinear tonal lookup table
        // ----------------------------------------------------

        fun prepareLut(
            gain: Float,
            offset: Float,
            highlightKnee: Float,
            shadowKnee: Float,
            opacity: Float
        ) {

            if (
                gain == lastLutGain &&
                offset == lastLutOffset &&
                highlightKnee == lastHighlightKnee &&
                shadowKnee == lastShadowKnee &&
                opacity == lastOpacity
            ) {

                return
            }

            val highlightStart =
                1f - highlightKnee

            var identity = true

            for (i in 0..255) {

                val original =
                    i / CHANNEL_MAX

                /*
                 * Affine brightness and contrast transform.
                 */

                val transformed =
                    original * gain + offset

                /*
                 * Apply a smooth shoulder or toe only when
                 * the corresponding side requires protection.
                 *
                 * Both curves are continuous with unit slope
                 * at their respective knee boundaries.
                 */

                val mapped = when {

                    shadowKnee > EPSILON &&
                        transformed < shadowKnee -> {

                        /*
                         * Rational shadow toe.
                         *
                         * At the knee:
                         * output = shadowKnee
                         * slope = 1
                         *
                         * As the input decreases:
                         * output approaches zero smoothly.
                         */

                        val distance =
                            shadowKnee - transformed

                        shadowKnee *
                            (
                                shadowKnee /
                                    (shadowKnee + distance)
                            )
                    }

                    highlightKnee > EPSILON &&
                        transformed > highlightStart -> {

                        /*
                         * Rational highlight shoulder.
                         *
                         * At the knee:
                         * output = highlightStart
                         * slope = 1
                         *
                         * As input increases:
                         * output approaches one smoothly.
                         */

                        val distance =
                            transformed - highlightStart

                        highlightStart +
                            highlightKnee *
                            (
                                distance /
                                    (highlightKnee + distance)
                            )
                    }

                    else -> {

                        transformed
                    }
                }.coerceIn(0f, 1f)

                /*
                 * Interpolate the original value with the
                 * final mapped and clamped output.
                 *
                 * This reproduces normal effect-opacity
                 * semantics even when clipping occurs.
                 */

                val mixed =
                    original + (mapped - original) * opacity

                val output = (
                    mixed * CHANNEL_MAX + 0.5f
                ).toInt().coerceIn(0, 255)

                lut[i] = output

                if (output != i) {

                    identity = false
                }
            }

            lutIsIdentity = identity

            lastLutGain = gain

            lastLutOffset = offset

            lastHighlightKnee = highlightKnee

            lastShadowKnee = shadowKnee

            lastOpacity = opacity
        }


        fun release() {

            canvas.setBitmap(null)

            paint.colorFilter = null
        }
    }


    private val scratchLocal =
        object : ThreadLocal<Scratch>() {

            override fun initialValue(): Scratch {

                return Scratch()
            }
        }


    /*
     * Call on the owning render thread during teardown.
     * Never call once per frame.
     */

    fun releaseCurrentThread() {

        scratchLocal.get()?.release()

        scratchLocal.remove()
    }


    // --------------------------------------------------------
    // Numeric parameter safety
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
    // Contrast response
    // --------------------------------------------------------

    private fun contrastGain(
        contrast: Float
    ): Float {

        /*
         * Input range: [-1, 1]
         *
         * Negative contrast:
         *     -1.00 -> 0.00x
         *     -0.50 -> 0.50x
         *      0.00 -> 1.00x
         *
         * Positive contrast:
         *      0.00 -> 1.00x
         *      0.50 -> 1.75x
         *      1.00 -> 3.00x
         *
         * Both sides have matching first derivative
         * around the neutral control position.
         */

        return if (contrast <= 0f) {

            1f + contrast

        } else {

            1f + contrast + contrast * contrast
        }
    }


    // --------------------------------------------------------
    // Adaptive protection width
    // --------------------------------------------------------

    private fun calculateKnee(
        overflow: Float,
        protection: Float
    ): Float {

        if (
            overflow <= EPSILON ||
            protection <= EPSILON
        ) {

            return 0f
        }

        /*
         * Protection becomes stronger as the affine
         * transform extends beyond the legal RGB range.
         *
         * Scaling against overshoot prevents a large tonal
         * shift when protection first becomes active.
         */

        val width = min(
            MAX_KNEE,
            overflow * 1.5f
        )

        return width * protection
    }


    // --------------------------------------------------------
    // Native Canvas processing path
    // --------------------------------------------------------

    private fun applyNative(
        src: Bitmap,
        scratch: Scratch,
        gain: Float,
        offset: Float
    ): Bitmap {

        val width = src.width

        val height = src.height

        scratch.prepareMatrix(
            gain = gain,
            offset = offset * CHANNEL_MAX
        )

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        val canvas = scratch.canvas

        val bounds = scratch.bounds

        bounds.set(
            0,
            0,
            width,
            height
        )

        try {

            canvas.setBitmap(output)

            /*
             * Single native draw operation.
             *
             * No saveLayer().
             * No intermediate Bitmap.
             * No Kotlin full-resolution pixel loop.
             */

            canvas.drawBitmap(
                src,
                bounds,
                bounds,
                scratch.paint
            )

        } finally {

            /*
             * Avoid retaining the returned Bitmap through
             * the thread-local Canvas.
             */

            canvas.setBitmap(null)
        }

        return output
    }


    // --------------------------------------------------------
    // LUT processing path
    // --------------------------------------------------------

    private fun applyLut(
        src: Bitmap,
        scratch: Scratch
    ): Bitmap {

        if (scratch.lutIsIdentity) {

            return src
        }

        val width = src.width

        val height = src.height

        scratch.ensureCapacity(
            width,
            height
        )

        val pixels = scratch.pixels

        val lut = scratch.lut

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
             * Three lookup operations per visible RGB pixel.
             *
             * All nonlinear calculations are already compiled
             * into the 256-entry lookup table.
             */

            for (i in 0 until count) {

                val pixel = pixels[i]

                if ((pixel ushr 24) == 0) {

                    continue
                }

                val red = lut[
                    (pixel ushr 16) and 255
                ]

                val green = lut[
                    (pixel ushr 8) and 255
                ]

                val blue = lut[
                    pixel and 255
                ]

                /*
                 * Preserve original alpha exactly.
                 */

                pixels[i] = (
                    (pixel and -0x1000000) or
                        (red shl 16) or
                        (green shl 8) or
                        blue
                )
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

        if (
            src.width <= 0 ||
            src.height <= 0
        ) {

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
         * Inactive effect.
         */

        if (opacity <= EPSILON) {

            return src
        }

        val brightness = parameter(
            p,
            "brightness",
            5f,
            -100f,
            100f
        ) * 0.01f

        val contrast = parameter(
            p,
            "contrast",
            15f,
            -100f,
            100f
        ) * 0.01f

        /*
         * Identity path.
         *
         * Pivot and protection do not independently
         * modify an unadjusted image.
         */

        if (
            abs(brightness) <= EPSILON &&
            abs(contrast) <= EPSILON
        ) {

            return src
        }

        val pivot = parameter(
            p,
            "pivot",
            0.5f,
            0f,
            1f
        )

        val highlightProtection = parameter(
            p,
            "highlight_protection",
            0.65f,
            0f,
            1f
        )

        val shadowProtection = parameter(
            p,
            "shadow_protection",
            0.55f,
            0f,
            1f
        )

        /*
         * Contrast around an adjustable pivot:
         *
         * output =
         *     (input - pivot) * gain
         *     + pivot
         *     + brightness
         *
         * Combined affine coefficients:
         *
         * output = input * gain + offset
         */

        val gain = contrastGain(contrast)

        val offset =
            pivot * (1f - gain) + brightness

        /*
         * Because contrast gain is never negative,
         * the minimum and maximum transformed values
         * occur at input 0 and input 1.
         */

        val minimumOutput = offset

        val maximumOutput = gain + offset

        val shadowOverflow = max(
            0f,
            -minimumOutput
        )

        val highlightOverflow = max(
            0f,
            maximumOutput - 1f
        )

        /*
         * Activate protection only on sides that would
         * otherwise exceed the legal output range.
         */

        val shadowKnee = calculateKnee(
            overflow = shadowOverflow,
            protection = shadowProtection
        )

        val highlightKnee = calculateKnee(
            overflow = highlightOverflow,
            protection = highlightProtection
        )

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        val nonlinearProtection =
            shadowKnee > EPSILON ||
                highlightKnee > EPSILON

        val clippingPossible =
            minimumOutput < 0f ||
                maximumOutput > 1f

        /*
         * Native affine rendering is exact for:
         *
         * 1. Unprotected full-opacity transformations.
         *
         * 2. Unprotected partial-opacity transformations
         *    when no intermediate clipping is required.
         *
         * If clipping occurs before partial opacity mixing,
         * an affine matrix alone cannot reproduce the same
         * result. Use the LUT path in that case.
         */

        val useNative =
            !nonlinearProtection &&
                (
                    opacity >= 1f ||
                        !clippingPossible
                )

        if (useNative) {

            /*
             * Merge opacity into affine coefficients.
             */

            val effectiveGain =
                1f + (gain - 1f) * opacity

            val effectiveOffset =
                offset * opacity

            return applyNative(
                src = src,
                scratch = scratch,
                gain = effectiveGain,
                offset = effectiveOffset
            )
        }

        /*
         * Nonlinear or clipping-sensitive processing.
         *
         * Recompile only when the curve actually changes.
         */

        scratch.prepareLut(
            gain = gain,
            offset = offset,
            highlightKnee = highlightKnee,
            shadowKnee = shadowKnee,
            opacity = opacity
        )

        return applyLut(
            src = src,
            scratch = scratch
        )
    }
}
