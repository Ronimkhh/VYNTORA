package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt


/*
 * ============================================================
 * 3. DARK GLOW PROCESSOR
 * ============================================================
 */

internal object DarkGlowEffect {

    /*
     * Reference-space radius.
     * 55 px means 55 px at a 1080 px longest edge.
     */

    private const val REFERENCE_EDGE = 1080f

    /*
     * Limits intermediate blur resolution.
     * The original image is never resized for final output.
     */

    private const val MAX_MASK_EDGE = 384

    private const val TILE_ROWS = 32

    /*
     * Higher precision than 8-bit intermediate masks.
     */

    private const val MASK_MAX = 4095

    private const val BLUR_PASSES = 3

    private const val EPSILON = 0.0001f


    // --------------------------------------------------------
    // Thread-local reusable working memory
    // --------------------------------------------------------

    private class Scratch {

        var mask = IntArray(0)

        var temp = IntArray(0)

        var originalMask = IntArray(0)

        var tile = IntArray(0)

        var xBounds = IntArray(0)

        val extractionLut = IntArray(256)

        val responseLut = IntArray(MASK_MAX + 1)

        var maskBitmap: Bitmap? = null

        val canvas = Canvas()

        val sourceRect = Rect()

        val destinationRect = Rect()

        val sourcePaint = Paint().apply {

            isAntiAlias = false

            isFilterBitmap = false

            isDither = false
        }

        /*
         * Black SRC_ATOP:
         *
         * RGBout = RGBsrc * (1 - glowAlpha)
         * Aout   = Asrc
         *
         * This produces real darkening without expanding
         * the original layer's alpha coverage.
         */

        val compositePaint = Paint().apply {

            isAntiAlias = false

            isFilterBitmap = true

            isDither = true

            xfermode = PorterDuffXfermode(
                PorterDuff.Mode.SRC_ATOP
            )
        }


        fun ensureCapacity(
            maskWidth: Int,
            maskHeight: Int,
            sourceWidth: Int,
            sourceHeight: Int
        ) {

            val count = maskWidth * maskHeight

            if (mask.size < count) {

                mask = IntArray(count)

                temp = IntArray(count)

                originalMask = IntArray(count)
            }

            /*
             * One horizontal source band must fit in memory.
             * The fallback also supports very large inputs.
             */

            val maxBandHeight =
                (sourceHeight + maskHeight - 1) /
                    maskHeight

            val rows = min(
                sourceHeight,
                max(TILE_ROWS, maxBandHeight)
            )

            val tileCount = sourceWidth * rows

            if (tile.size < tileCount) {

                tile = IntArray(tileCount)
            }

            if (xBounds.size < maskWidth + 1) {

                xBounds = IntArray(maskWidth + 1)
            }

            val old = maskBitmap

            if (
                old == null ||
                old.isRecycled ||
                old.width < maskWidth ||
                old.height < maskHeight
            ) {

                val newWidth = max(
                    maskWidth,
                    old?.width ?: 0
                )

                val newHeight = max(
                    maskHeight,
                    old?.height ?: 0
                )

                val replacement = Bitmap.createBitmap(
                    newWidth,
                    newHeight,
                    Bitmap.Config.ARGB_8888
                )

                maskBitmap = replacement

                if (old != null && !old.isRecycled) {

                    old.recycle()
                }
            }
        }


        fun release() {

            canvas.setBitmap(null)

            maskBitmap?.let {

                if (!it.isRecycled) {

                    it.recycle()
                }
            }

            maskBitmap = null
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
     * Never call once per frame.
     */

    fun releaseCurrentThread() {

        scratchLocal.get()?.release()

        scratchLocal.remove()
    }


    // --------------------------------------------------------
    // Numeric safety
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
    // Shadow extraction lookup table
    // --------------------------------------------------------

    private fun buildExtractionLut(
        lut: IntArray,
        threshold: Float,
        softness: Float
    ) {

        /*
         * Smooth transition around the shadow threshold.
         *
         * A wider knee reduces contouring and temporal
         * flicker when threshold is animated.
         */

        val knee = softness * 0.5f

        val lower = max(
            0f,
            threshold - knee
        )

        val upper = min(
            1f,
            threshold + knee
        )

        val range = upper - lower

        val inverseRange =
            if (range > EPSILON) 1f / range else 0f

        for (i in 0..255) {

            val luminance = i / 255f

            val selection: Float

            if (range <= EPSILON) {

                selection =
                    if (luminance <= threshold) 1f
                    else 0f

            } else {

                val t = (
                    (luminance - lower) * inverseRange
                ).coerceIn(0f, 1f)

                val smooth = t * t * (3f - 2f * t)

                selection = 1f - smooth
            }

            /*
             * Deeper shadows emit stronger dark glow.
             * Pure white never becomes a glow source.
             */

            val darkness = 1f - luminance

            lut[i] = (
                selection * darkness * MASK_MAX
            ).roundToInt().coerceIn(0, MASK_MAX)
        }
    }


    // --------------------------------------------------------
    // Glow response lookup table
    // --------------------------------------------------------

    private fun buildResponseLut(
        lut: IntArray,
        intensity: Float,
        opacity: Float,
        falloff: Float
    ) {

        /*
         * Nonlinear calculations are performed only here.
         * No per-source-pixel pow() calls.
         */

        val inverseMaximum = 1f / MASK_MAX

        val linearFalloff =
            kotlin.math.abs(falloff - 1f) < EPSILON

        for (i in 0..MASK_MAX) {

            val value = i * inverseMaximum

            val shaped = if (linearFalloff) {

                value

            } else {

                value.toDouble()
                    .pow(falloff.toDouble())
                    .toFloat()
            }

            val energy = shaped * intensity

            /*
             * Smooth energy compression.
             * Prevents harsh clipping at high intensity.
             */

            val compressed =
                energy / (1f + energy)

            lut[i] = (
                compressed * opacity * 255f
            ).roundToInt().coerceIn(0, 255)
        }
    }


    // --------------------------------------------------------
    // Area-based shadow extraction
    // --------------------------------------------------------

    private fun extractShadowMask(
        src: Bitmap,
        scratch: Scratch,
        maskWidth: Int,
        maskHeight: Int
    ): Boolean {

        val width = src.width

        val height = src.height

        val mask = scratch.mask

        val tile = scratch.tile

        val lut = scratch.extractionLut

        val xBounds = scratch.xBounds

        /*
         * Precompute source-cell boundaries.
         * Every source pixel belongs to exactly one cell.
         */

        for (x in 0..maskWidth) {

            xBounds[x] = (
                x.toLong() * width / maskWidth
            ).toInt()
        }

        val availableRows = tile.size / width

        var maskY = 0

        var foundShadow = false

        while (maskY < maskHeight) {

            val sourceTop = (
                maskY.toLong() * height / maskHeight
            ).toInt()

            var endMaskY = maskY + 1

            /*
             * Combine multiple mask rows into one bulk
             * getPixels() operation whenever possible.
             */

            while (endMaskY < maskHeight) {

                val nextBottom = (
                    (endMaskY + 1L) * height / maskHeight
                ).toInt()

                if (nextBottom - sourceTop > availableRows) {

                    break
                }

                endMaskY++
            }

            val sourceBottom = (
                endMaskY.toLong() * height / maskHeight
            ).toInt()

            val rowCount = sourceBottom - sourceTop

            src.getPixels(
                tile,
                0,
                width,
                0,
                sourceTop,
                width,
                rowCount
            )

            for (my in maskY until endMaskY) {

                val y0 = (
                    my.toLong() * height / maskHeight
                ).toInt() - sourceTop

                val y1 = (
                    (my + 1L) * height / maskHeight
                ).toInt() - sourceTop

                val outputRow = my * maskWidth

                for (mx in 0 until maskWidth) {

                    val x0 = xBounds[mx]

                    val x1 = xBounds[mx + 1]

                    var sum = 0L

                    var sy = y0

                    while (sy < y1) {

                        var index = sy * width + x0

                        val stop = sy * width + x1

                        while (index < stop) {

                            val pixel = tile[index++]

                            val alpha = pixel ushr 24

                            if (alpha == 0) {

                                continue
                            }

                            val red =
                                (pixel ushr 16) and 255

                            val green =
                                (pixel ushr 8) and 255

                            val blue =
                                pixel and 255

                            /*
                             * Integer Rec.709 approximation.
                             *
                             * 54 + 183 + 19 = 256
                             */

                            val luma = (
                                54 * red +
                                183 * green +
                                19 * blue +
                                128
                            ) ushr 8

                            /*
                             * Alpha-weighted extraction.
                             * Invisible RGB never emits glow.
                             */

                            sum += lut[luma] * alpha
                        }

                        sy++
                    }

                    val pixelCount =
                        (x1 - x0) * (y1 - y0)

                    val denominator =
                        pixelCount.toLong() * 255L

                    val value = (
                        (sum + denominator / 2L) /
                            denominator
                    ).toInt()

                    mask[outputRow + mx] = value

                    if (value != 0) {

                        foundShadow = true
                    }
                }
            }

            maskY = endMaskY
        }

        return foundShadow
    }


    // --------------------------------------------------------
    // Fractional-radius blur
    // --------------------------------------------------------

    private fun blurShadowMask(
        scratch: Scratch,
        width: Int,
        height: Int,
        radius: Float
    ) {

        val count = width * height

        val mask = scratch.mask

        val temp = scratch.temp

        val original = scratch.originalMask

        val lowerRadius = radius.toInt()

        val fraction = radius - lowerRadius

        /*
         * Preserve the unblurred shadow selection for
         * shadow protection and radius interpolation.
         */

        System.arraycopy(
            mask,
            0,
            original,
            0,
            count
        )

        if (lowerRadius > 0) {

            MotionFastMaskBlur.blur(
                data = mask,
                temp = temp,
                width = width,
                height = height,
                radius = lowerRadius,
                passes = BLUR_PASSES
            )
        }

        if (fraction <= EPSILON) {

            return
        }

        /*
         * Interpolate between adjacent integer blur radii.
         * Executed only on the reduced-size scalar mask.
         *
         * Reuse the temporary array for the upper radius
         * result. Use the original mask as blur workspace.
         */

        System.arraycopy(
            original,
            0,
            temp,
            0,
            count
        )

        /*
         * Preserve the original extraction separately in
         * the reusable mask bitmap's pixel-free workspace
         * is unnecessary: use the tile buffer when large
         * enough, or grow it once to fit this mask.
         */

        if (scratch.tile.size < count) {

            scratch.tile = IntArray(count)
        }

        val upperWorkspace = scratch.tile

        MotionFastMaskBlur.blur(
            data = temp,
            temp = upperWorkspace,
            width = width,
            height = height,
            radius = lowerRadius + 1,
            passes = BLUR_PASSES
        )

        val upperWeight = (
            fraction * 1024f
        ).roundToInt().coerceIn(0, 1024)

        val lowerWeight = 1024 - upperWeight

        for (i in 0 until count) {

            mask[i] = (
                mask[i] * lowerWeight +
                temp[i] * upperWeight +
                512
            ) ushr 10
        }
    }


    // --------------------------------------------------------
    // Shadow protection and mask colorization
    // --------------------------------------------------------

    private fun prepareCompositeMask(
        scratch: Scratch,
        width: Int,
        height: Int,
        protection: Float
    ): Boolean {

        val mask = scratch.mask

        val original = scratch.originalMask

        val response = scratch.responseLut

        val count = width * height

        val protectFixed = (
            protection * 1024f
        ).roundToInt().coerceIn(0, 1024)

        val denominator = MASK_MAX * 1024

        var visible = false

        for (i in 0 until count) {

            val blurred =
                mask[i].coerceIn(0, MASK_MAX)

            if (blurred == 0) {

                mask[i] = 0

                continue
            }

            /*
             * Reduce darkening inside existing shadows.
             * Preserve stronger glow on neighboring lights.
             */

            val protectedStrength =
                denominator - original[i] * protectFixed

            val baseAlpha = response[blurred]

            val alpha = (
                baseAlpha * protectedStrength +
                denominator / 2
            ) / denominator

            /*
             * Opaque-black RGB with variable alpha:
             * 0xAA000000
             */

            mask[i] = alpha shl 24

            if (alpha != 0) {

                visible = true
            }
        }

        return visible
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

        val intensity = parameter(
            p,
            "intensity",
            1.35f,
            0f,
            4f
        )

        val radius = parameter(
            p,
            "radius",
            55f,
            0f,
            250f
        )

        val opacity = parameter(
            p,
            "opacity",
            1f,
            0f,
            1f
        )

        /*
         * Allocation-free identity path.
         */

        if (
            intensity <= EPSILON ||
            radius <= EPSILON ||
            opacity <= EPSILON
        ) {

            return src
        }

        val threshold = parameter(
            p,
            "threshold",
            0.48f,
            0f,
            1f
        )

        val softKnee = parameter(
            p,
            "soft_knee",
            0.45f,
            0f,
            1f
        )

        val shadowProtection = parameter(
            p,
            "shadow_protection",
            0.75f,
            0f,
            1f
        )

        val falloff = parameter(
            p,
            "falloff",
            1f,
            0.25f,
            3f
        )

        val longestEdge = max(width, height)

        /*
         * Bound blur cost independently from export size.
         */

        val maskScale = min(
            1f,
            MAX_MASK_EDGE.toFloat() / longestEdge
        )

        val maskWidth = max(
            1,
            (width * maskScale).roundToInt()
        )

        val maskHeight = max(
            1,
            (height * maskScale).roundToInt()
        )

        /*
         * Resolution-normalized radius.
         *
         * Three equal-width box passes approximate a
         * Gaussian-like falloff. Radius is calibrated
         * against the reduced mask dimensions.
         */

        val mappedRadius =
            radius *
                max(maskWidth, maskHeight) /
                REFERENCE_EDGE

        val blurRadius = (
            mappedRadius * 0.5f
        ).coerceIn(
            0f,
            MAX_MASK_EDGE.toFloat() - 1f
        )

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        scratch.ensureCapacity(
            maskWidth,
            maskHeight,
            width,
            height
        )

        // Stage 1: Build shadow response.

        buildExtractionLut(
            scratch.extractionLut,
            threshold,
            softKnee
        )

        // Stage 2: Extract real shadow information.

        val hasShadow = extractShadowMask(
            src,
            scratch,
            maskWidth,
            maskHeight
        )

        /*
         * No eligible shadow source.
         * Avoid blur, output allocation and compositing.
         */

        if (!hasShadow) {

            return src
        }

        // Stage 3: Smooth spatial shadow diffusion.

        blurShadowMask(
            scratch,
            maskWidth,
            maskHeight,
            blurRadius
        )

        // Stage 4: Prepare intensity and falloff response.

        buildResponseLut(
            scratch.responseLut,
            intensity,
            opacity,
            falloff
        )

        // Stage 5: Protect original dark regions.

        val hasVisibleGlow = prepareCompositeMask(
            scratch,
            maskWidth,
            maskHeight,
            shadowProtection
        )

        if (!hasVisibleGlow) {

            return src
        }

        val maskBitmap = checkNotNull(
            scratch.maskBitmap
        )

        maskBitmap.density = src.density

        maskBitmap.setPixels(
            scratch.mask,
            0,
            maskWidth,
            0,
            0,
            maskWidth,
            maskHeight
        )

        /*
         * Allocate only the final full-resolution result.
         */

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        val canvas = scratch.canvas

        val sourceRect = scratch.sourceRect

        val destinationRect = scratch.destinationRect

        sourceRect.set(
            0,
            0,
            maskWidth,
            maskHeight
        )

        destinationRect.set(
            0,
            0,
            width,
            height
        )

        try {

            canvas.setBitmap(output)

            /*
             * Preserve original full-resolution image.
             */

            canvas.drawBitmap(
                src,
                destinationRect,
                destinationRect,
                scratch.sourcePaint
            )

            /*
             * Bilinear mask reconstruction.
             * SRC_ATOP preserves source alpha.
             */

            canvas.drawBitmap(
                maskBitmap,
                sourceRect,
                destinationRect,
                scratch.compositePaint
            )

        } finally {

            /*
             * Avoid retaining the returned bitmap inside
             * the thread-local Canvas.
             */

            canvas.setBitmap(null)
        }

        return output
    }
}
