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

internal object WarmGlowEffect {

    private const val MAX_WORK_EDGE = 512

    private const val DEFAULT_COLOR =
        0xFFFFB36BL

    private const val REFERENCE_EDGE = 1080f

    private class Scratch {

        var workBitmap: Bitmap? = null

        var pixels = IntArray(0)
        var mask = IntArray(0)
        var temp = IntArray(0)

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

        val insideMaskMode =
            PorterDuffXfermode(
                PorterDuff.Mode.SRC_ATOP
            )

        val outsideMaskMode =
            PorterDuffXfermode(
                PorterDuff.Mode.DST_OVER
            )

        fun prepare(
            width: Int,
            height: Int
        ): Bitmap {

            val required = width * height

            if (pixels.size < required) {

                pixels = IntArray(required)
                mask = IntArray(required)
                temp = IntArray(required)
            }

            val existing = workBitmap

            if (
                existing != null &&
                !existing.isRecycled &&
                existing.width == width &&
                existing.height == height
            ) {
                return existing
            }

            workCanvas.setBitmap(null)

            if (
                existing != null &&
                !existing.isRecycled
            ) {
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

        fun release() {

            workCanvas.setBitmap(null)
            outputCanvas.setBitmap(null)

            workBitmap?.let {

                if (!it.isRecycled) {
                    it.recycle()
                }
            }

            workBitmap = null

            pixels = IntArray(0)
            mask = IntArray(0)
            temp = IntArray(0)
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

    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        c: Map<String, Int>,
        b: Map<String, Boolean>
    ): Bitmap {

        val radius = (
            p["radius"] ?: 40f
        ).coerceIn(0f, 400f)

        val intensity = (
            p["intensity"] ?: 0.7f
        ).coerceIn(0f, 2f)

        val opacity = (
            p["opacity"] ?: 1f
        ).coerceIn(0f, 1f)

        if (
            radius <= 0.001f ||
            intensity <= 0.001f ||
            opacity <= 0.001f
        ) {
            return src
        }

        val warmth = (
            p["warmth"] ?: 0.65f
        ).coerceIn(0f, 1f)

        val threshold = (
            p["threshold"] ?: 0.45f
        ).coerceIn(0f, 1f)

        val shadowPreservation = (
            p["shadow_preservation"] ?: 0.6f
        ).coerceIn(0f, 1f)

        val color = c["color"]
            ?: DEFAULT_COLOR.toInt()

        val maskEnabled =
            b["mask"] ?: false

        val invertMask =
            b["invert_mask"] ?: false

        val colorAlpha = color ushr 24

        if (
            colorAlpha == 0 ||
            threshold <= 0.001f
        ) {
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

        val downsample = when {

            scaledRadius >= 96f -> 8f

            scaledRadius >= 32f -> 4f

            scaledRadius >= 8f -> 2f

            else -> 1f
        }

        val workScale = min(
            1f / downsample,
            MAX_WORK_EDGE.toFloat() / longestEdge
        )

        val workWidth = (
            width * workScale
        ).roundToInt().coerceAtLeast(1)

        val workHeight = (
            height * workScale
        ).roundToInt().coerceAtLeast(1)

        val workRadius = (
            scaledRadius * workScale * 0.65f
        ).roundToInt().coerceIn(
            1,
            MAX_WORK_EDGE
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

        scratch.workCanvas.drawBitmap(
            src,
            null,
            workRect,
            scratch.sourcePaint
        )

        val pixels = scratch.pixels
        val glowMask = scratch.mask
        val temp = scratch.temp

        val count =
            workWidth * workHeight

        workBitmap.getPixels(
            pixels,
            0,
            workWidth,
            0,
            0,
            workWidth,
            workHeight
        )

        val threshold255 = (
            threshold * 255f
        ).roundToInt().coerceAtLeast(1)

        var hasShadow = false

        var i = 0

        while (i < count) {

            val pixel = pixels[i]

            val alpha = pixel ushr 24

            if (alpha == 0) {

                glowMask[i] = 0

                // Transparent areas should not
                // suppress the surrounding glow.
                pixels[i] = 255

                i++

                continue
            }

            val red =
                (pixel ushr 16) and 255

            val green =
                (pixel ushr 8) and 255

            val blue =
                pixel and 255

            val luma = (
                77 * red +
                150 * green +
                29 * blue +
                128
            ) ushr 8

            pixels[i] = luma

            val shadow =
                threshold255 - luma

            if (shadow > 0) {

                val value =
                    (shadow * alpha) /
                    threshold255

                glowMask[i] = value

                if (value > 0) {
                    hasShadow = true
                }

            } else {

                glowMask[i] = 0
            }

            i++
        }

        if (!hasShadow) {
            return src
        }

        MotionFastMaskBlur.blur(
            data = glowMask,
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
            (sourceRed - 255f) * warmth
        ).roundToInt().coerceIn(0, 255)

        val glowGreen = (
            255f +
            (sourceGreen - 255f) * warmth
        ).roundToInt().coerceIn(0, 255)

        val glowBlue = (
            255f +
            (sourceBlue - 255f) * warmth
        ).roundToInt().coerceIn(0, 255)

        val packedColor =
            (glowRed shl 16) or
            (glowGreen shl 8) or
            glowBlue

        val strength256 = (
            intensity *
            opacity *
            (colorAlpha / 255f) *
            256f
        ).roundToInt()

        val preservation256 = (
            shadowPreservation * 256f
        ).roundToInt()

        var hasGlow = false

        i = 0

        while (i < count) {

            val blurredAlpha = glowMask[i]

            if (blurredAlpha == 0) {

                pixels[i] = 0

                i++

                continue
            }

            val luma = pixels[i]

            val darkness =
                255 - luma

            val preservation =
                256 - (
                    darkness *
                    preservation256 /
                    255
                )

            val alpha = (
                (
                    blurredAlpha *
                    strength256 *
                    preservation +
                    32768
                ) ushr 16
            ).coerceIn(0, 255)

            if (alpha > 0) {

                pixels[i] =
                    (alpha shl 24) or packedColor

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

        val outputCanvas =
            scratch.outputCanvas

        val outputRect =
            scratch.outputRect

        outputRect.set(
            0,
            0,
            width,
            height
        )

        val glowPaint = scratch.glowPaint

        outputCanvas.setBitmap(output)

        try {

            outputCanvas.drawBitmap(
                src,
                null,
                outputRect,
                scratch.sourcePaint
            )

            glowPaint.xfermode = when {

                !maskEnabled -> null

                invertMask ->
                    scratch.outsideMaskMode

                else ->
                    scratch.insideMaskMode
            }

            outputCanvas.drawBitmap(
                workBitmap,
                null,
                outputRect,
                glowPaint
            )

        } finally {

            glowPaint.xfermode = null

            outputCanvas.setBitmap(null)
        }

        return output
    }
}