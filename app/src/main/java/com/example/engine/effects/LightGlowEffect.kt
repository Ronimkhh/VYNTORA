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

internal object LightGlowEffect {

    private const val MAX_WORK_EDGE = 512

    private const val REFERENCE_EDGE = 1080f

    private const val DEFAULT_COLOR =
        0xFFFFFFFFL

    private class Scratch {

        var bitmap: Bitmap? = null

        var pixels = IntArray(0)

        var temp = IntArray(0)

        val brightnessLut = IntArray(256)

        var thresholdKey = -1

        var kneeKey = -1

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

        fun prepare(
            width: Int,
            height: Int
        ): Bitmap {

            val required = width * height

            if (pixels.size < required) {

                val capacity = max(
                    required,
                    min(
                        MAX_WORK_EDGE * MAX_WORK_EDGE,
                        pixels.size + pixels.size / 2
                    )
                )

                pixels = IntArray(capacity)

                temp = IntArray(capacity)
            }

            val current = bitmap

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

            bitmap = created

            workCanvas.setBitmap(created)

            return created
        }

        fun updateBrightnessLut(
            threshold: Float,
            knee: Float
        ) {

            val thresholdInt =
                (threshold * 255f)
                    .roundToInt()
                    .coerceIn(0, 255)

            val kneeInt =
                (knee * 255f)
                    .roundToInt()
                    .coerceIn(0, 255)

            if (
                thresholdKey == thresholdInt &&
                kneeKey == kneeInt
            ) {
                return
            }

            thresholdKey = thresholdInt

            kneeKey = kneeInt

            val transition = min(
                kneeInt,
                255 - thresholdInt
            )

            var i = 0

            while (i < 256) {

                brightnessLut[i] = when {

                    i <= thresholdInt -> 0

                    transition <= 0 -> i

                    i >= thresholdInt + transition ->
                        i

                    else -> {

                        val t =
                            (i - thresholdInt)
                                .toFloat() / transition

                        val smooth =
                            t * t * (3f - 2f * t)

                        (i * smooth)
                            .roundToInt()
                            .coerceIn(0, 255)
                    }
                }

                i++
            }
        }

        fun release() {

            workCanvas.setBitmap(null)

            outputCanvas.setBitmap(null)

            bitmap?.let {

                if (!it.isRecycled) {
                    it.recycle()
                }
            }

            bitmap = null

            pixels = IntArray(0)

            temp = IntArray(0)

            thresholdKey = -1

            kneeKey = -1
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

    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        c: Map<String, Int>
    ): Bitmap {

        val radius = parameter(
            p,
            "radius",
            50f,
            0f,
            400f
        )

        val intensity = parameter(
            p,
            "intensity",
            1f,
            0f,
            3f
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
            0.65f,
            0f,
            1f
        )

        if (threshold >= 1f) {
            return src
        }

        val softKnee = parameter(
            p,
            "soft_knee",
            0.25f,
            0f,
            1f
        )

        val colorize = parameter(
            p,
            "colorize",
            1f,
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

        val colorAlpha = color ushr 24

        if (colorAlpha == 0) {
            return src
        }

        val width = src.width

        val height = src.height

        val longestEdge = max(
            width,
            height
        )

        val scaledRadius =
            radius * longestEdge / REFERENCE_EDGE

        val targetScale = min(
            1f,
            MAX_WORK_EDGE.toFloat() / longestEdge
        )

        val radiusScale = min(
            1f,
            16f / max(scaledRadius, 1f)
        )

        val workScale = min(
            targetScale,
            max(0.125f, radiusScale)
        )

        val workWidth =
            (width * workScale)
                .roundToInt()
                .coerceIn(1, MAX_WORK_EDGE)

        val workHeight =
            (height * workScale)
                .roundToInt()
                .coerceIn(1, MAX_WORK_EDGE)

        val workRadius =
            (scaledRadius * workScale * 0.65f)
                .roundToInt()
                .coerceIn(1, MAX_WORK_EDGE)

        val scratch =
            checkNotNull(scratchLocal.get())

        val workBitmap = scratch.prepare(
            workWidth,
            workHeight
        )

        scratch.updateBrightnessLut(
            threshold,
            softKnee
        )

        val workRect = scratch.workRect

        workRect.set(
            0,
            0,
            workWidth,
            workHeight
        )

        scratch.workCanvas.drawBitmap(
            src,
            null,
            workRect,
            scratch.sourcePaint
        )

        val pixels = scratch.pixels

        val temp = scratch.temp

        val lut = scratch.brightnessLut

        val count = workWidth * workHeight

        workBitmap.getPixels(
            pixels,
            0,
            workWidth,
            0,
            0,
            workWidth,
            workHeight
        )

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

            val brightness = (
                54 * red +
                183 * green +
                19 * blue +
                128
            ) ushr 8

            val extracted =
                lut[brightness]

            if (extracted == 0) {

                pixels[i] = 0

            } else {

                val value = (
                    extracted * alpha + 127
                ) / 255

                pixels[i] = value

                if (value > 0) {
                    hasHighlights = true
                }
            }

            i++
        }

        if (!hasHighlights) {
            return src
        }

        MotionFastMaskBlur.blur(
            data = pixels,
            temp = temp,
            width = workWidth,
            height = workHeight,
            radius = workRadius,
            passes = 2
        )

        val sourceRed =
            (color ushr 16) and 255

        val sourceGreen =
            (color ushr 8) and 255

        val sourceBlue =
            color and 255

        val glowRed = (
            255f +
            (sourceRed - 255f) * colorize
        ).roundToInt().coerceIn(0, 255)

        val glowGreen = (
            255f +
            (sourceGreen - 255f) * colorize
        ).roundToInt().coerceIn(0, 255)

        val glowBlue = (
            255f +
            (sourceBlue - 255f) * colorize
        ).roundToInt().coerceIn(0, 255)

        val packedColor =
            (glowRed shl 16) or
            (glowGreen shl 8) or
            glowBlue

        val gain256 = (
            intensity *
            (colorAlpha / 255f) *
            256f
        ).roundToInt()

        val opacity256 = (
            opacity * 256f
        ).roundToInt()

        var hasGlow = false

        i = 0

        while (i < count) {

            val value = pixels[i]

            if (value <= 0) {

                pixels[i] = 0

                i++

                continue
            }

            val amplified = (
                (value * gain256 + 128)
                    ushr 8
            ).coerceAtMost(255)

            val alpha = (
                (amplified * opacity256 + 128)
                    ushr 8
            ).coerceIn(0, 255)

            if (alpha > 0) {

                pixels[i] =
                    (alpha shl 24) or
                    packedColor

                hasGlow = true

            } else {

                pixels[i] = 0
            }

            i++
        }

        if (!hasGlow) {
            return src
        }

        workBitmap.setPixels(
            pixels,
            0,
            workWidth,
            0,
            0,
            workWidth,
            workHeight
        )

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

            canvas.drawBitmap(
                src,
                null,
                outputRect,
                scratch.sourcePaint
            )

            glowPaint.xfermode = when (
                blendMode
            ) {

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
