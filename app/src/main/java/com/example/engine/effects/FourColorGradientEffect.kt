package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt


/*
 * ============================================================
 * 4. FOUR-COLOR GRADIENT PROCESSOR
 * ============================================================
 */

internal object FourColorGradientEffect {

    /*
     * Bound intermediate gradient calculation.
     *
     * The original source is always composited at its
     * original supplied resolution.
     */

    private const val MAX_GRADIENT_EDGE = 512

    private const val TILE_ROWS = 32

    private const val EPSILON = 0.00001f

    private const val INV_255 = 1f / 255f

    /*
     * Guard for squared, normalized spatial distances.
     *
     * This is a numerical safety floor, not an artistic blur.
     */

    private const val MIN_DISTANCE_SQUARED = 1.0e-12f

    private const val DEFAULT_COLOR_1 = -65536

    private const val DEFAULT_COLOR_2 = -256

    private const val DEFAULT_COLOR_3 = -16776961

    private const val DEFAULT_COLOR_4 = -65281


    // --------------------------------------------------------
    // Reusable point representation
    // --------------------------------------------------------

    private class ColorPoint {

        var x = 0f

        var y = 0f

        var influence = 1f

        var color = 0

        /*
         * Unpremultiplied original alpha [0, 1].
         */

        var alpha = 1f

        /*
         * Premultiplied color values [0, 255].
         */

        var red = 0f

        var green = 0f

        var blue = 0f


        fun update(
            newX: Float,
            newY: Float,
            newInfluence: Float,
            newColor: Int
        ): Boolean {

            val changed =
                x != newX ||
                    y != newY ||
                    influence != newInfluence ||
                    color != newColor

            if (!changed) {

                return false
            }

            x = newX

            y = newY

            influence = newInfluence

            color = newColor

            alpha = (newColor ushr 24) * INV_255

            /*
             * Premultiply before interpolation to prevent
             * invisible endpoint RGB from leaking into
             * visible gradient regions.
             */

            red =
                ((newColor ushr 16) and 255) * alpha

            green =
                ((newColor ushr 8) and 255) * alpha

            blue =
                (newColor and 255) * alpha

            return true
        }
    }


    // --------------------------------------------------------
    // Thread-local reusable resources
    // --------------------------------------------------------

    private class Scratch {

        val point1 = ColorPoint()

        val point2 = ColorPoint()

        val point3 = ColorPoint()

        val point4 = ColorPoint()

        /*
         * Single bounded gradient surface.
         *
         * Do not cache source frames.
         */

        var gradientBitmap: Bitmap? = null

        /*
         * Tiled gradient generation buffer.
         */

        var pixels = IntArray(0)

        /*
         * Precomputed squared horizontal distances.
         *
         * X distance does not change between rows.
         */

        var dx1 = FloatArray(0)

        var dx2 = FloatArray(0)

        var dx3 = FloatArray(0)

        var dx4 = FloatArray(0)

        /*
         * Native composition resources.
         */

        val canvas = Canvas()

        val sourceRect = Rect()

        val destinationRect = Rect()

        val sourcePaint = Paint().apply {

            isAntiAlias = false

            isFilterBitmap = false

            isDither = false
        }

        val gradientPaint = Paint().apply {

            isAntiAlias = false

            isFilterBitmap = true

            isDither = true

            xfermode = PorterDuffXfermode(
                PorterDuff.Mode.SRC_ATOP
            )
        }

        /*
         * Single-entry gradient cache.
         *
         * Opacity is deliberately excluded because it is
         * applied at compositing time.
         */

        var gradientValid = false

        var cachedWidth = -1

        var cachedHeight = -1

        var cachedSourceWidth = -1

        var cachedSourceHeight = -1

        var cachedSharpness = Float.NaN

        var gradientVisible = false


        // ----------------------------------------------------
        // Scratch resource sizing
        // ----------------------------------------------------

        fun ensureCapacity(
            width: Int,
            height: Int
        ) {

            if (dx1.size < width) {

                dx1 = FloatArray(width)

                dx2 = FloatArray(width)

                dx3 = FloatArray(width)

                dx4 = FloatArray(width)
            }

            val requiredPixels =
                width * min(TILE_ROWS, height)

            if (pixels.size < requiredPixels) {

                pixels = IntArray(requiredPixels)
            }

            val current = gradientBitmap

            /*
             * Reuse a larger existing gradient Bitmap after
             * dimension reductions and aspect-ratio changes.
             *
             * The active area is selected with sourceRect.
             */

            if (
                current == null ||
                current.isRecycled ||
                current.width < width ||
                current.height < height
            ) {

                val oldWidth = if (
                    current != null &&
                    !current.isRecycled
                ) {

                    current.width

                } else {

                    0
                }

                val oldHeight = if (
                    current != null &&
                    !current.isRecycled
                ) {

                    current.height

                } else {

                    0
                }

                val allocationWidth =
                    max(width, oldWidth)

                val allocationHeight =
                    max(height, oldHeight)

                val replacement = Bitmap.createBitmap(
                    allocationWidth,
                    allocationHeight,
                    Bitmap.Config.ARGB_8888
                )

                gradientBitmap = replacement

                gradientValid = false

                if (
                    current != null &&
                    !current.isRecycled
                ) {

                    current.recycle()
                }
            }
        }


        // ----------------------------------------------------
        // Optional cleanup
        // ----------------------------------------------------

        fun release() {

            canvas.setBitmap(null)

            gradientBitmap?.let {

                if (!it.isRecycled) {

                    it.recycle()
                }
            }

            gradientBitmap = null

            gradientValid = false
        }
    }


    private val scratchLocal =
        object : ThreadLocal<Scratch>() {

            override fun initialValue(): Scratch {

                return Scratch()
            }
        }


    /*
     * Call from the owning rendering thread at teardown.
     * Do not release once per frame.
     */

    fun releaseCurrentThread() {

        scratchLocal.get()?.release()

        scratchLocal.remove()
    }


    // --------------------------------------------------------
    // Safe parameter access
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
    // Horizontal spatial precomputation
    // --------------------------------------------------------

    private fun prepareHorizontalDistances(
        scratch: Scratch,
        width: Int,
        aspectX: Float
    ) {

        val point1 = scratch.point1

        val point2 = scratch.point2

        val point3 = scratch.point3

        val point4 = scratch.point4

        val dx1 = scratch.dx1

        val dx2 = scratch.dx2

        val dx3 = scratch.dx3

        val dx4 = scratch.dx4

        val step =
            aspectX / width.toFloat()

        val anchor1 = point1.x * aspectX

        val anchor2 = point2.x * aspectX

        val anchor3 = point3.x * aspectX

        val anchor4 = point4.x * aspectX

        for (x in 0 until width) {

            /*
             * Sample pixel centers.
             */

            val position =
                (x + 0.5f) * step

            val x1 = position - anchor1

            val x2 = position - anchor2

            val x3 = position - anchor3

            val x4 = position - anchor4

            dx1[x] = x1 * x1

            dx2[x] = x2 * x2

            dx3[x] = x3 * x3

            dx4[x] = x4 * x4
        }
    }


    // --------------------------------------------------------
    // Gradient generation
    // --------------------------------------------------------

    private fun generateGradient(
        scratch: Scratch,
        width: Int,
        height: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        sharpness: Float
    ): Boolean {

        val bitmap = checkNotNull(
            scratch.gradientBitmap
        )

        val pixels = scratch.pixels

        val point1 = scratch.point1

        val point2 = scratch.point2

        val point3 = scratch.point3

        val point4 = scratch.point4

        val dx1 = scratch.dx1

        val dx2 = scratch.dx2

        val dx3 = scratch.dx3

        val dx4 = scratch.dx4

        /*
         * Normalize both axes against the same dimension.
         *
         * This prevents wide or tall images from distorting
         * circular spatial influence into normalized UV ellipses.
         */

        val longestEdge =
            max(sourceWidth, sourceHeight).toFloat()

        val aspectX =
            sourceWidth / longestEdge

        val aspectY =
            sourceHeight / longestEdge

        prepareHorizontalDistances(
            scratch = scratch,
            width = width,
            aspectX = aspectX
        )

        val anchorY1 = point1.y * aspectY

        val anchorY2 = point2.y * aspectY

        val anchorY3 = point3.y * aspectY

        val anchorY4 = point4.y * aspectY

        val stepY =
            aspectY / height.toFloat()

        val influence1 = point1.influence

        val influence2 = point2.influence

        val influence3 = point3.influence

        val influence4 = point4.influence

        val active1 = influence1 > 0f

        val active2 = influence2 > 0f

        val active3 = influence3 > 0f

        val active4 = influence4 > 0f

        /*
         * Cache premultiplied anchor colors in local variables.
         */

        val a1 = point1.alpha

        val a2 = point2.alpha

        val a3 = point3.alpha

        val a4 = point4.alpha

        val r1 = point1.red

        val r2 = point2.red

        val r3 = point3.red

        val r4 = point4.red

        val g1 = point1.green

        val g2 = point2.green

        val g3 = point3.green

        val g4 = point4.green

        val b1 = point1.blue

        val b2 = point2.blue

        val b3 = point3.blue

        val b4 = point4.blue

        /*
         * Fully opaque gradients do not require separate
         * alpha normalization for every pixel.
         */

        val opaqueGradient =
            (!active1 || (point1.color ushr 24) == 255) &&
                (!active2 || (point2.color ushr 24) == 255) &&
                (!active3 || (point3.color ushr 24) == 255) &&
                (!active4 || (point4.color ushr 24) == 255)

        val softWeight = 1f - sharpness

        var visible = false

        var top = 0

        while (top < height) {

            val rows = min(
                TILE_ROWS,
                height - top
            )

            var destinationIndex = 0

            for (row in 0 until rows) {

                val y =
                    (top + row + 0.5f) * stepY

                /*
                 * Vertical distances are constant across
                 * the entire current row.
                 */

                val y1 = y - anchorY1

                val y2 = y - anchorY2

                val y3 = y - anchorY3

                val y4 = y - anchorY4

                val dy1 = y1 * y1

                val dy2 = y2 * y2

                val dy3 = y3 * y3

                val dy4 = y4 * y4

                for (x in 0 until width) {

                    /*
                     * Squared Euclidean distance.
                     *
                     * No square root is needed.
                     */

                    val d1 = max(
                        dx1[x] + dy1,
                        MIN_DISTANCE_SQUARED
                    )

                    val d2 = max(
                        dx2[x] + dy2,
                        MIN_DISTANCE_SQUARED
                    )

                    val d3 = max(
                        dx3[x] + dy3,
                        MIN_DISTANCE_SQUARED
                    )

                    val d4 = max(
                        dx4[x] + dy4,
                        MIN_DISTANCE_SQUARED
                    )

                    /*
                     * Normalize against the closest enabled
                     * anchor to keep all distance ratios
                     * bounded in [0, 1].
                     *
                     * Disabled anchors must not affect the
                     * normalization or interpolation.
                     */

                    var nearest = Float.MAX_VALUE

                    if (active1) {

                        nearest = min(nearest, d1)
                    }

                    if (active2) {

                        nearest = min(nearest, d2)
                    }

                    if (active3) {

                        nearest = min(nearest, d3)
                    }

                    if (active4) {

                        nearest = min(nearest, d4)
                    }

                    val q1 = if (active1) {

                        nearest / d1

                    } else {

                        0f
                    }

                    val q2 = if (active2) {

                        nearest / d2

                    } else {

                        0f
                    }

                    val q3 = if (active3) {

                        nearest / d3

                    } else {

                        0f
                    }

                    val q4 = if (active4) {

                        nearest / d4

                    } else {

                        0f
                    }

                    /*
                     * Continuous sharpness response:
                     *
                     * sharpness = 0:
                     *     weight proportional to 1/distance²
                     *
                     * sharpness = 1:
                     *     weight proportional to 1/distance⁴
                     *
                     * Intermediate values smoothly mix the
                     * normalized spatial weighting responses.
                     *
                     * No pow() or sqrt() in the pixel loop.
                     */

                    val w1 = influence1 * q1 *
                        (softWeight + sharpness * q1)

                    val w2 = influence2 * q2 *
                        (softWeight + sharpness * q2)

                    val w3 = influence3 * q3 *
                        (softWeight + sharpness * q3)

                    val w4 = influence4 * q4 *
                        (softWeight + sharpness * q4)

                    val totalWeight =
                        w1 + w2 + w3 + w4

                    /*
                     * Defensive guard.
                     */

                    if (totalWeight <= 0f) {

                        pixels[destinationIndex++] = 0

                        continue
                    }

                    /*
                     * Premultiplied weighted channels.
                     */

                    val weightedRed =
                        r1 * w1 +
                            r2 * w2 +
                            r3 * w3 +
                            r4 * w4

                    val weightedGreen =
                        g1 * w1 +
                            g2 * w2 +
                            g3 * w3 +
                            g4 * w4

                    val weightedBlue =
                        b1 * w1 +
                            b2 * w2 +
                            b3 * w3 +
                            b4 * w4

                    val outputAlpha: Int

                    val colorNormalization: Float

                    if (opaqueGradient) {

                        /*
                         * Opaque gradient fast path.
                         */

                        outputAlpha = 255

                        colorNormalization =
                            1f / totalWeight

                    } else {

                        /*
                         * Alpha-aware interpolation.
                         *
                         * A = sum(alpha * weight) / sum(weight)
                         *
                         * RGB =
                         *     sum(premultipliedRGB * weight)
                         *     / sum(alpha * weight)
                         */

                        val weightedAlpha =
                            a1 * w1 +
                                a2 * w2 +
                                a3 * w3 +
                                a4 * w4

                        if (weightedAlpha <= 0f) {

                            pixels[destinationIndex++] = 0

                            continue
                        }

                        outputAlpha = (
                            weightedAlpha /
                                totalWeight * 255f + 0.5f
                        ).toInt().coerceIn(0, 255)

                        if (outputAlpha == 0) {

                            pixels[destinationIndex++] = 0

                            continue
                        }

                        colorNormalization =
                            1f / weightedAlpha
                    }

                    val red = (
                        weightedRed *
                            colorNormalization + 0.5f
                    ).toInt().coerceIn(0, 255)

                    val green = (
                        weightedGreen *
                            colorNormalization + 0.5f
                    ).toInt().coerceIn(0, 255)

                    val blue = (
                        weightedBlue *
                            colorNormalization + 0.5f
                    ).toInt().coerceIn(0, 255)

                    pixels[destinationIndex++] = (
                        (outputAlpha shl 24) or
                            (red shl 16) or
                            (green shl 8) or
                            blue
                    )

                    visible = true
                }
            }

            /*
             * Write generated gradient in bulk.
             */

            bitmap.setPixels(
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

        return visible
    }


    // --------------------------------------------------------
    // Native alpha-preserving composition
    // --------------------------------------------------------

    private fun composite(
        src: Bitmap,
        scratch: Scratch,
        gradientWidth: Int,
        gradientHeight: Int,
        paintAlpha: Int
    ): Bitmap {

        val gradient = checkNotNull(
            scratch.gradientBitmap
        )

        val width = src.width

        val height = src.height

        /*
         * Only full-resolution result allocation.
         */

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        gradient.density = src.density

        val sourceRect = scratch.sourceRect

        val destinationRect = scratch.destinationRect

        sourceRect.set(
            0,
            0,
            gradientWidth,
            gradientHeight
        )

        destinationRect.set(
            0,
            0,
            width,
            height
        )

        val canvas = scratch.canvas

        val paint = scratch.gradientPaint

        paint.alpha = paintAlpha

        try {

            canvas.setBitmap(output)

            /*
             * Draw 1:
             * Preserve original source at supplied resolution.
             */

            canvas.drawBitmap(
                src,
                destinationRect,
                destinationRect,
                scratch.sourcePaint
            )

            /*
             * Draw 2:
             * Filter the bounded gradient to output resolution.
             *
             * SRC_ATOP:
             *
             * outputRGB =
             *     sourceRGB * (1 - gradientAlpha)
             *     + gradientRGB * gradientAlpha
             *
             * outputAlpha = original layer alpha
             */

            canvas.drawBitmap(
                gradient,
                sourceRect,
                destinationRect,
                paint
            )

        } finally {

            /*
             * Avoid retaining the returned Bitmap.
             */

            canvas.setBitmap(null)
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

        val paintAlpha = (
            opacity * 255f
        ).roundToInt().coerceIn(0, 255)

        /*
         * No visible contribution at output precision.
         */

        if (paintAlpha == 0) {

            return src
        }

        val color1 =
            c["color_1"] ?: DEFAULT_COLOR_1

        val color2 =
            c["color_2"] ?: DEFAULT_COLOR_2

        val color3 =
            c["color_3"] ?: DEFAULT_COLOR_3

        val color4 =
            c["color_4"] ?: DEFAULT_COLOR_4

        /*
         * All-transparent gradient.
         */

        if (
            (
                color1 or color2 or
                    color3 or color4
            ) ushr 24 == 0
        ) {

            return src
        }

        val influence1 = parameter(
            p,
            "influence_1",
            1f,
            0f,
            3f
        )

        val influence2 = parameter(
            p,
            "influence_2",
            1f,
            0f,
            3f
        )

        val influence3 = parameter(
            p,
            "influence_3",
            1f,
            0f,
            3f
        )

        val influence4 = parameter(
            p,
            "influence_4",
            1f,
            0f,
            3f
        )

        /*
         * Disabled points do not participate.
         */

        if (
            influence1 <= 0f &&
            influence2 <= 0f &&
            influence3 <= 0f &&
            influence4 <= 0f
        ) {

            return src
        }

        /*
         * No enabled point contributes visible color.
         */

        val visibleAnchor =
            (influence1 > 0f && (color1 ushr 24) != 0) ||
                (influence2 > 0f && (color2 ushr 24) != 0) ||
                (influence3 > 0f && (color3 ushr 24) != 0) ||
                (influence4 > 0f && (color4 ushr 24) != 0)

        if (!visibleAnchor) {

            return src
        }

        val point1X = parameter(
            p,
            "point_1_x",
            0.20f,
            -2f,
            3f
        )

        val point1Y = parameter(
            p,
            "point_1_y",
            0.20f,
            -2f,
            3f
        )

        val point2X = parameter(
            p,
            "point_2_x",
            0.80f,
            -2f,
            3f
        )

        val point2Y = parameter(
            p,
            "point_2_y",
            0.20f,
            -2f,
            3f
        )

        val point3X = parameter(
            p,
            "point_3_x",
            0.20f,
            -2f,
            3f
        )

        val point3Y = parameter(
            p,
            "point_3_y",
            0.80f,
            -2f,
            3f
        )

        val point4X = parameter(
            p,
            "point_4_x",
            0.80f,
            -2f,
            3f
        )

        val point4Y = parameter(
            p,
            "point_4_y",
            0.80f,
            -2f,
            3f
        )

        val sharpness = parameter(
            p,
            "sharpness",
            0.25f,
            0f,
            1f
        )

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        /*
         * Update all four points independently.
         *
         * Do not combine update() calls using short-circuit
         * boolean OR; every point must be evaluated.
         */

        val changed1 = scratch.point1.update(
            point1X,
            point1Y,
            influence1,
            color1
        )

        val changed2 = scratch.point2.update(
            point2X,
            point2Y,
            influence2,
            color2
        )

        val changed3 = scratch.point3.update(
            point3X,
            point3Y,
            influence3,
            color3
        )

        val changed4 = scratch.point4.update(
            point4X,
            point4Y,
            influence4,
            color4
        )

        /*
         * Adaptive intermediate resolution.
         *
         * Small preview Bitmaps use their actual dimensions.
         * Large export Bitmaps use a bounded gradient surface.
         */

        val longestEdge =
            max(width, height)

        val scale = min(
            1f,
            MAX_GRADIENT_EDGE.toFloat() / longestEdge
        )

        val gradientWidth = max(
            1,
            (width * scale).roundToInt()
        )

        val gradientHeight = max(
            1,
            (height * scale).roundToInt()
        )

        scratch.ensureCapacity(
            gradientWidth,
            gradientHeight
        )

        /*
         * Cache invalidation depends only on gradient geometry,
         * point settings and colors.
         *
         * Video frame content is intentionally excluded.
         */

        val needsRebuild =
            !scratch.gradientValid ||
                changed1 ||
                changed2 ||
                changed3 ||
                changed4 ||
                scratch.cachedWidth != gradientWidth ||
                scratch.cachedHeight != gradientHeight ||
                scratch.cachedSourceWidth != width ||
                scratch.cachedSourceHeight != height ||
                scratch.cachedSharpness != sharpness

        if (needsRebuild) {

            scratch.gradientValid = false

            scratch.gradientVisible = generateGradient(
                scratch = scratch,
                width = gradientWidth,
                height = gradientHeight,
                sourceWidth = width,
                sourceHeight = height,
                sharpness = sharpness
            )

            scratch.cachedWidth = gradientWidth

            scratch.cachedHeight = gradientHeight

            scratch.cachedSourceWidth = width

            scratch.cachedSourceHeight = height

            scratch.cachedSharpness = sharpness

            scratch.gradientValid = true
        }

        /*
         * Fully invisible after gradient quantization.
         */

        if (!scratch.gradientVisible) {

            return src
        }

        /*
         * Opacity animation reuses the gradient surface.
         */

        return composite(
            src = src,
            scratch = scratch,
            gradientWidth = gradientWidth,
            gradientHeight = gradientHeight,
            paintAlpha = paintAlpha
        )
    }
}
