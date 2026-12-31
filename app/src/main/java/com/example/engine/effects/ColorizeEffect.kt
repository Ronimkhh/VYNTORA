package com.example.engine.effects

import android.graphics.Bitmap

internal object ColorizeEffect {

    private const val TILE_ROWS = 32

    private const val MODE_LIGHT_SHADE = 0
    private const val MODE_KEEP_BRIGHTNESS = 1

    /*
     * Encoded Rec.709 luma coefficients.
     */
    private const val YR = 0.2126f
    private const val YG = 0.7152f
    private const val YB = 0.0722f

    /*
     * Fixed-point Q16 approximations.
     *
     * Sum = 65536.
     */
    private const val WR = 13933
    private const val WG = 46871
    private const val WB = 4732

    /*
     * Four samples per encoded brightness step.
     *
     * 0..255 -> 0..1020.
     */
    private const val LUT_MAX = 1020
    private const val LUT_SIZE = LUT_MAX + 1

    /*
     * Q12 effect-strength interpolation.
     */
    private const val WEIGHT_SCALE = 4096
    private const val WEIGHT_HALF = 2048

    private class Scratch {

        var pixels = IntArray(0)

        /*
         * Packed RGB color reconstruction palette.
         */
        val colorLut = IntArray(LUT_SIZE)

        /*
         * Selected normalized RGB hue vector.
         */
        val hueVector = FloatArray(3)

        var cachedHue = Float.NaN
        var cachedSaturation = Float.NaN
        var cachedLightness = Float.NaN
        var cachedMode = -1

        var lutValid = false

        fun ensurePixels(required: Int): IntArray {

            if (pixels.size < required) {
                pixels = IntArray(required)
            }

            return pixels
        }
    }

    /*
     * Separate caches and reusable buffers for
     * simultaneous preview/export workers.
     */
    private val scratchLocal = object : ThreadLocal<Scratch>() {

        override fun initialValue(): Scratch = Scratch()
    }

    /*
     * Optional render-worker teardown.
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
     * Circular hue normalization.
     *
     * 0 degrees and 360 degrees produce identical colors.
     * Negative or unwrapped finite values are supported.
     */
    private fun readHue(
        p: Map<String, Float>
    ): Float {

        val raw = p["hue"] ?: 210f

        if (!raw.isFinite()) {
            return 210f
        }

        val normalized = raw % 360f

        return if (normalized < 0f) {
            normalized + 360f
        } else {
            normalized
        }
    }

    private fun toByte(
        value: Float
    ): Int {

        return (
            value * 255f + 0.5f
        ).toInt().coerceIn(0, 255)
    }

    private fun packRgb(
        r: Float,
        g: Float,
        b: Float
    ): Int {

        return (
            toByte(r) shl 16
        ) or (
            toByte(g) shl 8
        ) or toByte(b)
    }

    /*
     * Construct a full-chroma RGB hue vector.
     *
     * Hue ring:
     *
     *   0   Red
     *   60  Yellow
     *   120 Green
     *   180 Cyan
     *   240 Blue
     *   300 Magenta
     *
     * The vector has minimum component 0
     * and maximum component 1.
     *
     * Performed once during a LUT rebuild.
     * No per-pixel HSV/HSL hue conversion.
     */
    private fun buildHueVector(
        hue: Float,
        out: FloatArray
    ) {

        val h = hue / 60f

        val sector =
            h.toInt().coerceIn(0, 5)

        val f = (
            h - sector
        ).coerceIn(0f, 1f)

        when (sector) {

            0 -> {

                out[0] = 1f
                out[1] = f
                out[2] = 0f
            }

            1 -> {

                out[0] = 1f - f
                out[1] = 1f
                out[2] = 0f
            }

            2 -> {

                out[0] = 0f
                out[1] = 1f
                out[2] = f
            }

            3 -> {

                out[0] = 0f
                out[1] = 1f - f
                out[2] = 1f
            }

            4 -> {

                out[0] = f
                out[1] = 0f
                out[2] = 1f
            }

            else -> {

                out[0] = 1f
                out[1] = 0f
                out[2] = 1f - f
            }
        }
    }

    /*
     * Independent HSL-style lightness adjustment.
     *
     * Negative:
     *   Scale toward black.
     *
     * Positive:
     *   Interpolate toward white.
     *
     * -1 = black
     *  0 = original tone
     * +1 = white
     *
     * Monotonic for all supported parameters.
     */
    private fun adjustLightness(
        tone: Float,
        adjustment: Float
    ): Float {

        return when {

            adjustment > 0f -> {

                tone + (1f - tone) * adjustment
            }

            adjustment < 0f -> {

                tone * (1f + adjustment)
            }

            else -> {

                tone
            }
        }
    }

    /*
     * MODE 0 — LIGHT AND SHADE
     *
     * Input HSL lightness:
     *
     * L = (maxRGB + minRGB) / 2
     *
     * Output HSL reconstruction:
     *
     * C = (1 - abs(2L - 1)) * saturation
     * m = L - C / 2
     *
     * RGB = hueVector * C + m
     *
     * Original hue is replaced completely at
     * full Colorize Amount.
     *
     * Saturation = 0 produces neutral HSL grayscale.
     */
    private fun buildLightShadeLut(
        s: Scratch,
        saturation: Float,
        lightness: Float
    ) {

        val lut = s.colorLut

        val hr = s.hueVector[0]
        val hg = s.hueVector[1]
        val hb = s.hueVector[2]

        /*
         * Source HSL lightness only produces
         * even indices in the quarter-step LUT.
         *
         * Build those 511 entries only.
         */
        var i = 0

        while (i <= LUT_MAX) {

            val original =
                i.toFloat() / LUT_MAX.toFloat()

            val l = adjustLightness(
                original,
                lightness
            ).coerceIn(0f, 1f)

            val chroma = (
                1f - kotlin.math.abs(2f * l - 1f)
            ) * saturation

            val offset = l - chroma * 0.5f

            val r = offset + hr * chroma
            val g = offset + hg * chroma
            val b = offset + hb * chroma

            lut[i] = packRgb(
                r,
                g,
                b
            )

            i += 2
        }
    }

    /*
     * MODE 1 — KEEP BRIGHTNESS
     *
     * Start with a normalized full-chroma hue vector H.
     *
     * Compute its encoded Rec.709 luma:
     *
     * hueY = dot(H, lumaWeights)
     *
     * Remove the luma component:
     *
     * D = H - hueY
     *
     * Therefore:
     *
     * dot(D, lumaWeights) = 0
     *
     * New RGB at a desired encoded luma Y:
     *
     * RGB = Y + D * chroma
     *
     * Compute maximum chroma available inside the
     * RGB gamut before applying saturation.
     *
     * No individual RGB channel clipping is required
     * except final floating-point rounding protection.
     *
     * This preserves selected hue direction and
     * target encoded luma.
     */
    private fun buildKeepBrightnessLut(
        s: Scratch,
        saturation: Float,
        lightness: Float
    ) {

        val lut = s.colorLut

        val hr = s.hueVector[0]
        val hg = s.hueVector[1]
        val hb = s.hueVector[2]

        val hueY =
            YR * hr +
            YG * hg +
            YB * hb

        val dr = hr - hueY
        val dg = hg - hueY
        val db = hb - hueY

        /*
         * Since min(H) = 0 and max(H) = 1:
         *
         * min(D) = -hueY
         * max(D) = 1 - hueY
         *
         * Both bounds remain positive for valid
         * hue vectors and positive luma weights.
         */
        val inverseLower = 1f /
            hueY.coerceAtLeast(0.000001f)

        val inverseUpper = 1f /
            (1f - hueY).coerceAtLeast(0.000001f)

        var i = 0

        while (i <= LUT_MAX) {

            val original =
                i.toFloat() / LUT_MAX.toFloat()

            val y = adjustLightness(
                original,
                lightness
            ).coerceIn(0f, 1f)

            /*
             * Maximum in-gamut displacement toward
             * the lower and upper channel boundaries.
             */
            val lowerLimit =
                y * inverseLower

            val upperLimit =
                (1f - y) * inverseUpper

            val availableChroma =
                minOf(lowerLimit, upperLimit)
                    .coerceAtLeast(0f)

            val chroma =
                availableChroma * saturation

            val r = y + dr * chroma
            val g = y + dg * chroma
            val b = y + db * chroma

            lut[i] = packRgb(
                r,
                g,
                b
            )

            i++
        }
    }

    /*
     * Rebuild color reconstruction LUT only if a
     * parameter changes the actual color mapping.
     *
     * Colorize Amount is intentionally excluded.
     */
    private fun prepareLut(
        s: Scratch,
        hue: Float,
        saturation: Float,
        lightness: Float,
        mode: Int
    ) {

        /*
         * Hue does not affect output when saturation is zero.
         */
        val effectiveHue = if (saturation > 0f) {
            hue
        } else {
            0f
        }

        if (
            s.lutValid &&
            s.cachedHue == effectiveHue &&
            s.cachedSaturation == saturation &&
            s.cachedLightness == lightness &&
            s.cachedMode == mode
        ) {
            return
        }

        /*
         * Extreme lightness settings produce a constant
         * target independent of the source tone.
         */
        when {

            lightness <= -1f -> {

                s.colorLut.fill(0x000000)
            }

            lightness >= 1f -> {

                s.colorLut.fill(0xFFFFFF)
            }

            else -> {

                buildHueVector(
                    effectiveHue,
                    s.hueVector
                )

                if (mode == MODE_KEEP_BRIGHTNESS) {

                    buildKeepBrightnessLut(
                        s,
                        saturation,
                        lightness
                    )

                } else {

                    buildLightShadeLut(
                        s,
                        saturation,
                        lightness
                    )
                }
            }
        }

        s.cachedHue = effectiveHue
        s.cachedSaturation = saturation
        s.cachedLightness = lightness
        s.cachedMode = mode

        s.lutValid = true
    }

    /*
     * Fast HSL-lightness color reconstruction.
     *
     * For byte RGB:
     *
     * L = (maximum + minimum) / 2
     *
     * LUT index = L * 4
     *           = (maximum + minimum) * 2
     *
     * All valid indices are even:
     * 0, 2, 4, ... 1020.
     */
    private fun processLightShadeFull(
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

                val maximum = maxOf(r, g, b)
                val minimum = minOf(r, g, b)

                val index =
                    (maximum + minimum) shl 1

                pixels[i] =
                    alpha or lut[index]
            }

            i++
        }
    }

    /*
     * Fast brightness-preserving reconstruction.
     *
     * Rounded Q16 luma is converted to a quarter-step
     * lookup table index.
     */
    private fun processBrightnessFull(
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

                val index =
                    (y + 8192) ushr 14

                pixels[i] =
                    alpha or lut[index]
            }

            i++
        }
    }

    /*
     * Q12 interpolation between source and
     * reconstructed color.
     *
     * Maximum channel accumulator:
     * 255 * 4096 + 2048 = 1,046,528
     *
     * Safe in a signed Int.
     */
    private fun mixRgb(
        r: Int,
        g: Int,
        b: Int,
        target: Int,
        originalWeight: Int,
        effectWeight: Int
    ): Int {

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

        return (
            rr shl 16
        ) or (
            gg shl 8
        ) or bb
    }

    /*
     * Partial-strength HSL Light and Shade mode.
     */
    private fun processLightShadePartial(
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

                val maximum = maxOf(r, g, b)
                val minimum = minOf(r, g, b)

                val index =
                    (maximum + minimum) shl 1

                val rgb = mixRgb(
                    r,
                    g,
                    b,
                    lut[index],
                    originalWeight,
                    effectWeight
                )

                pixels[i] = alpha or rgb
            }

            i++
        }
    }

    /*
     * Partial-strength Keep Brightness mode.
     */
    private fun processBrightnessPartial(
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

                val rgb = mixRgb(
                    r,
                    g,
                    b,
                    lut[index],
                    originalWeight,
                    effectWeight
                )

                pixels[i] = alpha or rgb
            }

            i++
        }
    }

    /*
     * Main shared preview/export implementation.
     *
     * Expected source:
     * CPU-readable ARGB_8888 sRGB layer bitmap.
     *
     * Source ownership remains with the renderer.
     * Never mutate or recycle src.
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

        val effectWeight = (
            amount * WEIGHT_SCALE + 0.5f
        ).toInt().coerceIn(
            0,
            WEIGHT_SCALE
        )

        /*
         * Exact bypass for zero or sub-quantization
         * effect strength.
         */
        if (effectWeight == 0) {
            return src
        }

        val saturation = read(
            p,
            "saturation",
            100f,
            0f,
            100f
        ) * 0.01f

        val lightness = read(
            p,
            "lightness",
            0f,
            -100f,
            100f
        ) * 0.01f

        val mode = if (
            read(
                p,
                "mode",
                0f,
                0f,
                1f
            ) >= 0.5f
        ) {
            MODE_KEEP_BRIGHTNESS
        } else {
            MODE_LIGHT_SHADE
        }

        val hue = if (saturation > 0f) {
            readHue(p)
        } else {
            0f
        }

        val s = checkNotNull(scratchLocal.get())

        prepareLut(
            s,
            hue,
            saturation,
            lightness,
            mode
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

        val lut = s.colorLut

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
             * the per-pixel loops.
             */
            when {

                mode == MODE_KEEP_BRIGHTNESS &&
                    fullAmount -> {

                    processBrightnessFull(
                        pixels,
                        count,
                        lut
                    )
                }

                mode == MODE_KEEP_BRIGHTNESS -> {

                    processBrightnessPartial(
                        pixels,
                        count,
                        lut,
                        effectWeight
                    )
                }

                fullAmount -> {

                    processLightShadeFull(
                        pixels,
                        count,
                        lut
                    )
                }

                else -> {

                    processLightShadePartial(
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
