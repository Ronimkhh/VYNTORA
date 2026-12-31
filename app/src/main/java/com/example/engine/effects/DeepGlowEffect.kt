package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ============================================================
// EFFECT CATALOG DEFINITION
// ============================================================

/*

EffectDefinition(
    id = "deep_glow",
    name = "Deep Glow",
    category = EffectCategory.GLOW_LIGHT,

    description = "Creates an intense luminous core surrounded by a wide, soft and gradually fading atmospheric glow.",

    params = listOf(

        FloatParam(
            "radius",
            "Radius",
            0f,
            400f,
            100f
        ),

        FloatParam(
            "intensity",
            "Intensity",
            0f,
            4f,
            1.2f
        ),

        FloatParam(
            "threshold",
            "Threshold",
            0f,
            1f,
            0.5f
        ),

        FloatParam(
            "core_strength",
            "Core Strength",
            0f,
            3f,
            1.2f
        ),

        FloatParam(
            "outer_strength",
            "Outer Strength",
            0f,
            3f,
            0.8f
        ),

        FloatParam(
            "falloff",
            "Falloff",
            0f,
            1f,
            0.5f
        ),

        FloatParam(
            "softness",
            "Softness",
            0f,
            1f,
            0.7f
        ),

        ColorParam(
            "color",
            "Color",
            0xFFFFFFFFL
        ),

        EnumParam(
            "blend_mode",
            "Blending Mode",
            listOf(
                "Screen",
                "Add",
                "Normal"
            ),
            "Screen"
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
    "id": "deep_glow_001",
    "effectId": "deep_glow",
    "displayName": "Deep Glow",
    "enabled": true,
    "params": {
        "radius": {
            "kind": "float",
            "value": 100.0
        },
        "intensity": {
            "kind": "float",
            "value": 1.2
        },
        "threshold": {
            "kind": "float",
            "value": 0.5
        },
        "core_strength": {
            "kind": "float",
            "value": 1.2
        },
        "outer_strength": {
            "kind": "float",
            "value": 0.8
        },
        "falloff": {
            "kind": "float",
            "value": 0.5
        },
        "softness": {
            "kind": "float",
            "value": 0.7
        },
        "color": {
            "kind": "color",
            "argb": -1
        },
        "blend_mode": {
            "kind": "enum",
            "value": "Screen"
        },
        "opacity": {
            "kind": "float",
            "value": 1.0
        }
    }
}

*/

// ============================================================
// DEEP GLOW PROCESSOR
// MULTI-SCALE LUMINANCE BLOOM
// SHARED PREVIEW + EXPORT
// ============================================================

internal object DeepGlowEffect {

    private const val MAX_WORK_EDGE = 320

    private const val MAX_WORK_PIXELS =
        MAX_WORK_EDGE * MAX_WORK_EDGE

    private const val REFERENCE_EDGE = 1080f

    private const val DEFAULT_COLOR =
        0xFFFFFFFFL

    private const val PRECISION = 16

    private const val MAX_MASK_VALUE =
        255 * PRECISION

    // ========================================================
    // REUSABLE PROCESSING STATE
    // ========================================================

    private class Scratch {

        var workBitmap: Bitmap? = null

        var mask = IntArray(0)

        var temp = IntArray(0)

        var accumulator = IntArray(0)

        val brightnessLut = IntArray(256)

        val falloffLut =
            IntArray(MAX_MASK_VALUE + 1)

        var thresholdKey = -1

        var softnessKey = -1

        var falloffKey = -1

        val workCanvas = Canvas()

        val outputCanvas = Canvas()

        val workRect = Rect()

        val outputRect = Rect()

        val sourcePaint = Paint().apply {

            isFilterBitmap = true

            xfermode = PorterDuffXfermode(
                PorterDuff.Mode.SRC
            )
        }

        val glowPaint = Paint().apply {

            isFilterBitmap = true
        }

        val screenMode = PorterDuffXfermode(
            PorterDuff.Mode.SCREEN
        )

        val addMode = PorterDuffXfermode(
            PorterDuff.Mode.ADD
        )

        // ====================================================
        // BUFFER MANAGEMENT
        // ====================================================

        fun prepare(
            width: Int,
            height: Int
        ): Bitmap {

            val required = width * height

            if (mask.size < required) {

                val capacity = max(
                    required,
                    min(
                        MAX_WORK_PIXELS,
                        mask.size + mask.size / 2
                    )
                )

                mask = IntArray(capacity)

                temp = IntArray(capacity)

                accumulator = IntArray(capacity)
            }

            val existing = workBitmap

            if (
                existing != null &&
                !existing.isRecycled
            ) {

                if (
                    existing.width == width &&
                    existing.height == height
                ) {

                    return existing
                }

                workCanvas.setBitmap(null)

                if (
                    existing.isMutable &&
                    existing.allocationByteCount >=
                    required * 4
                ) {

                    existing.reconfigure(
                        width,
                        height,
                        Bitmap.Config.ARGB_8888
                    )

                    workCanvas.setBitmap(existing)

                    return existing
                }

                existing.recycle()
            }

            val created = Bitmap.createBitmap(
                width,
                height,
                Bitmap.Config.ARGB_8888
            )

            workBitmap = created

            workCanvas.setBitmap(created)

            return created
        }

        // ====================================================
        // BRIGHTNESS THRESHOLD LOOKUP TABLE
        // ====================================================

        fun updateBrightnessLut(
            threshold: Float,
            softness: Float
        ) {

            val thresholdInt =
                (threshold * 255f)
                    .roundToInt()
                    .coerceIn(0, 255)

            val softnessInt =
                (softness * 255f)
                    .roundToInt()
                    .coerceIn(0, 255)

            if (
                thresholdKey == thresholdInt &&
                softnessKey == softnessInt
            ) {

                return
            }

            thresholdKey = thresholdInt

            softnessKey = softnessInt

            val transition = (
                (255 - thresholdInt) *
                (softnessInt / 255f)
            ).roundToInt()

            var i = 0

            while (i < 256) {

                brightnessLut[i] = when {

                    i <= thresholdInt -> 0

                    transition <= 0 ->
                        i * PRECISION

                    i >= thresholdInt + transition ->
                        i * PRECISION

                    else -> {

                        val t = (
                            (i - thresholdInt)
                                .toFloat() / transition
                        ).coerceIn(0f, 1f)

                        val smooth =
                            t * t * (3f - 2f * t)

                        (
                            i * PRECISION * smooth
                        ).roundToInt().coerceIn(
                            0,
                            MAX_MASK_VALUE
                        )
                    }
                }

                i++
            }
        }

        // ====================================================
        // ATMOSPHERIC FALLOFF LOOKUP TABLE
        // ====================================================

        fun updateFalloffLut(
            falloff: Float
        ) {

            val key =
                (falloff * 512f)
                    .roundToInt()
                    .coerceIn(0, 512)

            if (falloffKey == key) {
                return
            }

            falloffKey = key

            val normalized = key / 512f

            val curve =
                0.2f + normalized * 1.8f

            var i = 0

            while (i <= MAX_MASK_VALUE) {

                val x =
                    i.toFloat() / MAX_MASK_VALUE

                val denominator =
                    curve + (1f - curve) * x

                val mapped =
                    x / denominator

                falloffLut[i] = (
                    mapped * MAX_MASK_VALUE
                ).roundToInt().coerceIn(
                    0,
                    MAX_MASK_VALUE
                )

                i++
            }
        }

        // ====================================================
        // RESOURCE CLEANUP
        // ====================================================

        fun release() {

            workCanvas.setBitmap(null)

            outputCanvas.setBitmap(null)

            workBitmap?.let {

                if (!it.isRecycled) {

                    it.recycle()
                }
            }

            workBitmap = null

            mask = IntArray(0)

            temp = IntArray(0)

            accumulator = IntArray(0)

            glowPaint.xfermode = null

            thresholdKey = -1

            softnessKey = -1

            falloffKey = -1
        }
    }

    // ========================================================
    // THREAD-LOCAL SCRATCH BUFFER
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

    private fun parameter(
        params: Map<String, Float>,
        key: String,
        defaultValue: Float,
        minimum: Float,
        maximum: Float
    ): Float {

        val value = params[key] ?: defaultValue

        return if (value.isFinite()) {

            value.coerceIn(minimum, maximum)

        } else {

            defaultValue
        }
    }

    // ========================================================
    // HIGHLIGHT EXTRACTION
    // ========================================================

    private fun extractHighlights(
        pixels: IntArray,
        count: Int,
        lut: IntArray
    ): Boolean {

        var hasHighlights = false

        var i = 0

        while (i < count) {

            val pixel = pixels[i]

            val alpha = pixel ushr 24

            if (alpha == 0) {

                pixels[i] = 0

                i++

                continue
            }

            val red =
                (pixel ushr 16) and 255

            val green =
                (pixel ushr 8) and 255

            val blue =
                pixel and 255

            val luminance = (
                54 * red +
                183 * green +
                19 * blue +
                128
            ) ushr 8

            val peak = max(
                red,
                max(green, blue)
            )

            // Retain highly saturated highlights.

            val brightness = (
                luminance * 3 + peak + 2
            ) ushr 2

            val extracted = lut[brightness]

            if (extracted > 0) {

                val value = (
                    extracted * alpha + 127
                ) / 255

                pixels[i] = value

                if (value > 0) {

                    hasHighlights = true
                }

            } else {

                pixels[i] = 0
            }

            i++
        }

        return hasHighlights
    }

    // ========================================================
    // WEIGHTED BLOOM ACCUMULATION
    // ========================================================

    private fun accumulate(
        mask: IntArray,
        accumulator: IntArray,
        count: Int,
        weight256: Int
    ) {

        if (weight256 <= 0) {
            return
        }

        var i = 0

        while (i < count) {

            accumulator[i] +=
                mask[i] * weight256

            i++
        }
    }

    // ========================================================
    // PROGRESSIVE MULTI-SCALE BLUR
    // ========================================================

    private fun buildDeepGlow(
        scratch: Scratch,
        width: Int,
        height: Int,
        radius: Float,
        coreStrength: Float,
        outerStrength: Float,
        softness: Float
    ) {

        val mask = scratch.mask

        val temp = scratch.temp

        val accumulator = scratch.accumulator

        val count = width * height

        java.util.Arrays.fill(
            accumulator,
            0,
            count,
            0
        )

        // Tight luminous core.

        val coreRadius = (
            radius * (0.055f + softness * 0.075f)
        ).roundToInt().coerceIn(
            1,
            MAX_WORK_EDGE
        )

        // Transitional middle halo.

        val middleRadius = (
            radius * (0.17f + softness * 0.11f)
        ).roundToInt().coerceIn(
            1,
            MAX_WORK_EDGE
        )

        // Wide atmospheric outer glow.

        val outerRadius = (
            radius * (0.42f + softness * 0.28f)
        ).roundToInt().coerceIn(
            1,
            MAX_WORK_EDGE
        )

        val coreWeight = (
            coreStrength * 256f
        ).roundToInt()

        val middleWeight = (
            outerStrength *
            (0.45f + softness * 0.2f) *
            256f
        ).roundToInt()

        val outerWeight = (
            outerStrength *
            (0.75f + softness * 0.5f) *
            256f
        ).roundToInt()

        // Stage 1 — Core.

        MotionFastMaskBlur.blur(
            data = mask,
            temp = temp,
            width = width,
            height = height,
            radius = coreRadius,
            passes = 2
        )

        if (coreWeight > 0) {

            accumulate(
                mask,
                accumulator,
                count,
                coreWeight
            )
        }

        if (
            middleWeight <= 0 &&
            outerWeight <= 0
        ) {

            return
        }

        // Stage 2 — Middle halo.
        // Reuse the previously blurred mask.

        MotionFastMaskBlur.blur(
            data = mask,
            temp = temp,
            width = width,
            height = height,
            radius = middleRadius,
            passes = 1
        )

        if (middleWeight > 0) {

            accumulate(
                mask,
                accumulator,
                count,
                middleWeight
            )
        }

        if (outerWeight <= 0) {
            return
        }

        // Stage 3 — Wide outer mist.

        MotionFastMaskBlur.blur(
            data = mask,
            temp = temp,
            width = width,
            height = height,
            radius = outerRadius,
            passes = 2
        )

        accumulate(
            mask,
            accumulator,
            count,
            outerWeight
        )
    }

    // ========================================================
    // FINAL GLOW COLORIZATION
    // ========================================================

    private fun colorize(
        scratch: Scratch,
        count: Int,
        color: Int,
        intensity: Float,
        opacity: Float
    ): Boolean {

        val accumulator = scratch.accumulator

        val pixels = scratch.mask

        val falloffLut = scratch.falloffLut

        val packedColor =
            color and 0x00FFFFFF

        val colorAlpha = color ushr 24

        val gain256 = (
            intensity * 256f
        ).roundToInt()

        val opacity256 = (
            opacity *
            (colorAlpha / 255f) *
            256f
        ).roundToInt()

        var visible = false

        var i = 0

        while (i < count) {

            val accumulated = accumulator[i]

            if (accumulated <= 0) {

                pixels[i] = 0

                i++

                continue
            }

            val normalized = (
                accumulated + 128
            ) ushr 8

            val amplified = (
                (normalized * gain256 + 128)
                    ushr 8
            ).coerceAtMost(MAX_MASK_VALUE)

            val shaped = falloffLut[amplified]

            val alpha = (
                (
                    shaped * opacity256 +
                    2048
                ) ushr 12
            ).coerceIn(0, 255)

            if (alpha > 0) {

                pixels[i] =
                    (alpha shl 24) or packedColor

                visible = true

            } else {

                pixels[i] = 0
            }

            i++
        }

        return visible
    }

    // ========================================================
    // MAIN EFFECT ENTRY
    // ========================================================

    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        c: Map<String, Int>
    ): Bitmap {

        val radius = parameter(
            p,
            "radius",
            100f,
            0f,
            400f
        )

        val intensity = parameter(
            p,
            "intensity",
            1.2f,
            0f,
            4f
        )

        val opacity = parameter(
            p,
            "opacity",
            1f,
            0f,
            1f
        )

        if (
            radius <= 0.001f ||
            intensity <= 0.001f ||
            opacity <= 0.001f
        ) {

            return src
        }

        val threshold = parameter(
            p,
            "threshold",
            0.5f,
            0f,
            1f
        )

        if (threshold >= 1f) {

            return src
        }

        val coreStrength = parameter(
            p,
            "core_strength",
            1.2f,
            0f,
            3f
        )

        val outerStrength = parameter(
            p,
            "outer_strength",
            0.8f,
            0f,
            3f
        )

        if (
            coreStrength <= 0.001f &&
            outerStrength <= 0.001f
        ) {

            return src
        }

        val falloff = parameter(
            p,
            "falloff",
            0.5f,
            0f,
            1f
        )

        val softness = parameter(
            p,
            "softness",
            0.7f,
            0f,
            1f
        )

        val blendMode = parameter(
            p,
            "blend_mode",
            0f,
            0f,
            2f
        ).roundToInt()

        val color =
            c["color"] ?: DEFAULT_COLOR.toInt()

        if ((color ushr 24) == 0) {

            return src
        }

        val width = src.width

        val height = src.height

        val longestEdge = max(
            width,
            height
        )

        // Resolution-independent radius reference.

        val scaledRadius =
            radius * longestEdge / REFERENCE_EDGE

        // Bounded processing resolution.

        val resolutionScale = min(
            1f,
            MAX_WORK_EDGE.toFloat() / longestEdge
        )

        // Adaptive downsampling for wide bloom.

        val radiusScale = min(
            1f,
            22f / max(scaledRadius, 1f)
        )

        val workScale = min(
            resolutionScale,
            max(0.125f, radiusScale)
        )

        val workWidth = (
            width * workScale
        ).roundToInt().coerceIn(
            1,
            MAX_WORK_EDGE
        )

        val workHeight = (
            height * workScale
        ).roundToInt().coerceIn(
            1,
            MAX_WORK_EDGE
        )

        val actualScale = max(
            workWidth,
            workHeight
        ).toFloat() / longestEdge

        val workRadius = (
            scaledRadius * actualScale
        ).coerceIn(
            0.01f,
            MAX_WORK_EDGE.toFloat()
        )

        val scratch =
            checkNotNull(scratchLocal.get())

        val workBitmap = scratch.prepare(
            workWidth,
            workHeight
        )

        scratch.updateBrightnessLut(
            threshold,
            softness
        )

        scratch.updateFalloffLut(
            falloff
        )

        val workRect = scratch.workRect

        workRect.set(
            0,
            0,
            workWidth,
            workHeight
        )

        // Downsample original layer only once.

        scratch.workCanvas.drawBitmap(
            src,
            null,
            workRect,
            scratch.sourcePaint
        )

        val count = workWidth * workHeight

        workBitmap.getPixels(
            scratch.mask,
            0,
            workWidth,
            0,
            0,
            workWidth,
            workHeight
        )

        // Extract bright regions.

        val hasHighlights = extractHighlights(
            scratch.mask,
            count,
            scratch.brightnessLut
        )

        if (!hasHighlights) {

            return src
        }

        // Generate core, middle halo and outer mist.

        buildDeepGlow(
            scratch = scratch,
            width = workWidth,
            height = workHeight,
            radius = workRadius,
            coreStrength = coreStrength,
            outerStrength = outerStrength,
            softness = softness
        )

        // Combine the three scales into one glow mask.

        val hasGlow = colorize(
            scratch = scratch,
            count = count,
            color = color,
            intensity = intensity,
            opacity = opacity
        )

        if (!hasGlow) {

            return src
        }

        workBitmap.setPixels(
            scratch.mask,
            0,
            workWidth,
            0,
            0,
            workWidth,
            workHeight
        )

        // Allocate only the required output bitmap.

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        val canvas = scratch.outputCanvas

        val outputRect = scratch.outputRect

        outputRect.set(
            0,
            0,
            width,
            height
        )

        val glowPaint = scratch.glowPaint

        canvas.setBitmap(output)

        try {

            // Original layer.

            canvas.drawBitmap(
                src,
                null,
                outputRect,
                scratch.sourcePaint
            )

            // Final bloom compositing.

            glowPaint.xfermode = when (blendMode) {

                0 -> scratch.screenMode

                1 -> scratch.addMode

                else -> null
            }

            canvas.drawBitmap(
                workBitmap,
                null,
                outputRect,
                glowPaint
            )

        } finally {

            glowPaint.xfermode = null

            canvas.setBitmap(null)
        }

        return output
    }
}
