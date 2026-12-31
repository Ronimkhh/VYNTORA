package com.example.engine.effects

import android.graphics.Bitmap

internal object ColorBalanceEffect {

    private const val TILE_ROWS = 32

    /*
     * Four LUT samples per encoded 8-bit luma step.
     *
     * 0..255 -> 0..1020
     */
    private const val LUT_MAX = 1020
    private const val LUT_SIZE = LUT_MAX + 1

    /*
     * Maximum channel displacement at a slider value of 100.
     *
     * 100 * 1.275 = 127.5 encoded RGB units.
     */
    private const val AXIS_SCALE = 1.275f

    private const val LUMA_R = 0.2126f
    private const val LUMA_B = 0.0722f

    /*
     * Fixed-point Rec.709 encoded-luma coefficients.
     * Sum = 65536.
     */
    private const val WR = 13933
    private const val WG = 46871
    private const val WB = 4732

    private class Scratch {

        var pixels = IntArray(0)

        val redLut = FloatArray(LUT_SIZE)
        val greenLut = FloatArray(LUT_SIZE)
        val blueLut = FloatArray(LUT_SIZE)

        /*
         * Store parameter values directly instead of using
         * hash-only cache keys.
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

    /*
     * Call from the corresponding render worker when it is
     * permanently shut down, if a teardown hook is available.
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

    private fun axis(
        p: Map<String, Float>,
        key: String
    ): Float {
        return read(p, key, 0f, -100f, 100f)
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

    private fun luma(
        r: Float,
        g: Float,
        b: Float
    ): Float {
        return g + (r - g) * LUMA_R + (b - g) * LUMA_B
    }

    private fun toByte(value: Float): Int {
        return (value + 0.5f).toInt().coerceIn(0, 255)
    }

    /*
     * Read the nine color-axis controls.
     *
     * Returns false if every color adjustment is neutral.
     */
    private fun readAdjustments(
        p: Map<String, Float>,
        a: FloatArray
    ): Boolean {

        a[0] = axis(p, "shadows_cr")
        a[1] = axis(p, "shadows_mg")
        a[2] = axis(p, "shadows_yb")

        a[3] = axis(p, "midtones_cr")
        a[4] = axis(p, "midtones_mg")
        a[5] = axis(p, "midtones_yb")

        a[6] = axis(p, "highlights_cr")
        a[7] = axis(p, "highlights_mg")
        a[8] = axis(p, "highlights_yb")

        var i = 0

        while (i < 9) {
            if (a[i] != 0f) {
                return true
            }
            i++
        }

        return false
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
     * Build three correction tables from the original luma.
     *
     * Tonal masks:
     *
     * shadow    = 1 - lowTransition
     * midtone   = lowTransition - highTransition
     * highlight = highTransition
     *
     * All masks are non-negative.
     * Their sum is always approximately 1.
     *
     * Equal transitions prevent gaps and hard seams.
     */
    private fun buildLut(
        s: Scratch,
        preserve: Boolean
    ) {

        val a = s.current

        val balance = a[9]
        val softness = a[10]

        /*
         * Positive balance expands the region influenced
         * by shadows and shifts both boundaries upward.
         */
        val shift = balance * 0.16f

        val lowerCenter = 0.30f + shift
        val upperCenter = 0.70f + shift

        /*
         * Keep transition ranges within the encoded domain.
         * Even minimum softness retains a smooth transition.
         */
        val requestedWidth = 0.035f + softness * 0.255f

        val halfWidth = minOf(
            requestedWidth,
            lowerCenter,
            1f - upperCenter
        )

        val lowStart = lowerCenter - halfWidth
        val lowEnd = lowerCenter + halfWidth

        val highStart = upperCenter - halfWidth
        val highEnd = upperCenter + halfWidth

        val sr = a[0] * AXIS_SCALE
        val sg = a[1] * AXIS_SCALE
        val sb = a[2] * AXIS_SCALE

        val mr = a[3] * AXIS_SCALE
        val mg = a[4] * AXIS_SCALE
        val mb = a[5] * AXIS_SCALE

        val hr = a[6] * AXIS_SCALE
        val hg = a[7] * AXIS_SCALE
        val hb = a[8] * AXIS_SCALE

        val red = s.redLut
        val green = s.greenLut
        val blue = s.blueLut

        var i = 0

        while (i <= LUT_MAX) {

            val t = i.toFloat() / LUT_MAX.toFloat()

            val low = smoothStep(
                lowStart,
                lowEnd,
                t
            )

            val high = smoothStep(
                highStart,
                highEnd,
                t
            )

            val shadowWeight = 1f - low
            val midtoneWeight = (low - high).coerceAtLeast(0f)
            val highlightWeight = high

            var dr = sr * shadowWeight +
                mr * midtoneWeight +
                hr * highlightWeight

            var dg = sg * shadowWeight +
                mg * midtoneWeight +
                hg * highlightWeight

            var db = sb * shadowWeight +
                mb * midtoneWeight +
                hb * highlightWeight

            /*
             * Remove the luma contribution of the adjustment.
             *
             * This is done once per LUT entry rather than
             * recomputing it for every image pixel.
             */
            if (preserve) {

                val deltaY = luma(dr, dg, db)

                dr -= deltaY
                dg -= deltaY
                db -= deltaY
            }

            red[i] = dr
            green[i] = dg
            blue[i] = db

            i++
        }

        a.copyInto(s.cached)

        s.cachedPreserve = preserve
        s.lutValid = true
    }

    /*
     * Main bitmap processor.
     *
     * Source bitmap ownership stays with the renderer.
     * Never recycle or modify src here.
     *
     * Expected source:
     * CPU-readable ARGB_8888 layer bitmap.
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

        val s = checkNotNull(scratchLocal.get())
        val a = s.current

        if (!readAdjustments(p, a)) {
            return src
        }

        val preserve = b["preserve_luminosity"] ?: true

        /*
         * Equal RGB offsets become neutral after removing
         * their luma component.
         */
        if (
            preserve &&
            a[0] == a[1] && a[1] == a[2] &&
            a[3] == a[4] && a[4] == a[5] &&
            a[6] == a[7] && a[7] == a[8]
        ) {
            return src
        }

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
            0.65f,
            0f,
            1f
        )

        if (needsRebuild(s, preserve)) {
            buildLut(s, preserve)
        }

        val width = src.width
        val height = src.height

        val tileHeight = minOf(TILE_ROWS, height)

        val pixels = s.ensurePixels(
            width * tileHeight
        )

        val redLut = s.redLut
        val greenLut = s.greenLut
        val blueLut = s.blueLut

        val out = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        out.density = src.density

        val fullOpacity = opacity >= 1f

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
                 * Completely transparent pixels do not
                 * require color processing.
                 */
                if ((pixel ushr 24) == 0) {
                    i++
                    continue
                }

                val r = (pixel ushr 16) and 255
                val g = (pixel ushr 8) and 255
                val blue = pixel and 255

                /*
                 * Original encoded luma in Q16.
                 *
                 * Maximum:
                 * 255 * 65536 = 16,711,680
                 *
                 * Safe inside a signed Int.
                 */
                val yFixed =
                    WR * r +
                    WG * g +
                    WB * blue

                /*
                 * Convert Q16 luma to quarter-step LUT index.
                 *
                 * Exact valid range: 0..1020.
                 */
                val index = (yFixed + 8192) ushr 14

                val dr = redLut[index]
                val dg = greenLut[index]
                val db = blueLut[index]

                /*
                 * Skip pixels outside all active ranges.
                 * Useful for shadow-only or highlight-only edits.
                 */
                if (dr == 0f && dg == 0f && db == 0f) {
                    i++
                    continue
                }

                var rr = r.toFloat() + dr
                var gg = g.toFloat() + dg
                var bb = blue.toFloat() + db

                /*
                 * Fast path:
                 * In-gamut pixels need no extra calculations.
                 */
                if (
                    rr < 0f || rr > 255f ||
                    gg < 0f || gg > 255f ||
                    bb < 0f || bb > 255f
                ) {

                    /*
                     * Compress chroma uniformly around the
                     * desired neutral axis instead of clipping
                     * individual RGB channels independently.
                     *
                     * Preserve mode:
                     * Keep original encoded luma.
                     *
                     * Non-preserve mode:
                     * Keep the adjusted encoded luma when
                     * representable within the output gamut.
                     */
                    val center = if (preserve) {
                        luma(
                            r.toFloat(),
                            g.toFloat(),
                            blue.toFloat()
                        ).coerceIn(0f, 255f)
                    } else {
                        luma(rr, gg, bb).coerceIn(0f, 255f)
                    }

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
                 * Apply opacity after gamut mapping.
                 *
                 * This gives a true interpolation between
                 * the original and corrected color.
                 */
                if (!fullOpacity) {

                    rr = r + (rr - r) * opacity
                    gg = g + (gg - g) * opacity
                    bb = blue + (bb - blue) * opacity
                }

                /*
                 * Preserve the original alpha byte.
                 *
                 * Bitmap getPixels/setPixels uses straight
                 * ARGB values and performs the required
                 * premultiplication conversion internally.
                 */
                pixels[i] =
                    (pixel and -0x1000000) or
                    (toByte(rr) shl 16) or
                    (toByte(gg) shl 8) or
                    toByte(bb)

                i++
            }

            out.setPixels(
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

        return out
    }
}
