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
 * 4. COLOR ADJUST PROCESSOR
 * ============================================================
 */

internal object ColorAdjustEffect {

    private const val TILE_ROWS = 32

    private const val EPSILON = 0.00001f

    private const val RGB_MAX = 255f

    private const val MAX_KNEE = 0.25f

    /*
     * Encoded Rec.709 luma coefficients.
     */

    private const val KR = 0.2126f

    private const val KG = 0.7152f

    private const val KB = 0.0722f


    // --------------------------------------------------------
    // Thread-local reusable resources
    // --------------------------------------------------------

    private class Scratch {

        var pixels = IntArray(0)

        /*
         * Float LUT preserves intermediate precision.
         * Only the final RGB output is quantized to 8-bit.
         */

        val toneLut = FloatArray(256)

        /*
         * Used only when chroma adjustments are inactive.
         */

        val toneOnlyLut = IntArray(256)

        /*
         * Cached tone configuration.
         */

        var lastToneGain = Float.NaN

        var lastToneOffset = Float.NaN

        var lastShadowKnee = Float.NaN

        var lastHighlightKnee = Float.NaN

        var lastToneOnlyOpacity = Float.NaN

        var toneOnlyDirty = true

        var toneOnlyIdentity = false

        /*
         * Native affine renderer resources.
         */

        val canvas = Canvas()

        val bounds = Rect()

        val matrix = ColorMatrix()

        val matrixValues = FloatArray(20).apply {

            this[18] = 1f
        }

        val paint = Paint().apply {

            isAntiAlias = false

            isFilterBitmap = false

            isDither = false
        }

        var lastMatrixGain = Float.NaN

        var lastMatrixOffset = Float.NaN

        var lastMatrixSaturation = Float.NaN

        var lastMatrixOpacity = Float.NaN


        // ----------------------------------------------------
        // Scratch memory allocation
        // ----------------------------------------------------

        fun ensureCapacity(
            width: Int,
            height: Int
        ) {

            val required =
                width * min(TILE_ROWS, height)

            if (pixels.size < required) {

                pixels = IntArray(required)
            }
        }


        // ----------------------------------------------------
        // Compile brightness and contrast into a float LUT
        // ----------------------------------------------------

        fun prepareToneLut(
            gain: Float,
            offset: Float,
            shadowKnee: Float,
            highlightKnee: Float
        ) {

            if (
                gain == lastToneGain &&
                offset == lastToneOffset &&
                shadowKnee == lastShadowKnee &&
                highlightKnee == lastHighlightKnee
            ) {

                return
            }

            val identity =
                gain == 1f &&
                    offset == 0f &&
                    shadowKnee == 0f &&
                    highlightKnee == 0f

            val highlightStart =
                1f - highlightKnee

            for (i in 0..255) {

                if (identity) {

                    toneLut[i] = i.toFloat()

                    continue
                }

                val original = i / RGB_MAX

                val transformed =
                    original * gain + offset

                /*
                 * Smooth toe and shoulder.
                 * These curves are continuous with unit
                 * slope at their respective knee points.
                 */

                val mapped = when {

                    shadowKnee > EPSILON &&
                        transformed < shadowKnee -> {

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
                }

                toneLut[i] =
                    mapped.coerceIn(0f, 1f) * RGB_MAX
            }

            lastToneGain = gain

            lastToneOffset = offset

            lastShadowKnee = shadowKnee

            lastHighlightKnee = highlightKnee

            toneOnlyDirty = true
        }


        // ----------------------------------------------------
        // Compile tonal output when chroma controls are off
        // ----------------------------------------------------

        fun prepareToneOnlyLut(
            opacity: Float
        ) {

            if (
                !toneOnlyDirty &&
                opacity == lastToneOnlyOpacity
            ) {

                return
            }

            var identity = true

            for (i in 0..255) {

                val adjusted = toneLut[i]

                val mixed =
                    i + (adjusted - i) * opacity

                val result = (
                    mixed + 0.5f
                ).toInt().coerceIn(0, 255)

                toneOnlyLut[i] = result

                if (result != i) {

                    identity = false
                }
            }

            toneOnlyIdentity = identity

            lastToneOnlyOpacity = opacity

            toneOnlyDirty = false
        }


        // ----------------------------------------------------
        // Native affine matrix preparation
        // ----------------------------------------------------

        fun prepareMatrix(
            gain: Float,
            offset: Float,
            saturationGain: Float,
            opacity: Float
        ) {

            if (
                gain == lastMatrixGain &&
                offset == lastMatrixOffset &&
                saturationGain == lastMatrixSaturation &&
                opacity == lastMatrixOpacity
            ) {

                return
            }

            /*
             * Saturation matrix:
             *
             * adjustedRGB =
             *     saturationGain * RGB
             *     + (1 - saturationGain) * luma
             *
             * Fuse brightness, contrast, saturation and
             * effect opacity into a single affine matrix.
             *
             * This path is used only when intermediate
             * clipping or nonlinear processing is unnecessary.
             */

            val inverseSaturation =
                1f - saturationGain

            val chroma =
                gain * saturationGain * opacity

            val lumaFactor =
                gain * inverseSaturation * opacity

            val originalWeight =
                1f - opacity

            val redWeight =
                KR * lumaFactor

            val greenWeight =
                KG * lumaFactor

            val blueWeight =
                KB * lumaFactor

            val diagonal =
                chroma + originalWeight

            val translation =
                offset * RGB_MAX * opacity

            /*
             * Red output row.
             */

            matrixValues[0] =
                diagonal + redWeight

            matrixValues[1] =
                greenWeight

            matrixValues[2] =
                blueWeight

            matrixValues[4] =
                translation

            /*
             * Green output row.
             */

            matrixValues[5] =
                redWeight

            matrixValues[6] =
                diagonal + greenWeight

            matrixValues[7] =
                blueWeight

            matrixValues[9] =
                translation

            /*
             * Blue output row.
             */

            matrixValues[10] =
                redWeight

            matrixValues[11] =
                greenWeight

            matrixValues[12] =
                diagonal + blueWeight

            matrixValues[14] =
                translation

            /*
             * Alpha row remains [0, 0, 0, 1, 0].
             */

            matrix.set(matrixValues)

            paint.colorFilter =
                ColorMatrixColorFilter(matrix)

            lastMatrixGain = gain

            lastMatrixOffset = offset

            lastMatrixSaturation = saturationGain

            lastMatrixOpacity = opacity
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
     * Optional renderer-thread cleanup.
     * Never invoke once per frame.
     */

    fun releaseCurrentThread() {

        scratchLocal.get()?.release()

        scratchLocal.remove()
    }


    // --------------------------------------------------------
    // Parameter validation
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

        return if (contrast <= 0f) {

            1f + contrast

        } else {

            1f + contrast + contrast * contrast
        }
    }


    // --------------------------------------------------------
    // Adaptive tonal protection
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

        return min(
            MAX_KNEE,
            overflow * 1.5f
        ) * protection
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
    // Constant-luma RGB gamut mapping
    // --------------------------------------------------------

    private fun limitChromaGain(
        requestedGain: Float,
        luma: Float,
        maximum: Float,
        minimum: Float
    ): Float {

        /*
         * Desaturation cannot push valid RGB outside gamut.
         */

        if (requestedGain <= 1f) {

            return requestedGain
        }

        val positiveDeviation =
            maximum - luma

        val negativeDeviation =
            luma - minimum

        val upperHeadroom =
            RGB_MAX - luma

        val lowerHeadroom =
            luma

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
         * Limit a shared chroma gain instead of clipping
         * red, green and blue independently.
         */

        val safeGain = when {

            exceedsUpper && exceedsLower -> {

                /*
                 * Compare candidate limits through cross
                 * multiplication to avoid two divisions.
                 */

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
    // Native Canvas affine path
    // --------------------------------------------------------

    private fun applyNative(
        src: Bitmap,
        scratch: Scratch,
        gain: Float,
        offset: Float,
        saturationGain: Float,
        opacity: Float
    ): Bitmap {

        scratch.prepareMatrix(
            gain = gain,
            offset = offset,
            saturationGain = saturationGain,
            opacity = opacity
        )

        val width = src.width

        val height = src.height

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
             * One native affine draw.
             */

            canvas.drawBitmap(
                src,
                bounds,
                bounds,
                scratch.paint
            )

        } finally {

            canvas.setBitmap(null)
        }

        return output
    }


    // --------------------------------------------------------
    // Fast path: brightness and contrast only
    // --------------------------------------------------------

    private fun processToneOnly(
        pixels: IntArray,
        count: Int,
        lut: IntArray
    ) {

        for (i in 0 until count) {

            val pixel = pixels[i]

            if ((pixel ushr 24) == 0) {

                continue
            }

            val r = lut[
                (pixel ushr 16) and 255
            ]

            val g = lut[
                (pixel ushr 8) and 255
            ]

            val b = lut[
                pixel and 255
            ]

            pixels[i] = (
                (pixel and -0x1000000) or
                    (r shl 16) or
                    (g shl 8) or
                    b
            )
        }
    }


    // --------------------------------------------------------
    // Fast path: complete desaturation after tonal mapping
    // --------------------------------------------------------

    private fun processGrayscale(
        pixels: IntArray,
        count: Int,
        toneLut: FloatArray,
        opacity: Float
    ) {

        val fullOpacity = opacity >= 1f

        for (i in 0 until count) {

            val pixel = pixels[i]

            if ((pixel ushr 24) == 0) {

                continue
            }

            val red = (pixel ushr 16) and 255

            val green = (pixel ushr 8) and 255

            val blue = pixel and 255

            val r = toneLut[red]

            val g = toneLut[green]

            val b = toneLut[blue]

            val luma =
                g + (r - g) * KR + (b - g) * KB

            if (fullOpacity) {

                val gray = (
                    luma + 0.5f
                ).toInt().coerceIn(0, 255)

                pixels[i] = (
                    (pixel and -0x1000000) or
                        (gray shl 16) or
                        (gray shl 8) or
                        gray
                )

            } else {

                pixels[i] = packRgb(
                    original = pixel,
                    red = red + (luma - red) * opacity,
                    green = green + (luma - green) * opacity,
                    blue = blue + (luma - blue) * opacity
                )
            }
        }
    }


    // --------------------------------------------------------
    // Fused brightness + contrast + saturation + vibrance
    // --------------------------------------------------------

    private fun processFused(
        pixels: IntArray,
        count: Int,
        toneLut: FloatArray,
        saturationGain: Float,
        vibrance: Float,
        opacity: Float
    ) {

        val vibranceEnabled =
            abs(vibrance) > EPSILON

        val fullOpacity = opacity >= 1f

        /*
         * If saturation only reduces chroma and vibrance
         * is disabled, gamut checks are unnecessary.
         */

        val needsChromaExtrema =
            vibranceEnabled || saturationGain > 1f

        for (i in 0 until count) {

            val pixel = pixels[i]

            /*
             * Fully transparent pixels require no work.
             */

            if ((pixel ushr 24) == 0) {

                continue
            }

            val sourceR =
                (pixel ushr 16) and 255

            val sourceG =
                (pixel ushr 8) and 255

            val sourceB =
                pixel and 255

            /*
             * Stage 1:
             * Brightness, contrast and tone protection.
             *
             * Keep full float precision between stages.
             */

            val r = toneLut[sourceR]

            val g = toneLut[sourceG]

            val b = toneLut[sourceB]

            /*
             * Stage 2:
             * Protect grayscale colors from chroma changes.
             *
             * The tonal adjustment must still be retained.
             */

            if (r == g && g == b) {

                /*
                 * Input may have been chromatic before the
                 * tonal curve collapsed its RGB channels.
                 *
                 * Partial opacity must mix each original
                 * channel independently.
                 */

                pixels[i] = if (fullOpacity) {

                    val gray = (
                        g + 0.5f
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
                        red = sourceR +
                            (r - sourceR) * opacity,
                        green = sourceG +
                            (g - sourceG) * opacity,
                        blue = sourceB +
                            (b - sourceB) * opacity
                    )
                }

                continue
            }

            /*
             * Stage 3:
             * Rec.709 luma of the tone-adjusted RGB.
             */

            val luma =
                g + (r - g) * KR + (b - g) * KB

            var chromaGain = saturationGain

            if (needsChromaExtrema) {

                val maximum = max(
                    r,
                    max(g, b)
                )

                val minimum = min(
                    r,
                    min(g, b)
                )

                /*
                 * Stage 4:
                 * Adaptive vibrance.
                 */

                if (vibranceEnabled) {

                    val chroma =
                        maximum - minimum

                    /*
                     * HSL saturation is used as a selective
                     * color-strength metric.
                     *
                     * Range describes the legal chroma at
                     * the current HSL lightness.
                     */

                    val range =
                        RGB_MAX - abs(
                            maximum + minimum - RGB_MAX
                        )

                    val existingSaturation =
                        if (range > EPSILON) {

                            (
                                chroma / range
                            ).coerceIn(0f, 1f)

                        } else {

                            0f
                        }

                    /*
                     * Adaptive weight:
                     *
                     * Vgain = 1 + V * (1 - S)^2
                     *
                     * Muted colors receive a stronger
                     * relative response than saturated ones.
                     */

                    val remaining =
                        1f - existingSaturation

                    val adaptiveWeight =
                        remaining * remaining

                    chromaGain *= (
                        1f + vibrance * adaptiveWeight
                    )
                }

                /*
                 * Stage 5:
                 * Prevent unwanted RGB gamut clipping.
                 */

                if (chromaGain > 1f) {

                    chromaGain = limitChromaGain(
                        requestedGain = chromaGain,
                        luma = luma,
                        maximum = maximum,
                        minimum = minimum
                    )
                }
            }

            /*
             * Stage 6:
             * Expand or contract chroma around luma.
             *
             * Saturation adjustment preserves the luma
             * established by the tonal processing stage.
             */

            val outR =
                luma + (r - luma) * chromaGain

            val outG =
                luma + (g - luma) * chromaGain

            val outB =
                luma + (b - luma) * chromaGain

            /*
             * Stage 7:
             * Final effect opacity and 8-bit quantization.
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
                    red = sourceR +
                        (outR - sourceR) * opacity,
                    green = sourceG +
                        (outG - sourceG) * opacity,
                    blue = sourceB +
                        (outB - sourceB) * opacity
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
            12f,
            -100f,
            100f
        ) * 0.01f

        val saturation = parameter(
            p,
            "saturation",
            8f,
            -100f,
            100f
        ) * 0.01f

        val vibrance = parameter(
            p,
            "vibrance",
            20f,
            -100f,
            100f
        ) * 0.01f

        val toneActive =
            abs(brightness) > EPSILON ||
                abs(contrast) > EPSILON

        val vibranceActive =
            abs(vibrance) > EPSILON

        val chromaActive =
            abs(saturation) > EPSILON ||
                vibranceActive

        /*
         * Identity early exit.
         */

        if (!toneActive && !chromaActive) {

            return src
        }

        val pivot = parameter(
            p,
            "pivot",
            0.5f,
            0f,
            1f
        )

        val toneProtection = parameter(
            p,
            "tone_protection",
            0.65f,
            0f,
            1f
        )

        val gain = contrastGain(contrast)

        val offset =
            pivot * (1f - gain) + brightness

        val saturationGain = (
            1f + saturation
        ).coerceIn(0f, 2f)

        /*
         * Because gain is non-negative, endpoints determine
         * whether affine tone processing can exceed gamut.
         */

        val minimumOutput = offset

        val maximumOutput = gain + offset

        val shadowOverflow =
            max(0f, -minimumOutput)

        val highlightOverflow =
            max(0f, maximumOutput - 1f)

        val shadowKnee = calculateKnee(
            overflow = shadowOverflow,
            protection = toneProtection
        )

        val highlightKnee = calculateKnee(
            overflow = highlightOverflow,
            protection = toneProtection
        )

        val nonlinearTone =
            shadowKnee > EPSILON ||
                highlightKnee > EPSILON

        val toneClippingPossible =
            minimumOutput < 0f ||
                maximumOutput > 1f

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        /*
         * Native path A:
         *
         * - No adaptive vibrance.
         * - Saturation does not increase chroma.
         * - No intermediate tone clipping.
         * - No nonlinear tone protection.
         *
         * All operations can be represented by one matrix.
         */

        val safeAffinePath =
            !vibranceActive &&
                saturationGain <= 1f &&
                !toneClippingPossible &&
                !nonlinearTone

        /*
         * Native path B:
         *
         * If only tonal adjustment is active at full opacity,
         * final matrix clipping is mathematically equivalent
         * to direct affine channel clamping.
         */

        val directTonePath =
            !chromaActive &&
                !nonlinearTone &&
                opacity >= 1f

        if (safeAffinePath || directTonePath) {

            return applyNative(
                src = src,
                scratch = scratch,
                gain = gain,
                offset = offset,
                saturationGain = saturationGain,
                opacity = opacity
            )
        }

        /*
         * Compile the tone transform once.
         *
         * Changes to saturation or vibrance alone do not
         * require rebuilding this table.
         */

        scratch.prepareToneLut(
            gain = gain,
            offset = offset,
            shadowKnee = shadowKnee,
            highlightKnee = highlightKnee
        )

        val grayscale =
            saturationGain <= EPSILON

        if (!chromaActive) {

            scratch.prepareToneOnlyLut(opacity)

            if (scratch.toneOnlyIdentity) {

                return src
            }
        }

        scratch.ensureCapacity(
            width,
            height
        )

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
             * Source read once per tile.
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
             * Select execution path once per tile.
             */

            when {

                !chromaActive -> {

                    processToneOnly(
                        pixels = pixels,
                        count = count,
                        lut = scratch.toneOnlyLut
                    )
                }

                grayscale -> {

                    processGrayscale(
                        pixels = pixels,
                        count = count,
                        toneLut = scratch.toneLut,
                        opacity = opacity
                    )
                }

                else -> {

                    processFused(
                        pixels = pixels,
                        count = count,
                        toneLut = scratch.toneLut,
                        saturationGain = saturationGain,
                        vibrance = vibrance,
                        opacity = opacity
                    )
                }
            }

            /*
             * Final write once per tile.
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
