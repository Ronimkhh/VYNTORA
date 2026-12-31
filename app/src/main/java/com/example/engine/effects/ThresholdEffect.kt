package com.example.engine.effects

import android.graphics.Bitmap

internal object ThresholdEffect {

    private const val TILE_ROWS = 32

    /*
     * Fixed-point Rec.709 encoded-luma coefficients.
     *
     * Sum = 65536.
     *
     * Equal RGB values therefore produce exact
     * integer grayscale luma in Q16 representation.
     */
    private const val WR = 13933
    private const val WG = 46871
    private const val WB = 4732

    private const val LUMA_SCALE = 65536

    /*
     * Four LUT samples per encoded luma unit.
     *
     * Range:
     * 0..255 -> 0..1020
     */
    private const val LUT_MAX = 1020
    private const val LUT_SIZE = LUT_MAX + 1

    /*
     * Q12 Amount interpolation.
     */
    private const val AMOUNT_SCALE = 4096
    private const val AMOUNT_HALF = 2048

    private class Scratch {

        var pixels = IntArray(0)

        /*
         * Soft threshold table is allocated lazily.
         * Hard threshold does not require this storage.
         */
        var softLut = IntArray(0)

        var cachedThreshold = Float.NaN
        var cachedSoftness = Float.NaN

        var cachedDark = 0
        var cachedLight = 0

        var lutValid = false

        fun ensurePixels(required: Int): IntArray {

            if (pixels.size < required) {
                pixels = IntArray(required)
            }

            return pixels
        }

        fun ensureLut(): IntArray {

            if (softLut.size < LUT_SIZE) {
                softLut = IntArray(LUT_SIZE)
            }

            return softLut
        }
    }

    /*
     * Separate mutable storage for preview/export workers.
     */
    private val scratchLocal = object : ThreadLocal<Scratch>() {

        override fun initialValue(): Scratch = Scratch()
    }

    /*
     * Optional worker teardown.
     * Do not call after every rendered frame.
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

    /*
     * Build a packed RGB threshold palette.
     *
     * softness = 0:
     * Exact hard threshold handled separately.
     *
     * softness = 1:
     * Transition width covers 255 encoded luma units.
     *
     * A quarter-unit minimum transition width avoids
     * numerical instability at very small positive values.
     */
    private fun prepareSoftLut(
        s: Scratch,
        threshold: Float,
        softness: Float,
        dark: Int,
        light: Int
    ) {

        if (
            s.lutValid &&
            s.cachedThreshold == threshold &&
            s.cachedSoftness == softness &&
            s.cachedDark == dark &&
            s.cachedLight == light
        ) {
            return
        }

        val lut = s.ensureLut()

        val darkR = (dark ushr 16) and 255
        val darkG = (dark ushr 8) and 255
        val darkB = dark and 255

        val lightR = (light ushr 16) and 255
        val lightG = (light ushr 8) and 255
        val lightB = light and 255

        val deltaR = lightR - darkR
        val deltaG = lightG - darkG
        val deltaB = lightB - darkB

        val width = (
            softness * 255f
        ).coerceAtLeast(0.25f)

        val lower = threshold - width * 0.5f
        val inverseWidth = 1f / width

        var i = 0

        while (i <= LUT_MAX) {

            /*
             * Quarter-step encoded luma value.
             */
            val y = i * 0.25f

            val position =
                (y - lower) * inverseWidth

            lut[i] = when {

                position <= 0f -> {
                    dark
                }

                position >= 1f -> {
                    light
                }

                else -> {

                    /*
                     * Cubic smoothstep with continuous
                     * first derivative at both endpoints.
                     */
                    val t =
                        position * position *
                            (3f - 2f * position)

                    val r = toByte(
                        darkR + deltaR * t
                    )

                    val g = toByte(
                        darkG + deltaG * t
                    )

                    val b = toByte(
                        darkB + deltaB * t
                    )

                    (r shl 16) or
                        (g shl 8) or
                        b
                }
            }

            i++
        }

        s.cachedThreshold = threshold
        s.cachedSoftness = softness
        s.cachedDark = dark
        s.cachedLight = light

        s.lutValid = true
    }

    /*
     * Exact hard threshold, full effect amount.
     *
     * Fastest normal processing path:
     * - Three integer multiplications for luma.
     * - One threshold comparison.
     * - Packed RGB selection.
     *
     * No intermediate grayscale bitmap.
     */
    private fun processHardFull(
        pixels: IntArray,
        count: Int,
        thresholdFixed: Int,
        dark: Int,
        light: Int
    ) {

        var i = 0

        while (i < count) {

            val pixel = pixels[i]

            val alpha = pixel and -0x1000000

            if (alpha != 0) {

                val r = (pixel ushr 16) and 255
                val g = (pixel ushr 8) and 255
                val b = pixel and 255

                /*
                 * Maximum:
                 * 255 * 65536 = 16,711,680.
                 *
                 * Safe in a signed Int.
                 */
                val y =
                    WR * r +
                    WG * g +
                    WB * b

                val target = if (y >= thresholdFixed) {
                    light
                } else {
                    dark
                }

                pixels[i] = alpha or target
            }

            i++
        }
    }

    /*
     * Hard threshold with adjustable effect Amount.
     *
     * Precompute weighted endpoint channels outside
     * the pixel loop.
     */
    private fun processHardPartial(
        pixels: IntArray,
        count: Int,
        thresholdFixed: Int,
        dark: Int,
        light: Int,
        effectWeight: Int
    ) {

        val originalWeight =
            AMOUNT_SCALE - effectWeight

        val darkR =
            ((dark ushr 16) and 255) *
                effectWeight + AMOUNT_HALF

        val darkG =
            ((dark ushr 8) and 255) *
                effectWeight + AMOUNT_HALF

        val darkB =
            (dark and 255) *
                effectWeight + AMOUNT_HALF

        val lightR =
            ((light ushr 16) and 255) *
                effectWeight + AMOUNT_HALF

        val lightG =
            ((light ushr 8) and 255) *
                effectWeight + AMOUNT_HALF

        val lightB =
            (light and 255) *
                effectWeight + AMOUNT_HALF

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

                val rr: Int
                val gg: Int
                val bb: Int

                if (y >= thresholdFixed) {

                    rr = (
                        r * originalWeight + lightR
                    ) ushr 12

                    gg = (
                        g * originalWeight + lightG
                    ) ushr 12

                    bb = (
                        b * originalWeight + lightB
                    ) ushr 12

                } else {

                    rr = (
                        r * originalWeight + darkR
                    ) ushr 12

                    gg = (
                        g * originalWeight + darkG
                    ) ushr 12

                    bb = (
                        b * originalWeight + darkB
                    ) ushr 12
                }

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
     * Soft threshold, full Amount.
     *
     * The smoothstep and RGB interpolation are already
     * calculated inside the cached lookup table.
     */
    private fun processSoftFull(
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
     * Soft threshold with partial effect Amount.
     *
     * All per-pixel operations use integer arithmetic.
     */
    private fun processSoftPartial(
        pixels: IntArray,
        count: Int,
        lut: IntArray,
        effectWeight: Int
    ) {

        val originalWeight =
            AMOUNT_SCALE - effectWeight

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
                        AMOUNT_HALF
                ) ushr 12

                val gg = (
                    g * originalWeight +
                        tg * effectWeight +
                        AMOUNT_HALF
                ) ushr 12

                val bb = (
                    b * originalWeight +
                        tb * effectWeight +
                        AMOUNT_HALF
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
     * Main shared preview/export processor.
     *
     * Expected source:
     * CPU-readable ARGB_8888 layer bitmap.
     *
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

        /*
         * Q12 effect-strength quantization.
         */
        val effectWeight = (
            amount * AMOUNT_SCALE + 0.5f
        ).toInt().coerceIn(
            0,
            AMOUNT_SCALE
        )

        if (effectWeight == 0) {
            return src
        }

        val threshold = read(
            p,
            "threshold",
            128f,
            0f,
            255f
        )

        val softness = read(
            p,
            "softness",
            0f,
            0f,
            1f
        )

        val reverse =
            b["reverse"] ?: false

        /*
         * Endpoint alpha is intentionally ignored.
         * Original source alpha is preserved.
         */
        val originalDark = (
            c["dark_color"] ?: 0xFF000000.toInt()
        ) and 0x00FFFFFF

        val originalLight = (
            c["light_color"] ?: 0xFFFFFFFF.toInt()
        ) and 0x00FFFFFF

        /*
         * Reverse by swapping endpoints once per frame.
         * No per-pixel reverse branch.
         */
        val dark = if (reverse) {
            originalLight
        } else {
            originalDark
        }

        val light = if (reverse) {
            originalDark
        } else {
            originalLight
        }

        val fullAmount =
            effectWeight == AMOUNT_SCALE

        val soft =
            softness > 0f && dark != light

        val thresholdFixed = (
            threshold * LUMA_SCALE + 0.5f
        ).toInt()

        val s = checkNotNull(scratchLocal.get())

        /*
         * No soft LUT is required for hard threshold.
         */
        if (soft) {

            prepareSoftLut(
                s,
                threshold,
                softness,
                dark,
                light
            )
        }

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

        val lut = s.softLut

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
             * Choose the processing mode outside
             * the per-pixel loop.
             */
            when {

                !soft && fullAmount -> {

                    processHardFull(
                        pixels,
                        count,
                        thresholdFixed,
                        dark,
                        light
                    )
                }

                !soft -> {

                    processHardPartial(
                        pixels,
                        count,
                        thresholdFixed,
                        dark,
                        light,
                        effectWeight
                    )
                }

                fullAmount -> {

                    processSoftFull(
                        pixels,
                        count,
                        lut
                    )
                }

                else -> {

                    processSoftPartial(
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
}
