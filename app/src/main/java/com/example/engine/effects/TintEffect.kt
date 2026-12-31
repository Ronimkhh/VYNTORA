package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect

internal object TintEffect {

    private const val TILE_ROWS = 32

    /*
     * Standard encoded Rec.709 luma coefficients.
     */
    private const val YR = 0.2126f
    private const val YG = 0.7152f
    private const val YB = 0.0722f

    /*
     * Fixed-point Q16 coefficients.
     * Sum = 65536.
     */
    private const val WR = 13933
    private const val WG = 46871
    private const val WB = 4732

    /*
     * Quarter-step luma lookup table.
     * Encoded luma 0..255 -> index 0..1020.
     */
    private const val LUT_MAX = 1020
    private const val LUT_SIZE = LUT_MAX + 1

    /*
     * Q12 interpolation weights.
     */
    private const val WEIGHT_SCALE = 4096
    private const val WEIGHT_HALF = 2048

    private class Scratch {

        /*
         * Native affine processing resources.
         */
        val canvas = Canvas()
        val bounds = Rect()

        val paint = Paint().apply {

            isAntiAlias = false
            isFilterBitmap = false
            isDither = false

            xfermode = PorterDuffXfermode(
                PorterDuff.Mode.SRC
            )
        }

        val matrix = FloatArray(20)

        var nativeShadow = -1
        var nativeHighlight = -1
        var nativeAmount = Float.NaN

        var nativeValid = false

        /*
         * CPU resources are allocated lazily.
         * The standard native path does not need them.
         */
        var pixels = IntArray(0)

        var gradient = IntArray(0)

        var cachedShadow = -1
        var cachedHighlight = -1
        var cachedMidpoint = Float.NaN

        var gradientValid = false

        fun ensurePixels(required: Int): IntArray {

            if (pixels.size < required) {
                pixels = IntArray(required)
            }

            return pixels
        }

        fun ensureGradient(): IntArray {

            if (gradient.size < LUT_SIZE) {
                gradient = IntArray(LUT_SIZE)
            }

            return gradient
        }
    }

    /*
     * Independent render-worker resources.
     */
    private val scratchLocal = object : ThreadLocal<Scratch>() {

        override fun initialValue(): Scratch = Scratch()
    }

    /*
     * Optional renderer-worker teardown.
     * Do not call after every frame.
     */
    fun releaseCurrentThread() {
        scratchLocal.remove()
    }

    private fun read(
        p: Map<String, Float>,
        key: String,
        default: Float,
        min: Float,
        max: Float
    ): Float {

        val value = p[key] ?: return default

        return if (value.isFinite()) {
            value.coerceIn(min, max)
        } else {
            default
        }
    }

    private fun toByte(value: Float): Int {

        return (
            value + 0.5f
        ).toInt().coerceIn(0, 255)
    }

    private fun toWeight(value: Float): Int {

        return (
            value * WEIGHT_SCALE + 0.5f
        ).toInt().coerceIn(
            0,
            WEIGHT_SCALE
        )
    }

    /*
     * Native affine tint transformation.
     *
     * Applicable when:
     * - Midpoint = 0.5
     * - Original color retention = 0
     *
     * For each output component:
     *
     * output = source * (1 - amount)
     *        + amount * shadow
     *        + amount * (highlight - shadow) * Y'/255
     *
     * Since both original RGB and mapped RGB are bounded,
     * this affine interpolation does not require a separate
     * intermediate clipping stage.
     */
    private fun prepareNativeMatrix(
        s: Scratch,
        shadow: Int,
        highlight: Int,
        amount: Float
    ) {

        if (
            s.nativeValid &&
            s.nativeShadow == shadow &&
            s.nativeHighlight == highlight &&
            s.nativeAmount == amount
        ) {
            return
        }

        val sr = (shadow ushr 16) and 255
        val sg = (shadow ushr 8) and 255
        val sb = shadow and 255

        val hr = (highlight ushr 16) and 255
        val hg = (highlight ushr 8) and 255
        val hb = highlight and 255

        val dr =
            (hr - sr) * amount / 255f

        val dg =
            (hg - sg) * amount / 255f

        val db =
            (hb - sb) * amount / 255f

        val original = 1f - amount

        val m = s.matrix

        m.fill(0f)

        /*
         * Red row.
         */
        m[0] = original + dr * YR
        m[1] = dr * YG
        m[2] = dr * YB
        m[4] = sr * amount

        /*
         * Green row.
         */
        m[5] = dg * YR
        m[6] = original + dg * YG
        m[7] = dg * YB
        m[9] = sg * amount

        /*
         * Blue row.
         */
        m[10] = db * YR
        m[11] = db * YG
        m[12] = original + db * YB
        m[14] = sb * amount

        /*
         * Preserve source alpha.
         */
        m[18] = 1f

        s.paint.colorFilter =
            ColorMatrixColorFilter(m)

        s.nativeShadow = shadow
        s.nativeHighlight = highlight
        s.nativeAmount = amount

        s.nativeValid = true
    }

    /*
     * Native one-draw affine processing.
     *
     * Explicit identical source/destination rectangles
     * prevent bitmap density scaling.
     */
    private fun applyNative(
        src: Bitmap,
        s: Scratch,
        shadow: Int,
        highlight: Int,
        amount: Float
    ): Bitmap {

        prepareNativeMatrix(
            s,
            shadow,
            highlight,
            amount
        )

        val width = src.width
        val height = src.height

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        val bounds = s.bounds

        bounds.set(
            0,
            0,
            width,
            height
        )

        val canvas = s.canvas

        canvas.setBitmap(output)

        try {

            canvas.drawBitmap(
                src,
                bounds,
                bounds,
                s.paint
            )

        } finally {

            /*
             * Do not retain the output bitmap in
             * the worker's Canvas instance.
             */
            canvas.setBitmap(null)
        }

        return output
    }

    /*
     * Continuous rational midpoint remapping.
     *
     * f(t) =
     *
     *     t * (1 - midpoint)
     *     ----------------------------
     *     t * (1 - midpoint)
     *     + (1 - t) * midpoint
     *
     * Properties:
     *
     * f(0) = 0
     * f(1) = 1
     * f(midpoint) = 0.5
     *
     * midpoint = 0.5 -> exact linear response
     *
     * midpoint < 0.5 -> more highlight influence
     * midpoint > 0.5 -> more shadow influence
     *
     * Smooth and monotonic across the complete range.
     */
    private fun remapMidpoint(
        value: Float,
        midpoint: Float
    ): Float {

        if (value <= 0f) {
            return 0f
        }

        if (value >= 1f) {
            return 1f
        }

        if (midpoint == 0.5f) {
            return value
        }

        val numerator =
            value * (1f - midpoint)

        val denominator =
            numerator + (1f - value) * midpoint

        return (
            numerator / denominator
        ).coerceIn(0f, 1f)
    }

    /*
     * Prepare packed RGB gradient entries.
     *
     * Amount and original chroma retention are deliberately
     * excluded from the LUT cache key. They are applied
     * separately during pixel processing.
     */
    private fun prepareGradient(
        s: Scratch,
        shadow: Int,
        highlight: Int,
        midpoint: Float
    ) {

        if (
            s.gradientValid &&
            s.cachedShadow == shadow &&
            s.cachedHighlight == highlight &&
            s.cachedMidpoint == midpoint
        ) {
            return
        }

        val lut = s.ensureGradient()

        val sr = (shadow ushr 16) and 255
        val sg = (shadow ushr 8) and 255
        val sb = shadow and 255

        val hr = (highlight ushr 16) and 255
        val hg = (highlight ushr 8) and 255
        val hb = highlight and 255

        val dr = hr - sr
        val dg = hg - sg
        val db = hb - sb

        if (shadow == highlight) {

            lut.fill(shadow)

        } else {

            var i = 0

            while (i <= LUT_MAX) {

                val normalized =
                    i.toFloat() / LUT_MAX.toFloat()

                val t = remapMidpoint(
                    normalized,
                    midpoint
                )

                val r = toByte(
                    sr + dr * t
                )

                val g = toByte(
                    sg + dg * t
                )

                val b = toByte(
                    sb + db * t
                )

                lut[i] =
                    (r shl 16) or
                    (g shl 8) or
                    b

                i++
            }
        }

        s.cachedShadow = shadow
        s.cachedHighlight = highlight
        s.cachedMidpoint = midpoint

        s.gradientValid = true
    }

    /*
     * CPU path:
     * Full Amount, no original color retention.
     *
     * Only encoded-luma calculation and packed
     * gradient lookup are needed.
     */
    private fun processMappedFull(
        pixels: IntArray,
        count: Int,
        lut: IntArray
    ) {

        var i = 0

        while (i < count) {

            val pixel = pixels[i]
            val alpha = pixel and -0x1000000

            if (alpha != 0) {

                val r = (pixel ushr 16) and 255
                val g = (pixel ushr 8) and 255
                val b = pixel and 255

                val y =
                    WR * r +
                    WG * g +
                    WB * b

                /*
                 * Q16 luma -> quarter-step LUT index.
                 * Valid range: 0..1020.
                 */
                val index =
                    (y + 8192) ushr 14

                pixels[i] =
                    alpha or lut[index]
            }

            i++
        }
    }

    /*
     * CPU path:
     * Partial Amount, no original color retention.
     *
     * Q12 RGB interpolation.
     */
    private fun processMappedPartial(
        pixels: IntArray,
        count: Int,
        lut: IntArray,
        effectWeight: Int
    ) {

        val originalWeight =
            WEIGHT_SCALE - effectWeight

        var i = 0

        while (i < count) {

            val pixel = pixels[i]
            val alpha = pixel and -0x1000000

            if (alpha != 0) {

                val r = (pixel ushr 16) and 255
                val g = (pixel ushr 8) and 255
                val b = pixel and 255

                val y =
                    WR * r +
                    WG * g +
                    WB * b

                val index =
                    (y + 8192) ushr 14

                val target = lut[index]

                val tr = (target ushr 16) and 255
                val tg = (target ushr 8) and 255
                val tb = target and 255

                val rr = (
                    r * originalWeight +
                        tr * effectWeight +
                        WEIGHT_HALF
                ) ushr 12

                val gg = (
                    g * originalWeight +
                        tg * effectWeight +
                        WEIGHT_HALF
                ) ushr 12

                val bb = (
                    b * originalWeight +
                        tb * effectWeight +
                        WEIGHT_HALF
                ) ushr 12

                pixels[i] =
                    alpha or
                    (rr shl 16) or
                    (gg shl 8) or
                    bb
            }

            i++
        }
    }

    /*
     * Original color retention:
     *
     * Original chroma = sourceRGB - sourceLuma
     *
     * Add a user-controlled fraction of this chroma
     * to the mapped duotone color.
     *
     * This is different from overall Amount because
     * it retains original color differences without
     * restoring the complete original tonal mapping.
     *
     * Intermediate arithmetic:
     * - Y is converted from Q16 to Q8.
     * - Retention uses Q12.
     * - Chroma adjustment uses Q20 during accumulation.
     *
     * Maximum chroma product:
     * 255 * 256 * 4096 = 267,386,880.
     *
     * Safe inside signed Int.
     */
    private fun processRetained(
        pixels: IntArray,
        count: Int,
        lut: IntArray,
        retentionWeight: Int,
        effectWeight: Int
    ) {

        val originalWeight =
            WEIGHT_SCALE - effectWeight

        val fullAmount =
            effectWeight == WEIGHT_SCALE

        var i = 0

        while (i < count) {

            val pixel = pixels[i]
            val alpha = pixel and -0x1000000

            if (alpha == 0) {

                i++
                continue
            }

            val r = (pixel ushr 16) and 255
            val g = (pixel ushr 8) and 255
            val b = pixel and 255

            val y =
                WR * r +
                WG * g +
                WB * b

            val index =
                (y + 8192) ushr 14

            val target = lut[index]

            val tr = (target ushr 16) and 255
            val tg = (target ushr 8) and 255
            val tb = target and 255

            /*
             * Original encoded luma in Q8.
             */
            val yQ8 = (y + 128) ushr 8

            val cr =
                (r shl 8) - yQ8

            val cg =
                (g shl 8) - yQ8

            val cb =
                (b shl 8) - yQ8

            /*
             * Restore original chroma and clamp
             * the corrected target to output gamut.
             */
            val correctedR = (
                (
                    (tr shl 20) +
                        cr * retentionWeight +
                        524288
                ) shr 20
            ).coerceIn(0, 255)

            val correctedG = (
                (
                    (tg shl 20) +
                        cg * retentionWeight +
                        524288
                ) shr 20
            ).coerceIn(0, 255)

            val correctedB = (
                (
                    (tb shl 20) +
                        cb * retentionWeight +
                        524288
                ) shr 20
            ).coerceIn(0, 255)

            val rr: Int
            val gg: Int
            val bb: Int

            if (fullAmount) {

                rr = correctedR
                gg = correctedG
                bb = correctedB

            } else {

                rr = (
                    r * originalWeight +
                        correctedR * effectWeight +
                        WEIGHT_HALF
                ) ushr 12

                gg = (
                    g * originalWeight +
                        correctedG * effectWeight +
                        WEIGHT_HALF
                ) ushr 12

                bb = (
                    b * originalWeight +
                        correctedB * effectWeight +
                        WEIGHT_HALF
                ) ushr 12
            }

            pixels[i] =
                alpha or
                (rr shl 16) or
                (gg shl 8) or
                bb

            i++
        }
    }

    /*
     * Advanced nonlinear mapping processor.
     */
    private fun applyCpu(
        src: Bitmap,
        s: Scratch,
        shadow: Int,
        highlight: Int,
        midpoint: Float,
        retentionWeight: Int,
        effectWeight: Int
    ): Bitmap {

        prepareGradient(
            s,
            shadow,
            highlight,
            midpoint
        )

        val width = src.width
        val height = src.height

        val tileHeight = minOf(
            TILE_ROWS,
            height
        )

        val pixels = s.ensurePixels(
            width * tileHeight
        )

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        val lut = s.gradient

        val fullAmount =
            effectWeight == WEIGHT_SCALE

        var top = 0

        while (top < height) {

            val rows = minOf(
                tileHeight,
                height - top
            )

            val count = width * rows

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
             * Select processing mode outside
             * the per-pixel loop.
             */
            when {

                retentionWeight > 0 -> {

                    processRetained(
                        pixels,
                        count,
                        lut,
                        retentionWeight,
                        effectWeight
                    )
                }

                fullAmount -> {

                    processMappedFull(
                        pixels,
                        count,
                        lut
                    )
                }

                else -> {

                    processMappedPartial(
                        pixels,
                        count,
                        lut,
                        effectWeight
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

    /*
     * Main shared preview/export implementation.
     *
     * Expected input:
     * CPU-readable ARGB_8888 sRGB layer bitmap.
     *
     * Source ownership remains with the renderer.
     * Never modify or recycle src.
     */
    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        c: Map<String, Int>,
        b: Map<String, Boolean>
    ): Bitmap {

        val amount = read(
            p,
            "amount",
            1f,
            0f,
            1f
        )

        val effectWeight = toWeight(amount)

        /*
         * Neutral bypass.
         */
        if (effectWeight == 0) {
            return src
        }

        val midpoint = read(
            p,
            "midpoint",
            0.5f,
            0.01f,
            0.99f
        )

        val retention = read(
            p,
            "color_retention",
            0f,
            0f,
            1f
        )

        val retentionWeight =
            toWeight(retention)

        val reverse =
            b["reverse"] ?: false

        /*
         * Color parameter alpha is ignored intentionally.
         * Source pixel alpha remains unchanged.
         */
        val originalShadow = (
            c["shadow_color"] ?: 0xFF000000.toInt()
        ) and 0x00FFFFFF

        val originalHighlight = (
            c["highlight_color"] ?: 0xFFFFFFFF.toInt()
        ) and 0x00FFFFFF

        /*
         * Reverse the gradient by swapping endpoint
         * colors once per effect evaluation.
         */
        val shadow = if (reverse) {
            originalHighlight
        } else {
            originalShadow
        }

        val highlight = if (reverse) {
            originalShadow
        } else {
            originalHighlight
        }

        /*
         * Black-to-white linear mapping plus complete
         * original chroma restoration is mathematically
         * identical to the unmodified source.
         */
        if (
            shadow == 0x000000 &&
            highlight == 0xFFFFFF &&
            midpoint == 0.5f &&
            retentionWeight == WEIGHT_SCALE
        ) {
            return src
        }

        val s = checkNotNull(scratchLocal.get())

        /*
         * Ordinary duotone mapping is affine.
         * Equal endpoints also require no midpoint remap.
         */
        if (
            retentionWeight == 0 &&
            (
                midpoint == 0.5f ||
                    shadow == highlight
            )
        ) {

            return applyNative(
                src,
                s,
                shadow,
                highlight,
                amount
            )
        }

        /*
         * Nonlinear midpoint or original chroma retention.
         */
        return applyCpu(
            src,
            s,
            shadow,
            highlight,
            midpoint,
            retentionWeight,
            effectWeight
        )
    }
}
