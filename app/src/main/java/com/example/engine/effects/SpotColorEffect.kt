package com.example.engine.effects

import android.graphics.Bitmap
import kotlin.math.abs

internal object SpotColorEffect {

    private const val TILE_ROWS = 32

    /*
     * Six hue sectors with 256 positions per sector.
     *
     * 1536 / 360 = approximately 4.27 samples per degree.
     *
     * One hue index represents 0.234375 degrees.
     */
    private const val HUE_SIZE = 1536
    private const val HUE_HALF = 768
    private const val SECTOR = 256

    /*
     * Q12 selection and gain precision.
     */
    private const val ONE = 4096
    private const val HALF = 2048

    /*
     * Encoded Rec.709 luma coefficients in Q16.
     * Sum = 65536.
     */
    private const val WR = 13933
    private const val WG = 46871
    private const val WB = 4732

    private const val BYTE_Q8_MAX = 255 shl 8

    /*
     * Immutable reciprocal lookup tables.
     *
     * Reciprocal Q16 values allow hue and saturation
     * estimation without integer division per pixel.
     *
     * hueReciprocal[d] ~= 256 * 65536 / d
     * satReciprocal[v] ~= 255 * 65536 / v
     */
    private object Reciprocals {

        val hue = IntArray(256)
        val saturation = IntArray(256)

        init {

            var i = 1

            while (i < 256) {

                hue[i] = (
                    (SECTOR shl 16) + i / 2
                ) / i

                saturation[i] = (
                    (255 shl 16) + i / 2
                ) / i

                i++
            }
        }
    }

    private class Scratch {

        var pixels = IntArray(0)

        /*
         * Q12 hue selection confidence.
         */
        val hueMask = IntArray(HUE_SIZE)

        /*
         * Q12 saturation confidence.
         */
        val saturationMask = IntArray(256)

        var cachedTargetHue = -1
        var cachedRange = Float.NaN
        var cachedFeather = Float.NaN

        var cachedMinimumSaturation = Float.NaN

        var hueValid = false
        var saturationValid = false

        fun ensurePixels(required: Int): IntArray {

            if (pixels.size < required) {
                pixels = IntArray(required)
            }

            return pixels
        }
    }

    /*
     * Separate mutable buffers for each render worker.
     */
    private val scratchLocal = object : ThreadLocal<Scratch>() {

        override fun initialValue(): Scratch = Scratch()
    }

    /*
     * Optional worker teardown.
     * Do not call after each rendered frame.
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

    private fun toWeight(
        value: Float
    ): Int {

        return (
            value * ONE + 0.5f
        ).toInt().coerceIn(0, ONE)
    }

    private fun smoothStep(
        value: Float
    ): Float {

        val t = value.coerceIn(0f, 1f)

        return t * t * (3f - 2f * t)
    }

    /*
     * Compute circular hue index directly from RGB.
     *
     * Does not construct HSV objects or allocate arrays.
     *
     * Input must have positive chroma.
     *
     * Since abs(channel difference) <= chroma,
     * the reciprocal product remains safely bounded.
     */
    private fun hueIndex(
        r: Int,
        g: Int,
        b: Int,
        maximum: Int,
        chroma: Int,
        reciprocal: IntArray
    ): Int {

        val scale = reciprocal[chroma]

        val numerator: Int
        val base: Int

        when (maximum) {

            r -> {

                numerator = g - b
                base = 0
            }

            g -> {

                numerator = b - r
                base = 512
            }

            else -> {

                numerator = r - g
                base = 1024
            }
        }

        /*
         * Symmetric rounding for signed hue offsets.
         */
        val product = numerator * scale

        val offset = if (product >= 0) {

            (product + 32768) shr 16

        } else {

            -((-product + 32768) shr 16)
        }

        val index = base + offset

        return when {

            index < 0 -> index + HUE_SIZE

            index >= HUE_SIZE -> index - HUE_SIZE

            else -> index
        }
    }

    /*
     * Construct hue confidence mask.
     *
     * range:
     * Fully selected angular radius.
     *
     * feather:
     * Additional angular transition outside the radius.
     *
     * Distance <= range:
     *   confidence = 1
     *
     * Distance >= range + feather:
     *   confidence = 0
     *
     * Between:
     *   smooth cubic interpolation.
     */
    private fun prepareHueMask(
        s: Scratch,
        targetHue: Int,
        range: Float,
        feather: Float
    ) {

        if (
            s.hueValid &&
            s.cachedTargetHue == targetHue &&
            s.cachedRange == range &&
            s.cachedFeather == feather
        ) {
            return
        }

        val lut = s.hueMask

        val unitsPerDegree =
            HUE_SIZE.toFloat() / 360f

        val inner = range * unitsPerDegree

        val transition =
            feather * unitsPerDegree

        val outer = inner + transition

        val inverseTransition = if (transition > 0f) {
            1f / transition
        } else {
            0f
        }

        var i = 0

        while (i < HUE_SIZE) {

            val direct = abs(i - targetHue)

            val distance = if (direct > HUE_HALF) {
                HUE_SIZE - direct
            } else {
                direct
            }

            lut[i] = when {

                distance.toFloat() <= inner -> {

                    ONE
                }

                transition <= 0f ||
                    distance.toFloat() >= outer -> {

                    0
                }

                else -> {

                    val t = (
                        distance.toFloat() - inner
                    ) * inverseTransition

                    toWeight(
                        1f - smoothStep(t)
                    )
                }
            }

            i++
        }

        s.cachedTargetHue = targetHue
        s.cachedRange = range
        s.cachedFeather = feather

        s.hueValid = true
    }

    /*
     * Construct saturation confidence LUT.
     *
     * HSV saturation estimate:
     *
     * saturation = (maxRGB - minRGB) / maxRGB
     *
     * Below minimum saturation:
     * Suppress selective color matching.
     *
     * A narrow transition avoids harsh selection edges
     * around the saturation cutoff.
     */
    private fun prepareSaturationMask(
        s: Scratch,
        minimumSaturation: Float
    ) {

        if (
            s.saturationValid &&
            s.cachedMinimumSaturation == minimumSaturation
        ) {
            return
        }

        val lut = s.saturationMask

        if (minimumSaturation <= 0f) {

            lut.fill(ONE)

        } else {

            val lower =
                minimumSaturation * 255f

            val upper = minOf(
                255f,
                lower + 20f
            )

            val width = upper - lower

            var i = 0

            while (i < 256) {

                lut[i] = when {

                    i == 255 -> {

                        ONE
                    }

                    i.toFloat() <= lower -> {

                        0
                    }

                    width <= 0f -> {

                        0
                    }

                    i.toFloat() >= upper -> {

                        ONE
                    }

                    else -> {

                        val t = (
                            i.toFloat() - lower
                        ) / width

                        toWeight(
                            smoothStep(t)
                        )
                    }
                }

                i++
            }
        }

        s.cachedMinimumSaturation =
            minimumSaturation

        s.saturationValid = true
    }

    /*
     * Optional low-chroma confidence.
     *
     * When minimum saturation is active, very small
     * absolute RGB differences are less reliable for
     * selective hue classification.
     *
     * This reduces color speckling in near-neutral
     * and very dark regions without spatial blur.
     */
    private fun lowChromaConfidence(
        chroma: Int
    ): Int {

        return when {

            chroma >= 6 -> ONE

            chroma <= 1 -> 0

            chroma == 2 -> 426

            chroma == 3 -> 1442

            chroma == 4 -> 2654

            else -> 3670
        }
    }

    /*
     * Apply saturation gain around original encoded luma.
     *
     * output = Y' + gain * (RGB - Y')
     *
     * gain = 0:
     * Grayscale.
     *
     * gain = 1:
     * Original RGB.
     *
     * gain > 1:
     * Increased chroma with automatic gamut limitation.
     *
     * Luma is represented in Q8.
     * Gain is represented in Q12.
     */
    private fun applyChromaGain(
        r: Int,
        g: Int,
        b: Int,
        maximum: Int,
        minimum: Int,
        requestedGain: Int
    ): Int {

        val yQ8 = (
            WR * r +
                WG * g +
                WB * b +
                128
        ) ushr 8

        /*
         * Exact grayscale fast path.
         */
        if (requestedGain <= 0) {

            val gray = (
                yQ8 + 128
            ) ushr 8

            return gray * 0x00010101
        }

        var gain = requestedGain

        /*
         * Gains <= 1 are already in gamut.
         * Gamut limiting is needed only for boosting.
         */
        if (gain > ONE) {

            val upperDistance =
                (maximum shl 8) - yQ8

            val lowerDistance =
                yQ8 - (minimum shl 8)

            if (upperDistance > 0) {

                val availableUpper =
                    BYTE_Q8_MAX - yQ8

                if (
                    upperDistance * gain >
                    availableUpper * ONE
                ) {

                    gain = minOf(
                        gain,
                        availableUpper * ONE /
                            upperDistance
                    )
                }
            }

            if (lowerDistance > 0) {

                if (
                    lowerDistance * gain >
                    yQ8 * ONE
                ) {

                    gain = minOf(
                        gain,
                        yQ8 * ONE /
                            lowerDistance
                    )
                }
            }
        }

        if (gain == ONE) {

            return (
                r shl 16
            ) or (
                g shl 8
            ) or b
        }

        /*
         * Q8 luma + Q12 chroma displacement -> Q20.
         *
         * Maximum absolute intermediate magnitude:
         * Approximately 535 million.
         *
         * Safe inside signed 32-bit integers.
         */
        val center = yQ8 shl 12

        val rr = (
            (
                center +
                    ((r shl 8) - yQ8) * gain +
                    524288
            ) shr 20
        ).coerceIn(0, 255)

        val gg = (
            (
                center +
                    ((g shl 8) - yQ8) * gain +
                    524288
            ) shr 20
        ).coerceIn(0, 255)

        val bb = (
            (
                center +
                    ((b shl 8) - yQ8) * gain +
                    524288
            ) shr 20
        ).coerceIn(0, 255)

        return (
            rr shl 16
        ) or (
            gg shl 8
        ) or bb
    }

    /*
     * Most common Spot Color configuration:
     *
     * Background desaturation = 100%
     * Selected boost = 0%
     * Amount = 100%
     *
     * Fully selected pixels are passed through.
     * Fully rejected pixels become grayscale.
     * Feathered pixels receive partial chroma gain.
     */
    private fun processIsolation(
        pixels: IntArray,
        count: Int,
        hueMask: IntArray,
        saturationMask: IntArray,
        minimumActive: Boolean,
        invert: Boolean
    ) {

        val hueReciprocal = Reciprocals.hue

        val saturationReciprocal =
            Reciprocals.saturation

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

            val maximum = maxOf(r, g, b)
            val minimum = minOf(r, g, b)

            val chroma = maximum - minimum

            /*
             * Neutral input remains neutral regardless
             * of the selected color or gain.
             */
            if (chroma == 0) {

                i++
                continue
            }

            var selection = ONE

            if (minimumActive) {

                val saturation = (
                    chroma *
                        saturationReciprocal[maximum] +
                        32768
                ) ushr 16

                selection = saturationMask[
                    saturation.coerceAtMost(255)
                ]

                if (chroma < 6 && selection > 0) {

                    selection = (
                        selection *
                            lowChromaConfidence(chroma) +
                            HALF
                    ) ushr 12
                }
            }

            /*
             * Skip hue calculation when the saturation
             * confidence already rejects the pixel.
             */
            if (selection > 0) {

                val hue = hueIndex(
                    r,
                    g,
                    b,
                    maximum,
                    chroma,
                    hueReciprocal
                )

                selection = (
                    selection * hueMask[hue] + HALF
                ) ushr 12
            }

            if (invert) {
                selection = ONE - selection
            }

            /*
             * Full selection keeps exact source RGB.
             */
            if (selection == ONE) {

                i++
                continue
            }

            val rgb = if (selection == 0) {

                val gray = (
                    WR * r +
                        WG * g +
                        WB * b +
                        32768
                ) ushr 16

                gray * 0x00010101

            } else {

                applyChromaGain(
                    r,
                    g,
                    b,
                    maximum,
                    minimum,
                    selection
                )
            }

            pixels[i] = alpha or rgb

            i++
        }
    }

    /*
     * Advanced path:
     * - Partial background desaturation
     * - Selected color boost
     * - Partial effect Amount
     *
     * Gain construction:
     *
     * nonSelectedGain = 1 - desaturation
     * selectedGain = 1 + selectedBoost
     *
     * targetGain = lerp(
     *     nonSelectedGain,
     *     selectedGain,
     *     selection
     * )
     *
     * finalGain = lerp(1, targetGain, amount)
     *
     * Amount is fused into gain calculation before
     * gamut limiting.
     */
    private fun processAdvanced(
        pixels: IntArray,
        count: Int,
        hueMask: IntArray,
        saturationMask: IntArray,
        minimumActive: Boolean,
        invert: Boolean,
        backgroundGain: Int,
        selectedGain: Int
    ) {

        val hueReciprocal = Reciprocals.hue

        val saturationReciprocal =
            Reciprocals.saturation

        val gainDifference =
            selectedGain - backgroundGain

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

            val maximum = maxOf(r, g, b)
            val minimum = minOf(r, g, b)

            val chroma = maximum - minimum

            if (chroma == 0) {

                i++
                continue
            }

            var selection = ONE

            if (minimumActive) {

                val saturation = (
                    chroma *
                        saturationReciprocal[maximum] +
                        32768
                ) ushr 16

                selection = saturationMask[
                    saturation.coerceAtMost(255)
                ]

                if (chroma < 6 && selection > 0) {

                    selection = (
                        selection *
                            lowChromaConfidence(chroma) +
                            HALF
                    ) ushr 12
                }
            }

            if (selection > 0) {

                val hue = hueIndex(
                    r,
                    g,
                    b,
                    maximum,
                    chroma,
                    hueReciprocal
                )

                selection = (
                    selection * hueMask[hue] + HALF
                ) ushr 12
            }

            if (invert) {
                selection = ONE - selection
            }

            val gain = backgroundGain + (
                (
                    gainDifference * selection +
                        HALF
                ) ushr 12
            )

            if (gain == ONE) {

                i++
                continue
            }

            val rgb = applyChromaGain(
                r,
                g,
                b,
                maximum,
                minimum,
                gain
            )

            pixels[i] = alpha or rgb

            i++
        }
    }

    /*
     * Main shared preview/export implementation.
     *
     * Expected source:
     * CPU-readable ARGB_8888 sRGB layer bitmap.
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

        if (amount <= 0f) {
            return src
        }

        val desaturation = read(
            p,
            "desaturation",
            100f,
            0f,
            100f
        ) * 0.01f

        val selectedBoost = read(
            p,
            "selected_boost",
            0f,
            0f,
            100f
        ) * 0.01f

        if (
            desaturation <= 0f &&
            selectedBoost <= 0f
        ) {
            return src
        }

        val target =
            c["target_color"] ?: 0xFFFF0000.toInt()

        val targetR = (target ushr 16) and 255
        val targetG = (target ushr 8) and 255
        val targetB = target and 255

        val maximum = maxOf(
            targetR,
            targetG,
            targetB
        )

        val minimum = minOf(
            targetR,
            targetG,
            targetB
        )

        val targetChroma = maximum - minimum

        /*
         * Neutral target colors have no defined hue.
         *
         * Return the source rather than silently treating
         * black, gray or white as red.
         *
         * Target color alpha is ignored.
         */
        if (targetChroma == 0) {
            return src
        }

        val range = read(
            p,
            "range",
            18f,
            0f,
            180f
        )

        val feather = read(
            p,
            "feather",
            12f,
            0f,
            180f
        )

        val minimumSaturation = read(
            p,
            "minimum_saturation",
            8f,
            0f,
            100f
        ) * 0.01f

        val invert =
            b["invert_selection"] ?: false

        /*
         * Fuse Amount into endpoint chroma gains.
         */
        val backgroundGain =
            ONE - toWeight(
                desaturation * amount
            )

        val selectedGain =
            ONE + toWeight(
                selectedBoost * amount
            )

        if (
            backgroundGain == ONE &&
            selectedGain == ONE
        ) {
            return src
        }

        /*
         * All chromatic hues selected with no saturation
         * restriction and no boost.
         */
        if (
            range >= 180f &&
            minimumSaturation <= 0f &&
            !invert &&
            selectedGain == ONE
        ) {
            return src
        }

        val targetHue = hueIndex(
            targetR,
            targetG,
            targetB,
            maximum,
            targetChroma,
            Reciprocals.hue
        )

        val s = checkNotNull(scratchLocal.get())

        prepareHueMask(
            s,
            targetHue,
            range,
            feather
        )

        prepareSaturationMask(
            s,
            minimumSaturation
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

        val hueMask = s.hueMask
        val saturationMask = s.saturationMask

        val minimumActive =
            minimumSaturation > 0f

        val isolationMode =
            backgroundGain == 0 &&
                selectedGain == ONE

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

            if (isolationMode) {

                processIsolation(
                    pixels,
                    count,
                    hueMask,
                    saturationMask,
                    minimumActive,
                    invert
                )

            } else {

                processAdvanced(
                    pixels,
                    count,
                    hueMask,
                    saturationMask,
                    minimumActive,
                    invert,
                    backgroundGain,
                    selectedGain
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
