package com.example.engine.effects

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal object ReplaceColorEffect {

    // ------------------------------------------------------------
    // Processing constants
    // ------------------------------------------------------------

    private const val TILE_ROWS = 32

    private const val HUE_SIZE = 1536
    private const val HUE_HALF = 768

    private const val ONE = 4096
    private const val HALF = 2048

    private const val LUMA_SIZE = 1021

    private const val DEFAULT_SOURCE = -65536
    private const val DEFAULT_REPLACEMENT = -16776961

    private const val RGB_MASK = 0x00FFFFFF
    private const val ALPHA_MASK = -0x1000000

    /*
     * Rec.709 encoded RGB luma approximation.
     *
     * R = 0.2126
     * G = 0.7152
     * B = 0.0722
     *
     * Q16 coefficients sum to exactly 65536.
     */

    private const val Y_R = 13933
    private const val Y_G = 46871
    private const val Y_B = 4732

    // ------------------------------------------------------------
    // Immutable reciprocal lookup tables
    // ------------------------------------------------------------

    /*
     * Eliminates integer division from the per-pixel hue calculation.
     */

    private val hueReciprocal = IntArray(256).also { lut ->
        for (i in 1..255) {
            lut[i] = ((256 shl 16) + i / 2) / i
        }
    }

    /*
     * HSV saturation:
     *
     * saturation = chroma / maximumRGB
     */

    private val saturationReciprocal = IntArray(256).also { lut ->
        for (i in 1..255) {
            lut[i] = ((255 shl 16) + i / 2) / i
        }
    }

    /*
     * Suppress unstable hue estimates near neutral colors.
     *
     * Low absolute RGB chroma often contains compression noise
     * instead of reliable color information.
     */

    private val chromaConfidence = IntArray(256).also { lut ->

        for (i in lut.indices) {

            val x = (i / 6f).coerceIn(0f, 1f)

            lut[i] = (
                x * x * (3f - 2f * x) * ONE + 0.5f
            ).toInt()
        }
    }

    // ------------------------------------------------------------
    // Thread-local scratch memory
    // ------------------------------------------------------------

    private class Scratch {

        var pixels = IntArray(0)

        /*
         * Selection lookup tables.
         *
         * All masks use Q12:
         * 0    = no selection
         * 4096 = fully selected
         */

        val hueMask = IntArray(HUE_SIZE)

        val saturationMask = IntArray(256)

        val brightnessMask = IntArray(256)

        /*
         * Replacement RGB lookup.
         *
         * Quarter-step luma resolution:
         * 0.00 ... 255.00
         */

        val replacementLut = IntArray(LUMA_SIZE)

        // Hue mask cache.

        var lastSourceHue = -1
        var lastTolerance = Float.NaN
        var lastFeather = Float.NaN

        // Saturation mask cache.

        var lastSourceSaturation = -1
        var lastMinimumSaturation = Float.NaN
        var lastMatchSaturation = false
        var lastSaturationTolerance = Float.NaN

        // Brightness mask cache.

        var lastSourceBrightness = -1
        var lastBrightnessTolerance = Float.NaN

        // Replacement LUT cache.

        var lastReplacementRgb = -1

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
     * Call from the relevant render worker when that worker
     * is permanently released, not after every frame.
     */

    fun releaseCurrentThread() {
        scratchLocal.remove()
    }

    // ------------------------------------------------------------
    // Public processor
    // ------------------------------------------------------------

    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        c: Map<String, Int>,
        b: Map<String, Boolean>
    ): Bitmap {

        val strength = readFloat(
            p,
            "strength",
            1f,
            0f,
            1f
        )

        val strengthQ = (strength * ONE + 0.5f).toInt()

        // Identity fast path.

        if (strengthQ <= 0) {
            return src
        }

        val sourceRgb = (
            c["source_color"] ?: DEFAULT_SOURCE
        ) and RGB_MASK

        val replacementRgb = (
            c["replacement_color"] ?: DEFAULT_REPLACEMENT
        ) and RGB_MASK

        val tolerance = readFloat(
            p,
            "tolerance",
            18f,
            0f,
            180f
        )

        val feather = readFloat(
            p,
            "feather",
            15f,
            0f,
            180f
        )

        val minimumSaturation = readFloat(
            p,
            "minimum_saturation",
            8f,
            0f,
            100f
        )

        val matchSaturation =
            b["match_saturation"] ?: false

        val saturationTolerance = readFloat(
            p,
            "saturation_tolerance",
            35f,
            0f,
            100f
        )

        val matchBrightness =
            b["match_brightness"] ?: false

        val brightnessTolerance = readFloat(
            p,
            "brightness_tolerance",
            40f,
            0f,
            100f
        )

        val keepBrightness =
            b["keep_brightness"] ?: true

        // --------------------------------------------------------
        // Analyze source selection color once per frame
        // --------------------------------------------------------

        val sr = (sourceRgb ushr 16) and 255
        val sg = (sourceRgb ushr 8) and 255
        val sb = sourceRgb and 255

        val sourceMax = max(sr, max(sg, sb))
        val sourceMin = min(sr, min(sg, sb))

        val sourceChroma = sourceMax - sourceMin

        /*
         * Neutral colors have no stable hue.
         *
         * Use a separate neutral-color selection path for
         * black, white, gray and extremely low-chroma samples.
         */

        val neutralSource = sourceChroma <= 2

        val sourceHue = if (!neutralSource) {

            hueIndex(
                sr,
                sg,
                sb,
                sourceMax,
                sourceChroma
            )

        } else {
            0
        }

        val sourceSaturation = if (
            sourceMax > 0 && !neutralSource
        ) {

            saturationByte(
                sourceChroma,
                sourceMax
            )

        } else {
            0
        }

        val sourceBrightness = (
            sr * Y_R +
            sg * Y_G +
            sb * Y_B +
            32768
        ) ushr 16

        val scratch = checkNotNull(scratchLocal.get())

        // --------------------------------------------------------
        // Prepare cached lookup tables
        // --------------------------------------------------------

        if (!neutralSource) {

            ensureHueMask(
                scratch,
                sourceHue,
                tolerance,
                feather
            )

            ensureSaturationMask(
                scratch,
                sourceSaturation,
                minimumSaturation,
                matchSaturation,
                saturationTolerance
            )
        }

        /*
         * Neutral selection always checks brightness.
         *
         * This prevents a black source sample from matching
         * every white and gray area indiscriminately.
         */

        val useBrightnessMask =
            matchBrightness || neutralSource

        if (useBrightnessMask) {

            ensureBrightnessMask(
                scratch,
                sourceBrightness,
                brightnessTolerance
            )
        }

        if (keepBrightness) {

            ensureReplacementLut(
                scratch,
                replacementRgb
            )
        }

        // --------------------------------------------------------
        // Output bitmap
        // --------------------------------------------------------

        val width = src.width
        val height = src.height

        val rowsPerTile = min(TILE_ROWS, height)

        scratch.ensurePixelCapacity(
            width * rowsPerTile
        )

        val pixels = scratch.pixels

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        // Cache references outside the hot loop.

        val hueMask = scratch.hueMask

        val saturationMask = scratch.saturationMask

        val brightnessMask = scratch.brightnessMask

        val replacementLut = scratch.replacementLut

        val confidenceLut = chromaConfidence

        /*
         * A neutral source uses saturation tolerance to determine
         * how far selection may extend into colored pixels.
         *
         * When Match Saturation is disabled, use a conservative
         * neutral range instead of selecting highly colored areas.
         */

        val neutralSaturationLimit = if (matchSaturation) {

            saturationTolerance * 2.55f

        } else {

            16f
        }

        val neutralSaturationEnd = min(
            255f,
            neutralSaturationLimit + 20f
        )

        /*
         * Reuse the saturation LUT for neutral selection.
         *
         * Invalidate the chromatic saturation cache afterward
         * so switching source colors remains correct.
         */

        if (neutralSource) {

            buildNeutralSaturationMask(
                saturationMask,
                neutralSaturationLimit,
                neutralSaturationEnd
            )

            scratch.lastSourceSaturation = -1
        }

        // --------------------------------------------------------
        // Single-pass tiled processing
        // --------------------------------------------------------

        try {

            var tileY = 0

            while (tileY < height) {

                val rows = min(
                    rowsPerTile,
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

                    // Fully transparent pixels need no work.

                    if (alpha == 0) {
                        continue
                    }

                    val r = (color ushr 16) and 255
                    val g = (color ushr 8) and 255
                    val blue = color and 255

                    val maxRgb = max(r, max(g, blue))
                    val minRgb = min(r, min(g, blue))

                    val chroma = maxRgb - minRgb

                    var selection: Int

                    // ------------------------------------------------
                    // Chromatic color selection
                    // ------------------------------------------------

                    if (!neutralSource) {

                        if (chroma == 0) {
                            continue
                        }

                        val hue = hueIndex(
                            r,
                            g,
                            blue,
                            maxRgb,
                            chroma
                        )

                        selection = hueMask[hue]

                        /*
                         * Most non-matching pixels exit here.
                         */

                        if (selection == 0) {
                            continue
                        }

                        val saturation = saturationByte(
                            chroma,
                            maxRgb
                        )

                        val satWeight =
                            saturationMask[saturation]

                        if (satWeight == 0) {
                            continue
                        }

                        if (satWeight != ONE) {

                            selection = multiplyQ12(
                                selection,
                                satWeight
                            )
                        }

                        /*
                         * Protect almost-neutral pixels from
                         * unstable hue noise.
                         */

                        if (chroma < 6) {

                            selection = multiplyQ12(
                                selection,
                                confidenceLut[chroma]
                            )
                        }

                    } else {

                        // --------------------------------------------
                        // Neutral color selection
                        // --------------------------------------------

                        val saturation = if (maxRgb == 0) {

                            0

                        } else {

                            saturationByte(
                                chroma,
                                maxRgb
                            )
                        }

                        selection = saturationMask[saturation]

                        if (selection == 0) {
                            continue
                        }
                    }

                    if (selection == 0) {
                        continue
                    }

                    // ------------------------------------------------
                    // Calculate luma only when required
                    // ------------------------------------------------

                    val lumaQ16 = if (
                        keepBrightness || useBrightnessMask
                    ) {

                        r * Y_R +
                        g * Y_G +
                        blue * Y_B

                    } else {

                        0
                    }

                    // Optional brightness similarity selection.

                    if (useBrightnessMask) {

                        val brightness = (
                            lumaQ16 + 32768
                        ) ushr 16

                        val brightnessWeight =
                            brightnessMask[brightness]

                        if (brightnessWeight == 0) {
                            continue
                        }

                        if (brightnessWeight != ONE) {

                            selection = multiplyQ12(
                                selection,
                                brightnessWeight
                            )
                        }
                    }

                    // Global replacement strength.

                    if (strengthQ != ONE) {

                        selection = multiplyQ12(
                            selection,
                            strengthQ
                        )
                    }

                    if (selection <= 0) {
                        continue
                    }

                    // ------------------------------------------------
                    // Replace selected color
                    // ------------------------------------------------

                    val targetRgb = if (keepBrightness) {

                        /*
                         * Quarter-step Rec.709 luma index.
                         *
                         * Valid range: 0..1020
                         */

                        val lutIndex = (
                            lumaQ16 + 8192
                        ) ushr 14

                        replacementLut[lutIndex]

                    } else {

                        /*
                         * Exact replacement RGB, regardless of
                         * original brightness.
                         */

                        replacementRgb
                    }

                    // Full-weight fast path.

                    if (selection >= ONE) {

                        pixels[index] = alpha or targetRgb

                        continue
                    }

                    // ------------------------------------------------
                    // Smooth fixed-point color blending
                    // ------------------------------------------------

                    val targetR = (
                        targetRgb ushr 16
                    ) and 255

                    val targetG = (
                        targetRgb ushr 8
                    ) and 255

                    val targetB = targetRgb and 255

                    val inverse = ONE - selection

                    val outR = (
                        r * inverse +
                        targetR * selection +
                        HALF
                    ) ushr 12

                    val outG = (
                        g * inverse +
                        targetG * selection +
                        HALF
                    ) ushr 12

                    val outB = (
                        blue * inverse +
                        targetB * selection +
                        HALF
                    ) ushr 12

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

            /*
             * Only release the newly allocated output.
             * Never recycle or mutate the source.
             */

            output.recycle()

            throw error
        }
    }

    // ------------------------------------------------------------
    // Cached circular hue selection
    // ------------------------------------------------------------

    private fun ensureHueMask(
        scratch: Scratch,
        sourceHue: Int,
        tolerance: Float,
        feather: Float
    ) {

        if (
            scratch.lastSourceHue == sourceHue &&
            scratch.lastTolerance == tolerance &&
            scratch.lastFeather == feather
        ) {
            return
        }

        val lut = scratch.hueMask

        val inner = tolerance * HUE_SIZE / 360f

        val transition = feather * HUE_SIZE / 360f

        if (inner >= HUE_HALF) {

            lut.fill(ONE)

        } else {

            for (i in lut.indices) {

                val rawDistance = abs(i - sourceHue)

                /*
                 * Circular distance:
                 * 359 degrees and 1 degree are close neighbors.
                 */

                val distance = min(
                    rawDistance,
                    HUE_SIZE - rawDistance
                ).toFloat()

                lut[i] = fallingMask(
                    distance,
                    inner,
                    transition
                )
            }
        }

        scratch.lastSourceHue = sourceHue
        scratch.lastTolerance = tolerance
        scratch.lastFeather = feather
    }

    // ------------------------------------------------------------
    // Saturation selection and low-saturation protection
    // ------------------------------------------------------------

    private fun ensureSaturationMask(
        scratch: Scratch,
        sourceSaturation: Int,
        minimumSaturation: Float,
        matchSaturation: Boolean,
        saturationTolerance: Float
    ) {

        if (
            scratch.lastSourceSaturation == sourceSaturation &&
            scratch.lastMinimumSaturation == minimumSaturation &&
            scratch.lastMatchSaturation == matchSaturation &&
            scratch.lastSaturationTolerance == saturationTolerance
        ) {
            return
        }

        val lut = scratch.saturationMask

        val minimum = minimumSaturation * 2.55f

        val upper = min(
            255f,
            minimum + 20f
        )

        val matchRange = saturationTolerance * 2.55f

        for (i in lut.indices) {

            val value = i.toFloat()

            val confidence = when {

                minimumSaturation <= 0f -> ONE

                value >= upper -> ONE

                value <= minimum -> 0

                else -> {

                    smoothQ12(
                        (value - minimum) /
                            (upper - minimum)
                    )
                }
            }

            val similarity = if (matchSaturation) {

                fallingMask(
                    abs(i - sourceSaturation).toFloat(),
                    matchRange,
                    20f
                )

            } else {

                ONE
            }

            lut[i] = multiplyQ12(
                confidence,
                similarity
            )
        }

        scratch.lastSourceSaturation = sourceSaturation

        scratch.lastMinimumSaturation = minimumSaturation

        scratch.lastMatchSaturation = matchSaturation

        scratch.lastSaturationTolerance = saturationTolerance
    }

    // ------------------------------------------------------------
    // Neutral source selection
    // ------------------------------------------------------------

    private fun buildNeutralSaturationMask(
        lut: IntArray,
        limit: Float,
        end: Float
    ) {

        val transition = max(
            0f,
            end - limit
        )

        for (i in lut.indices) {

            lut[i] = fallingMask(
                i.toFloat(),
                limit,
                transition
            )
        }
    }

    // ------------------------------------------------------------
    // Brightness similarity mask
    // ------------------------------------------------------------

    private fun ensureBrightnessMask(
        scratch: Scratch,
        sourceBrightness: Int,
        brightnessTolerance: Float
    ) {

        if (
            scratch.lastSourceBrightness == sourceBrightness &&
            scratch.lastBrightnessTolerance == brightnessTolerance
        ) {
            return
        }

        val lut = scratch.brightnessMask

        val range = brightnessTolerance * 2.55f

        for (i in lut.indices) {

            val distance = abs(
                i - sourceBrightness
            ).toFloat()

            lut[i] = fallingMask(
                distance,
                range,
                20f
            )
        }

        scratch.lastSourceBrightness = sourceBrightness

        scratch.lastBrightnessTolerance = brightnessTolerance
    }

    // ------------------------------------------------------------
    // Brightness-preserving replacement LUT
    // ------------------------------------------------------------

    private fun ensureReplacementLut(
        scratch: Scratch,
        replacementRgb: Int
    ) {

        if (
            scratch.lastReplacementRgb == replacementRgb
        ) {
            return
        }

        val lut = scratch.replacementLut

        val r = (
            (replacementRgb ushr 16) and 255
        ) / 255f

        val g = (
            (replacementRgb ushr 8) and 255
        ) / 255f

        val b = (
            replacementRgb and 255
        ) / 255f

        val targetY =
            r * 0.2126f +
            g * 0.7152f +
            b * 0.0722f

        /*
         * Neutral replacement colors produce neutral grayscale
         * when Keep Brightness is enabled.
         *
         * Black target + preserved brightness cannot produce
         * pure black for a bright source without violating
         * the preservation constraint.
         */

        val neutralReplacement =
            max(r, max(g, b)) -
                min(r, min(g, b)) < 0.000001f

        if (neutralReplacement) {

            for (i in lut.indices) {

                val gray = (
                    i * 0.25f + 0.5f
                ).toInt().coerceIn(0, 255)

                lut[i] =
                    (gray shl 16) or
                    (gray shl 8) or
                    gray
            }

            scratch.lastReplacementRgb = replacementRgb

            return
        }

        /*
         * Construct a zero-luma chroma direction.
         *
         * For any scalar k:
         *
         * RGB = Y + k * D
         *
         * Rec.709 luma remains Y before final quantization.
         */

        val dr = r - targetY
        val dg = g - targetY
        val db = b - targetY

        val positive = max(
            dr,
            max(dg, db)
        )

        val negative = -min(
            dr,
            min(dg, db)
        )

        val inverseTargetY = 1f / targetY

        val inversePositive = if (positive > 0f) {

            1f / positive

        } else {

            Float.POSITIVE_INFINITY
        }

        val inverseNegative = if (negative > 0f) {

            1f / negative

        } else {

            Float.POSITIVE_INFINITY
        }

        for (i in lut.indices) {

            if (i == 0) {

                lut[i] = 0

                continue
            }

            if (i == LUMA_SIZE - 1) {

                lut[i] = RGB_MASK

                continue
            }

            val y = i / 1020f

            /*
             * Scale replacement color to the original brightness.
             *
             * Darker regions keep their shadow detail.
             * Brighter regions compress chroma uniformly if
             * the requested RGB would exceed the display gamut.
             */

            val desiredScale = y * inverseTargetY

            val upperLimit =
                (1f - y) * inversePositive

            val lowerLimit =
                y * inverseNegative

            val safeScale = min(
                desiredScale,
                min(upperLimit, lowerLimit)
            )

            val outR = byteFromUnit(
                y + dr * safeScale
            )

            val outG = byteFromUnit(
                y + dg * safeScale
            )

            val outB = byteFromUnit(
                y + db * safeScale
            )

            lut[i] =
                (outR shl 16) or
                (outG shl 8) or
                outB
        }

        scratch.lastReplacementRgb = replacementRgb
    }

    // ------------------------------------------------------------
    // Integer hue conversion
    // ------------------------------------------------------------

    private fun hueIndex(
        r: Int,
        g: Int,
        b: Int,
        maximum: Int,
        chroma: Int
    ): Int {

        /*
         * Hue sectors:
         *
         * Red     = 0
         * Yellow  = 256
         * Green   = 512
         * Cyan    = 768
         * Blue    = 1024
         * Magenta = 1280
         */

        val base: Int

        val numerator: Int

        when (maximum) {

            r -> {

                base = 0

                numerator = g - b
            }

            g -> {

                base = 512

                numerator = b - r
            }

            else -> {

                base = 1024

                numerator = r - g
            }
        }

        val product =
            numerator * hueReciprocal[chroma]

        val offset = if (product >= 0) {

            (product + 32768) shr 16

        } else {

            -((-product + 32768) shr 16)
        }

        val hue = base + offset

        return when {

            hue < 0 -> hue + HUE_SIZE

            hue >= HUE_SIZE -> hue - HUE_SIZE

            else -> hue
        }
    }

    // ------------------------------------------------------------
    // Fixed-point helpers
    // ------------------------------------------------------------

    private fun saturationByte(
        chroma: Int,
        maximum: Int
    ): Int {

        return (
            chroma * saturationReciprocal[maximum] +
            32768
        ) ushr 16
    }

    private fun multiplyQ12(
        a: Int,
        b: Int
    ): Int {

        return (
            a * b + HALF
        ) ushr 12
    }

    private fun smoothQ12(
        input: Float
    ): Int {

        val t = input.coerceIn(
            0f,
            1f
        )

        return (
            t * t *
                (3f - 2f * t) *
                ONE + 0.5f
        ).toInt()
    }

    /*
     * Full selection inside the tolerance radius.
     *
     * Cubic smoothstep transition outside the radius.
     * No discontinuity at the feather boundaries.
     */

    private fun fallingMask(
        distance: Float,
        inner: Float,
        transition: Float
    ): Int {

        if (distance <= inner) {
            return ONE
        }

        if (
            transition <= 0f ||
            distance >= inner + transition
        ) {
            return 0
        }

        return ONE - smoothQ12(
            (distance - inner) / transition
        )
    }

    private fun byteFromUnit(
        value: Float
    ): Int {

        return (
            value * 255f + 0.5f
        ).toInt().coerceIn(0, 255)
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
