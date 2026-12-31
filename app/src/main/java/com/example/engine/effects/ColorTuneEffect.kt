package com.example.engine.effects

import android.graphics.Bitmap

internal object ColorTuneEffect {

    private const val TILE_ROWS = 32

    /*
     * Quarter-step encoded luma resolution.
     * Valid LUT indexes: 0..1020
     */
    private const val LUT_MAX = 1020
    private const val LUT_SIZE = LUT_MAX + 1

    /*
     * Maximum color displacement:
     * Amount 100 -> 127.5 encoded RGB units.
     *
     * Maximum level displacement:
     * Level +/-100 -> +/-102 encoded RGB units.
     */
    private const val COLOR_SCALE = 1.275f
    private const val LEVEL_SCALE = 1.02f

    private const val LUMA_R = 0.2126f
    private const val LUMA_B = 0.0722f

    /*
     * Fixed-point Rec.709 encoded-luma coefficients.
     * Sum = 65536
     */
    private const val WR = 13933
    private const val WG = 46871
    private const val WB = 4732

    private class Scratch {

        var pixels = IntArray(0)

        /*
         * Three correction LUTs.
         */
        val redLut = FloatArray(LUT_SIZE)
        val greenLut = FloatArray(LUT_SIZE)
        val blueLut = FloatArray(LUT_SIZE)

        /*
         * Three color wheels, each containing an RGB vector.
         */
        val wheels = FloatArray(9)

        /*
         * Parameters:
         *
         * 0  Shadows hue
         * 1  Shadows amount
         * 2  Shadows level
         * 3  Midtones hue
         * 4  Midtones amount
         * 5  Midtones level
         * 6  Highlights hue
         * 7  Highlights amount
         * 8  Highlights level
         * 9  Balance
         * 10 Softness
         */
        val current = FloatArray(11)
        val cached = FloatArray(11)

        var cachedPreserve = false
        var lutValid = false

        fun ensurePixels(required: Int): IntArray {

            if (pixels.size < required) {
                pixels = IntArray(required)
            }

            return pixels
        }
    }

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
     * Circular hue normalization.
     *
     * 360 degrees = 0 degrees.
     * Negative or unwrapped finite angles are also accepted.
     */
    private fun hue(
        p: Map<String, Float>,
        key: String,
        default: Float
    ): Float {

        val raw = p[key] ?: default

        if (!raw.isFinite()) {
            return default
        }

        val result = raw % 360f

        return if (result < 0f) {
            result + 360f
        } else {
            result
        }
    }

    private fun luma(
        r: Float,
        g: Float,
        b: Float
    ): Float {
        return g +
            (r - g) * LUMA_R +
            (b - g) * LUMA_B
    }

    private fun smoothStep(
        edge0: Float,
        edge1: Float,
        value: Float
    ): Float {

        val t = ((value - edge0) / (edge1 - edge0))
            .coerceIn(0f, 1f)

        return t * t * (3f - 2f * t)
    }

    private fun toByte(value: Float): Int {
        return (value + 0.5f).toInt().coerceIn(0, 255)
    }

    /*
     * Convert a color-wheel hue and radial amount into
     * an RGB correction vector.
     *
     * Hue wheel:
     *
     *   0   Red
     *   60  Yellow
     *   120 Green
     *   180 Cyan
     *   240 Blue
     *   300 Magenta
     *
     * Uses continuous piecewise-linear interpolation
     * around the HSV hue ring.
     *
     * No HSV conversion is performed per image pixel.
     *
     * Preserve mode removes the wheel's luma component,
     * but intentionally retains user-controlled Level.
     */
    private fun buildWheel(
        hue: Float,
        amount: Float,
        level: Float,
        preserve: Boolean,
        dst: FloatArray,
        offset: Int
    ) {

        val levelOffset = level * LEVEL_SCALE

        if (amount <= 0f) {

            dst[offset] = levelOffset
            dst[offset + 1] = levelOffset
            dst[offset + 2] = levelOffset

            return
        }

        val h = hue / 60f

        val sector = h.toInt().coerceIn(0, 5)
        val fraction = (h - sector).coerceIn(0f, 1f)

        val r: Float
        val g: Float
        val b: Float

        when (sector) {

            0 -> {
                r = 1f
                g = fraction
                b = 0f
            }

            1 -> {
                r = 1f - fraction
                g = 1f
                b = 0f
            }

            2 -> {
                r = 0f
                g = 1f
                b = fraction
            }

            3 -> {
                r = 0f
                g = 1f - fraction
                b = 1f
            }

            4 -> {
                r = fraction
                g = 0f
                b = 1f
            }

            else -> {
                r = 1f
                g = 0f
                b = 1f - fraction
            }
        }

        /*
         * Preserve ON:
         * Remove encoded luma so the wheel modifies chroma
         * without intentionally modifying brightness.
         *
         * Preserve OFF:
         * Use the hue ring's neutral midpoint.
         * Color selection may then affect brightness.
         */
        val neutral = if (preserve) {
            luma(r, g, b)
        } else {
            0.5f
        }

        val strength = amount * COLOR_SCALE

        dst[offset] =
            (r - neutral) * strength + levelOffset

        dst[offset + 1] =
            (g - neutral) * strength + levelOffset

        dst[offset + 2] =
            (b - neutral) * strength + levelOffset
    }

    private fun needsRebuild(
        s: Scratch,
        preserve: Boolean
    ): Boolean {

        if (!s.lutValid || s.cachedPreserve != preserve) {
            return true
        }

        var i = 0

        while (i < s.current.size) {

            if (s.current[i] != s.cached[i]) {
                return true
            }

            i++
        }

        return false
    }

    /*
     * Combine all three color wheels into a single
     * original-luma-indexed RGB correction LUT.
     *
     * The correction tables contain both chroma and level.
     *
     * Shadow, midtone and highlight weights always form
     * a smooth partition of the tonal range.
     */
    private fun buildLut(
        s: Scratch,
        preserve: Boolean
    ) {

        val a = s.current
        val wheels = s.wheels

        buildWheel(
            a[0],
            a[1],
            a[2],
            preserve,
            wheels,
            0
        )

        buildWheel(
            a[3],
            a[4],
            a[5],
            preserve,
            wheels,
            3
        )

        buildWheel(
            a[6],
            a[7],
            a[8],
            preserve,
            wheels,
            6
        )

        val sr = wheels[0]
        val sg = wheels[1]
        val sb = wheels[2]

        val mr = wheels[3]
        val mg = wheels[4]
        val mb = wheels[5]

        val hr = wheels[6]
        val hg = wheels[7]
        val hb = wheels[8]

        val balance = a[9]
        val softness = a[10]

        val shift = balance * 0.16f

        val lowCenter = 0.30f + shift
        val highCenter = 0.70f + shift

        val desiredWidth =
            0.035f + softness * 0.255f

        val halfWidth = minOf(
            desiredWidth,
            lowCenter,
            1f - highCenter
        )

        val lowStart = lowCenter - halfWidth
        val lowEnd = lowCenter + halfWidth

        val highStart = highCenter - halfWidth
        val highEnd = highCenter + halfWidth

        val red = s.redLut
        val green = s.greenLut
        val blue = s.blueLut

        var i = 0

        while (i <= LUT_MAX) {

            val y = i.toFloat() / LUT_MAX.toFloat()

            val lower = smoothStep(
                lowStart,
                lowEnd,
                y
            )

            val upper = smoothStep(
                highStart,
                highEnd,
                y
            )

            val shadows = 1f - lower
            val midtones = (lower - upper).coerceAtLeast(0f)
            val highlights = upper

            red[i] =
                sr * shadows +
                mr * midtones +
                hr * highlights

            green[i] =
                sg * shadows +
                mg * midtones +
                hg * highlights

            blue[i] =
                sb * shadows +
                mb * midtones +
                hb * highlights

            i++
        }

        a.copyInto(s.cached)

        s.cachedPreserve = preserve
        s.lutValid = true
    }

    /*
     * Shared preview/export implementation.
     *
     * Input:
     * CPU-readable ARGB_8888 layer bitmap.
     *
     * Ownership:
     * Never modify or recycle src.
     * Return src directly for neutral adjustments.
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

        val shadowsAmount = read(
            p,
            "shadows_amount",
            0f,
            0f,
            100f
        )

        val shadowsLevel = read(
            p,
            "shadows_level",
            0f,
            -100f,
            100f
        )

        val midtonesAmount = read(
            p,
            "midtones_amount",
            0f,
            0f,
            100f
        )

        val midtonesLevel = read(
            p,
            "midtones_level",
            0f,
            -100f,
            100f
        )

        val highlightsAmount = read(
            p,
            "highlights_amount",
            0f,
            0f,
            100f
        )

        val highlightsLevel = read(
            p,
            "highlights_level",
            0f,
            -100f,
            100f
        )

        /*
         * Changing hue alone must not modify the image.
         * Bypass before acquiring scratch storage.
         */
        if (
            shadowsAmount == 0f &&
            shadowsLevel == 0f &&
            midtonesAmount == 0f &&
            midtonesLevel == 0f &&
            highlightsAmount == 0f &&
            highlightsLevel == 0f
        ) {
            return src
        }

        val s = checkNotNull(scratchLocal.get())
        val a = s.current

        /*
         * Canonicalize unused hues so animating an inactive
         * wheel does not invalidate the LUT cache.
         */
        a[0] = if (shadowsAmount > 0f) {
            hue(p, "shadows_hue", 220f)
        } else {
            0f
        }

        a[1] = shadowsAmount
        a[2] = shadowsLevel

        a[3] = if (midtonesAmount > 0f) {
            hue(p, "midtones_hue", 30f)
        } else {
            0f
        }

        a[4] = midtonesAmount
        a[5] = midtonesLevel

        a[6] = if (highlightsAmount > 0f) {
            hue(p, "highlights_hue", 45f)
        } else {
            0f
        }

        a[7] = highlightsAmount
        a[8] = highlightsLevel

        a[9] = read(
            p,
            "balance",
            0f,
            -1f,
            1f
        )

        a[10] = read(
            p,
            "softness",
            0.75f,
            0f,
            1f
        )

        val preserve =
            b["preserve_luminosity"] ?: true

        if (needsRebuild(s, preserve)) {
            buildLut(s, preserve)
        }

        val width = src.width
        val height = src.height

        val tileHeight = minOf(TILE_ROWS, height)

        val pixels = s.ensurePixels(
            width * tileHeight
        )

        val red = s.redLut
        val green = s.greenLut
        val blue = s.blueLut

        val fullOpacity = opacity >= 1f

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

            while (i < count) {

                val pixel = pixels[i]

                /*
                 * Skip fully transparent source pixels.
                 */
                if ((pixel ushr 24) == 0) {
                    i++
                    continue
                }

                val r = (pixel ushr 16) and 255
                val g = (pixel ushr 8) and 255
                val b8 = pixel and 255

                /*
                 * Classify tonal range from the original
                 * source pixel, never from corrected RGB.
                 *
                 * Fixed-point Q16 -> quarter-step LUT index.
                 */
                val yFixed =
                    WR * r +
                    WG * g +
                    WB * b8

                val index =
                    (yFixed + 8192) ushr 14

                val dr = red[index]
                val dg = green[index]
                val db = blue[index]

                if (
                    dr == 0f &&
                    dg == 0f &&
                    db == 0f
                ) {
                    i++
                    continue
                }

                var rr = r.toFloat() + dr
                var gg = g.toFloat() + dg
                var bb = b8.toFloat() + db

                /*
                 * Fast path for in-gamut results.
                 *
                 * Out-of-gamut results are compressed
                 * uniformly around their adjusted luma.
                 *
                 * Independent per-channel clipping can
                 * distort wheel hue and reduce detail.
                 */
                if (
                    rr < 0f || rr > 255f ||
                    gg < 0f || gg > 255f ||
                    bb < 0f || bb > 255f
                ) {

                    val center = luma(
                        rr,
                        gg,
                        bb
                    ).coerceIn(0f, 255f)

                    val minimum = minOf(rr, gg, bb)
                    val maximum = maxOf(rr, gg, bb)

                    var scale = 1f

                    if (maximum > 255f) {

                        val distance = maximum - center

                        if (distance > 0f) {
                            scale = minOf(
                                scale,
                                (255f - center) / distance
                            )
                        }
                    }

                    if (minimum < 0f) {

                        val distance = center - minimum

                        if (distance > 0f) {
                            scale = minOf(
                                scale,
                                center / distance
                            )
                        }
                    }

                    scale = scale.coerceIn(0f, 1f)

                    rr = center + (rr - center) * scale
                    gg = center + (gg - center) * scale
                    bb = center + (bb - center) * scale
                }

                /*
                 * True effect opacity interpolation.
                 * Done after gamut mapping.
                 */
                if (!fullOpacity) {

                    rr = r + (rr - r) * opacity
                    gg = g + (gg - g) * opacity
                    bb = b8 + (bb - b8) * opacity
                }

                /*
                 * Preserve the original source alpha.
                 */
                pixels[i] =
                    (pixel and -0x1000000) or
                    (toByte(rr) shl 16) or
                    (toByte(gg) shl 8) or
                    toByte(bb)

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
     * ========================================================
     * OPTIONAL COLOR WHEEL UI MATH HELPERS
     * ========================================================
     *
     * These functions do not require Compose or View changes.
     * They can be used later by a custom wheel control.
     *
     * Coordinate convention:
     * +X = right
     * +Y = down, using Android screen coordinates
     *
     * Red    = right
     * Yellow = lower-right
     * Green  = lower-left
     * Cyan   = left
     * Blue   = upper-left
     * Magenta = upper-right
     *
     * dx and dy must be relative to the wheel center.
     *
     * These methods are NOT called by the pixel processor.
     */

    fun wheelHueDegrees(
        dx: Float,
        dy: Float,
        previousHue: Float = 0f
    ): Float {

        val fallback = if (previousHue.isFinite()) {
            ((previousHue % 360f) + 360f) % 360f
        } else {
            0f
        }

        if (!dx.isFinite() || !dy.isFinite()) {
            return fallback
        }

        if (dx == 0f && dy == 0f) {
            return fallback
        }

        val angle = Math.toDegrees(
            Math.atan2(
                dy.toDouble(),
                dx.toDouble()
            )
        ).toFloat()

        return if (angle < 0f) {
            angle + 360f
        } else {
            angle
        }
    }

    fun wheelAmountPercent(
        dx: Float,
        dy: Float,
        radius: Float
    ): Float {

        if (
            !dx.isFinite() ||
            !dy.isFinite() ||
            !radius.isFinite() ||
            radius <= 0f
        ) {
            return 0f
        }

        val distance = Math.hypot(
            dx.toDouble(),
            dy.toDouble()
        )

        return (
            distance / radius.toDouble() * 100.0
        ).coerceIn(0.0, 100.0).toFloat()
    }

    /*
     * Optional shortest-angle interpolation helper.
     *
     * Example:
     * 350 degrees -> 10 degrees travels through 0 degrees.
     *
     * Must be called by the keyframe evaluator if circular
     * interpolation is desired. Ordinary FloatParam linear
     * interpolation will not automatically use this method.
     */
    fun interpolateHueDegrees(
        start: Float,
        end: Float,
        progress: Float
    ): Float {

        if (
            !start.isFinite() ||
            !end.isFinite() ||
            !progress.isFinite()
        ) {
            return 0f
        }

        val a = ((start % 360f) + 360f) % 360f
        val b = ((end % 360f) + 360f) % 360f

        val delta =
            ((b - a + 540f) % 360f) - 180f

        val result = a +
            delta * progress.coerceIn(0f, 1f)

        return ((result % 360f) + 360f) % 360f
    }
}
