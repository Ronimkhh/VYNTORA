package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ============================================================
// EFFECT CATALOG DEFINITION
// Location: EffectCatalogPart1.kt or EffectCatalogPart2.kt
// ============================================================

/*

EffectDefinition(
    id = "soft_glow",
    name = "Soft Glow",
    category = EffectCategory.GLOW_LIGHT,

    description = "Creates a soft dreamy glow by blending a smoothly blurred copy of the original image.",

    params = listOf(

        FloatParam(
            "radius",
            "Radius",
            0f,
            400f,
            35f
        ),

        FloatParam(
            "strength",
            "Strength",
            0f,
            2f,
            0.65f
        ),

        FloatParam(
            "brightness",
            "Brightness",
            -1f,
            1f,
            0f
        ),

        FloatParam(
            "saturation",
            "Saturation",
            0f,
            2f,
            1f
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
// Existing project serialization handles this automatically.
// ============================================================

/*

{
    "id": "soft_glow_001",
    "effectId": "soft_glow",
    "displayName": "Soft Glow",
    "enabled": true,
    "params": {
        "radius": {
            "kind": "float",
            "value": 35.0
        },
        "strength": {
            "kind": "float",
            "value": 0.65
        },
        "brightness": {
            "kind": "float",
            "value": 0.0
        },
        "saturation": {
            "kind": "float",
            "value": 1.0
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
// BITMAP EFFECT PROCESSOR
// SHARED PREVIEW + EXPORT
// ============================================================

internal object SoftGlowEffect {

    private const val MAX_WORK_EDGE = 384

    private const val REFERENCE_EDGE = 1080f

    private const val MAX_PIXELS =
        MAX_WORK_EDGE * MAX_WORK_EDGE

    private class Scratch {

        var workBitmap: Bitmap? = null

        var source = IntArray(0)

        var result = IntArray(0)

        var channel = IntArray(0)

        var temp = IntArray(0)

        val workCanvas = Canvas()

        val outputCanvas = Canvas()

        val workRect = Rect()

        val outputRect = Rect()

        val colorMatrix = ColorMatrix()

        var cachedFilter: ColorMatrixColorFilter? = null

        var brightnessKey = Int.MIN_VALUE

        var saturationKey = Int.MIN_VALUE

        var exposureKey = Int.MIN_VALUE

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

        fun prepare(
            width: Int,
            height: Int
        ): Bitmap {

            val required = width * height

            if (source.size < required) {

                val capacity = max(
                    required,
                    min(
                        MAX_PIXELS,
                        source.size + source.size / 2
                    )
                )

                source = IntArray(capacity)

                result = IntArray(capacity)

                channel = IntArray(capacity)

                temp = IntArray(capacity)
            }

            val current = workBitmap

            if (
                current != null &&
                !current.isRecycled
            ) {

                if (
                    current.width == width &&
                    current.height == height
                ) {
                    return current
                }

                workCanvas.setBitmap(null)

                if (
                    current.isMutable &&
                    current.allocationByteCount >=
                    required * 4
                ) {

                    current.reconfigure(
                        width,
                        height,
                        Bitmap.Config.ARGB_8888
                    )

                    workCanvas.setBitmap(current)

                    return current
                }

                current.recycle()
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

        fun updateColorFilter(
            brightness: Float,
            saturation: Float,
            exposure: Float
        ): ColorMatrixColorFilter? {

            val bk =
                (brightness * 1024f).roundToInt()

            val sk =
                (saturation * 1024f).roundToInt()

            val ek =
                (exposure * 1024f).roundToInt()

            if (
                brightnessKey == bk &&
                saturationKey == sk &&
                exposureKey == ek
            ) {
                return cachedFilter
            }

            brightnessKey = bk

            saturationKey = sk

            exposureKey = ek

            if (
                bk == 0 &&
                sk == 1024 &&
                ek == 1024
            ) {

                cachedFilter = null

                return null
            }

            colorMatrix.setSaturation(
                sk / 1024f
            )

            val values = colorMatrix.array

            val gain = ek / 1024f

            val offset = bk / 1024f * 255f

            var row = 0

            while (row < 3) {

                val index = row * 5

                values[index] *= gain

                values[index + 1] *= gain

                values[index + 2] *= gain

                values[index + 4] = offset

                row++
            }

            cachedFilter =
                ColorMatrixColorFilter(colorMatrix)

            return cachedFilter
        }

        fun release() {

            workCanvas.setBitmap(null)

            outputCanvas.setBitmap(null)

            workBitmap?.let {

                if (!it.isRecycled) {
                    it.recycle()
                }
            }

            workBitmap = null

            source = IntArray(0)

            result = IntArray(0)

            channel = IntArray(0)

            temp = IntArray(0)

            glowPaint.colorFilter = null

            glowPaint.xfermode = null

            cachedFilter = null

            brightnessKey = Int.MIN_VALUE

            saturationKey = Int.MIN_VALUE

            exposureKey = Int.MIN_VALUE
        }
    }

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
    // ALPHA-AWARE RGB BLUR
    // ========================================================

    private fun blurImage(
        scratch: Scratch,
        width: Int,
        height: Int,
        radius: Int
    ): Boolean {

        val source = scratch.source

        val result = scratch.result

        val channel = scratch.channel

        val temp = scratch.temp

        val count = width * height

        var fullyOpaque = true

        var hasVisiblePixels = false

        var i = 0

        while (i < count) {

            val alpha = source[i] ushr 24

            channel[i] = alpha

            if (alpha != 255) {
                fullyOpaque = false
            }

            if (alpha > 0) {
                hasVisiblePixels = true
            }

            i++
        }

        if (!hasVisiblePixels) {
            return false
        }

        // Skip alpha blur for fully opaque images.

        if (fullyOpaque) {

            java.util.Arrays.fill(
                result,
                0,
                count,
                0xFF000000.toInt()
            )

        } else {

            MotionFastMaskBlur.blur(
                data = channel,
                temp = temp,
                width = width,
                height = height,
                radius = radius,
                passes = 2
            )

            i = 0

            while (i < count) {

                result[i] = channel[i] shl 24

                i++
            }
        }

        // Process RGB channels individually.
        // Premultiply before blur to avoid dark transparent edges.

        var shift = 16

        while (shift >= 0) {

            i = 0

            if (fullyOpaque) {

                while (i < count) {

                    channel[i] =
                        (source[i] ushr shift) and 255

                    i++
                }

            } else {

                while (i < count) {

                    val pixel = source[i]

                    val alpha = pixel ushr 24

                    val value =
                        (pixel ushr shift) and 255

                    channel[i] =
                        (value * alpha + 127) / 255

                    i++
                }
            }

            MotionFastMaskBlur.blur(
                data = channel,
                temp = temp,
                width = width,
                height = height,
                radius = radius,
                passes = 2
            )

            i = 0

            if (fullyOpaque) {

                while (i < count) {

                    result[i] =
                        result[i] or
                        (channel[i] shl shift)

                    i++
                }

            } else {

                while (i < count) {

                    val alpha = result[i] ushr 24

                    if (alpha > 0) {

                        val restored = (
                            (
                                channel[i] * 255 +
                                alpha / 2
                            ) / alpha
                        ).coerceAtMost(255)

                        result[i] =
                            result[i] or
                            (restored shl shift)
                    }

                    i++
                }
            }

            shift -= 8
        }

        return true
    }

    // ========================================================
    // MAIN EFFECT ENTRY
    // ========================================================

    fun apply(
        src: Bitmap,
        p: Map<String, Float>
    ): Bitmap {

        val radius = parameter(
            p,
            "radius",
            35f,
            0f,
            400f
        )

        val strength = parameter(
            p,
            "strength",
            0.65f,
            0f,
            2f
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
            strength <= 0.001f ||
            opacity <= 0.001f
        ) {
            return src
        }

        val brightness = parameter(
            p,
            "brightness",
            0f,
            -1f,
            1f
        )

        val saturation = parameter(
            p,
            "saturation",
            1f,
            0f,
            2f
        )

        val blendMode = parameter(
            p,
            "blend_mode",
            0f,
            0f,
            2f
        ).roundToInt()

        val width = src.width

        val height = src.height

        val longestEdge = max(
            width,
            height
        )

        val scaledRadius =
            radius * longestEdge / REFERENCE_EDGE

        // Adaptive processing resolution.

        val resolutionScale = min(
            1f,
            MAX_WORK_EDGE.toFloat() / longestEdge
        )

        val radiusScale = min(
            1f,
            12f / max(scaledRadius, 1f)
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

        val workRadius = (
            scaledRadius * workScale * 0.65f
        ).roundToInt().coerceIn(
            1,
            MAX_WORK_EDGE
        )

        val blendAlpha = (
            min(strength, 1f) *
            opacity *
            255f
        ).roundToInt().coerceIn(0, 255)

        if (blendAlpha == 0) {
            return src
        }

        val exposure = max(
            1f,
            strength
        )

        val scratch =
            checkNotNull(scratchLocal.get())

        val workBitmap = scratch.prepare(
            workWidth,
            workHeight
        )

        val workRect = scratch.workRect

        workRect.set(
            0,
            0,
            workWidth,
            workHeight
        )

        // Downsample original image.

        scratch.workCanvas.drawBitmap(
            src,
            null,
            workRect,
            scratch.sourcePaint
        )

        workBitmap.getPixels(
            scratch.source,
            0,
            workWidth,
            0,
            0,
            workWidth,
            workHeight
        )

        // Actual separable RGB blur.

        val visible = blurImage(
            scratch,
            workWidth,
            workHeight,
            workRadius
        )

        if (!visible) {
            return src
        }

        workBitmap.setPixels(
            scratch.result,
            0,
            workWidth,
            0,
            0,
            workWidth,
            workHeight
        )

        // Apply color adjustments at reduced resolution.

        val filter = scratch.updateColorFilter(
            brightness,
            saturation,
            exposure
        )

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        val outputRect = scratch.outputRect

        outputRect.set(
            0,
            0,
            width,
            height
        )

        val canvas = scratch.outputCanvas

        val glowPaint = scratch.glowPaint

        canvas.setBitmap(output)

        try {

            // Original image.

            canvas.drawBitmap(
                src,
                null,
                outputRect,
                scratch.sourcePaint
            )

            // Blurred copy compositing.

            glowPaint.alpha = blendAlpha

            glowPaint.colorFilter = filter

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

            glowPaint.alpha = 255

            glowPaint.colorFilter = null

            glowPaint.xfermode = null

            canvas.setBitmap(null)
        }

        return output
    }
}
