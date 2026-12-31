package com.example.engine.effects

import android.graphics.Bitmap

internal object PosterizeAdvancedEffect {

    private const val TILE_ROWS = 32

    private const val MIN_LEVELS = 2
    private const val MAX_LEVELS = 256

    private const val CHANNEL_SIZE = 256
    private const val PHASE_COUNT = 16

    private const val MODE_RGB = 0
    private const val MODE_GRAYSCALE = 1

    /*
     * Fixed-point encoded Rec.709 luma.
     * Sum = 65536.
     */
    private const val WR = 13933
    private const val WG = 46871
    private const val WB = 4732

    /*
     * Standard 4x4 Bayer threshold matrix.
     *
     * Phase location:
     * (y & 3) * 4 + (x & 3)
     *
     * Values are fixed and frame independent.
     */
    private val BAYER_4X4 = intArrayOf(
        0,  8,  2, 10,
        12, 4, 14,  6,
        3, 11,  1,  9,
        15, 7, 13,  5
    )

    /*
     * LUT storage grows only when ordered dithering
     * is actually enabled.
     */
    private class Scratch {

        var pixels = IntArray(0)

        var red = IntArray(CHANNEL_SIZE)
        var green = IntArray(CHANNEL_SIZE)
        var blue = IntArray(CHANNEL_SIZE)

        /*
         * Grayscale table stores quantized gray bytes.
         */
        var gray = IntArray(0)

        var cachedMode = -1

        var cachedRedLevels = -1
        var cachedGreenLevels = -1
        var cachedBlueLevels = -1

        var cachedDitherStrength = Float.NaN
        var cachedAmount = Float.NaN

        var lutValid = false
        var rgbIdentity = false

        fun ensurePixels(required: Int): IntArray {

            if (pixels.size < required) {
                pixels = IntArray(required)
            }

            return pixels
        }

        fun ensureTables(
            mode: Int,
            phases: Int
        ) {

            val size = CHANNEL_SIZE * phases

            if (mode == MODE_GRAYSCALE) {

                if (gray.size < size) {
                    gray = IntArray(size)
                }

            } else {

                if (red.size < size) {
                    red = IntArray(size)
                }

                if (green.size < size) {
                    green = IntArray(size)
                }

                if (blue.size < size) {
                    blue = IntArray(size)
                }
            }
        }
    }

    /*
     * Each render worker gets independent cache state.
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

    /*
     * Quantization levels are discrete.
     * Round animated FloatParam values to the nearest
     * valid integer level count.
     */
    private fun readLevels(
        p: Map<String, Float>,
        key: String,
        default: Int
    ): Int {

        val value = read(
            p,
            key,
            default.toFloat(),
            MIN_LEVELS.toFloat(),
            MAX_LEVELS.toFloat()
        )

        return (value + 0.5f)
            .toInt()
            .coerceIn(MIN_LEVELS, MAX_LEVELS)
    }

    /*
     * Equal-width encoded-color quantization.
     *
     * Without dither:
     *
     *   index = floor(value * levels / 256)
     *   result = round(index * 255 / (levels - 1))
     *
     * Examples:
     *
     * 2 levels:
     *   0, 255
     *
     * 3 levels:
     *   0, 128, 255
     *
     * 4 levels:
     *   0, 85, 170, 255
     *
     * 256 levels:
     *   exact identity
     *
     * Dither shifts boundaries in normalized band units.
     * Pure black and white remain endpoint colors.
     *
     * This method is used ONLY during LUT construction.
     */
    private fun quantize(
        value: Int,
        levels: Int,
        ditherShift: Float
    ): Int {

        if (levels >= MAX_LEVELS) {
            return value
        }

        if (value == 0) {
            return 0
        }

        if (value == 255) {
            return 255
        }

        val band = if (ditherShift == 0f) {

            /*
             * Exact integer floor division by 256.
             */
            (value * levels) ushr 8

        } else {

            val position =
                value.toFloat() * levels * (1f / 256f) +
                    ditherShift

            /*
             * Negative positions are clamped before
             * truncating positive values to integers.
             */
            position
                .coerceAtLeast(0f)
                .toInt()
                .coerceAtMost(levels - 1)
        }

        val denominator = levels - 1

        return (
            band * 255 + denominator / 2
        ) / denominator
    }

    /*
     * Encoded RGB effect-strength interpolation.
     *
     * The full-opacity posterized result is computed first.
     * This prevents Amount from altering quantization levels.
     */
    private fun mixByte(
        original: Int,
        target: Int,
        amount: Float
    ): Int {

        if (amount >= 1f) {
            return target
        }

        if (amount <= 0f) {
            return original
        }

        return (
            original +
                (target - original) * amount +
                0.5f
        ).toInt().coerceIn(0, 255)
    }

    /*
     * Build phase-specific packed RGB tables.
     *
     * Dithering disabled:
     *   3 x 256 entries.
     *
     * Dithering enabled:
     *   3 x 16 x 256 entries.
     *
     * No per-pixel quantization division,
     * floating-point math or random numbers.
     */
    private fun buildRgbTables(
        s: Scratch,
        redLevels: Int,
        greenLevels: Int,
        blueLevels: Int,
        ditherStrength: Float,
        amount: Float
    ) {

        val phases = if (ditherStrength > 0f) {
            PHASE_COUNT
        } else {
            1
        }

        s.ensureTables(
            MODE_RGB,
            phases
        )

        val red = s.red
        val green = s.green
        val blue = s.blue

        val commonLevels =
            redLevels == greenLevels &&
            greenLevels == blueLevels

        var identity = true
        var phase = 0

        while (phase < phases) {

            val shift = if (phases == 1) {

                0f

            } else {

                /*
                 * Centered Bayer thresholds:
                 * -0.46875 through +0.46875.
                 */
                (
                    (BAYER_4X4[phase] + 0.5f) *
                        (1f / 16f) - 0.5f
                ) * ditherStrength
            }

            val base = phase shl 8

            var i = 0

            while (i < 256) {

                val qr = quantize(
                    i,
                    redLevels,
                    shift
                )

                val qg: Int
                val qb: Int

                if (commonLevels) {

                    qg = qr
                    qb = qr

                } else {

                    qg = quantize(
                        i,
                        greenLevels,
                        shift
                    )

                    qb = quantize(
                        i,
                        blueLevels,
                        shift
                    )
                }

                val r = mixByte(
                    i,
                    qr,
                    amount
                )

                val g = if (commonLevels) {

                    r

                } else {

                    mixByte(
                        i,
                        qg,
                        amount
                    )
                }

                val b = if (commonLevels) {

                    r

                } else {

                    mixByte(
                        i,
                        qb,
                        amount
                    )
                }

                val index = base + i

                red[index] = r shl 16
                green[index] = g shl 8
                blue[index] = b

                if (
                    r != i ||
                    g != i ||
                    b != i
                ) {
                    identity = false
                }

                i++
            }

            phase++
        }

        s.rgbIdentity = identity
    }

    /*
     * Grayscale posterization uses encoded Rec.709 luma.
     *
     * At full Amount, exactly the chosen number of gray
     * output levels are available.
     *
     * Partial Amount blends the original RGB toward
     * the quantized grayscale result.
     */
    private fun buildGrayTables(
        s: Scratch,
        levels: Int,
        ditherStrength: Float
    ) {

        val phases = if (ditherStrength > 0f) {
            PHASE_COUNT
        } else {
            1
        }

        s.ensureTables(
            MODE_GRAYSCALE,
            phases
        )

        val gray = s.gray

        var phase = 0

        while (phase < phases) {

            val shift = if (phases == 1) {

                0f

            } else {

                (
                    (BAYER_4X4[phase] + 0.5f) *
                        (1f / 16f) - 0.5f
                ) * ditherStrength
            }

            val base = phase shl 8

            var i = 0

            while (i < 256) {

                gray[base + i] = quantize(
                    i,
                    levels,
                    shift
                )

                i++
            }

            phase++
        }

        s.rgbIdentity = false
    }

    /*
     * Rebuild only when a parameter affects the
     * current lookup-table representation.
     */
    private fun prepareTables(
        s: Scratch,
        mode: Int,
        redLevels: Int,
        greenLevels: Int,
        blueLevels: Int,
        ditherStrength: Float,
        amount: Float
    ) {

        /*
         * Grayscale Amount is applied after luma lookup.
         * It does not require quantization LUT rebuilding.
         */
        val lutAmount = if (mode == MODE_GRAYSCALE) {
            1f
        } else {
            amount
        }

        if (
            s.lutValid &&
            s.cachedMode == mode &&
            s.cachedRedLevels == redLevels &&
            s.cachedGreenLevels == greenLevels &&
            s.cachedBlueLevels == blueLevels &&
            s.cachedDitherStrength == ditherStrength &&
            s.cachedAmount == lutAmount
        ) {
            return
        }

        if (mode == MODE_GRAYSCALE) {

            buildGrayTables(
                s,
                redLevels,
                ditherStrength
            )

        } else {

            buildRgbTables(
                s,
                redLevels,
                greenLevels,
                blueLevels,
                ditherStrength,
                amount
            )
        }

        s.cachedMode = mode
        s.cachedRedLevels = redLevels
        s.cachedGreenLevels = greenLevels
        s.cachedBlueLevels = blueLevels

        s.cachedDitherStrength = ditherStrength
        s.cachedAmount = lutAmount

        s.lutValid = true
    }

    /*
     * Fastest processing path:
     * RGB posterization without dithering.
     *
     * Only integer channel extraction and packed lookups.
     */
    private fun processRgb(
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
     * Ordered dithering path.
     *
     * Phase coordinates are based on absolute layer
     * bitmap coordinates, not tile-local row coordinates.
     *
     * This prevents pattern seams between tiles.
     */
    private fun processDitheredRgb(
        pixels: IntArray,
        width: Int,
        rows: Int,
        top: Int,
        red: IntArray,
        green: IntArray,
        blue: IntArray
    ) {

        var row = 0
        var i = 0

        while (row < rows) {

            val rowPhase =
                ((top + row) and 3) shl 2

            var x = 0

            while (x < width) {

                val pixel = pixels[i]

                if ((pixel ushr 24) != 0) {

                    val phase =
                        rowPhase or (x and 3)

                    val base = phase shl 8

                    pixels[i] =
                        (pixel and -0x1000000) or
                        red[
                            base + ((pixel ushr 16) and 255)
                        ] or
                        green[
                            base + ((pixel ushr 8) and 255)
                        ] or
                        blue[
                            base + (pixel and 255)
                        ]
                }

                x++
                i++
            }

            row++
        }
    }

    /*
     * Full-strength grayscale path.
     *
     * Encode one quantized luma value into all RGB channels.
     */
    private fun processGrayFull(
        pixels: IntArray,
        width: Int,
        rows: Int,
        top: Int,
        gray: IntArray,
        dithered: Boolean
    ) {

        var i = 0
        var row = 0

        val phaseMask = if (dithered) {
            3
        } else {
            0
        }

        while (row < rows) {

            val rowPhase =
                ((top + row) and phaseMask) shl 2

            var x = 0

            while (x < width) {

                val pixel = pixels[i]

                if ((pixel ushr 24) != 0) {

                    val r = (pixel ushr 16) and 255
                    val g = (pixel ushr 8) and 255
                    val b = pixel and 255

                    val y = (
                        WR * r +
                            WG * g +
                            WB * b +
                            32768
                    ) ushr 16

                    val phase =
                        rowPhase or (x and phaseMask)

                    val value = gray[
                        (phase shl 8) + y
                    ]

                    pixels[i] =
                        (pixel and -0x1000000) or
                        (value * 0x00010101)
                }

                x++
                i++
            }

            row++
        }
    }

    /*
     * Partial-strength grayscale posterization.
     *
     * Amount interpolation uses Q16 fixed-point weights.
     *
     * Maximum accumulator:
     * 255 * 65536 + 32768
     *
     * Safe within signed 32-bit integer range.
     */
    private fun processGrayPartial(
        pixels: IntArray,
        width: Int,
        rows: Int,
        top: Int,
        gray: IntArray,
        dithered: Boolean,
        amount: Float
    ) {

        val weight = (
            amount * 65536f + 0.5f
        ).toInt().coerceIn(0, 65536)

        val originalWeight = 65536 - weight

        val phaseMask = if (dithered) {
            3
        } else {
            0
        }

        var i = 0
        var row = 0

        while (row < rows) {

            val rowPhase =
                ((top + row) and phaseMask) shl 2

            var x = 0

            while (x < width) {

                val pixel = pixels[i]

                if ((pixel ushr 24) != 0) {

                    val r = (pixel ushr 16) and 255
                    val g = (pixel ushr 8) and 255
                    val b = pixel and 255

                    val y = (
                        WR * r +
                            WG * g +
                            WB * b +
                            32768
                    ) ushr 16

                    val phase =
                        rowPhase or (x and phaseMask)

                    val value = gray[
                        (phase shl 8) + y
                    ]

                    val targetTerm =
                        value * weight + 32768

                    val rr = (
                        r * originalWeight + targetTerm
                    ) ushr 16

                    val gg = (
                        g * originalWeight + targetTerm
                    ) ushr 16

                    val bb = (
                        b * originalWeight + targetTerm
                    ) ushr 16

                    pixels[i] =
                        (pixel and -0x1000000) or
                        (rr shl 16) or
                        (gg shl 8) or
                        bb
                }

                x++
                i++
            }

            row++
        }
    }

    /*
     * Shared preview/export processor.
     *
     * Source ownership remains with the renderer.
     * Expected input: CPU-readable ARGB_8888 bitmap.
     */
    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        b: Map<String, Boolean>
    ): Bitmap {

        val amount = read(
            p,
            "amount",
            1f,
            0f,
            1f
        )

        if (amount <= 0f) {
            return src
        }

        val mode = if (
            read(
                p,
                "mode",
                0f,
                0f,
                1f
            ) >= 0.5f
        ) {
            MODE_GRAYSCALE
        } else {
            MODE_RGB
        }

        val levels = readLevels(
            p,
            "levels",
            6
        )

        val independent =
            mode == MODE_RGB &&
                (b["independent_rgb"] ?: false)

        val redLevels: Int
        val greenLevels: Int
        val blueLevels: Int

        if (independent) {

            redLevels = readLevels(
                p,
                "red_levels",
                levels
            )

            greenLevels = readLevels(
                p,
                "green_levels",
                levels
            )

            blueLevels = readLevels(
                p,
                "blue_levels",
                levels
            )

        } else {

            redLevels = levels
            greenLevels = levels
            blueLevels = levels
        }

        /*
         * RGB 256 levels are exact identity.
         *
         * Grayscale 256 levels are NOT identity because
         * the image still requires grayscale conversion.
         */
        val allFullLevels =
            redLevels == MAX_LEVELS &&
                greenLevels == MAX_LEVELS &&
                blueLevels == MAX_LEVELS

        if (
            mode == MODE_RGB &&
            allFullLevels
        ) {
            return src
        }

        val ditherEnabled =
            b["dither"] ?: false

        val ditherStrength = if (
            ditherEnabled &&
            !allFullLevels
        ) {

            read(
                p,
                "dither_strength",
                0.75f,
                0f,
                1f
            )

        } else {

            0f
        }

        val dithered = ditherStrength > 0f

        val s = checkNotNull(scratchLocal.get())

        prepareTables(
            s,
            mode,
            redLevels,
            greenLevels,
            blueLevels,
            ditherStrength,
            amount
        )

        /*
         * Very small RGB adjustments can become exact
         * identity after 8-bit output quantization.
         */
        if (
            mode == MODE_RGB &&
            s.rgbIdentity
        ) {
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

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        val red = s.red
        val green = s.green
        val blue = s.blue
        val gray = s.gray

        val fullAmount = amount >= 1f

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
             * Processing mode is selected outside
             * the per-pixel loops.
             */
            when {

                mode == MODE_GRAYSCALE && fullAmount -> {

                    processGrayFull(
                        pixels,
                        width,
                        rows,
                        top,
                        gray,
                        dithered
                    )
                }

                mode == MODE_GRAYSCALE -> {

                    processGrayPartial(
                        pixels,
                        width,
                        rows,
                        top,
                        gray,
                        dithered,
                        amount
                    )
                }

                dithered -> {

                    processDitheredRgb(
                        pixels,
                        width,
                        rows,
                        top,
                        red,
                        green,
                        blue
                    )
                }

                else -> {

                    processRgb(
                        pixels,
                        count,
                        red,
                        green,
                        blue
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
