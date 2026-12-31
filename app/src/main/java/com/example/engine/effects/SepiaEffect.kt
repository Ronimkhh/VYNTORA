package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect

internal object SepiaEffect {

    private const val TILE_ROWS = 32

    /*
     * Classic sepia transformation coefficients.
     */
    private const val SRR = 0.393f
    private const val SRG = 0.769f
    private const val SRB = 0.189f

    private const val SGR = 0.349f
    private const val SGG = 0.686f
    private const val SGB = 0.168f

    private const val SBR = 0.272f
    private const val SBG = 0.534f
    private const val SBB = 0.131f

    /*
     * Rec.709 encoded-luma coefficients.
     */
    private const val YR = 0.2126f
    private const val YG = 0.7152f
    private const val YB = 0.0722f

    /*
     * Faded-black maximum:
     * 0.25 * 255 = 63.75 encoded RGB units.
     */
    private const val MAX_FADE = 0.25f

    /*
     * Q12 fixed-point matrix representation.
     */
    private const val COEFFICIENT_SCALE = 4096
    private const val FRACTION_BITS = 12

    /*
     * Nonlinear highlight LUT:
     *
     * Four samples per encoded RGB unit.
     * Domain: 0..768 encoded RGB units.
     *
     * Covers the maximum positive matrix response
     * within all supported parameter ranges.
     */
    private const val LUT_SCALE = 4
    private const val LUT_MAX_INPUT = 768
    private const val LUT_MAX = LUT_MAX_INPUT * LUT_SCALE
    private const val LUT_SIZE = LUT_MAX + 1

    /*
     * LUT outputs use Q8 precision.
     */
    private const val OUTPUT_SCALE = 256

    private class Scratch {

        /*
         * Native Canvas resources.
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

        /*
         * Android 4x5 ColorMatrix coefficients.
         */
        val matrix = FloatArray(20)

        /*
         * Cached fixed-point 3x3 RGB matrix.
         */
        val fixed = IntArray(9)

        var fixedBias = 0

        var cachedWarmth = Float.NaN
        var cachedRetention = Float.NaN
        var cachedFade = Float.NaN

        var matrixValid = false
        var nativeFilterValid = false

        /*
         * Nonlinear processing storage.
         * Allocated only if needed.
         */
        var pixels = IntArray(0)
        var highlightLut = IntArray(0)

        var cachedProtection = Float.NaN
        var lutValid = false

        fun ensurePixels(required: Int): IntArray {

            if (pixels.size < required) {
                pixels = IntArray(required)
            }

            return pixels
        }

        fun ensureHighlightLut(): IntArray {

            if (highlightLut.size < LUT_SIZE) {
                highlightLut = IntArray(LUT_SIZE)
            }

            return highlightLut
        }
    }

    /*
     * Separate state for preview and export workers.
     */
    private val scratchLocal = object : ThreadLocal<Scratch>() {
        override fun initialValue(): Scratch = Scratch()
    }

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

    private fun toFixed(
        value: Float
    ): Int {

        val scaled = value * COEFFICIENT_SCALE

        return if (scaled >= 0f) {
            (scaled + 0.5f).toInt()
        } else {
            (scaled - 0.5f).toInt()
        }
    }

    /*
     * Build the combined linear RGB transformation.
     *
     * Let S be the classic sepia matrix.
     * Let Y be the Rec.709 luma row vector.
     *
     * Sepia luma:
     *   Ls = Y * S
     *
     * Warmth:
     *   Ls + warmth * (S - Ls)
     *
     * Original color retention:
     *   Add retention * (originalRGB - originalY)
     *
     * This restores original chroma without simply
     * replacing the sepia output with the source bitmap.
     *
     * Fade:
     *   output = transformed * (1 - lift) + 255 * lift
     */
    private fun prepareMatrix(
        s: Scratch,
        warmth: Float,
        retention: Float,
        fade: Float
    ) {

        if (
            s.matrixValid &&
            s.cachedWarmth == warmth &&
            s.cachedRetention == retention &&
            s.cachedFade == fade
        ) {
            return
        }

        /*
         * Encoded luma of the classic sepia transform,
         * expressed as coefficients of source R, G and B.
         */
        val lr =
            YR * SRR +
            YG * SGR +
            YB * SBR

        val lg =
            YR * SRG +
            YG * SGG +
            YB * SBG

        val lb =
            YR * SRB +
            YG * SGB +
            YB * SBB

        val lift = fade * MAX_FADE
        val gain = 1f - lift
        val bias = 255f * lift

        /*
         * Warmth = 1, Retention = 0, Fade = 0:
         * Exact classic sepia matrix.
         */
        val rr = (
            lr +
                (SRR - lr) * warmth +
                retention * (1f - YR)
        ) * gain

        val rg = (
            lg +
                (SRG - lg) * warmth -
                retention * YG
        ) * gain

        val rb = (
            lb +
                (SRB - lb) * warmth -
                retention * YB
        ) * gain

        val gr = (
            lr +
                (SGR - lr) * warmth -
                retention * YR
        ) * gain

        val gg = (
            lg +
                (SGG - lg) * warmth +
                retention * (1f - YG)
        ) * gain

        val gb = (
            lb +
                (SGB - lb) * warmth -
                retention * YB
        ) * gain

        val br = (
            lr +
                (SBR - lr) * warmth -
                retention * YR
        ) * gain

        val bg = (
            lg +
                (SBG - lg) * warmth -
                retention * YG
        ) * gain

        val bb = (
            lb +
                (SBB - lb) * warmth +
                retention * (1f - YB)
        ) * gain

        val m = s.matrix

        m.fill(0f)

        /*
         * Red row.
         */
        m[0] = rr
        m[1] = rg
        m[2] = rb
        m[4] = bias

        /*
         * Green row.
         */
        m[5] = gr
        m[6] = gg
        m[7] = gb
        m[9] = bias

        /*
         * Blue row.
         */
        m[10] = br
        m[11] = bg
        m[12] = bb
        m[14] = bias

        /*
         * Original alpha is preserved.
         */
        m[18] = 1f

        /*
         * Fixed-point representation for CPU processing.
         */
        val f = s.fixed

        f[0] = toFixed(rr)
        f[1] = toFixed(rg)
        f[2] = toFixed(rb)

        f[3] = toFixed(gr)
        f[4] = toFixed(gg)
        f[5] = toFixed(gb)

        f[6] = toFixed(br)
        f[7] = toFixed(bg)
        f[8] = toFixed(bb)

        s.fixedBias = toFixed(bias)

        s.cachedWarmth = warmth
        s.cachedRetention = retention
        s.cachedFade = fade

        s.matrixValid = true
        s.nativeFilterValid = false
    }

    /*
     * Native full-strength, unprotected sepia path.
     *
     * This gives the classic ColorMatrix behavior,
     * including normal SDR channel clipping.
     */
    private fun applyNative(
        src: Bitmap,
        s: Scratch
    ): Bitmap {

        if (!s.nativeFilterValid) {

            s.paint.colorFilter =
                ColorMatrixColorFilter(s.matrix)

            s.nativeFilterValid = true
        }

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
             * Never retain the output inside the
             * render thread's reusable Canvas.
             */
            canvas.setBitmap(null)
        }

        return output
    }

    /*
     * Construct a smooth highlight compression LUT.
     *
     * Below knee:
     *   output = input
     *
     * Above knee:
     *   d = input - knee
     *   output = knee + width * d / (width + d)
     *
     * The shoulder is monotonic and has a continuous
     * first derivative at the knee.
     *
     * Protection = 0:
     * Standard hard channel clipping.
     *
     * Protection = 1:
     * Compression begins at encoded value 153.
     *
     * Existing clipped source detail cannot be recovered.
     */
    private fun prepareHighlightLut(
        s: Scratch,
        protection: Float
    ) {

        if (
            s.lutValid &&
            s.cachedProtection == protection
        ) {
            return
        }

        val lut = s.ensureHighlightLut()

        val width = protection * 102f
        val knee = 255f - width

        var i = 0

        while (i <= LUT_MAX) {

            val value = i.toFloat() / LUT_SCALE

            val mapped = when {

                protection <= 0f -> {

                    value.coerceAtMost(255f)
                }

                value <= knee -> {

                    value
                }

                else -> {

                    val excess = value - knee

                    knee +
                        width * excess /
                        (width + excess)
                }
            }

            lut[i] = (
                mapped * OUTPUT_SCALE + 0.5f
            ).toInt().coerceIn(
                0,
                255 * OUTPUT_SCALE
            )

            i++
        }

        s.cachedProtection = protection
        s.lutValid = true
    }

    /*
     * Q12 matrix response -> quarter-step LUT index.
     *
     * Q12 / 1024 = Q2.
     */
    private fun lutIndex(
        fixedValue: Int
    ): Int {

        return (
            (fixedValue + 512) shr (FRACTION_BITS - 2)
        ).coerceIn(0, LUT_MAX)
    }

    /*
     * Nonlinear and partial Amount processing.
     *
     * All per-pixel work uses bounded integer arithmetic.
     *
     * The corrected target is mapped before Amount mixing.
     * This ensures that Amount is a blend between source
     * and the complete corrected sepia result.
     */
    private fun applyCpu(
        src: Bitmap,
        s: Scratch,
        amount: Float,
        protection: Float
    ): Bitmap {

        prepareHighlightLut(
            s,
            protection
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

        val f = s.fixed

        val rr = f[0]
        val rg = f[1]
        val rb = f[2]

        val gr = f[3]
        val gg = f[4]
        val gb = f[5]

        val br = f[6]
        val bg = f[7]
        val bb = f[8]

        val bias = s.fixedBias

        val lut = s.highlightLut

        /*
         * Q12 effect amount.
         *
         * Combined with Q8 output LUT:
         * Total fractional precision = 20 bits.
         *
         * Maximum mixed accumulator:
         * 255 * 256 * 4096 = 267,386,880.
         *
         * Safe in a signed Int.
         */
        val effectWeight = (
            amount * 4096f + 0.5f
        ).toInt().coerceIn(0, 4096)

        val sourceWeight =
            (4096 - effectWeight) shl 8

        val fullAmount = effectWeight == 4096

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

            var i = 0

            while (i < count) {

                val pixel = pixels[i]

                if ((pixel ushr 24) == 0) {

                    i++
                    continue
                }

                val r = (pixel ushr 16) and 255
                val g = (pixel ushr 8) and 255
                val b = pixel and 255

                /*
                 * Combined sepia, warmth, retention
                 * and fade transformation.
                 */
                val targetR = lut[
                    lutIndex(
                        rr * r +
                            rg * g +
                            rb * b +
                            bias
                    )
                ]

                val targetG = lut[
                    lutIndex(
                        gr * r +
                            gg * g +
                            gb * b +
                            bias
                    )
                ]

                val targetB = lut[
                    lutIndex(
                        br * r +
                            bg * g +
                            bb * b +
                            bias
                    )
                ]

                val outR: Int
                val outG: Int
                val outB: Int

                if (fullAmount) {

                    outR = (targetR + 128) ushr 8
                    outG = (targetG + 128) ushr 8
                    outB = (targetB + 128) ushr 8

                } else {

                    outR = (
                        targetR * effectWeight +
                            r * sourceWeight +
                            524288
                    ) ushr 20

                    outG = (
                        targetG * effectWeight +
                            g * sourceWeight +
                            524288
                    ) ushr 20

                    outB = (
                        targetB * effectWeight +
                            b * sourceWeight +
                            524288
                    ) ushr 20
                }

                /*
                 * Preserve original alpha.
                 */
                pixels[i] =
                    (pixel and -0x1000000) or
                    (outR shl 16) or
                    (outG shl 8) or
                    outB

                i++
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
     * Shared preview/export processor.
     *
     * Expected input:
     * CPU-readable ARGB_8888 sRGB layer bitmap.
     *
     * Do not modify or recycle the source bitmap.
     */
    fun apply(
        src: Bitmap,
        p: Map<String, Float>
    ): Bitmap {

        val amount = read(
            p,
            "amount",
            1f,
            0f,
            1f
        )

        /*
         * Exact neutral bypass.
         */
        if (amount <= 0f) {
            return src
        }

        val warmth = read(
            p,
            "warmth",
            1f,
            0f,
            2f
        )

        val retention = read(
            p,
            "color_retention",
            0f,
            0f,
            1f
        )

        val fade = read(
            p,
            "fade",
            0f,
            0f,
            1f
        )

        val protection = read(
            p,
            "highlight_protection",
            0f,
            0f,
            1f
        )

        val s = checkNotNull(scratchLocal.get())

        prepareMatrix(
            s,
            warmth,
            retention,
            fade
        )

        /*
         * Standard full-strength sepia uses one native
         * software Canvas drawBitmap call.
         */
        if (
            amount >= 1f &&
            protection <= 0f
        ) {
            return applyNative(
                src,
                s
            )
        }

        /*
         * Partial blending or nonlinear highlight
         * protection requires the explicit CPU path.
         */
        return applyCpu(
            src,
            s,
            amount,
            protection
        )
    }
}
