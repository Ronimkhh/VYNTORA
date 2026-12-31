package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect

internal object InvertEffect {

    private const val TILE_ROWS = 32

    private const val CHANNEL_RED = 1
    private const val CHANNEL_GREEN = 2
    private const val CHANNEL_BLUE = 4

    private class Scratch {

        /*
         * Native RGB processing resources.
         *
         * Reused by the current rendering thread.
         */
        val canvas = Canvas()
        val bounds = Rect()

        val paint = Paint().apply {

            isAntiAlias = false
            isFilterBitmap = false
            isDither = false

            /*
             * Replace destination pixels directly.
             * Do not blend the result over the source.
             */
            xfermode = PorterDuffXfermode(
                PorterDuff.Mode.SRC
            )
        }

        /*
         * Android ColorMatrix:
         * Four rows, five columns.
         *
         * R G B A Bias
         */
        val matrix = FloatArray(20)

        var cachedMatrixAmount = Float.NaN
        var cachedMatrixMask = -1

        /*
         * Allocate alpha-mode storage only when needed.
         */
        var alphaScratch: AlphaScratch? = null

        fun getAlphaStorage(): AlphaScratch {

            val existing = alphaScratch

            if (existing != null) {
                return existing
            }

            val created = AlphaScratch()

            alphaScratch = created

            return created
        }
    }

    private class AlphaScratch {

        var pixels = IntArray(0)

        /*
         * Packed channel lookup tables.
         */
        val red = IntArray(256)
        val green = IntArray(256)
        val blue = IntArray(256)
        val alpha = IntArray(256)

        var cachedAmount = Float.NaN
        var cachedAlphaAmount = Float.NaN
        var cachedMask = -1

        var rgbIdentity = false
        var alphaIdentity = false

        fun ensurePixels(required: Int): IntArray {

            if (pixels.size < required) {
                pixels = IntArray(required)
            }

            return pixels
        }
    }

    /*
     * Preview and export must not share mutable paints,
     * Canvas objects, matrices or pixel buffers.
     */
    private val scratchLocal = object : ThreadLocal<Scratch>() {
        override fun initialValue(): Scratch = Scratch()
    }

    /*
     * Optional renderer-worker teardown.
     * Do not call after every frame.
     */
    fun releaseCurrentThread() {
        scratchLocal.remove()
    }

    private fun readAmount(
        p: Map<String, Float>,
        key: String,
        default: Float
    ): Float {

        val value = p[key] ?: return default

        return if (value.isFinite()) {
            value.coerceIn(0f, 1f)
        } else {
            default
        }
    }

    /*
     * Build a compact channel-selection mask.
     *
     * Bit 0 = Red
     * Bit 1 = Green
     * Bit 2 = Blue
     */
    private fun readChannelMask(
        b: Map<String, Boolean>
    ): Int {

        var mask = 0

        if (b["invert_red"] ?: true) {
            mask = mask or CHANNEL_RED
        }

        if (b["invert_green"] ?: true) {
            mask = mask or CHANNEL_GREEN
        }

        if (b["invert_blue"] ?: true) {
            mask = mask or CHANNEL_BLUE
        }

        return mask
    }

    /*
     * RGB inversion is an affine channel transformation.
     *
     * Native Android ColorMatrix is sufficient when alpha
     * does not need to change.
     *
     * This avoids Kotlin-level bitmap pixel iteration.
     */
    private fun prepareNativeMatrix(
        s: Scratch,
        amount: Float,
        mask: Int
    ) {

        if (
            s.cachedMatrixAmount == amount &&
            s.cachedMatrixMask == mask
        ) {
            return
        }

        val redEnabled =
            (mask and CHANNEL_RED) != 0

        val greenEnabled =
            (mask and CHANNEL_GREEN) != 0

        val blueEnabled =
            (mask and CHANNEL_BLUE) != 0

        val scale = 1f - 2f * amount
        val bias = 255f * amount

        val m = s.matrix

        /*
         * Reset all off-diagonal elements.
         */
        m.fill(0f)

        /*
         * Red row.
         */
        m[0] = if (redEnabled) scale else 1f
        m[4] = if (redEnabled) bias else 0f

        /*
         * Green row.
         */
        m[6] = if (greenEnabled) scale else 1f
        m[9] = if (greenEnabled) bias else 0f

        /*
         * Blue row.
         */
        m[12] = if (blueEnabled) scale else 1f
        m[14] = if (blueEnabled) bias else 0f

        /*
         * Alpha row remains identity.
         */
        m[18] = 1f

        /*
         * ColorMatrixColorFilter copies the matrix values.
         * Recreate only when actual RGB settings change.
         */
        s.paint.colorFilter = ColorMatrixColorFilter(m)

        s.cachedMatrixAmount = amount
        s.cachedMatrixMask = mask
    }

    /*
     * Standard RGB-only inversion.
     *
     * Native software Canvas processing.
     * No getPixels/setPixels calls are required.
     */
    private fun applyNativeRgb(
        src: Bitmap,
        s: Scratch,
        amount: Float,
        mask: Int
    ): Bitmap {

        prepareNativeMatrix(
            s,
            amount,
            mask
        )

        val width = src.width
        val height = src.height

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        val bounds = s.bounds

        bounds.set(
            0,
            0,
            width,
            height
        )

        val canvas = s.canvas

        canvas.setBitmap(output)

        try {

            /*
             * Explicit matching rectangles avoid density
             * scaling and prevent sampling outside bounds.
             */
            canvas.drawBitmap(
                src,
                bounds,
                bounds,
                s.paint
            )

        } finally {

            /*
             * Never retain the renderer-owned output bitmap
             * inside a thread-local Canvas.
             */
            canvas.setBitmap(null)
        }

        return output
    }

    /*
     * Partial inversion for one encoded byte.
     *
     * amount = 0   -> original
     * amount = 0.5 -> 127.5 before rounding
     * amount = 1   -> 255 - original
     */
    private fun invertByte(
        value: Int,
        amount: Float
    ): Int {

        if (amount <= 0f) {
            return value
        }

        if (amount >= 1f) {
            return 255 - value
        }

        val result =
            value + amount * (255 - 2 * value)

        return (
            result + 0.5f
        ).toInt().coerceIn(0, 255)
    }

    /*
     * Prepare packed RGB and alpha correction tables.
     *
     * RGB and alpha caches are invalidated independently.
     */
    private fun prepareAlphaTables(
        a: AlphaScratch,
        amount: Float,
        alphaAmount: Float,
        mask: Int
    ) {

        if (
            a.cachedAmount != amount ||
            a.cachedMask != mask
        ) {

            val redEnabled =
                (mask and CHANNEL_RED) != 0

            val greenEnabled =
                (mask and CHANNEL_GREEN) != 0

            val blueEnabled =
                (mask and CHANNEL_BLUE) != 0

            val red = a.red
            val green = a.green
            val blue = a.blue

            var identity = true
            var i = 0

            while (i < 256) {

                val inverted = invertByte(
                    i,
                    amount
                )

                val r = if (redEnabled) {
                    inverted
                } else {
                    i
                }

                val g = if (greenEnabled) {
                    inverted
                } else {
                    i
                }

                val b = if (blueEnabled) {
                    inverted
                } else {
                    i
                }

                red[i] = r shl 16
                green[i] = g shl 8
                blue[i] = b

                if (
                    r != i ||
                    g != i ||
                    b != i
                ) {
                    identity = false
                }

                i++
            }

            a.rgbIdentity = identity
            a.cachedAmount = amount
            a.cachedMask = mask
        }

        if (a.cachedAlphaAmount != alphaAmount) {

            val alpha = a.alpha

            var identity = true
            var i = 0

            while (i < 256) {

                val inverted = invertByte(
                    i,
                    alphaAmount
                )

                alpha[i] = inverted shl 24

                if (inverted != i) {
                    identity = false
                }

                i++
            }

            a.alphaIdentity = identity
            a.cachedAlphaAmount = alphaAmount
        }
    }

    /*
     * Alpha-only inversion.
     *
     * Keep straight RGB from originally visible pixels.
     *
     * Fully transparent premultiplied source pixels have
     * no recoverable hidden RGB. Use transparent black as
     * their deterministic source color.
     */
    private fun processAlphaOnly(
        pixels: IntArray,
        count: Int,
        alpha: IntArray
    ) {

        var i = 0

        while (i < count) {

            val pixel = pixels[i]

            val sourceAlpha = pixel ushr 24
            val newAlpha = alpha[sourceAlpha]

            pixels[i] = when {

                newAlpha == 0 -> {
                    0
                }

                sourceAlpha == 0 -> {
                    newAlpha
                }

                else -> {
                    newAlpha or
                        (pixel and 0x00FFFFFF)
                }
            }

            i++
        }
    }

    /*
     * Combined RGB and alpha inversion.
     *
     * Fully transparent pixels must NOT be skipped here.
     * Inverting alpha can make them visible.
     */
    private fun processRgbAndAlpha(
        pixels: IntArray,
        count: Int,
        red: IntArray,
        green: IntArray,
        blue: IntArray,
        alpha: IntArray
    ) {

        /*
         * Deterministic RGB for source pixels with zero alpha.
         *
         * Original transparent black:
         * - Full RGB inversion -> white
         * - No RGB inversion -> black
         * - Selective inversion -> selected RGB channels
         */
        val transparentRgb =
            red[0] or green[0] or blue[0]

        var i = 0

        while (i < count) {

            val pixel = pixels[i]

            val sourceAlpha = pixel ushr 24
            val newAlpha = alpha[sourceAlpha]

            pixels[i] = when {

                newAlpha == 0 -> {

                    /*
                     * Canonical transparent output.
                     */
                    0
                }

                sourceAlpha == 0 -> {

                    newAlpha or transparentRgb
                }

                else -> {

                    newAlpha or
                        red[(pixel ushr 16) and 255] or
                        green[(pixel ushr 8) and 255] or
                        blue[pixel and 255]
                }
            }

            i++
        }
    }

    /*
     * Alpha-changing path.
     *
     * Uses straight-channel bulk Bitmap access for
     * deterministic alpha transformation.
     *
     * Avoid relying on blending a ColorMatrix result
     * over an existing destination alpha.
     */
    private fun applyWithAlpha(
        src: Bitmap,
        s: Scratch,
        amount: Float,
        alphaAmount: Float,
        mask: Int
    ): Bitmap {

        val a = s.getAlphaStorage()

        prepareAlphaTables(
            a,
            amount,
            alphaAmount,
            mask
        )

        /*
         * Very small animated adjustments may quantize
         * to identity in 8-bit output.
         */
        if (a.alphaIdentity) {

            if (a.rgbIdentity) {
                return src
            }

            return applyNativeRgb(
                src,
                s,
                amount,
                mask
            )
        }

        val width = src.width
        val height = src.height

        val tileHeight = minOf(
            TILE_ROWS,
            height
        )

        val pixels = a.ensurePixels(
            width * tileHeight
        )

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        val red = a.red
        val green = a.green
        val blue = a.blue
        val alpha = a.alpha

        val alphaOnly = a.rgbIdentity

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
             * Select processing mode outside the hot loop.
             */
            if (alphaOnly) {

                processAlphaOnly(
                    pixels,
                    count,
                    alpha
                )

            } else {

                processRgbAndAlpha(
                    pixels,
                    count,
                    red,
                    green,
                    blue,
                    alpha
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

    /*
     * Main shared preview/export processor.
     *
     * Expected input:
     * CPU-readable ARGB_8888 layer bitmap.
     *
     * Source ownership remains with the renderer.
     */
    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        b: Map<String, Boolean>
    ): Bitmap {

        val amount = readAmount(
            p,
            "amount",
            1f
        )

        val invertAlpha =
            b["invert_alpha"] ?: false

        val alphaAmount = if (invertAlpha) {

            readAmount(
                p,
                "alpha_amount",
                1f
            )

        } else {

            0f
        }

        /*
         * Alpha adjustment remains independent from
         * RGB inversion amount.
         */
        if (
            amount <= 0f &&
            alphaAmount <= 0f
        ) {
            return src
        }

        val mask = if (amount > 0f) {

            readChannelMask(b)

        } else {

            0
        }

        if (mask == 0 && alphaAmount <= 0f) {
            return src
        }

        val effectiveAmount = if (mask == 0) {

            0f

        } else {

            amount
        }

        val s = checkNotNull(scratchLocal.get())

        /*
         * Fast native path for ordinary RGB negatives.
         */
        if (alphaAmount <= 0f) {

            return applyNativeRgb(
                src,
                s,
                effectiveAmount,
                mask
            )
        }

        /*
         * Explicit alpha path for opacity inversion.
         */
        return applyWithAlpha(
            src,
            s,
            effectiveAmount,
            alphaAmount,
            mask
        )
    }
}
