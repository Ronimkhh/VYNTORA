package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// ============================================================
// EFFECT CATALOG DEFINITION
// ============================================================

/*

EffectDefinition(
    id = "drop_shadow",
    name = "Drop Shadow",
    category = EffectCategory.GLOW_LIGHT,

    description = "Creates a smooth adjustable shadow behind the original layer with directional offset, spread, softness and independent shadow opacity.",

    params = listOf(

        FloatParam(
            "distance",
            "Distance",
            0f,
            1000f,
            20f
        ),

        FloatParam(
            "angle",
            "Angle",
            -3600f,
            3600f,
            45f,
            "deg"
        ),

        FloatParam(
            "blur",
            "Blur",
            0f,
            400f,
            20f
        ),

        FloatParam(
            "spread",
            "Spread",
            0f,
            200f,
            0f
        ),

        ColorParam(
            "color",
            "Color",
            0xFF000000L
        ),

        FloatParam(
            "alpha",
            "Alpha",
            0f,
            1f,
            0.7f
        ),

        BoolParam(
            "shadow_only",
            "Shadow Only",
            false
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
    "id": "drop_shadow_001",
    "effectId": "drop_shadow",
    "displayName": "Drop Shadow",
    "enabled": true,
    "params": {
        "distance": {
            "kind": "float",
            "value": 20.0
        },
        "angle": {
            "kind": "float",
            "value": 45.0
        },
        "blur": {
            "kind": "float",
            "value": 20.0
        },
        "spread": {
            "kind": "float",
            "value": 0.0
        },
        "color": {
            "kind": "color",
            "argb": -16777216
        },
        "alpha": {
            "kind": "float",
            "value": 0.7
        },
        "shadow_only": {
            "kind": "bool",
            "value": false
        }
    }
}

*/

// ============================================================
// DROP SHADOW PROCESSOR
// SHARED PREVIEW AND EXPORT
// ============================================================

internal object DropShadowEffect {

    private const val REFERENCE_EDGE = 1080f

    private const val DEFAULT_COLOR =
        0xFF000000L

    private const val EPSILON = 0.0001f

    private const val PRECISION = 64

    private const val BLUR_PASSES = 3

    private const val DEG_TO_RAD =
        0.017453292519943295

    // Maximum retained alpha buffer per rendering thread.
    // Larger buffers are released after processing.

    private const val MAX_RETAINED_BYTES =
        2 * 1024 * 1024

    // ========================================================
    // REUSABLE THREAD-LOCAL PROCESSING STATE
    // ========================================================

    private class Scratch {

        var alphaBytes = ByteArray(0)

        var alphaBuffer: ByteBuffer? = null

        var lineA = IntArray(0)

        var lineB = IntArray(0)

        var queue = IntArray(0)

        val canvas = Canvas()

        val sourceRect = Rect()

        val shadowRect = RectF()

        val shadowPaint = Paint().apply {

            isFilterBitmap = true
        }

        val sourcePaint = Paint()

        var cachedAngle = Double.NaN

        var directionX = 1f

        var directionY = 0f

        var cachedColor = 0

        var cachedOpacity = -1

        // ====================================================
        // REUSABLE BUFFER PREPARATION
        // ====================================================

        fun prepare(
            byteCount: Int,
            longestEdge: Int
        ) {

            if (alphaBytes.size < byteCount) {

                alphaBytes = ByteArray(byteCount)

                alphaBuffer =
                    ByteBuffer.wrap(alphaBytes)
            }

            if (lineA.size < longestEdge) {

                lineA = IntArray(longestEdge)

                lineB = IntArray(longestEdge)

                queue = IntArray(longestEdge)
            }
        }

        // ====================================================
        // CACHED SHADOW DIRECTION
        // ====================================================

        fun updateDirection(
            angle: Float
        ) {

            val normalized = (
                (angle.toDouble() % 360.0) +
                360.0
            ) % 360.0

            if (cachedAngle == normalized) {

                return
            }

            cachedAngle = normalized

            val radians =
                normalized * DEG_TO_RAD

            var dx = cos(radians)

            var dy = sin(radians)

            if (abs(dx) < 0.0000001) {

                dx = 0.0
            }

            if (abs(dy) < 0.0000001) {

                dy = 0.0
            }

            directionX = dx.toFloat()

            directionY = dy.toFloat()
        }

        // ====================================================
        // CACHED SHADOW COLOR
        // ====================================================

        fun updateColor(
            color: Int,
            opacity: Int
        ) {

            if (
                cachedColor == color &&
                cachedOpacity == opacity
            ) {

                return
            }

            cachedColor = color

            cachedOpacity = opacity

            shadowPaint.color =
                (color and 0x00FFFFFF) or
                (opacity shl 24)
        }

        // ====================================================
        // LIMIT RETAINED MEMORY
        // ====================================================

        fun trimLargeBuffer() {

            if (
                alphaBytes.size >
                MAX_RETAINED_BYTES
            ) {

                alphaBuffer = null

                alphaBytes = ByteArray(0)
            }
        }

        // ====================================================
        // RESOURCE CLEANUP
        // ====================================================

        fun release() {

            canvas.setBitmap(null)

            alphaBuffer = null

            alphaBytes = ByteArray(0)

            lineA = IntArray(0)

            lineB = IntArray(0)

            queue = IntArray(0)

            cachedAngle = Double.NaN

            cachedColor = 0

            cachedOpacity = -1
        }
    }

    // ========================================================
    // THREAD SAFETY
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
    // TRANSPARENT OUTPUT
    // ========================================================

    private fun transparentOutput(
        src: Bitmap
    ): Bitmap {

        val output = Bitmap.createBitmap(
            src.width,
            src.height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        return output
    }

    // ========================================================
    // MORPHOLOGICAL ALPHA SPREAD
    // MONOTONIC SLIDING MAXIMUM
    // LINEAR PROCESSING COMPLEXITY
    // ========================================================

    private fun spreadLine(
        source: IntArray,
        destination: IntArray,
        queue: IntArray,
        size: Int,
        radius: Int,
        fraction256: Int
    ) {

        if (size <= 1) {

            destination[0] = source[0]

            return
        }

        val r = min(
            radius,
            size - 1
        )

        val last = size - 1

        var head = 0

        var tail = 0

        var inserted = -1

        var i = 0

        while (i < size) {

            val left = max(
                0,
                i - r
            )

            val right = min(
                last,
                i + r
            )

            // Remove expired samples.

            while (
                head < tail &&
                queue[head] < left
            ) {

                head++
            }

            // Insert new samples while maintaining
            // monotonically decreasing alpha values.

            while (inserted < right) {

                inserted++

                val value =
                    source[inserted]

                while (
                    tail > head &&
                    source[queue[tail - 1]] <= value
                ) {

                    tail--
                }

                queue[tail] = inserted

                tail++
            }

            var maximum =
                source[queue[head]]

            // Fractional spread interpolation.
            // Prevents integer-radius animation stepping.

            if (fraction256 > 0) {

                var extended = maximum

                if (left > 0) {

                    extended = max(
                        extended,
                        source[left - 1]
                    )
                }

                if (right < last) {

                    extended = max(
                        extended,
                        source[right + 1]
                    )
                }

                maximum += (
                    (
                        (extended - maximum) *
                        fraction256 +
                        128
                    ) shr 8
                )
            }

            destination[i] = maximum

            i++
        }
    }

    // ========================================================
    // FRACTIONAL SLIDING WINDOW BOX BLUR
    // ZERO-PADDED BOUNDARIES
    // ========================================================

    private fun blurLine(
        source: IntArray,
        destination: IntArray,
        size: Int,
        radius: Int,
        fraction256: Int
    ) {

        if (
            radius == 0 &&
            fraction256 == 0
        ) {

            System.arraycopy(
                source,
                0,
                destination,
                0,
                size
            )

            return
        }

        // Use Long arithmetic for large kernels and
        // fixed-point accumulators.

        val denominator =
            (radius * 2L + 1L) * 256L +
            fraction256 * 2L

        val rounding =
            denominator / 2L

        var sum = 0L

        val initialEnd = min(
            radius,
            size - 1
        )

        var i = 0

        while (i <= initialEnd) {

            sum += source[i].toLong()

            i++
        }

        i = 0

        while (i < size) {

            val outsideLeft =
                i - radius - 1

            val outsideRight =
                i + radius + 1

            var edge = 0

            if (fraction256 > 0) {

                if (outsideLeft >= 0) {

                    edge += source[outsideLeft]
                }

                if (outsideRight < size) {

                    edge += source[outsideRight]
                }
            }

            val weighted =
                sum * 256L +
                edge.toLong() * fraction256

            destination[i] = (
                (weighted + rounding) /
                denominator
            ).toInt()

            val removeIndex =
                i - radius

            val addIndex =
                i + radius + 1

            if (removeIndex >= 0) {

                sum -= source[removeIndex].toLong()
            }

            if (addIndex < size) {

                sum += source[addIndex].toLong()
            }

            i++
        }
    }

    // ========================================================
    // GENERAL SINGLE-CHANNEL AXIS PROCESSOR
    // ========================================================

    private fun processAxis(
        scratch: Scratch,
        width: Int,
        height: Int,
        rowBytes: Int,
        horizontal: Boolean,
        spreadRadius: Int,
        spreadFraction: Int,
        blurRadius: Int,
        blurFraction: Int,
        applySpread: Boolean,
        applyBlur: Boolean
    ) {

        val alpha = scratch.alphaBytes

        val queue = scratch.queue

        val lineSize =
            if (horizontal) width else height

        val lineCount =
            if (horizontal) height else width

        val stride =
            if (horizontal) 1 else rowBytes

        var lineIndex = 0

        while (lineIndex < lineCount) {

            val start = if (horizontal) {

                lineIndex * rowBytes

            } else {

                lineIndex
            }

            var source = scratch.lineA

            var destination = scratch.lineB

            var index = start

            var i = 0

            var hasContent = false

            // Compact 8-bit alpha to high-precision line.

            while (i < lineSize) {

                val value =
                    alpha[index].toInt() and 255

                source[i] =
                    value * PRECISION

                if (value > 0) {

                    hasContent = true
                }

                index += stride

                i++
            }

            // An empty line cannot receive content
            // from other lines during this axis pass.

            if (!hasContent) {

                lineIndex++

                continue
            }

            // Morphological expansion.

            if (applySpread) {

                spreadLine(
                    source = source,
                    destination = destination,
                    queue = queue,
                    size = lineSize,
                    radius = spreadRadius,
                    fraction256 = spreadFraction
                )

                val swap = source

                source = destination

                destination = swap
            }

            // Three-pass fractional box blur.
            // All passes remain in line buffers.

            if (applyBlur) {

                var pass = 0

                while (pass < BLUR_PASSES) {

                    blurLine(
                        source = source,
                        destination = destination,
                        size = lineSize,
                        radius = blurRadius,
                        fraction256 = blurFraction
                    )

                    val swap = source

                    source = destination

                    destination = swap

                    pass++
                }
            }

            // Write compact processed alpha back.

            index = start

            i = 0

            while (i < lineSize) {

                val value = (
                    (source[i] + PRECISION / 2) /
                    PRECISION
                ).coerceIn(0, 255)

                alpha[index] = value.toByte()

                index += stride

                i++
            }

            lineIndex++
        }
    }

    // ========================================================
    // COMPLETE ALPHA MASK PROCESSING
    // ========================================================

    private fun processMask(
        maskBitmap: Bitmap,
        scratch: Scratch,
        spread: Float,
        blur: Float
    ) {

        val width = maskBitmap.width

        val height = maskBitmap.height

        val rowBytes = maskBitmap.rowBytes

        val byteCount = maskBitmap.byteCount

        val longestEdge = max(
            width,
            height
        )

        scratch.prepare(
            byteCount,
            longestEdge
        )

        val buffer =
            checkNotNull(scratch.alphaBuffer)

        buffer.clear()

        maskBitmap.copyPixelsToBuffer(buffer)

        val spreadBase =
            floor(spread).toInt()

        val spreadFraction = (
            (spread - spreadBase) * 256f
        ).roundToInt().coerceIn(0, 256)

        // Three box filters approximate a Gaussian
        // distribution without radius-sized pixel loops.

        val kernelRadius =
            blur * 0.5f

        val blurBase =
            floor(kernelRadius).toInt()

        val blurFraction = (
            (kernelRadius - blurBase) * 256f
        ).roundToInt().coerceIn(0, 256)

        val hasSpread =
            spreadBase > 0 ||
            spreadFraction > 0

        val hasBlur =
            blurBase > 0 ||
            blurFraction > 0

        // Spread must complete on both axes
        // before the blur begins.

        if (hasSpread) {

            processAxis(
                scratch = scratch,
                width = width,
                height = height,
                rowBytes = rowBytes,
                horizontal = true,
                spreadRadius = spreadBase,
                spreadFraction = spreadFraction,
                blurRadius = 0,
                blurFraction = 0,
                applySpread = true,
                applyBlur = false
            )

            processAxis(
                scratch = scratch,
                width = width,
                height = height,
                rowBytes = rowBytes,
                horizontal = false,
                spreadRadius = spreadBase,
                spreadFraction = spreadFraction,
                blurRadius = 0,
                blurFraction = 0,
                applySpread = true,
                applyBlur = false
            )
        }

        // Gaussian-like separable shadow blur.

        if (hasBlur) {

            processAxis(
                scratch = scratch,
                width = width,
                height = height,
                rowBytes = rowBytes,
                horizontal = true,
                spreadRadius = 0,
                spreadFraction = 0,
                blurRadius = blurBase,
                blurFraction = blurFraction,
                applySpread = false,
                applyBlur = true
            )

            processAxis(
                scratch = scratch,
                width = width,
                height = height,
                rowBytes = rowBytes,
                horizontal = false,
                spreadRadius = 0,
                spreadFraction = 0,
                blurRadius = blurBase,
                blurFraction = blurFraction,
                applySpread = false,
                applyBlur = true
            )
        }

        buffer.rewind()

        maskBitmap.copyPixelsFromBuffer(buffer)
    }

    // ========================================================
    // SUBPIXEL SHADOW COMPOSITING
    // ========================================================

    private fun composite(
        src: Bitmap,
        mask: Bitmap,
        scratch: Scratch,
        offsetX: Float,
        offsetY: Float,
        shadowOnly: Boolean
    ): Bitmap {

        val width = src.width

        val height = src.height

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        val canvas = scratch.canvas

        val sourceRect = scratch.sourceRect

        val shadowRect = scratch.shadowRect

        sourceRect.set(
            0,
            0,
            width,
            height
        )

        shadowRect.set(
            offsetX,
            offsetY,
            width + offsetX,
            height + offsetY
        )

        canvas.setBitmap(output)

        try {

            // ALPHA_8 bitmap is colorized using Paint.
            // Bilinear filtering supports fractional offsets.

            canvas.drawBitmap(
                mask,
                sourceRect,
                shadowRect,
                scratch.shadowPaint
            )

            // Original content remains unchanged.

            if (!shadowOnly) {

                canvas.drawBitmap(
                    src,
                    null,
                    sourceRect,
                    scratch.sourcePaint
                )
            }

        } finally {

            canvas.setBitmap(null)
        }

        return output
    }

    // ========================================================
    // MAIN EFFECT ENTRY
    // ========================================================

    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        c: Map<String, Int>,
        b: Map<String, Boolean>
    ): Bitmap {

        val alpha = param(
            p,
            "alpha",
            0.7f,
            0f,
            1f
        )

        val shadowOnly =
            b["shadow_only"] ?: false

        val color =
            c["color"] ?: DEFAULT_COLOR.toInt()

        val colorAlpha =
            Color.alpha(color)

        val actualAlpha = (
            colorAlpha * alpha
        ).roundToInt().coerceIn(
            0,
            255
        )

        // Invisible shadow bypass.

        if (actualAlpha == 0) {

            return if (shadowOnly) {

                transparentOutput(src)

            } else {

                src
            }
        }

        val distance = param(
            p,
            "distance",
            20f,
            0f,
            1000f
        )

        val angle = param(
            p,
            "angle",
            45f,
            -3600f,
            3600f
        )

        val blur = param(
            p,
            "blur",
            20f,
            0f,
            400f
        )

        val spread = param(
            p,
            "spread",
            0f,
            0f,
            200f
        )

        val width = src.width

        val height = src.height

        val longestEdge = max(
            width,
            height
        )

        // Fully opaque source covers the entire
        // same-sized result when drawn last.

        if (
            !shadowOnly &&
            !src.hasAlpha()
        ) {

            return src
        }

        val resolutionScale =
            longestEdge / REFERENCE_EDGE

        val scaledDistance =
            distance * resolutionScale

        val scaledBlur =
            blur * resolutionScale

        val scaledSpread =
            spread * resolutionScale

        val scratch =
            checkNotNull(scratchLocal.get())

        scratch.updateDirection(
            angle
        )

        scratch.updateColor(
            color,
            actualAlpha
        )

        val offsetX =
            scratch.directionX *
            scaledDistance

        val offsetY =
            scratch.directionY *
            scaledDistance

        // Completely off-canvas shadow bypass.

        if (
            offsetX >= width ||
            offsetX <= -width ||
            offsetY >= height ||
            offsetY <= -height
        ) {

            return if (shadowOnly) {

                transparentOutput(src)

            } else {

                src
            }
        }

        // Native alpha extraction.
        // Does not duplicate full-resolution RGB data.

        val alphaBitmap = src.extractAlpha()

        try {

            // Permanent RGB processing is not required.
            // Only the alpha channel is processed.

            if (
                scaledBlur > EPSILON ||
                scaledSpread > EPSILON
            ) {

                processMask(
                    maskBitmap = alphaBitmap,
                    scratch = scratch,
                    spread = scaledSpread,
                    blur = scaledBlur
                )
            }

            return composite(
                src = src,
                mask = alphaBitmap,
                scratch = scratch,
                offsetX = offsetX,
                offsetY = offsetY,
                shadowOnly = shadowOnly
            )

        } finally {

            // Temporary native mask is owned by the effect.

            alphaBitmap.recycle()

            scratch.trimLargeBuffer()
        }
    }
}
