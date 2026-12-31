package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

internal object ChannelMixerEffect {

    // ------------------------------------------------------------
    // Constants
    // ------------------------------------------------------------

    private const val TILE_ROWS = 32

    private const val ONE = 4096
    private const val HALF = 2048

    /*
     * Gamma table contains sixteen sample intervals per
     * 8-bit code-value step:
     *
     * 255 * 16 + 1 = 4081 entries.
     */

    private const val GAMMA_MAX = 4080
    private const val GAMMA_SIZE = 4081

    private const val LUMA_SIZE = 1021

    private const val ALPHA_MASK = -0x1000000

    /*
     * Rec.709 encoded RGB luma coefficients.
     *
     * Q16 integer coefficients sum to 65536.
     */

    private const val Y_R = 13933
    private const val Y_G = 46871
    private const val Y_B = 4732

    private const val WR = 0.2126f
    private const val WG = 0.7152f
    private const val WB = 0.0722f

    // ------------------------------------------------------------
    // Thread-local scratch storage
    // ------------------------------------------------------------

    private class Scratch {

        var pixels = IntArray(0)

        /*
         * Gamma tables are allocated only when required.
         */

        var redGammaLut: IntArray? = null
        var greenGammaLut: IntArray? = null
        var blueGammaLut: IntArray? = null

        var lastRedGamma = Float.NaN
        var lastGreenGamma = Float.NaN
        var lastBlueGamma = Float.NaN

        /*
         * Luma-dependent effect strength.
         *
         * 1021 entries:
         * 0.00 ... 255.00, quarter-step resolution.
         */

        val protectionLut = IntArray(LUMA_SIZE)

        var lastShadowProtection = Float.NaN
        var lastHighlightProtection = Float.NaN
        var lastAmountQ = -1

        /*
         * Reusable native matrix resources.
         *
         * Canvas must always be detached from returned bitmaps.
         */

        val matrix = FloatArray(20)

        val cachedMatrix = FloatArray(20)

        val canvas = Canvas()

        val paint = Paint().apply {

            isAntiAlias = false
            isFilterBitmap = false
            isDither = false
            alpha = 255
        }

        var cachedFilter: ColorMatrixColorFilter? = null

        fun ensurePixelCapacity(required: Int) {

            if (pixels.size < required) {
                pixels = IntArray(required)
            }
        }
    }

    private val scratchLocal = object : ThreadLocal<Scratch>() {

        override fun initialValue(): Scratch {
            return Scratch()
        }
    }

    /*
     * Optional cleanup.
     *
     * Invoke on the relevant render worker when that worker
     * is permanently released.
     */

    fun releaseCurrentThread() {
        scratchLocal.remove()
    }

    // ------------------------------------------------------------
    // Main processor
    // ------------------------------------------------------------

    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        b: Map<String, Boolean>
    ): Bitmap {

        // --------------------------------------------------------
        // Global strength
        // --------------------------------------------------------

        val amount = readFloat(
            p,
            "amount",
            1f,
            0f,
            1f
        )

        val amountQ = (amount * ONE).roundToInt()

        if (amountQ <= 0) {
            return src
        }

        // --------------------------------------------------------
        // Red output channel
        // --------------------------------------------------------

        val rr = readMix(
            p,
            "red_red",
            100f
        )

        val rg = readMix(
            p,
            "red_green",
            0f
        )

        val rb = readMix(
            p,
            "red_blue",
            0f
        )

        val redGamma = readFloat(
            p,
            "red_gamma",
            1f,
            0.1f,
            5f
        )

        val redOffset = readOffset(
            p,
            "red_offset"
        )

        // --------------------------------------------------------
        // Green output channel
        // --------------------------------------------------------

        val gr = readMix(
            p,
            "green_red",
            0f
        )

        val gg = readMix(
            p,
            "green_green",
            100f
        )

        val gb = readMix(
            p,
            "green_blue",
            0f
        )

        val greenGamma = readFloat(
            p,
            "green_gamma",
            1f,
            0.1f,
            5f
        )

        val greenOffset = readOffset(
            p,
            "green_offset"
        )

        // --------------------------------------------------------
        // Blue output channel
        // --------------------------------------------------------

        val br = readMix(
            p,
            "blue_red",
            0f
        )

        val bg = readMix(
            p,
            "blue_green",
            0f
        )

        val bb = readMix(
            p,
            "blue_blue",
            100f
        )

        val blueGamma = readFloat(
            p,
            "blue_gamma",
            1f,
            0.1f,
            5f
        )

        val blueOffset = readOffset(
            p,
            "blue_offset"
        )

        // --------------------------------------------------------
        // Global controls
        // --------------------------------------------------------

        val monochrome =
            b["monochrome"] ?: false

        /*
         * Monochrome deliberately overrides Preserve Brightness.
         *
         * Otherwise preserving original luma after monochrome
         * conversion would cancel custom monochrome reconstruction.
         */

        val preserveLuminosity =
            !monochrome &&
                (b["preserve_luminosity"] ?: false)

        val shadowProtection = readFloat(
            p,
            "shadow_protection",
            0f,
            0f,
            100f
        ) * 0.01f

        val highlightProtection = readFloat(
            p,
            "highlight_protection",
            0f,
            0f,
            100f
        ) * 0.01f

        val useProtection =
            shadowProtection > 0f ||
                highlightProtection > 0f

        val useGamma =
            redGamma != 1f ||
                greenGamma != 1f ||
                blueGamma != 1f

        val identityMatrix =
            rr == 1f &&
                rg == 0f &&
                rb == 0f &&
                gr == 0f &&
                gg == 1f &&
                gb == 0f &&
                br == 0f &&
                bg == 0f &&
                bb == 1f

        val zeroOffset =
            redOffset == 0f &&
                greenOffset == 0f &&
                blueOffset == 0f

        /*
         * Identity fast path.
         *
         * Nonzero protection and Preserve Brightness do not
         * change an otherwise identity transformation.
         */

        if (
            !monochrome &&
            identityMatrix &&
            zeroOffset &&
            !useGamma
        ) {
            return src
        }

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        // --------------------------------------------------------
        // Native affine fast path
        // --------------------------------------------------------

        /*
         * Channel formula:
         *
         * Mixed = Matrix * RGB + Offset
         * Bounded = clamp(Mixed, 0, 255)
         * Corrected = Gamma(Bounded)
         * Final = lerp(Original, Corrected, Amount)
         *
         * A partial-strength affine transformation may be folded
         * into a native matrix only if the full transformation
         * cannot leave the RGB gamut.
         *
         * This prevents a change in clipping semantics.
         */

        if (
            !useGamma &&
            !useProtection &&
            !preserveLuminosity
        ) {

            val allRowsInGamut =
                rowAlwaysInGamut(
                    rr, rg, rb, redOffset
                ) &&
                rowAlwaysInGamut(
                    gr, gg, gb, greenOffset
                ) &&
                rowAlwaysInGamut(
                    br, bg, bb, blueOffset
                )

            val nativeAllowed = if (monochrome) {

                /*
                 * Monochrome requires per-channel clipping
                 * before luma reconstruction unless all channels
                 * are guaranteed to remain valid.
                 */

                allRowsInGamut

            } else {

                amountQ == ONE || allRowsInGamut
            }

            if (nativeAllowed) {

                return applyNative(
                    src = src,
                    scratch = scratch,

                    rr = rr,
                    rg = rg,
                    rb = rb,

                    gr = gr,
                    gg = gg,
                    gb = gb,

                    br = br,
                    bg = bg,
                    bb = bb,

                    redOffset = redOffset,
                    greenOffset = greenOffset,
                    blueOffset = blueOffset,

                    monochrome = monochrome,
                    amount = amountQ / ONE.toFloat()
                )
            }
        }

        // --------------------------------------------------------
        // Prepare nonlinear processing resources
        // --------------------------------------------------------

        val redLut = if (redGamma != 1f) {

            ensureRedGamma(
                scratch,
                redGamma
            )

        } else {

            null
        }

        val greenLut = if (greenGamma != 1f) {

            ensureGreenGamma(
                scratch,
                greenGamma
            )

        } else {

            null
        }

        val blueLut = if (blueGamma != 1f) {

            ensureBlueGamma(
                scratch,
                blueGamma
            )

        } else {

            null
        }

        if (useProtection) {

            ensureProtectionLut(
                scratch,
                shadowProtection,
                highlightProtection,
                amountQ
            )
        }

        val protectionLut = scratch.protectionLut

        val needsOriginalLuma =
            useProtection || preserveLuminosity

        // --------------------------------------------------------
        // Convert matrix to fixed-point Q12 once per frame
        // --------------------------------------------------------

        val qRR = (rr * ONE).roundToInt()
        val qRG = (rg * ONE).roundToInt()
        val qRB = (rb * ONE).roundToInt()

        val qGR = (gr * ONE).roundToInt()
        val qGG = (gg * ONE).roundToInt()
        val qGB = (gb * ONE).roundToInt()

        val qBR = (br * ONE).roundToInt()
        val qBG = (bg * ONE).roundToInt()
        val qBB = (bb * ONE).roundToInt()

        val qRedOffset =
            (redOffset * ONE).roundToInt()

        val qGreenOffset =
            (greenOffset * ONE).roundToInt()

        val qBlueOffset =
            (blueOffset * ONE).roundToInt()

        // --------------------------------------------------------
        // Bitmap resources
        // --------------------------------------------------------

        val width = src.width
        val height = src.height

        val tileRows = min(
            TILE_ROWS,
            height
        )

        scratch.ensurePixelCapacity(
            width * tileRows
        )

        val pixels = scratch.pixels

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        // --------------------------------------------------------
        // Single-pass tiled CPU processor
        // --------------------------------------------------------

        try {

            var tileY = 0

            while (tileY < height) {

                val rows = min(
                    tileRows,
                    height - tileY
                )

                val count = width * rows

                src.getPixels(
                    pixels,
                    0,
                    width,
                    0,
                    tileY,
                    width,
                    rows
                )

                var i = 0

                while (i < count) {

                    val index = i++

                    val color = pixels[index]

                    val alpha = color and ALPHA_MASK

                    if (alpha == 0) {
                        continue
                    }

                    val r = (color ushr 16) and 255
                    val g = (color ushr 8) and 255
                    val blue = color and 255

                    // --------------------------------------------
                    // Original luma
                    // --------------------------------------------

                    val originalLumaQ16 = if (
                        needsOriginalLuma
                    ) {

                        r * Y_R +
                        g * Y_G +
                        blue * Y_B

                    } else {

                        0
                    }

                    // --------------------------------------------
                    // Shadow and highlight protection
                    // --------------------------------------------

                    val weight = if (useProtection) {

                        val lumaIndex = (
                            originalLumaQ16 + 8192
                        ) ushr 14

                        protectionLut[lumaIndex]

                    } else {

                        amountQ
                    }

                    if (weight <= 0) {
                        continue
                    }

                    // --------------------------------------------
                    // Full RGB channel mixing
                    // --------------------------------------------

                    /*
                     * IMPORTANT:
                     * All three channels use the original RGB.
                     *
                     * Never feed a modified red or green channel
                     * into the next channel calculation.
                     */

                    val mixedRed =
                        qRR * r +
                        qRG * g +
                        qRB * blue +
                        qRedOffset

                    val mixedGreen =
                        qGR * r +
                        qGG * g +
                        qGB * blue +
                        qGreenOffset

                    val mixedBlue =
                        qBR * r +
                        qBG * g +
                        qBB * blue +
                        qBlueOffset

                    // --------------------------------------------
                    // Gamma correction
                    // --------------------------------------------

                    /*
                     * Input is Q12 in byte-value units.
                     *
                     * Gamma LUT index is Q4 in byte-value units.
                     */
 
                    var outR = if (redLut != null) {

                        redLut[
                            ((mixedRed + 128) shr 8)
                                .coerceIn(0, GAMMA_MAX)
                        ]

                    } else {

                        ((mixedRed + HALF) shr 12)
                            .coerceIn(0, 255)
                    }

                    var outG = if (greenLut != null) {

                        greenLut[
                            ((mixedGreen + 128) shr 8)
                                .coerceIn(0, GAMMA_MAX)
                        ]

                    } else {

                        ((mixedGreen + HALF) shr 12)
                            .coerceIn(0, 255)
                    }

                    var outB = if (blueLut != null) {

                        blueLut[
                            ((mixedBlue + 128) shr 8)
                                .coerceIn(0, GAMMA_MAX)
                        ]

                    } else {

                        ((mixedBlue + HALF) shr 12)
                            .coerceIn(0, 255)
                    }

                    // --------------------------------------------
                    // Monochrome reconstruction
                    // --------------------------------------------

                    if (monochrome) {

                        /*
                         * Convert corrected RGB to Rec.709 gray.
                         *
                         * Every matrix row, gamma control and
                         * offset remains part of the result.
                         */

                        val gray = (
                            outR * Y_R +
                            outG * Y_G +
                            outB * Y_B +
                            32768
                        ) ushr 16

                        outR = gray
                        outG = gray
                        outB = gray

                    } else if (preserveLuminosity) {

                        // ----------------------------------------
                        // Luma-preserving gamut mapping
                        // ----------------------------------------

                        val sourceY =
                            originalLumaQ16 *
                                (1f / 65536f)

                        val correctedY = (
                            outR * Y_R +
                            outG * Y_G +
                            outB * Y_B
                        ) * (1f / 65536f)

                        /*
                         * Remove corrected luma.
                         *
                         * The remaining RGB vector represents
                         * the transformed chroma direction.
                         */

                        val dr = outR - correctedY
                        val dg = outG - correctedY
                        val db = outB - correctedY

                        val maximumChroma = max(
                            dr,
                            max(dg, db)
                        )

                        val minimumChroma = min(
                            dr,
                            min(dg, db)
                        )

                        var scale = 1f

                        /*
                         * Uniformly compress chroma around the
                         * original luma if required.
                         *
                         * Division occurs only for out-of-gamut
                         * corrected colors.
                         */

                        if (
                            sourceY + maximumChroma > 255f &&
                            maximumChroma > 0f
                        ) {

                            scale = (
                                255f - sourceY
                            ) / maximumChroma
                        }

                        if (
                            sourceY + minimumChroma < 0f &&
                            minimumChroma < 0f
                        ) {

                            scale = min(
                                scale,
                                sourceY / -minimumChroma
                            )
                        }

                        scale = scale.coerceIn(
                            0f,
                            1f
                        )

                        outR = (
                            sourceY + dr * scale
                        ).roundToInt().coerceIn(0, 255)

                        outG = (
                            sourceY + dg * scale
                        ).roundToInt().coerceIn(0, 255)

                        outB = (
                            sourceY + db * scale
                        ).roundToInt().coerceIn(0, 255)
                    }

                    // --------------------------------------------
                    // Strength blending
                    // --------------------------------------------

                    if (weight < ONE) {

                        val inverse = ONE - weight

                        outR = (
                            r * inverse +
                            outR * weight +
                            HALF
                        ) ushr 12

                        outG = (
                            g * inverse +
                            outG * weight +
                            HALF
                        ) ushr 12

                        outB = (
                            blue * inverse +
                            outB * weight +
                            HALF
                        ) ushr 12
                    }

                    // Preserve original alpha.

                    pixels[index] =
                        alpha or
                        (outR shl 16) or
                        (outG shl 8) or
                        outB
                }

                output.setPixels(
                    pixels,
                    0,
                    width,
                    0,
                    tileY,
                    width,
                    rows
                )

                tileY += rows
            }

            return output

        } catch (error: Throwable) {

            output.recycle()

            throw error
        }
    }

    // ------------------------------------------------------------
    // Native affine ColorMatrix processor
    // ------------------------------------------------------------

    private fun applyNative(
        src: Bitmap,
        scratch: Scratch,

        rr: Float,
        rg: Float,
        rb: Float,

        gr: Float,
        gg: Float,
        gb: Float,

        br: Float,
        bg: Float,
        bb: Float,

        redOffset: Float,
        greenOffset: Float,
        blueOffset: Float,

        monochrome: Boolean,
        amount: Float
    ): Bitmap {

        val m = scratch.matrix

        val inverse = 1f - amount

        if (monochrome) {

            /*
             * Fuse:
             *
             * OutputRGB =
             *     Original * (1 - amount)
             *     + Gray(Matrix * Original + Offset) * amount
             */

            val grayR = (
                WR * rr +
                WG * gr +
                WB * br
            ) * amount

            val grayG = (
                WR * rg +
                WG * gg +
                WB * bg
            ) * amount

            val grayB = (
                WR * rb +
                WG * gb +
                WB * bb
            ) * amount

            val grayOffset = (
                WR * redOffset +
                WG * greenOffset +
                WB * blueOffset
            ) * amount

            // Red output row.

            m[0] = grayR + inverse
            m[1] = grayG
            m[2] = grayB
            m[3] = 0f
            m[4] = grayOffset

            // Green output row.

            m[5] = grayR
            m[6] = grayG + inverse
            m[7] = grayB
            m[8] = 0f
            m[9] = grayOffset

            // Blue output row.

            m[10] = grayR
            m[11] = grayG
            m[12] = grayB + inverse
            m[13] = 0f
            m[14] = grayOffset

        } else {

            // Red output row.

            m[0] = rr * amount + inverse
            m[1] = rg * amount
            m[2] = rb * amount
            m[3] = 0f
            m[4] = redOffset * amount

            // Green output row.

            m[5] = gr * amount
            m[6] = gg * amount + inverse
            m[7] = gb * amount
            m[8] = 0f
            m[9] = greenOffset * amount

            // Blue output row.

            m[10] = br * amount
            m[11] = bg * amount
            m[12] = bb * amount + inverse
            m[13] = 0f
            m[14] = blueOffset * amount
        }

        // Original alpha row.

        m[15] = 0f
        m[16] = 0f
        m[17] = 0f
        m[18] = 1f
        m[19] = 0f

        // --------------------------------------------------------
        // Reuse ColorMatrixColorFilter for stable parameters
        // --------------------------------------------------------

        var filter = scratch.cachedFilter

        if (
            filter == null ||
            !m.contentEquals(scratch.cachedMatrix)
        ) {

            filter = ColorMatrixColorFilter(m)

            m.copyInto(
                scratch.cachedMatrix
            )

            scratch.cachedFilter = filter
        }

        val output = Bitmap.createBitmap(
            src.width,
            src.height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        val canvas = scratch.canvas

        val paint = scratch.paint

        try {

            canvas.setBitmap(output)

            paint.colorFilter = filter

            canvas.drawBitmap(
                src,
                0f,
                0f,
                paint
            )

            return output

        } catch (error: Throwable) {

            output.recycle()

            throw error

        } finally {

            paint.colorFilter = null

            canvas.setBitmap(null)
        }
    }

    // ------------------------------------------------------------
    // Affine RGB gamut bounds
    // ------------------------------------------------------------

    private fun rowAlwaysInGamut(
        r: Float,
        g: Float,
        b: Float,
        offset: Float
    ): Boolean {

        /*
         * Find minimum and maximum possible output of an
         * affine function over the complete RGB cube.
         */

        val minimum =
            255f * (
                min(0f, r) +
                min(0f, g) +
                min(0f, b)
            ) + offset

        val maximum =
            255f * (
                max(0f, r) +
                max(0f, g) +
                max(0f, b)
            ) + offset

        return minimum >= 0f &&
            maximum <= 255f
    }

    // ------------------------------------------------------------
    // Gamma lookup cache
    // ------------------------------------------------------------

    private fun ensureRedGamma(
        scratch: Scratch,
        gamma: Float
    ): IntArray {

        var lut = scratch.redGammaLut

        if (lut == null) {

            lut = IntArray(GAMMA_SIZE)

            scratch.redGammaLut = lut
        }

        if (scratch.lastRedGamma != gamma) {

            buildGammaLut(
                lut,
                gamma
            )

            scratch.lastRedGamma = gamma
        }

        return lut
    }

    private fun ensureGreenGamma(
        scratch: Scratch,
        gamma: Float
    ): IntArray {

        var lut = scratch.greenGammaLut

        if (lut == null) {

            lut = IntArray(GAMMA_SIZE)

            scratch.greenGammaLut = lut
        }

        if (scratch.lastGreenGamma != gamma) {

            buildGammaLut(
                lut,
                gamma
            )

            scratch.lastGreenGamma = gamma
        }

        return lut
    }

    private fun ensureBlueGamma(
        scratch: Scratch,
        gamma: Float
    ): IntArray {

        var lut = scratch.blueGammaLut

        if (lut == null) {

            lut = IntArray(GAMMA_SIZE)

            scratch.blueGammaLut = lut
        }

        if (scratch.lastBlueGamma != gamma) {

            buildGammaLut(
                lut,
                gamma
            )

            scratch.lastBlueGamma = gamma
        }

        return lut
    }

    private fun buildGammaLut(
        lut: IntArray,
        gamma: Float
    ) {

        /*
         * Gamma is applied in encoded RGB space:
         *
         * output = input ^ (1 / gamma)
         *
         * gamma > 1 brightens midtones.
         * gamma < 1 darkens midtones.
         *
         * No per-pixel pow() calls.
         */

        val exponent = 1.0 / gamma.toDouble()

        lut[0] = 0

        lut[GAMMA_MAX] = 255

        for (i in 1 until GAMMA_MAX) {

            val normalized =
                i.toDouble() / GAMMA_MAX

            val corrected = normalized.pow(
                exponent
            )

            lut[i] = (
                corrected * 255.0
            ).roundToInt().coerceIn(
                0,
                255
            )
        }
    }

    // ------------------------------------------------------------
    // Highlight and shadow protection
    // ------------------------------------------------------------

    private fun ensureProtectionLut(
        scratch: Scratch,
        shadows: Float,
        highlights: Float,
        amountQ: Int
    ) {

        if (
            scratch.lastShadowProtection == shadows &&
            scratch.lastHighlightProtection == highlights &&
            scratch.lastAmountQ == amountQ
        ) {
            return
        }

        val lut = scratch.protectionLut

        for (i in lut.indices) {

            val y = i / 1020f

            /*
             * Shadow influence:
             *     maximum at black,
             *     smoothly reaches zero by 42% luma.
             *
             * Highlight influence:
             *     begins at 58% luma,
             *     smoothly reaches maximum at white.
             */

            val shadowMask = 1f - smoothStep(
                0f,
                0.42f,
                y
            )

            val highlightMask = smoothStep(
                0.58f,
                1f,
                y
            )

            val protection =
                (1f - shadows * shadowMask) *
                (1f - highlights * highlightMask)

            lut[i] = (
                amountQ * protection
            ).roundToInt().coerceIn(
                0,
                ONE
            )
        }

        scratch.lastShadowProtection = shadows

        scratch.lastHighlightProtection = highlights

        scratch.lastAmountQ = amountQ
    }

    private fun smoothStep(
        edge0: Float,
        edge1: Float,
        value: Float
    ): Float {

        val t = (
            (value - edge0) /
                (edge1 - edge0)
        ).coerceIn(0f, 1f)

        return t * t * (
            3f - 2f * t
        )
    }

    // ------------------------------------------------------------
    // Parameter helpers
    // ------------------------------------------------------------

    private fun readMix(
        p: Map<String, Float>,
        key: String,
        fallback: Float
    ): Float {

        return readFloat(
            p,
            key,
            fallback,
            -200f,
            200f
        ) / 100f
    }

    private fun readOffset(
        p: Map<String, Float>,
        key: String
    ): Float {

        return readFloat(
            p,
            key,
            0f,
            -100f,
            100f
        ) * (255f / 100f)
    }

    private fun readFloat(
        params: Map<String, Float>,
        key: String,
        fallback: Float,
        minimum: Float,
        maximum: Float
    ): Float {

        val value = params[key] ?: fallback

        return if (value.isFinite()) {

            value.coerceIn(
                minimum,
                maximum
            )

        } else {

            fallback
        }
    }
}
