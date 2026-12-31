package com.example.engine.effects

import android.graphics.Bitmap

internal object ExposureGammaEffect {

    private const val TILE_ROWS = 32

    private const val MIN_EV = -8f
    private const val MAX_EV = 8f

    private const val MIN_OFFSET = -0.5f
    private const val MAX_OFFSET = 0.5f

    private const val MIN_GAMMA = 0.1f
    private const val MAX_GAMMA = 5f

    /*
     * Maximum linear-light shoulder width.
     *
     * Rolloff = 1:
     * Compression begins at linear intensity 0.40.
     *
     * Rolloff = 0:
     * Standard hard SDR clipping at 1.0.
     */
    private const val MAX_SHOULDER_WIDTH = 0.60

    /*
     * Shared immutable sRGB decode table.
     *
     * Only 256 possible channel values exist in
     * the current ARGB_8888 input pipeline.
     *
     * Constructed once at first active use.
     */
    private object Transfer {

        val decode = DoubleArray(256)

        init {

            var i = 0

            while (i < 256) {

                val value = i.toDouble() / 255.0

                decode[i] = if (value <= 0.04045) {

                    value / 12.92

                } else {

                    Math.pow(
                        (value + 0.055) / 1.055,
                        2.4
                    )
                }

                i++
            }
        }
    }

    private class Scratch {

        var pixels = IntArray(0)

        /*
         * Corrected linear-light channel values before
         * final opacity interpolation.
         *
         * This allows opacity-only animation to reuse
         * the existing exposure/gamma curve.
         */
        val corrected = DoubleArray(256)

        /*
         * Pre-packed RGB lookup tables.
         *
         * red[i]   = correctedByte << 16
         * green[i] = correctedByte << 8
         * blue[i]  = correctedByte
         */
        val red = IntArray(256)
        val green = IntArray(256)
        val blue = IntArray(256)

        var cachedExposure = Float.NaN
        var cachedOffset = Float.NaN
        var cachedGamma = Float.NaN
        var cachedRolloff = Float.NaN
        var cachedOpacity = Float.NaN

        var curveValid = false
        var packedValid = false

        /*
         * Detect corrections that quantize to exact
         * identity in the current 8-bit output format.
         */
        var packedIdentity = false

        fun ensurePixels(required: Int): IntArray {

            if (pixels.size < required) {
                pixels = IntArray(required)
            }

            return pixels
        }
    }

    /*
     * Render workers must not share mutable lookup tables.
     */
    private val scratchLocal = object : ThreadLocal<Scratch>() {
        override fun initialValue(): Scratch = Scratch()
    }

    /*
     * Optional worker-thread cleanup.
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

    /*
     * Convert linear-light RGB into encoded sRGB.
     *
     * This method is only used during LUT construction.
     * It is not called inside the image pixel loop.
     */
    private fun encodeSrgb(
        linear: Double
    ): Int {

        if (linear <= 0.0) {
            return 0
        }

        if (linear >= 1.0) {
            return 255
        }

        val encoded = if (linear <= 0.0031308) {

            linear * 12.92

        } else {

            1.055 * Math.pow(
                linear,
                1.0 / 2.4
            ) - 0.055
        }

        return (
            encoded * 255.0 + 0.5
        ).toInt().coerceIn(0, 255)
    }

    /*
     * Monotonic rational highlight shoulder.
     *
     * Below the knee:
     *
     *     output = input
     *
     * Above the knee:
     *
     *     d = input - knee
     *     output = knee + width * d / (width + d)
     *
     * Properties:
     * - Continuous value at the knee.
     * - Continuous first derivative at the knee.
     * - Monotonic increasing response.
     * - Approaches 1.0 asymptotically.
     * - No overshoot.
     *
     * This protects highlight separation during new
     * exposure adjustments. It cannot reconstruct
     * already-clipped source details.
     */
    private fun highlightShoulder(
        value: Double,
        knee: Double,
        width: Double
    ): Double {

        if (width <= 0.0) {
            return value.coerceAtMost(1.0)
        }

        if (value <= knee) {
            return value
        }

        val excess = value - knee

        return knee +
            width * excess / (width + excess)
    }

    /*
     * Construct the full exposure/gamma response curve.
     *
     * All continuous calculations use Double precision.
     * Quantization occurs only when building the final
     * encoded output lookup tables.
     */
    private fun prepareCurve(
        s: Scratch,
        exposure: Float,
        offset: Float,
        gamma: Float,
        rolloff: Float
    ) {

        if (
            s.curveValid &&
            s.cachedExposure == exposure &&
            s.cachedOffset == offset &&
            s.cachedGamma == gamma &&
            s.cachedRolloff == rolloff
        ) {
            return
        }

        val decode = Transfer.decode
        val corrected = s.corrected

        /*
         * Photographic exposure gain.
         *
         * EV  0 = 1
         * EV +1 = 2
         * EV -1 = 0.5
         * EV +2 = 4
         * EV -2 = 0.25
         */
        val gain = if (exposure == 0f) {

            1.0

        } else {

            Math.pow(
                2.0,
                exposure.toDouble()
            )
        }

        val blackOffset = offset.toDouble()

        val gammaEnabled = gamma != 1f

        val inverseGamma = if (gammaEnabled) {

            1.0 / gamma.toDouble()

        } else {

            1.0
        }

        val shoulderWidth =
            rolloff.toDouble() * MAX_SHOULDER_WIDTH

        val knee = 1.0 - shoulderWidth

        var i = 0

        while (i < 256) {

            /*
             * Decode and adjust exposure in linear light.
             */
            var value =
                decode[i] * gain + blackOffset

            if (value <= 0.0) {

                corrected[i] = 0.0

                i++
                continue
            }

            /*
             * Optional soft highlight compression.
             *
             * This runs before hard SDR range limiting.
             */
            value = highlightShoulder(
                value,
                knee,
                shoulderWidth
            )

            value = value.coerceIn(0.0, 1.0)

            /*
             * Gamma convention:
             *
             * Gamma > 1 brightens intermediate values.
             * Gamma < 1 darkens intermediate values.
             */
            if (
                gammaEnabled &&
                value > 0.0 &&
                value < 1.0
            ) {

                value = Math.pow(
                    value,
                    inverseGamma
                )
            }

            corrected[i] = value

            i++
        }

        s.cachedExposure = exposure
        s.cachedOffset = offset
        s.cachedGamma = gamma
        s.cachedRolloff = rolloff

        s.curveValid = true

        /*
         * The linear curve changed, so encoded tables
         * must be rebuilt before processing pixels.
         */
        s.packedValid = false
    }

    /*
     * Build final packed lookup tables.
     *
     * Opacity is applied in linear light after exposure,
     * gamma and highlight mapping.
     *
     * No additional bitmap blending pass is required.
     */
    private fun preparePackedTables(
        s: Scratch,
        opacity: Float
    ) {

        if (
            s.packedValid &&
            s.cachedOpacity == opacity
        ) {
            return
        }

        val decode = Transfer.decode
        val corrected = s.corrected

        val red = s.red
        val green = s.green
        val blue = s.blue

        val fullOpacity = opacity >= 1f
        val amount = opacity.toDouble()

        var identity = true
        var i = 0

        /*
         * Monotonic response should already be guaranteed
         * mathematically. Keep an integer monotonic guard
         * against possible floating-point rounding anomalies.
         */
        var previous = 0

        while (i < 256) {

            val target = corrected[i]

            val mixed = if (fullOpacity) {

                target

            } else {

                val original = decode[i]

                original +
                    (target - original) * amount
            }

            var encoded = encodeSrgb(mixed)

            if (encoded < previous) {
                encoded = previous
            }

            previous = encoded

            if (encoded != i) {
                identity = false
            }

            red[i] = encoded shl 16
            green[i] = encoded shl 8
            blue[i] = encoded

            i++
        }

        s.cachedOpacity = opacity
        s.packedIdentity = identity
        s.packedValid = true
    }

    /*
     * Shared preview/export Bitmap implementation.
     *
     * Expected input:
     * CPU-readable ARGB_8888 sRGB layer bitmap.
     *
     * Ownership:
     * - Never modify src.
     * - Never recycle src.
     * - Return src for identity.
     * - Return a new bitmap for active processing.
     */
    fun apply(
        src: Bitmap,
        p: Map<String, Float>
    ): Bitmap {

        val opacity = read(
            p,
            "opacity",
            1f,
            0f,
            1f
        )

        if (opacity <= 0f) {
            return src
        }

        val exposure = read(
            p,
            "exposure",
            0f,
            MIN_EV,
            MAX_EV
        )

        val offset = read(
            p,
            "offset",
            0f,
            MIN_OFFSET,
            MAX_OFFSET
        )

        val gamma = read(
            p,
            "gamma",
            1f,
            MIN_GAMMA,
            MAX_GAMMA
        )

        val rolloff = read(
            p,
            "highlight_rolloff",
            0f,
            0f,
            1f
        )

        /*
         * Exact neutral bypass.
         *
         * No bitmap allocation.
         * No scratch acquisition.
         * No transfer-function initialization.
         */
        if (
            exposure == 0f &&
            offset == 0f &&
            gamma == 1f &&
            rolloff == 0f
        ) {
            return src
        }

        val s = checkNotNull(scratchLocal.get())

        prepareCurve(
            s,
            exposure,
            offset,
            gamma,
            rolloff
        )

        preparePackedTables(
            s,
            opacity
        )

        /*
         * Tiny parameter changes may produce an exact
         * identity lookup table after 8-bit quantization.
         */
        if (s.packedIdentity) {
            return src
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

        val red = s.red
        val green = s.green
        val blue = s.blue

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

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

            /*
             * Main hot loop.
             *
             * No floating-point math.
             * No power functions.
             * No division.
             * No per-pixel allocations.
             * No per-pixel color-space conversion.
             */
            while (i < count) {

                val pixel = pixels[i]

                /*
                 * Skip fully transparent pixels.
                 */
                if ((pixel ushr 24) != 0) {

                    pixels[i] =
                        (pixel and -0x1000000) or
                        red[(pixel ushr 16) and 255] or
                        green[(pixel ushr 8) and 255] or
                        blue[pixel and 255]
                }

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
}
