package com.example.engine.effects

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ============================================================
// EFFECT CATALOG DEFINITION
// ============================================================

/*

EffectDefinition(
    id = "highlights_shadows",
    name = "Highlights and Shadows",
    category = EffectCategory.COLOR_LIGHT,

    description = "Selectively adjusts bright and dark image regions with smooth tonal transitions, adjustable balance and adaptive color preservation.",

    params = listOf(

        FloatParam(
            "highlights",
            "Highlights",
            -100f,
            100f,
            -25f,
            "%"
        ),

        FloatParam(
            "shadows",
            "Shadows",
            -100f,
            100f,
            25f,
            "%"
        ),

        FloatParam(
            "balance",
            "Balance",
            -100f,
            100f,
            0f,
            "%"
        ),

        FloatParam(
            "range",
            "Range",
            0f,
            1f,
            0.65f
        ),

        BoolParam(
            "preserve_color",
            "Preserve Color",
            true
        ),

        FloatParam(
            "opacity",
            "Opacity",
            0f,
            1f,
            1f
        )
    ),

    isNew = true,
    isRecommended = true,

    supportLevel = EffectSupportLevel.FULL
)

*/

// ============================================================
// RUNTIME JSON REFERENCE
// ============================================================

/*

{
    "id": "highlights_shadows_001",
    "effectId": "highlights_shadows",
    "displayName": "Highlights and Shadows",
    "enabled": true,
    "params": {
        "highlights": {
            "kind": "float",
            "value": -25.0
        },
        "shadows": {
            "kind": "float",
            "value": 25.0
        },
        "balance": {
            "kind": "float",
            "value": 0.0
        },
        "range": {
            "kind": "float",
            "value": 0.65
        },
        "preserve_color": {
            "kind": "bool",
            "value": true
        },
        "opacity": {
            "kind": "float",
            "value": 1.0
        }
    }
}

*/

// ============================================================
// HIGHLIGHTS AND SHADOWS PROCESSOR
// SINGLE-PASS LUMINANCE TONE MAPPING
// SHARED PREVIEW + EXPORT
// ============================================================

internal object HighlightsAndShadowsEffect {

    private const val TILE_ROWS = 32

    private const val LUT_SIZE = 256

    private const val FIXED_ONE = 4096

    private const val FIXED_HALF = 2048

    private const val FIXED_SHIFT = 12

    private const val EPSILON = 0.0001f

    private const val CACHE_SIZE = 4

    // ========================================================
    // IMMUTABLE RECIPROCAL LOOKUP TABLE
    // ========================================================

    private val reciprocal = IntArray(LUT_SIZE).apply {

        this[0] = 0

        var i = 1

        while (i < LUT_SIZE) {

            this[i] = (
                (1 shl 20) + i / 2
            ) / i

            i++
        }
    }

    // ========================================================
    // CACHED TONAL CURVE
    // ========================================================

    private class ToneCurve {

        val mappedLuma = IntArray(LUT_SIZE)

        val delta = IntArray(LUT_SIZE)

        val rawCurve = FloatArray(LUT_SIZE)

        var highlightsKey = Int.MIN_VALUE

        var shadowsKey = Int.MIN_VALUE

        var balanceKey = Int.MIN_VALUE

        var rangeKey = Int.MIN_VALUE

        var opacityKey = Int.MIN_VALUE

        var lastAccess = 0L

        var identity = true

        fun matches(
            highlights: Int,
            shadows: Int,
            balance: Int,
            range: Int,
            opacity: Int
        ): Boolean {

            return highlightsKey == highlights &&
                shadowsKey == shadows &&
                balanceKey == balance &&
                rangeKey == range &&
                opacityKey == opacity
        }

        // ====================================================
        // SMOOTH TONAL TRANSITION
        // ====================================================

        private fun smoothStep(
            value: Float
        ): Float {

            val t = value.coerceIn(
                0f,
                1f
            )

            return t * t * (3f - 2f * t)
        }

        // ====================================================
        // 256-ENTRY TONE CURVE GENERATION
        // ====================================================

        fun build(
            highlights: Int,
            shadows: Int,
            balance: Int,
            range: Int,
            opacity: Int
        ) {

            highlightsKey = highlights

            shadowsKey = shadows

            balanceKey = balance

            rangeKey = range

            opacityKey = opacity

            val highlightStrength =
                highlights / 4096f

            val shadowStrength =
                shadows / 4096f

            val tonalBalance =
                balance / 4096f

            val tonalRange =
                range / 4096f

            val globalOpacity =
                opacity / 4096f

            // Shift the tonal crossover without
            // affecting the input black and white points.

            val pivot =
                0.5f + tonalBalance * 0.25f

            // Narrow range selects more extreme tones.
            // Wide range creates a broader transition.

            val transitionWidth =
                0.20f + tonalRange * 0.80f

            val transitionStart =
                pivot - transitionWidth * 0.5f

            val inverseTransition =
                1f / transitionWidth

            var i = 0

            while (i < LUT_SIZE) {

                val value =
                    i / 255f

                val highlightMask =
                    smoothStep(
                        (
                            value -
                            transitionStart
                        ) * inverseTransition
                    )

                val shadowMask =
                    1f - highlightMask

                // Endpoint-preserving tone envelope.

                val envelope =
                    value * (1f - value)

                val correction =
                    shadowStrength * shadowMask +
                    highlightStrength * highlightMask

                val adjusted =
                    value +
                    envelope *
                    correction *
                    globalOpacity

                rawCurve[i] =
                    adjusted.coerceIn(0f, 1f)

                i++
            }

            // Preserve black and white reference points.

            rawCurve[0] = 0f

            rawCurve[255] = 1f

            // =================================================
            // MONOTONIC TONE CURVE PROTECTION
            //
            // Prevent extreme opposing highlight and
            // shadow settings from reversing luminance.
            // =================================================

            val minimumSlope =
                0.08f / 255f

            i = 1

            while (i < 255) {

                val minimum =
                    rawCurve[i - 1] + minimumSlope

                if (rawCurve[i] < minimum) {

                    rawCurve[i] = minimum
                }

                i++
            }

            i = 254

            while (i > 0) {

                val maximum =
                    rawCurve[i + 1] - minimumSlope

                if (rawCurve[i] > maximum) {

                    rawCurve[i] = maximum
                }

                i--
            }

            // =================================================
            // INTEGER LOOKUP TABLE GENERATION
            // =================================================

            identity = true

            i = 0

            while (i < LUT_SIZE) {

                val mapped = (
                    rawCurve[i] * 255f
                ).roundToInt().coerceIn(
                    0,
                    255
                )

                mappedLuma[i] = mapped

                val adjustment =
                    mapped - i

                delta[i] = adjustment

                if (adjustment != 0) {

                    identity = false
                }

                i++
            }
        }
    }

    // ========================================================
    // BOUNDED MULTI-ENTRY CURVE CACHE
    // ========================================================

    private class Scratch {

        var pixels = IntArray(0)

        val curves = Array(CACHE_SIZE) {

            ToneCurve()
        }

        var accessCounter = 0L

        fun prepare(
            width: Int,
            rows: Int
        ) {

            val required = width * rows

            if (pixels.size < required) {

                pixels = IntArray(required)
            }
        }

        // Bounded LRU-style curve selection.
        // Prevents a single global LUT from being
        // replaced repeatedly by different layers.

        fun obtainCurve(
            highlights: Int,
            shadows: Int,
            balance: Int,
            range: Int,
            opacity: Int
        ): ToneCurve {

            accessCounter++

            var oldest = curves[0]

            var i = 0

            while (i < CACHE_SIZE) {

                val curve = curves[i]

                if (
                    curve.matches(
                        highlights,
                        shadows,
                        balance,
                        range,
                        opacity
                    )
                ) {

                    curve.lastAccess =
                        accessCounter

                    return curve
                }

                if (
                    curve.lastAccess <
                    oldest.lastAccess
                ) {

                    oldest = curve
                }

                i++
            }

            oldest.build(
                highlights,
                shadows,
                balance,
                range,
                opacity
            )

            oldest.lastAccess =
                accessCounter

            return oldest
        }

        fun release() {

            pixels = IntArray(0)

            accessCounter = 0L
        }
    }

    // ========================================================
    // THREAD-LOCAL BUFFER MANAGEMENT
    // ========================================================

    private val scratchLocal =
        object : ThreadLocal<Scratch>() {

            override fun initialValue(): Scratch {

                return Scratch()
            }
        }

    fun releaseCurrentThread() {

        scratchLocal.get()?.release()

        scratchLocal.remove()
    }

    // ========================================================
    // SAFE PARAMETER ACCESS
    // ========================================================

    private fun param(
        values: Map<String, Float>,
        key: String,
        default: Float,
        minimum: Float,
        maximum: Float
    ): Float {

        val value = values[key] ?: default

        return if (value.isFinite()) {

            value.coerceIn(minimum, maximum)

        } else {

            default
        }
    }

    // ========================================================
    // FAST INDEPENDENT RGB CHANNEL PROCESSING
    // ========================================================

    private fun processChannels(
        pixels: IntArray,
        count: Int,
        lut: IntArray
    ) {

        var i = 0

        while (i < count) {

            val pixel = pixels[i]

            // Preserve fully transparent pixels.

            if ((pixel ushr 24) != 0) {

                val red =
                    (pixel ushr 16) and 255

                val green =
                    (pixel ushr 8) and 255

                val blue =
                    pixel and 255

                pixels[i] =
                    (pixel and 0xFF000000.toInt()) or
                    (lut[red] shl 16) or
                    (lut[green] shl 8) or
                    lut[blue]
            }

            i++
        }
    }

    // ========================================================
    // LUMINANCE-BASED COLOR-PRESERVING PROCESSING
    // ========================================================

    private fun processPreservedColor(
        pixels: IntArray,
        count: Int,
        curve: ToneCurve
    ) {

        val deltas = curve.delta

        val mapped = curve.mappedLuma

        val inverse = reciprocal

        var i = 0

        while (i < count) {

            val pixel = pixels[i]

            val alpha =
                pixel and 0xFF000000.toInt()

            // Transparent pixel bypass.

            if (alpha == 0) {

                i++

                continue
            }

            val red =
                (pixel ushr 16) and 255

            val green =
                (pixel ushr 8) and 255

            val blue =
                pixel and 255

            // Integer Rec.709-like luma.
            // Coefficients sum to exactly 256.

            val luma = (
                54 * red +
                183 * green +
                19 * blue +
                128
            ) ushr 8

            val adjustment = deltas[luma]

            // Skip unaffected tonal regions.

            if (adjustment == 0) {

                i++

                continue
            }

            val target = mapped[luma]

            // Grayscale fast path.

            if (
                red == green &&
                green == blue
            ) {

                pixels[i] =
                    alpha or
                    (target shl 16) or
                    (target shl 8) or
                    target

                i++

                continue
            }

            val shiftedRed =
                red + adjustment

            val shiftedGreen =
                green + adjustment

            val shiftedBlue =
                blue + adjustment

            // Fast chroma-preserving path.
            // Equal RGB displacement preserves channel
            // differences when the result remains in gamut.

            if (
                shiftedRed in 0..255 &&
                shiftedGreen in 0..255 &&
                shiftedBlue in 0..255
            ) {

                pixels[i] =
                    alpha or
                    (shiftedRed shl 16) or
                    (shiftedGreen shl 8) or
                    shiftedBlue

                i++

                continue
            }

            // ================================================
            // ADAPTIVE GAMUT PROTECTION
            //
            // Compress chroma only when direct displacement
            // would clip one or more RGB channels.
            // ================================================

            val scale = if (adjustment > 0) {

                val maximum =
                    max(red, max(green, blue))

                val chromaDistance =
                    maximum - luma

                if (chromaDistance <= 0) {

                    FIXED_ONE

                } else {

                    val available =
                        255 - target

                    (
                        (
                            available *
                            inverse[chromaDistance] +
                            128
                        ) shr 8
                    ).coerceIn(
                        0,
                        FIXED_ONE
                    )
                }

            } else {

                val minimum =
                    min(red, min(green, blue))

                val chromaDistance =
                    luma - minimum

                if (chromaDistance <= 0) {

                    FIXED_ONE

                } else {

                    (
                        (
                            target *
                            inverse[chromaDistance] +
                            128
                        ) shr 8
                    ).coerceIn(
                        0,
                        FIXED_ONE
                    )
                }
            }

            // Reconstruct color around target luma.

            val finalRed = (
                target +
                (
                    (
                        (red - luma) *
                        scale +
                        FIXED_HALF
                    ) shr FIXED_SHIFT
                )
            ).coerceIn(0, 255)

            val finalGreen = (
                target +
                (
                    (
                        (green - luma) *
                        scale +
                        FIXED_HALF
                    ) shr FIXED_SHIFT
                )
            ).coerceIn(0, 255)

            val finalBlue = (
                target +
                (
                    (
                        (blue - luma) *
                        scale +
                        FIXED_HALF
                    ) shr FIXED_SHIFT
                )
            ).coerceIn(0, 255)

            pixels[i] =
                alpha or
                (finalRed shl 16) or
                (finalGreen shl 8) or
                finalBlue

            i++
        }
    }

    // ========================================================
    // MAIN EFFECT ENTRY
    // ========================================================

    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        b: Map<String, Boolean>
    ): Bitmap {

        val highlights = param(
            p,
            "highlights",
            -25f,
            -100f,
            100f
        )

        val shadows = param(
            p,
            "shadows",
            25f,
            -100f,
            100f
        )

        val opacity = param(
            p,
            "opacity",
            1f,
            0f,
            1f
        )

        // Inactive effect bypass.
        // No buffer or bitmap allocation.

        if (
            opacity <= EPSILON ||
            (
                highlights == 0f &&
                shadows == 0f
            )
        ) {

            return src
        }

        val balance = param(
            p,
            "balance",
            0f,
            -100f,
            100f
        )

        val range = param(
            p,
            "range",
            0.65f,
            0f,
            1f
        )

        val preserveColor =
            b["preserve_color"] ?: true

        // Quantized curve cache keys.
        // More precision than the 8-bit output requires.

        val highlightsKey = (
            highlights * 40.96f
        ).roundToInt().coerceIn(
            -4096,
            4096
        )

        val shadowsKey = (
            shadows * 40.96f
        ).roundToInt().coerceIn(
            -4096,
            4096
        )

        val balanceKey = (
            balance * 40.96f
        ).roundToInt().coerceIn(
            -4096,
            4096
        )

        val rangeKey = (
            range * 4096f
        ).roundToInt().coerceIn(
            0,
            4096
        )

        val opacityKey = (
            opacity * 4096f
        ).roundToInt().coerceIn(
            0,
            4096
        )

        val scratch =
            checkNotNull(scratchLocal.get())

        val curve = scratch.obtainCurve(
            highlights = highlightsKey,
            shadows = shadowsKey,
            balance = balanceKey,
            range = rangeKey,
            opacity = opacityKey
        )

        // Skip parameter combinations that produce
        // an unchanged 8-bit tone curve.

        if (curve.identity) {

            return src
        }

        val width = src.width

        val height = src.height

        val tileRows = min(
            TILE_ROWS,
            height
        )

        scratch.prepare(
            width,
            tileRows
        )

        val pixels = scratch.pixels

        // Required renderer-owned output bitmap.

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        var startY = 0

        // ====================================================
        // SINGLE-PASS TILE PROCESSING
        // ====================================================

        while (startY < height) {

            val rows = min(
                tileRows,
                height - startY
            )

            val count = width * rows

            // Bulk source read.

            src.getPixels(
                pixels,
                0,
                width,
                0,
                startY,
                width,
                rows
            )

            // Select processing path once per tile,
            // not once per pixel.

            if (preserveColor) {

                processPreservedColor(
                    pixels = pixels,
                    count = count,
                    curve = curve
                )

            } else {

                processChannels(
                    pixels = pixels,
                    count = count,
                    lut = curve.mappedLuma
                )
            }

            // Bulk destination write.

            output.setPixels(
                pixels,
                0,
                width,
                0,
                startY,
                width,
                rows
            )

            startY += rows
        }

        return output
    }
}
