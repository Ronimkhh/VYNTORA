package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt


/*
 * ============================================================
 * 4. SOLID COLOR PROCESSOR
 * ============================================================
 */

internal object SolidColorEffect {

    private const val TILE_ROWS = 32

    private const val EPSILON = 0.00001f

    private const val INV_255 = 1f / 255f

    private const val DEFAULT_COLOR = -49830

    /*
     * Keep these indices synchronized with the catalog's
     * EnumParam option ordering.
     */

    private const val NORMAL = 0

    private const val MULTIPLY = 1

    private const val SCREEN = 2

    private const val OVERLAY = 3

    private const val SOFT_LIGHT = 4

    private const val HARD_LIGHT = 5

    private const val DARKEN = 6

    private const val LIGHTEN = 7

    private const val ADD = 8

    private const val SUBTRACT = 9

    private const val DIFFERENCE = 10

    private const val EXCLUSION = 11


    // --------------------------------------------------------
    // Shared read-only Soft Light response table
    // --------------------------------------------------------

    /*
     * W3C-style Soft Light auxiliary function:
     *
     * D(x) = ((16x - 12)x + 4)x, x <= 0.25
     * D(x) = sqrt(x),              otherwise
     *
     * Precompute once for all Solid Color instances.
     */

    private val SOFT_LIGHT_D = FloatArray(256).apply {

        for (i in 0..255) {

            val x = i * INV_255

            this[i] = if (x <= 0.25f) {

                ((16f * x - 12f) * x + 4f) * x

            } else {

                sqrt(x)
            }
        }
    }


    // --------------------------------------------------------
    // Thread-local reusable resources
    // --------------------------------------------------------

    private class Scratch {

        /*
         * Tiled pixel storage for nonlinear modes.
         */

        var pixels = IntArray(0)

        /*
         * Packed LUTs.
         *
         * Red entries are already shifted by 16.
         * Green entries are already shifted by 8.
         * Blue entries remain unshifted.
         *
         * This avoids repeated output packing shifts.
         */

        val redLut = IntArray(256)

        val greenLut = IntArray(256)

        val blueLut = IntArray(256)

        var lastLutColor = 0

        var lastLutMode = -1

        var lastLutOpacity = Float.NaN

        var lutIsIdentity = false

        /*
         * Native Canvas resources.
         */

        val canvas = Canvas()

        val bounds = Rect()

        val paint = Paint().apply {

            isAntiAlias = false

            isFilterBitmap = false

            isDither = false

            alpha = 255
        }

        val matrix = ColorMatrix()

        val matrixValues = FloatArray(20).apply {

            /*
             * Preserve source alpha.
             */

            this[18] = 1f
        }

        var lastNativeMode = -1

        var lastNativeColor = 0

        var lastNativeOpacity = Float.NaN


        // ----------------------------------------------------
        // Allocate reusable tiled pixel memory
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
        // Native Normal, Multiply and Screen preparation
        // ----------------------------------------------------

        fun prepareNativeFilter(
            mode: Int,
            color: Int,
            opacity: Float
        ) {

            if (
                mode == lastNativeMode &&
                color == lastNativeColor &&
                opacity == lastNativeOpacity
            ) {

                return
            }

            val red =
                ((color ushr 16) and 255) * INV_255

            val green =
                ((color ushr 8) and 255) * INV_255

            val blue =
                (color and 255) * INV_255

            var redGain = 1f

            var greenGain = 1f

            var blueGain = 1f

            var redOffset = 0f

            var greenOffset = 0f

            var blueOffset = 0f

            when (mode) {

                NORMAL -> {

                    /*
                     * Fully opaque solid replacement.
                     *
                     * PorterDuffColorFilter treats the supplied
                     * constant color as its source and the input
                     * pixel as its destination.
                     *
                     * SRC_IN produces:
                     *
                     * RGB = chosen color
                     * A   = original alpha
                     */

                    if (opacity >= 1f) {

                        val opaqueColor =
                            color or -0x1000000

                        paint.colorFilter =
                            PorterDuffColorFilter(
                                opaqueColor,
                                PorterDuff.Mode.SRC_IN
                            )

                        lastNativeMode = mode

                        lastNativeColor = color

                        lastNativeOpacity = opacity

                        return
                    }

                    /*
                     * Partial Normal blend:
                     *
                     * result = base * (1 - t) + color * t
                     */

                    val gain = 1f - opacity

                    redGain = gain

                    greenGain = gain

                    blueGain = gain

                    redOffset = red * opacity * 255f

                    greenOffset = green * opacity * 255f

                    blueOffset = blue * opacity * 255f
                }

                MULTIPLY -> {

                    /*
                     * Blend(base, color) = base * color
                     *
                     * Mixed result:
                     *
                     * base * (1 - t + color * t)
                     */

                    redGain =
                        1f - opacity + red * opacity

                    greenGain =
                        1f - opacity + green * opacity

                    blueGain =
                        1f - opacity + blue * opacity
                }

                SCREEN -> {

                    /*
                     * Blend(base, color) =
                     *     1 - (1 - base) * (1 - color)
                     *
                     * Mixed result:
                     *
                     * base * (1 - color * t)
                     *     + color * t
                     */

                    redGain =
                        1f - red * opacity

                    greenGain =
                        1f - green * opacity

                    blueGain =
                        1f - blue * opacity

                    redOffset =
                        red * opacity * 255f

                    greenOffset =
                        green * opacity * 255f

                    blueOffset =
                        blue * opacity * 255f
                }
            }

            matrixValues[0] = redGain

            matrixValues[4] = redOffset

            matrixValues[6] = greenGain

            matrixValues[9] = greenOffset

            matrixValues[12] = blueGain

            matrixValues[14] = blueOffset

            matrix.set(matrixValues)

            /*
             * Android copies the supplied ColorMatrix.
             * Cache the resulting filter until parameters
             * change.
             */

            paint.colorFilter =
                ColorMatrixColorFilter(matrix)

            lastNativeMode = mode

            lastNativeColor = color

            lastNativeOpacity = opacity
        }


        // ----------------------------------------------------
        // Compile nonlinear blend modes into channel LUTs
        // ----------------------------------------------------

        fun prepareLut(
            mode: Int,
            color: Int,
            opacity: Float
        ) {

            if (
                lastLutMode == mode &&
                lastLutColor == color &&
                lastLutOpacity == opacity
            ) {

                return
            }

            val red =
                ((color ushr 16) and 255) * INV_255

            val green =
                ((color ushr 8) and 255) * INV_255

            val blue =
                (color and 255) * INV_255

            var identity = true

            for (i in 0..255) {

                val base = i * INV_255

                /*
                 * Identical channel values can reuse the
                 * previously evaluated blend operation.
                 */

                val blendedRed = blendChannel(
                    mode = mode,
                    base = base,
                    blend = red,
                    baseIndex = i
                )

                val blendedGreen = if (green == red) {

                    blendedRed

                } else {

                    blendChannel(
                        mode = mode,
                        base = base,
                        blend = green,
                        baseIndex = i
                    )
                }

                val blendedBlue = when {

                    blue == red -> blendedRed

                    blue == green -> blendedGreen

                    else -> {

                        blendChannel(
                            mode = mode,
                            base = base,
                            blend = blue,
                            baseIndex = i
                        )
                    }
                }

                /*
                 * Apply opacity after evaluating the blend
                 * function and its required clamping.
                 */

                val outR = (
                    i + (blendedRed * 255f - i) * opacity
                ).roundToInt().coerceIn(0, 255)

                val outG = (
                    i + (blendedGreen * 255f - i) * opacity
                ).roundToInt().coerceIn(0, 255)

                val outB = (
                    i + (blendedBlue * 255f - i) * opacity
                ).roundToInt().coerceIn(0, 255)

                redLut[i] = outR shl 16

                greenLut[i] = outG shl 8

                blueLut[i] = outB

                if (
                    outR != i ||
                    outG != i ||
                    outB != i
                ) {

                    identity = false
                }
            }

            lutIsIdentity = identity

            lastLutMode = mode

            lastLutColor = color

            lastLutOpacity = opacity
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
     * Optional render-thread cleanup.
     * Do not release after every frame.
     */

    fun releaseCurrentThread() {

        scratchLocal.get()?.release()

        scratchLocal.remove()
    }


    // --------------------------------------------------------
    // Safe float parameter reading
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
    // Mathematical blend functions
    // --------------------------------------------------------

    /*
     * All inputs and outputs use normalized encoded RGB.
     *
     * base  = original layer channel
     * blend = selected solid color channel
     *
     * This function runs while compiling a LUT, not for
     * every full-resolution source pixel.
     */

    private fun blendChannel(
        mode: Int,
        base: Float,
        blend: Float,
        baseIndex: Int
    ): Float {

        val result = when (mode) {

            NORMAL -> {

                blend
            }

            MULTIPLY -> {

                base * blend
            }

            SCREEN -> {

                1f - (1f - base) * (1f - blend)
            }

            OVERLAY -> {

                /*
                 * Overlay branches on the original image.
                 */

                if (base <= 0.5f) {

                    2f * base * blend

                } else {

                    1f -
                        2f * (1f - base) * (1f - blend)
                }
            }

            SOFT_LIGHT -> {

                /*
                 * W3C-style Soft Light.
                 */

                if (blend <= 0.5f) {

                    base -
                        (1f - 2f * blend) *
                        base *
                        (1f - base)

                } else {

                    val d = SOFT_LIGHT_D[baseIndex]

                    base +
                        (2f * blend - 1f) *
                        (d - base)
                }
            }

            HARD_LIGHT -> {

                /*
                 * Hard Light branches on the chosen color.
                 */

                if (blend <= 0.5f) {

                    2f * base * blend

                } else {

                    1f -
                        2f * (1f - base) * (1f - blend)
                }
            }

            DARKEN -> {

                min(base, blend)
            }

            LIGHTEN -> {

                max(base, blend)
            }

            ADD -> {

                min(1f, base + blend)
            }

            SUBTRACT -> {

                max(0f, base - blend)
            }

            DIFFERENCE -> {

                kotlin.math.abs(base - blend)
            }

            EXCLUSION -> {

                base + blend - 2f * base * blend
            }

            else -> {

                blend
            }
        }

        return result.coerceIn(0f, 1f)
    }


    // --------------------------------------------------------
    // Detect mathematically neutral blend combinations
    // --------------------------------------------------------

    private fun isIdentityBlend(
        mode: Int,
        rgb: Int
    ): Boolean {

        return when (mode) {

            MULTIPLY,
            DARKEN -> {

                rgb == 0x00FFFFFF
            }

            SCREEN,
            LIGHTEN,
            ADD,
            SUBTRACT,
            DIFFERENCE,
            EXCLUSION -> {

                rgb == 0x00000000
            }

            else -> {

                false
            }
        }
    }


    // --------------------------------------------------------
    // Native Canvas renderer
    // --------------------------------------------------------

    private fun applyNative(
        src: Bitmap,
        scratch: Scratch,
        mode: Int,
        color: Int,
        opacity: Float
    ): Bitmap {

        scratch.prepareNativeFilter(
            mode = mode,
            color = color,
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
             * Single native filtered draw.
             *
             * No background rectangle.
             * No saveLayer().
             * No additional source draw.
             * No intermediate full-size Bitmap.
             */

            canvas.drawBitmap(
                src,
                bounds,
                bounds,
                scratch.paint
            )

        } finally {

            /*
             * Prevent retaining the returned bitmap.
             */

            canvas.setBitmap(null)
        }

        return output
    }


    // --------------------------------------------------------
    // Packed LUT renderer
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

        val redLut = scratch.redLut

        val greenLut = scratch.greenLut

        val blueLut = scratch.blueLut

        /*
         * The only full-resolution output allocation.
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
             * Bulk source transfer.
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

            for (i in 0 until count) {

                val pixel = pixels[i]

                /*
                 * Preserve invisible pixels.
                 */

                if ((pixel ushr 24) == 0) {

                    continue
                }

                /*
                 * Three packed RGB lookups.
                 *
                 * No per-pixel floating point arithmetic.
                 * No repeated mathematical blend formulas.
                 */

                pixels[i] = (
                    (pixel and -0x1000000) or

                        redLut[
                            (pixel ushr 16) and 255
                        ] or

                        greenLut[
                            (pixel ushr 8) and 255
                        ] or

                        blueLut[
                            pixel and 255
                        ]
                )
            }

            /*
             * Bulk output transfer.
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
        p: Map<String, Float>,
        c: Map<String, Int>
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

        if (opacity <= EPSILON) {

            return src
        }

        val color = c["color"] ?: DEFAULT_COLOR

        val colorAlpha =
            color ushr 24

        /*
         * Transparent selected color must not modify the layer.
         */

        if (colorAlpha == 0) {

            return src
        }

        /*
         * Combine color picker opacity with effect opacity.
         *
         * Source alpha is intentionally NOT multiplied into
         * this value; coverage is preserved independently.
         */

        val effectiveOpacity = (
            opacity * (colorAlpha * INV_255)
        ).coerceIn(0f, 1f)

        if (effectiveOpacity <= EPSILON) {

            return src
        }

        val mode = parameter(
            p,
            "blend_mode",
            NORMAL.toFloat(),
            NORMAL.toFloat(),
            EXCLUSION.toFloat()
        ).roundToInt()

        val rgb =
            color and 0x00FFFFFF

        /*
         * Skip neutral blend combinations.
         */

        if (isIdentityBlend(mode, rgb)) {

            return src
        }

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        /*
         * Simple affine modes are processed with one native
         * Canvas draw instead of a Kotlin pixel loop.
         */

        return when (mode) {

            NORMAL,
            MULTIPLY,
            SCREEN -> {

                applyNative(
                    src = src,
                    scratch = scratch,
                    mode = mode,
                    color = rgb,
                    opacity = effectiveOpacity
                )
            }

            else -> {

                /*
                 * Remaining modes use reusable packed LUTs.
                 */

                scratch.prepareLut(
                    mode = mode,
                    color = rgb,
                    opacity = effectiveOpacity
                )

                applyLut(
                    src = src,
                    scratch = scratch
                )
            }
        }
    }
}
