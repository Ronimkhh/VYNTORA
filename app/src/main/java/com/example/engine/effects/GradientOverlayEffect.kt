package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.SweepGradient

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt


/*
 * ============================================================
 * 4. GRADIENT OVERLAY PROCESSOR
 * ============================================================
 */

internal object GradientOverlayEffect {

    private const val TILE_ROWS = 32

    private const val EPSILON = 0.00001f

    private const val INV_255 = 1f / 255f

    private const val DEFAULT_START = -32768

    private const val DEFAULT_END = -16744193

    /*
     * Gradient shape indices.
     */

    private const val LINEAR = 0

    private const val RADIAL = 1

    private const val ANGULAR = 2

    private const val REFLECTED = 3

    private const val DIAMOND = 4

    /*
     * Blend mode indices.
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

    /*
     * Gradient lookup precision.
     */

    private const val LUT_MAX = 2048

    private const val LUT_SIZE = LUT_MAX + 1

    private const val ANGLE_LUT_MAX = 1024


    // --------------------------------------------------------
    // Shared immutable angular lookup table
    // --------------------------------------------------------

    /*
     * Store atan(ratio) as a normalized fraction of a circle.
     *
     * The first octant spans [0, 1/8].
     *
     * Remaining octants are reconstructed using symmetry.
     * Avoids per-pixel atan2().
     */

    private val ANGLE_LUT =
        FloatArray(ANGLE_LUT_MAX + 1).apply {

            for (i in 0..ANGLE_LUT_MAX) {

                val ratio =
                    i.toDouble() / ANGLE_LUT_MAX

                this[i] = (
                    atan(ratio) / (2.0 * PI)
                ).toFloat()
            }
        }


    // --------------------------------------------------------
    // Shared immutable Soft Light response
    // --------------------------------------------------------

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

        var pixels = IntArray(0)

        /*
         * CPU gradient palette.
         *
         * Store unpremultiplied RGB and effective opacity
         * separately after alpha-aware interpolation.
         */

        val gradientRgb = IntArray(LUT_SIZE)

        val gradientAlpha = FloatArray(LUT_SIZE)

        var lastStart = 0

        var lastEnd = 0

        var lastMidpoint = Float.NaN

        var lastOpacity = Float.NaN

        var lastReverse = false

        /*
         * Native rendering resources.
         */

        val canvas = Canvas()

        val bounds = Rect()

        val shaderMatrix = Matrix()

        val sourcePaint = Paint().apply {

            isAntiAlias = false

            isFilterBitmap = false

            isDither = false
        }

        /*
         * Apply the gradient only to existing destination
         * coverage. Destination alpha remains unchanged.
         */

        val gradientPaint = Paint().apply {

            style = Paint.Style.FILL

            isAntiAlias = false

            isDither = true

            xfermode = PorterDuffXfermode(
                PorterDuff.Mode.SRC_ATOP
            )
        }

        val shaderColors = IntArray(3)

        val shaderStops = FloatArray(3).apply {

            this[0] = 0f

            this[1] = 0.5f

            this[2] = 1f
        }

        var nativeShader: Shader? = null

        var lastShaderStart = 0

        var lastShaderEnd = 0

        var lastShaderShape = -1

        var lastShaderMidpoint = Float.NaN

        /*
         * Rotation coefficients.
         */

        var lastAngle = Float.NaN

        var cosine = 1f

        var sine = 0f


        // ----------------------------------------------------
        // Pixel buffer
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
        // Rotation preparation
        // ----------------------------------------------------

        fun prepareRotation(
            angle: Float
        ) {

            if (lastAngle == angle) {

                return
            }

            val normalized = angle % 360f

            when (normalized) {

                0f -> {

                    cosine = 1f

                    sine = 0f
                }

                90f, -270f -> {

                    cosine = 0f

                    sine = 1f
                }

                -90f, 270f -> {

                    cosine = 0f

                    sine = -1f
                }

                180f, -180f -> {

                    cosine = -1f

                    sine = 0f
                }

                else -> {

                    val radians =
                        normalized.toDouble() * PI / 180.0

                    cosine = cos(radians).toFloat()

                    sine = sin(radians).toFloat()
                }
            }

            lastAngle = angle
        }


        // ----------------------------------------------------
        // Native shader preparation
        // ----------------------------------------------------

        fun prepareShader(
            start: Int,
            end: Int,
            shape: Int,
            midpoint: Float
        ): Shader {

            val old = nativeShader

            if (
                old != null &&
                start == lastShaderStart &&
                end == lastShaderEnd &&
                shape == lastShaderShape &&
                midpoint == lastShaderMidpoint
            ) {

                return old
            }

            /*
             * Native shader path accepts equal-alpha colors.
             * Color alpha is applied through Paint.alpha.
             *
             * Midpoint is represented by an explicit
             * 50-percent color stop.
             */

            val r0 = (start ushr 16) and 255

            val g0 = (start ushr 8) and 255

            val b0 = start and 255

            val r1 = (end ushr 16) and 255

            val g1 = (end ushr 8) and 255

            val b1 = end and 255

            val middleRed =
                (r0 + r1 + 1) ushr 1

            val middleGreen =
                (g0 + g1 + 1) ushr 1

            val middleBlue =
                (b0 + b1 + 1) ushr 1

            val middleColor = (
                -0x1000000 or
                    (middleRed shl 16) or
                    (middleGreen shl 8) or
                    middleBlue
            )

            shaderColors[0] =
                start or -0x1000000

            shaderColors[1] =
                middleColor

            shaderColors[2] =
                end or -0x1000000

            shaderStops[1] = midpoint

            /*
             * Unit-space shaders.
             *
             * Position, rotation and scale are applied through
             * a reusable local Matrix.
             */

            val shader = when (shape) {

                RADIAL -> {

                    RadialGradient(
                        0f,
                        0f,
                        1f,
                        shaderColors,
                        shaderStops,
                        Shader.TileMode.CLAMP
                    )
                }

                ANGULAR -> {

                    SweepGradient(
                        0f,
                        0f,
                        shaderColors,
                        shaderStops
                    )
                }

                else -> {

                    LinearGradient(
                        -1f,
                        0f,
                        1f,
                        0f,
                        shaderColors,
                        shaderStops,
                        Shader.TileMode.CLAMP
                    )
                }
            }

            nativeShader = shader

            lastShaderStart = start

            lastShaderEnd = end

            lastShaderShape = shape

            lastShaderMidpoint = midpoint

            return shader
        }


        // ----------------------------------------------------
        // Alpha-aware CPU gradient LUT
        // ----------------------------------------------------

        fun preparePalette(
            start: Int,
            end: Int,
            midpoint: Float,
            opacity: Float,
            reverse: Boolean
        ) {

            if (
                start == lastStart &&
                end == lastEnd &&
                midpoint == lastMidpoint &&
                opacity == lastOpacity &&
                reverse == lastReverse
            ) {

                return
            }

            val a0 = (start ushr 24) * INV_255

            val a1 = (end ushr 24) * INV_255

            /*
             * Premultiply endpoint colors before interpolation.
             * Prevents hidden RGB in transparent endpoints
             * from introducing unwanted color fringes.
             */

            val r0 =
                ((start ushr 16) and 255) * a0

            val g0 =
                ((start ushr 8) and 255) * a0

            val b0 =
                (start and 255) * a0

            val r1 =
                ((end ushr 16) and 255) * a1

            val g1 =
                ((end ushr 8) and 255) * a1

            val b1 =
                (end and 255) * a1

            val firstScale =
                0.5f / midpoint

            val secondScale =
                0.5f / (1f - midpoint)

            for (i in 0..LUT_MAX) {

                val distance =
                    i.toFloat() / LUT_MAX

                /*
                 * Reverse the complete gradient function,
                 * including its midpoint.
                 */

                val position = if (reverse) {

                    1f - distance

                } else {

                    distance
                }

                /*
                 * Piecewise midpoint remapping.
                 *
                 * position = midpoint
                 * produces a 50% color mixture.
                 */

                val t = if (position <= midpoint) {

                    position * firstScale

                } else {

                    0.5f +
                        (position - midpoint) * secondScale
                }.coerceIn(0f, 1f)

                val alpha =
                    a0 + (a1 - a0) * t

                if (alpha <= EPSILON) {

                    gradientRgb[i] = 0

                    gradientAlpha[i] = 0f

                    continue
                }

                val inverseAlpha =
                    1f / alpha

                val red = (
                    (r0 + (r1 - r0) * t) *
                        inverseAlpha
                ).roundToInt().coerceIn(0, 255)

                val green = (
                    (g0 + (g1 - g0) * t) *
                        inverseAlpha
                ).roundToInt().coerceIn(0, 255)

                val blue = (
                    (b0 + (b1 - b0) * t) *
                        inverseAlpha
                ).roundToInt().coerceIn(0, 255)

                gradientRgb[i] = (
                    (red shl 16) or
                        (green shl 8) or
                        blue
                )

                gradientAlpha[i] = (
                    alpha * opacity
                ).coerceIn(0f, 1f)
            }

            lastStart = start

            lastEnd = end

            lastMidpoint = midpoint

            lastOpacity = opacity

            lastReverse = reverse
        }


        fun release() {

            canvas.setBitmap(null)

            gradientPaint.shader = null

            nativeShader = null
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
    // Fast normalized angular coordinate
    // --------------------------------------------------------

    private fun angularPosition(
        x: Float,
        y: Float
    ): Float {

        val ax = abs(x)

        val ay = abs(y)

        if (ax <= EPSILON && ay <= EPSILON) {

            return 0f
        }

        val smaller = min(ax, ay)

        val larger = max(ax, ay)

        val coordinate =
            smaller / larger * ANGLE_LUT_MAX

        val index = coordinate
            .toInt()
            .coerceIn(0, ANGLE_LUT_MAX - 1)

        val fraction = coordinate - index

        val first = ANGLE_LUT[index]

        val second = ANGLE_LUT[index + 1]

        var angle =
            first + (second - first) * fraction

        /*
         * Reconstruct the remaining octants.
         *
         * Android screen-space positive Y points down,
         * so positive angles proceed clockwise.
         */

        if (ay > ax) {

            angle = 0.25f - angle
        }

        if (x < 0f) {

            angle = 0.5f - angle
        }

        if (y < 0f) {

            angle = 1f - angle
        }

        return angle.coerceIn(0f, 1f)
    }


    // --------------------------------------------------------
    // Blend functions
    // --------------------------------------------------------

    private fun blendChannel(
        base: Int,
        gradient: Int,
        mode: Int
    ): Float {

        val b = base * INV_255

        val s = gradient * INV_255

        val result = when (mode) {

            MULTIPLY -> {

                b * s
            }

            SCREEN -> {

                1f - (1f - b) * (1f - s)
            }

            OVERLAY -> {

                if (b <= 0.5f) {

                    2f * b * s

                } else {

                    1f - 2f * (1f - b) * (1f - s)
                }
            }

            SOFT_LIGHT -> {

                if (s <= 0.5f) {

                    b - (1f - 2f * s) * b * (1f - b)

                } else {

                    b + (2f * s - 1f) *
                        (SOFT_LIGHT_D[base] - b)
                }
            }

            HARD_LIGHT -> {

                if (s <= 0.5f) {

                    2f * b * s

                } else {

                    1f - 2f * (1f - b) * (1f - s)
                }
            }

            DARKEN -> {

                min(b, s)
            }

            LIGHTEN -> {

                max(b, s)
            }

            ADD -> {

                min(1f, b + s)
            }

            SUBTRACT -> {

                max(0f, b - s)
            }

            DIFFERENCE -> {

                abs(b - s)
            }

            EXCLUSION -> {

                b + s - 2f * b * s
            }

            else -> {

                s
            }
        }

        return result * 255f
    }


    // --------------------------------------------------------
    // Alpha-preserving source/gradient composition
    // --------------------------------------------------------

    private fun compositePixel(
        original: Int,
        gradient: Int,
        strength: Float,
        mode: Int
    ): Int {

        if (strength <= EPSILON) {

            return original
        }

        val alpha =
            original and -0x1000000

        /*
         * Full Normal color replacement.
         */

        if (
            mode == NORMAL &&
            strength >= 1f
        ) {

            return alpha or gradient
        }

        val r = (original ushr 16) and 255

        val g = (original ushr 8) and 255

        val b = original and 255

        val gr = (gradient ushr 16) and 255

        val gg = (gradient ushr 8) and 255

        val gb = gradient and 255

        val blendR: Float

        val blendG: Float

        val blendB: Float

        if (mode == NORMAL) {

            blendR = gr.toFloat()

            blendG = gg.toFloat()

            blendB = gb.toFloat()

        } else {

            blendR = blendChannel(
                r,
                gr,
                mode
            )

            blendG = blendChannel(
                g,
                gg,
                mode
            )

            blendB = blendChannel(
                b,
                gb,
                mode
            )
        }

        val outR = (
            r + (blendR - r) * strength + 0.5f
        ).toInt().coerceIn(0, 255)

        val outG = (
            g + (blendG - g) * strength + 0.5f
        ).toInt().coerceIn(0, 255)

        val outB = (
            b + (blendB - b) * strength + 0.5f
        ).toInt().coerceIn(0, 255)

        return (
            alpha or
                (outR shl 16) or
                (outG shl 8) or
                outB
        )
    }


    // --------------------------------------------------------
    // Native Canvas shader rendering
    // --------------------------------------------------------

    private fun applyNative(
        src: Bitmap,
        scratch: Scratch,
        startColor: Int,
        endColor: Int,
        shape: Int,
        centerX: Float,
        centerY: Float,
        angle: Float,
        radius: Float,
        midpoint: Float,
        reverse: Boolean,
        opacity: Float
    ): Bitmap {

        val start = if (reverse) {

            endColor

        } else {

            startColor
        }

        val end = if (reverse) {

            startColor

        } else {

            endColor
        }

        val mappedMidpoint = if (reverse) {

            1f - midpoint

        } else {

            midpoint
        }

        /*
         * Native path only receives equal-alpha endpoints.
         */

        val paintAlpha = (
            (startColor ushr 24) * opacity
        ).roundToInt().coerceIn(0, 255)

        if (paintAlpha == 0) {

            return src
        }

        val shader = scratch.prepareShader(
            start = start,
            end = end,
            shape = shape,
            midpoint = mappedMidpoint
        )

        val matrix = scratch.shaderMatrix

        matrix.reset()

        /*
         * Unit shader -> local image coordinates.
         */

        if (shape != ANGULAR) {

            matrix.setScale(
                radius,
                radius
            )
        }

        if (shape != RADIAL) {

            matrix.postRotate(angle)
        }

        matrix.postTranslate(
            centerX,
            centerY
        )

        shader.setLocalMatrix(matrix)

        val paint = scratch.gradientPaint

        paint.shader = shader

        paint.alpha = paintAlpha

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
             * Draw 1: preserve original source.
             */

            canvas.drawBitmap(
                src,
                bounds,
                bounds,
                scratch.sourcePaint
            )

            /*
             * Draw 2: SRC_ATOP gradient composition.
             *
             * Transparent regions remain transparent.
             */

            canvas.drawRect(
                bounds,
                paint
            )

        } finally {

            canvas.setBitmap(null)
        }

        return output
    }


    // --------------------------------------------------------
    // CPU fallback with cached palette
    // --------------------------------------------------------

    private fun applyCpu(
        src: Bitmap,
        scratch: Scratch,
        shape: Int,
        blendMode: Int,
        centerX: Float,
        centerY: Float,
        radius: Float
    ): Bitmap {

        val width = src.width

        val height = src.height

        scratch.ensureCapacity(
            width,
            height
        )

        val pixels = scratch.pixels

        val colors = scratch.gradientRgb

        val strengths = scratch.gradientAlpha

        val cosine = scratch.cosine

        val sine = scratch.sine

        val inverseRadius = 1f / radius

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

            src.getPixels(
                pixels,
                0,
                width,
                0,
                top,
                width,
                rows
            )

            for (row in 0 until rows) {

                /*
                 * Sample at pixel centers.
                 */

                val dy =
                    top + row + 0.5f - centerY

                val rowStart =
                    row * width

                /*
                 * Row-constant rotation terms.
                 */

                val projectedY =
                    dy * sine

                val perpendicularY =
                    dy * cosine

                val dySquared =
                    dy * dy

                for (x in 0 until width) {

                    val index = rowStart + x

                    val pixel = pixels[index]

                    if ((pixel ushr 24) == 0) {

                        continue
                    }

                    val dx =
                        x + 0.5f - centerX

                    /*
                     * Determine the gradient position.
                     */

                    val position = when (shape) {

                        RADIAL -> {

                            /*
                             * Euclidean radius.
                             */

                            sqrt(
                                dx * dx + dySquared
                            ) * inverseRadius
                        }

                        ANGULAR -> {

                            /*
                             * Rotate into angular local space.
                             */

                            val localX =
                                dx * cosine + projectedY

                            val localY =
                                -dx * sine + perpendicularY

                            angularPosition(
                                localX,
                                localY
                            )
                        }

                        REFLECTED -> {

                            /*
                             * Mirror gradient around the center
                             * line perpendicular to its axis.
                             */

                            val projection =
                                dx * cosine + projectedY

                            abs(projection) * inverseRadius
                        }

                        DIAMOND -> {

                            /*
                             * Rotated Manhattan distance.
                             */

                            val localX =
                                dx * cosine + projectedY

                            val localY =
                                -dx * sine + perpendicularY

                            (
                                abs(localX) + abs(localY)
                            ) * inverseRadius
                        }

                        else -> {

                            /*
                             * Centered linear projection.
                             */

                            val projection =
                                dx * cosine + projectedY

                            0.5f +
                                projection *
                                inverseRadius * 0.5f
                        }
                    }

                    /*
                     * Convert position into a cached palette
                     * index, clamping outside the gradient.
                     */

                    val paletteIndex = (
                        position * LUT_MAX + 0.5f
                    ).toInt().coerceIn(0, LUT_MAX)

                    val strength =
                        strengths[paletteIndex]

                    if (strength <= EPSILON) {

                        continue
                    }

                    pixels[index] = compositePixel(
                        original = pixel,
                        gradient = colors[paletteIndex],
                        strength = strength,
                        mode = blendMode
                    )
                }
            }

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
        c: Map<String, Int>,
        b: Map<String, Boolean>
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
            0.75f,
            0f,
            1f
        )

        if (opacity <= EPSILON) {

            return src
        }

        val startColor =
            c["start_color"] ?: DEFAULT_START

        val endColor =
            c["end_color"] ?: DEFAULT_END

        val startAlpha =
            startColor ushr 24

        val endAlpha =
            endColor ushr 24

        /*
         * Completely transparent gradient.
         */

        if (
            startAlpha == 0 &&
            endAlpha == 0
        ) {

            return src
        }

        val shape = parameter(
            p,
            "shape",
            LINEAR.toFloat(),
            LINEAR.toFloat(),
            DIAMOND.toFloat()
        ).roundToInt()

        val blendMode = parameter(
            p,
            "blend_mode",
            NORMAL.toFloat(),
            NORMAL.toFloat(),
            EXCLUSION.toFloat()
        ).roundToInt()

        val centerU = parameter(
            p,
            "center_x",
            0.5f,
            -2f,
            3f
        )

        val centerV = parameter(
            p,
            "center_y",
            0.5f,
            -2f,
            3f
        )

        val centerX =
            width * centerU

        val centerY =
            height * centerV

        val angle = parameter(
            p,
            "angle",
            0f,
            -360f,
            360f
        )

        val scale = parameter(
            p,
            "scale",
            100f,
            1f,
            400f
        ) * 0.01f

        val midpoint = parameter(
            p,
            "midpoint",
            50f,
            1f,
            99f
        ) * 0.01f

        val reverse =
            b["reverse"] ?: false

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        scratch.prepareRotation(angle)

        /*
         * Shape-specific reference radius.
         *
         * Linear / Reflected:
         * Half projected image extent.
         *
         * Radial / Diamond:
         * Half the shorter image dimension.
         *
         * Angular:
         * Full 360-degree sweep; spatial scale is not used.
         */

        val baseRadius = when (shape) {

            RADIAL,
            DIAMOND -> {

                min(width, height) * 0.5f
            }

            ANGULAR -> {

                1f
            }

            else -> {

                (
                    abs(scratch.cosine) * width +
                        abs(scratch.sine) * height
                ) * 0.5f
            }
        }

        val radius = if (shape == ANGULAR) {

            1f

        } else {

            max(
                0.0001f,
                baseRadius * scale
            )
        }

        /*
         * Native shader path:
         *
         * - Normal blend
         * - Equal endpoint alpha
         * - Native-compatible geometry
         *
         * Differing endpoint alpha uses the CPU path to
         * guarantee consistent premultiplied interpolation.
         */

        val nativeCompatible =
            blendMode == NORMAL &&
                startAlpha == endAlpha &&
                (
                    shape == LINEAR ||
                        shape == RADIAL ||
                        shape == ANGULAR
                )

        if (nativeCompatible) {

            return applyNative(
                src = src,
                scratch = scratch,
                startColor = startColor,
                endColor = endColor,
                shape = shape,
                centerX = centerX,
                centerY = centerY,
                angle = angle,
                radius = radius,
                midpoint = midpoint,
                reverse = reverse,
                opacity = opacity
            )
        }

        /*
         * Moving, rotating or scaling a CPU gradient does
         * not require rebuilding the color palette.
         */

        scratch.preparePalette(
            start = startColor,
            end = endColor,
            midpoint = midpoint,
            opacity = opacity,
            reverse = reverse
        )

        return applyCpu(
            src = src,
            scratch = scratch,
            shape = shape,
            blendMode = blendMode,
            centerX = centerX,
            centerY = centerY,
            radius = radius
        )
    }
}
