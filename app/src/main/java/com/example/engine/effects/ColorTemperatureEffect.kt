package com.example.engine.effects

import android.graphics.Bitmap

internal object ColorTemperatureEffect {

    private const val TILE_ROWS = 32

    private const val MIN_KELVIN = 1800f
    private const val MAX_KELVIN = 12000f
    private const val DEFAULT_KELVIN = 6500f

    /*
     * Linear-light relative luminance coefficients
     * for standard sRGB primaries.
     */
    private const val YR = 0.2126f
    private const val YG = 0.7152f
    private const val YB = 0.0722f

    /*
     * Linear -> encoded sRGB lookup table.
     *
     * 16384 intervals keep conversion quantization small,
     * especially in the darker part of the image.
     *
     * Storage: approximately 16 KiB.
     */
    private const val ENCODE_MAX = 16384

    /*
     * Prevent unstable division if a saturated reference
     * white point produces a very small RGB component.
     */
    private const val WHITE_FLOOR = 0.0125

    /*
     * Safety limits for extreme reference/target combinations.
     */
    private const val MIN_GAIN = 0.015625
    private const val MAX_GAIN = 64.0

    /*
     * Immutable transfer-function tables.
     *
     * Constructed once on first active use.
     * Shared across render threads.
     */
    private object Transfer {

        val decode = FloatArray(256)

        val encode = ByteArray(ENCODE_MAX + 1)

        init {

            var i = 0

            while (i < 256) {

                val c = i.toDouble() / 255.0

                decode[i] = if (c <= 0.04045) {

                    (c / 12.92).toFloat()

                } else {

                    Math.pow(
                        (c + 0.055) / 1.055,
                        2.4
                    ).toFloat()
                }

                i++
            }

            i = 0

            while (i <= ENCODE_MAX) {

                val linear =
                    i.toDouble() / ENCODE_MAX.toDouble()

                val encoded = if (linear <= 0.0031308) {

                    linear * 12.92

                } else {

                    1.055 * Math.pow(
                        linear,
                        1.0 / 2.4
                    ) - 0.055
                }

                encode[i] = (
                    encoded * 255.0 + 0.5
                ).toInt()
                    .coerceIn(0, 255)
                    .toByte()

                i++
            }
        }
    }

    private class Scratch {

        var pixels = IntArray(0)

        /*
         * White points and normalized linear-light gains.
         */
        val targetWhite = DoubleArray(3)
        val referenceWhite = DoubleArray(3)

        var gainR = 1f
        var gainG = 1f
        var gainB = 1f

        /*
         * Fast non-preserve mode:
         * Pre-encoded packed channel lookup tables.
         */
        val packedR = IntArray(256)
        val packedG = IntArray(256)
        val packedB = IntArray(256)

        /*
         * Preserve mode:
         * Precompute channel-weighted luminance terms.
         */
        val yRed = FloatArray(256)
        val yGreen = FloatArray(256)
        val yBlue = FloatArray(256)

        var luminanceReady = false

        var cachedTemperature = Float.NaN
        var cachedReference = Float.NaN
        var cachedTint = Float.NaN

        var gainsValid = false

        var cachedPackedOpacity = Float.NaN
        var packedValid = false

        fun ensurePixels(required: Int): IntArray {

            if (pixels.size < required) {
                pixels = IntArray(required)
            }

            return pixels
        }

        fun prepareLuminance(
            decode: FloatArray
        ) {

            if (luminanceReady) {
                return
            }

            var i = 0

            while (i < 256) {

                val value = decode[i]

                yRed[i] = value * YR
                yGreen[i] = value * YG
                yBlue[i] = value * YB

                i++
            }

            luminanceReady = true
        }
    }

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
     * Polynomial approximation of Planckian-locus
     * chromaticity coordinates.
     *
     * Working Kelvin domain: 1800..12000.
     *
     * CIE xy -> XYZ with Y = 1.
     * XYZ -> linear sRGB.
     *
     * Called only when temperature parameters change.
     */
    private fun kelvinToLinearWhite(
        temperature: Double,
        out: DoubleArray
    ) {

        val t = temperature.coerceIn(
            MIN_KELVIN.toDouble(),
            MAX_KELVIN.toDouble()
        )

        val invT = 1.0 / t
        val invT2 = invT * invT
        val invT3 = invT2 * invT

        val x = if (t <= 4000.0) {

            -0.2661239e9 * invT3 -
                0.2343580e6 * invT2 +
                0.8776956e3 * invT +
                0.179910

        } else {

            -3.0258469e9 * invT3 +
                2.1070379e6 * invT2 +
                0.2226347e3 * invT +
                0.240390
        }

        val x2 = x * x
        val x3 = x2 * x

        val y = when {

            t <= 2222.0 -> {

                -1.1063814 * x3 -
                    1.34811020 * x2 +
                    2.18555832 * x -
                    0.20219683
            }

            t <= 4000.0 -> {

                -0.9549476 * x3 -
                    1.37418593 * x2 +
                    2.09137015 * x -
                    0.16748867
            }

            else -> {

                3.0817580 * x3 -
                    5.87338670 * x2 +
                    3.75112997 * x -
                    0.37001483
            }
        }

        val safeY = y.coerceAtLeast(1.0e-8)

        val xyzX = x / safeY
        val xyzY = 1.0
        val xyzZ = (1.0 - x - y) / safeY

        /*
         * Standard XYZ -> linear sRGB matrix.
         */
        val r =
            3.2404542 * xyzX -
            1.5371385 * xyzY -
            0.4985314 * xyzZ

        val g =
            -0.9692660 * xyzX +
            1.8760108 * xyzY +
            0.0415560 * xyzZ

        val b =
            0.0556434 * xyzX -
            0.2040259 * xyzY +
            1.0572252 * xyzZ

        /*
         * Very warm white points may approach or exceed
         * the linear sRGB gamut.
         */
        out[0] = r.coerceAtLeast(WHITE_FLOOR)
        out[1] = g.coerceAtLeast(WHITE_FLOOR)
        out[2] = b.coerceAtLeast(WHITE_FLOOR)
    }

    /*
     * Build reference-normalized linear RGB gains.
     *
     * Temperature == reference gives 1:1:1 gains.
     *
     * Tint:
     * Negative = green
     * Positive = magenta
     *
     * Tint uses exponential gain control for a smooth,
     * reversible multiplicative response.
     */
    private fun prepareGains(
        s: Scratch,
        temperature: Float,
        reference: Float,
        tint: Float
    ) {

        if (
            s.gainsValid &&
            s.cachedTemperature == temperature &&
            s.cachedReference == reference &&
            s.cachedTint == tint
        ) {
            return
        }

        if (
            !s.gainsValid ||
            s.cachedTemperature != temperature
        ) {

            kelvinToLinearWhite(
                temperature.toDouble(),
                s.targetWhite
            )
        }

        if (
            !s.gainsValid ||
            s.cachedReference != reference
        ) {

            kelvinToLinearWhite(
                reference.toDouble(),
                s.referenceWhite
            )
        }

        val target = s.targetWhite
        val base = s.referenceWhite

        var r = target[0] / base[0]
        var g = target[1] / base[1]
        var b = target[2] / base[2]

        if (tint != 0f) {

            val tintValue = tint.toDouble() / 100.0

            /*
             * At maximum positive tint:
             * Increase red and blue relative to green.
             */
            val rbGain = Math.pow(
                2.0,
                tintValue * 0.4
            )

            val greenGain = Math.pow(
                2.0,
                -tintValue * 0.8
            )

            r *= rbGain
            g *= greenGain
            b *= rbGain
        }

        r = r.coerceIn(MIN_GAIN, MAX_GAIN)
        g = g.coerceIn(MIN_GAIN, MAX_GAIN)
        b = b.coerceIn(MIN_GAIN, MAX_GAIN)

        /*
         * Normalize the luminance of a neutral input.
         *
         * Prevents the white-point adjustment from acting
         * like an uncontrolled global exposure control.
         */
        val normalization =
            0.2126 * r +
            0.7152 * g +
            0.0722 * b

        val invNormalization =
            1.0 / normalization.coerceAtLeast(1.0e-8)

        s.gainR = (r * invNormalization).toFloat()
        s.gainG = (g * invNormalization).toFloat()
        s.gainB = (b * invNormalization).toFloat()

        s.cachedTemperature = temperature
        s.cachedReference = reference
        s.cachedTint = tint

        s.gainsValid = true
        s.packedValid = false
    }

    /*
     * Fast linear -> encoded sRGB conversion.
     *
     * No Math.pow() in pixel-processing loops.
     */
    private fun encode(
        value: Float,
        table: ByteArray
    ): Int {

        val index = (
            value * ENCODE_MAX + 0.5f
        ).toInt().coerceIn(0, ENCODE_MAX)

        return table[index].toInt() and 255
    }

    /*
     * Fast non-preserve path.
     *
     * Each channel is independently corrected and bounded
     * before linear-light opacity interpolation.
     *
     * Out-of-range values are clipped in this mode.
     * Use preserve mode for chroma gamut compression.
     */
    private fun preparePackedTables(
        s: Scratch,
        opacity: Float,
        decode: FloatArray,
        encodeTable: ByteArray
    ) {

        if (
            s.packedValid &&
            s.cachedPackedOpacity == opacity
        ) {
            return
        }

        val red = s.packedR
        val green = s.packedG
        val blue = s.packedB

        val gr = s.gainR
        val gg = s.gainG
        val gb = s.gainB

        var i = 0

        while (i < 256) {

            val original = decode[i]

            val correctedR =
                (original * gr).coerceIn(0f, 1f)

            val correctedG =
                (original * gg).coerceIn(0f, 1f)

            val correctedB =
                (original * gb).coerceIn(0f, 1f)

            val mixedR =
                original + (correctedR - original) * opacity

            val mixedG =
                original + (correctedG - original) * opacity

            val mixedB =
                original + (correctedB - original) * opacity

            red[i] = encode(
                mixedR,
                encodeTable
            ) shl 16

            green[i] = encode(
                mixedG,
                encodeTable
            ) shl 8

            blue[i] = encode(
                mixedB,
                encodeTable
            )

            i++
        }

        s.cachedPackedOpacity = opacity
        s.packedValid = true
    }

    /*
     * Standard fast path.
     *
     * Processing cost per pixel:
     * - Alpha extraction
     * - Three channel lookups
     * - Packed integer combination
     */
    private fun processFast(
        pixels: IntArray,
        count: Int,
        red: IntArray,
        green: IntArray,
        blue: IntArray
    ) {

        var i = 0

        while (i < count) {

            val pixel = pixels[i]

            if ((pixel ushr 24) != 0) {

                pixels[i] =
                    (pixel and -0x1000000) or
                    red[(pixel ushr 16) and 255] or
                    green[(pixel ushr 8) and 255] or
                    blue[pixel and 255]
            }

            i++
        }
    }

    /*
     * High-quality luminance-preserving processing.
     *
     * Operates in linear sRGB.
     *
     * 1. Decode original source RGB.
     * 2. Calculate relative luminance.
     * 3. Apply normalized temperature/tint gains.
     * 4. Restore original relative luminance.
     * 5. Compress out-of-gamut chroma around luminance.
     * 6. Interpolate opacity in linear light.
     * 7. Encode final RGB.
     */
    private fun processPreserved(
        pixels: IntArray,
        count: Int,
        s: Scratch,
        opacity: Float,
        decode: FloatArray,
        encodeTable: ByteArray
    ) {

        val yRed = s.yRed
        val yGreen = s.yGreen
        val yBlue = s.yBlue

        val gainR = s.gainR
        val gainG = s.gainG
        val gainB = s.gainB

        val fullOpacity = opacity >= 1f

        var i = 0

        while (i < count) {

            val pixel = pixels[i]

            /*
             * Transparent pixels require no correction.
             */
            if ((pixel ushr 24) == 0) {
                i++
                continue
            }

            val rgb = pixel and 0x00FFFFFF

            /*
             * Pure black and pure white cannot receive
             * chroma while retaining exact endpoint luminance.
             */
            if (rgb == 0 || rgb == 0x00FFFFFF) {
                i++
                continue
            }

            val r8 = (pixel ushr 16) and 255
            val g8 = (pixel ushr 8) and 255
            val b8 = pixel and 255

            val r = decode[r8]
            val g = decode[g8]
            val b = decode[b8]

            val yr = yRed[r8]
            val yg = yGreen[g8]
            val yb = yBlue[b8]

            val originalY = yr + yg + yb

            val adjustedY =
                yr * gainR +
                yg * gainG +
                yb * gainB

            /*
             * Gains are strictly positive.
             * Pure black has already been skipped.
             */
            val scale = originalY / adjustedY

            var rr = r * gainR * scale
            var gg = g * gainG * scale
            var bb = b * gainB * scale

            /*
             * Positive RGB gains guarantee non-negative
             * corrected components.
             *
             * Only the upper gamut boundary needs checking.
             */
            val maximum = maxOf(rr, gg, bb)

            if (maximum > 1f) {

                val distance = maximum - originalY

                if (distance > 0f) {

                    val chromaScale = (
                        (1f - originalY) / distance
                    ).coerceIn(0f, 1f)

                    rr = originalY +
                        (rr - originalY) * chromaScale

                    gg = originalY +
                        (gg - originalY) * chromaScale

                    bb = originalY +
                        (bb - originalY) * chromaScale
                }
            }

            /*
             * True linear-light opacity interpolation.
             */
            if (!fullOpacity) {

                rr = r + (rr - r) * opacity
                gg = g + (gg - g) * opacity
                bb = b + (bb - b) * opacity
            }

            pixels[i] =
                (pixel and -0x1000000) or
                (encode(rr, encodeTable) shl 16) or
                (encode(gg, encodeTable) shl 8) or
                encode(bb, encodeTable)

            i++
        }
    }

    /*
     * Shared preview/export implementation.
     *
     * Input:
     * CPU-readable ARGB_8888 sRGB layer bitmap.
     *
     * Source ownership remains with the renderer.
     */
    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        b: Map<String, Boolean>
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

        val temperature = read(
            p,
            "temperature",
            DEFAULT_KELVIN,
            MIN_KELVIN,
            MAX_KELVIN
        )

        val reference = read(
            p,
            "reference_temperature",
            DEFAULT_KELVIN,
            MIN_KELVIN,
            MAX_KELVIN
        )

        val tint = read(
            p,
            "tint",
            0f,
            -100f,
            100f
        )

        /*
         * Exact identity bypass.
         *
         * No transfer LUT initialization, scratch acquisition,
         * or bitmap allocation is required for neutral settings.
         */
        if (
            temperature == reference &&
            tint == 0f
        ) {
            return src
        }

        val preserve =
            b["preserve_luminosity"] ?: true

        val s = checkNotNull(scratchLocal.get())

        prepareGains(
            s,
            temperature,
            reference,
            tint
        )

        val decode = Transfer.decode
        val encodeTable = Transfer.encode

        if (preserve) {

            s.prepareLuminance(decode)

        } else {

            preparePackedTables(
                s,
                opacity,
                decode,
                encodeTable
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
             * Select processing mode outside the pixel loop.
             * No per-pixel mode selection branch.
             */
            if (preserve) {

                processPreserved(
                    pixels,
                    count,
                    s,
                    opacity,
                    decode,
                    encodeTable
                )

            } else {

                processFast(
                    pixels,
                    count,
                    s.packedR,
                    s.packedG,
                    s.packedB
                )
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
