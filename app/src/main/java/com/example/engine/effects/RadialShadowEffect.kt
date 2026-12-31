package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import java.lang.ref.SoftReference
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// ============================================================
// EFFECT CATALOG DEFINITION
// ============================================================

/*

EffectDefinition(
    id = "radial_shadow",
    name = "Radial Shadow",
    category = EffectCategory.GLOW_LIGHT,

    description = "Projects long directional shadows outward from a movable light source with adjustable fading, softness and reversible projection.",

    params = listOf(

        PointParam(
            "center",
            "Light Position",
            0.5f,
            0.5f
        ),

        FloatParam(
            "length",
            "Length",
            0f,
            2000f,
            150f
        ),

        FloatParam(
            "strength",
            "Strength",
            0f,
            1f,
            0.8f
        ),

        ColorParam(
            "color",
            "Color",
            0xFF000000L
        ),

        FloatParam(
            "fade",
            "Fade",
            0f,
            1f,
            0.3f
        ),

        FloatParam(
            "softness",
            "Softness",
            0f,
            100f,
            0f
        ),

        BoolParam(
            "reverse",
            "Reverse",
            false
        ),

        BoolParam(
            "shadow_only",
            "Shadow Only",
            false
        )
    ),

    isNew = true,
    isRecommended = true,

    supportLevel = EffectSupportLevel.APPROXIMATE
)

*/

// ============================================================
// RUNTIME JSON REFERENCE
// ============================================================

/*

{
    "id": "radial_shadow_001",
    "effectId": "radial_shadow",
    "displayName": "Radial Shadow",
    "enabled": true,
    "params": {
        "center": {
            "kind": "point",
            "x": 0.5,
            "y": 0.5
        },
        "length": {
            "kind": "float",
            "value": 150.0
        },
        "strength": {
            "kind": "float",
            "value": 0.8
        },
        "color": {
            "kind": "color",
            "argb": -16777216
        },
        "fade": {
            "kind": "float",
            "value": 0.3
        },
        "softness": {
            "kind": "float",
            "value": 0.0
        },
        "reverse": {
            "kind": "bool",
            "value": false
        },
        "shadow_only": {
            "kind": "bool",
            "value": false
        }
    }
}

*/

// ============================================================
// RADIAL SHADOW PROCESSOR
// SHARED PREVIEW AND EXPORT
// ============================================================

internal object RadialShadowEffect {

    private const val REFERENCE_EDGE = 1080f

    private const val DEFAULT_COLOR =
        0xFF000000L

    private const val TILE_ROWS = 32

    private const val FADE_STEPS = 1024

    private const val EPSILON = 0.0001f

    private const val FIXED_ONE = 65536

    private const val RETAIN_LIMIT = 1024 * 1024

    // ========================================================
    // IMMUTABLE ALPHA LOGARITHM TABLE
    // ========================================================

    private val alphaLog = DoubleArray(256).apply {

        this[0] = Double.NEGATIVE_INFINITY

        var i = 1

        while (i < 256) {

            this[i] = ln(i.toDouble())

            i++
        }
    }

    // ========================================================
    // REUSABLE PROCESSING BUFFERS
    // ========================================================

    private class Scratch {

        var sourceAlpha = ByteArray(0)

        var shadowAlpha = ByteArray(0)

        var pixels = IntArray(0)

        var queuePositions = IntArray(0)

        var queueValues = IntArray(0)

        var queueScores = DoubleArray(0)

        var blurLineA = IntArray(0)

        var blurLineB = IntArray(0)

        val attenuationLut =
            IntArray(FADE_STEPS + 1)

        val colorLut = IntArray(256)

        val canvas = Canvas()

        val rect = Rect()

        val sourcePaint = Paint()

        var cachedFade = -1

        var cachedStrength = -1

        var cachedColor = 0

        var decay = 0.0

        var fullyOpaque = false

        // ====================================================
        // MEMORY PREPARATION
        // ====================================================

        fun prepare(
            width: Int,
            height: Int,
            needsBlur: Boolean
        ) {

            val count = width * height

            val longestEdge =
                max(width, height) + 2

            val tileSize =
                width * min(TILE_ROWS, height)

            if (sourceAlpha.size < count) {

                sourceAlpha = ByteArray(count)

                shadowAlpha = ByteArray(count)
            }

            if (pixels.size < tileSize) {

                pixels = IntArray(tileSize)
            }

            if (
                queuePositions.size <
                longestEdge
            ) {

                queuePositions =
                    IntArray(longestEdge)

                queueValues =
                    IntArray(longestEdge)

                queueScores =
                    DoubleArray(longestEdge)
            }

            if (
                needsBlur &&
                blurLineA.size < longestEdge
            ) {

                blurLineA =
                    IntArray(longestEdge)

                blurLineB =
                    IntArray(longestEdge)
            }
        }

        // ====================================================
        // CACHED EXPONENTIAL FADE RESPONSE
        // ====================================================

        fun updateFade(
            fade: Float
        ) {

            val key = (
                fade * 4096f
            ).roundToInt().coerceIn(
                0,
                4096
            )

            if (cachedFade == key) {

                return
            }

            cachedFade = key

            if (key == 0) {

                decay = 0.0

                java.util.Arrays.fill(
                    attenuationLut,
                    FIXED_ONE
                )

                return
            }

            val transmission = max(
                1.0 / FIXED_ONE,
                1.0 - key / 4096.0
            )

            decay = -ln(transmission)

            val ratio = Math.exp(
                -decay / FADE_STEPS
            )

            var current = 1.0

            var i = 0

            while (i <= FADE_STEPS) {

                attenuationLut[i] = (
                    current * FIXED_ONE
                ).roundToInt().coerceIn(
                    0,
                    FIXED_ONE
                )

                current *= ratio

                i++
            }
        }

        // ====================================================
        // CACHED COLOR RESPONSE
        // ====================================================

        fun updateColor(
            color: Int,
            strength: Float
        ) {

            val strengthKey = (
                strength * FIXED_ONE
            ).roundToInt().coerceIn(
                0,
                FIXED_ONE
            )

            if (
                cachedColor == color &&
                cachedStrength == strengthKey
            ) {

                return
            }

            cachedColor = color

            cachedStrength = strengthKey

            val rgb =
                color and 0x00FFFFFF

            val sourceOpacity =
                color ushr 24

            val finalOpacity = (
                sourceOpacity *
                strengthKey +
                32768
            ) ushr 16

            var i = 0

            while (i < 256) {

                val alpha = (
                    i * finalOpacity + 127
                ) / 255

                colorLut[i] =
                    if (alpha == 0) {

                        0

                    } else {

                        (alpha shl 24) or rgb
                    }

                i++
            }
        }

        // ====================================================
        // RESOURCE RELEASE
        // ====================================================

        fun release() {

            canvas.setBitmap(null)

            sourceAlpha = ByteArray(0)

            shadowAlpha = ByteArray(0)

            pixels = IntArray(0)

            queuePositions = IntArray(0)

            queueValues = IntArray(0)

            queueScores = DoubleArray(0)

            blurLineA = IntArray(0)

            blurLineB = IntArray(0)

            cachedFade = -1

            cachedStrength = -1

            cachedColor = 0
        }
    }

    // ========================================================
    // MEMORY-AWARE THREAD-LOCAL BUFFER CACHE
    // ========================================================

    private class ScratchHolder {

        var retained: Scratch? = null

        var reclaimable: SoftReference<Scratch>? = null

        fun acquire(
            pixelCount: Int
        ): Scratch {

            val existing =
                retained ?: reclaimable?.get()

            val scratch =
                existing ?: Scratch()

            if (
                pixelCount <= RETAIN_LIMIT &&
                scratch.sourceAlpha.size <= RETAIN_LIMIT
            ) {

                retained = scratch

                reclaimable = null

            } else {

                retained = null

                if (
                    reclaimable?.get() !== scratch
                ) {

                    reclaimable =
                        SoftReference(scratch)
                }
            }

            return scratch
        }

        fun release() {

            retained?.release()

            reclaimable?.get()?.release()

            retained = null

            reclaimable?.clear()

            reclaimable = null
        }
    }

    private val scratchLocal =
        object : ThreadLocal<ScratchHolder>() {

            override fun initialValue(): ScratchHolder {

                return ScratchHolder()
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

        val value =
            values[key] ?: default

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
    // COMPACT SOURCE ALPHA EXTRACTION
    // ========================================================

    private fun extractAlpha(
        src: Bitmap,
        scratch: Scratch
    ): Boolean {

        val width = src.width

        val height = src.height

        val pixels = scratch.pixels

        val source = scratch.sourceAlpha

        var visible = false

        var opaque = true

        var startY = 0

        while (startY < height) {

            val rows = min(
                TILE_ROWS,
                height - startY
            )

            val count = width * rows

            val base = startY * width

            src.getPixels(
                pixels,
                0,
                width,
                0,
                startY,
                width,
                rows
            )

            var i = 0

            while (i < count) {

                val alpha =
                    pixels[i] ushr 24

                source[base + i] =
                    alpha.toByte()

                if (alpha != 0) {

                    visible = true
                }

                if (alpha != 255) {

                    opaque = false
                }

                i++
            }

            startY += rows
        }

        scratch.fullyOpaque = opaque

        return visible
    }

    // ========================================================
    // RADIAL RAY PROCESSING
    // DISTANCE-WEIGHTED MONOTONIC MAXIMUM QUEUE
    // ========================================================

    private fun projectRay(
        scratch: Scratch,
        width: Int,
        height: Int,
        centerX: Float,
        centerY: Float,
        endX: Int,
        endY: Int,
        length: Float,
        reverse: Boolean
    ) {

        val dx = endX - centerX

        val dy = endY - centerY

        val major = max(
            abs(dx),
            abs(dy)
        )

        if (major <= EPSILON) {

            return
        }

        val steps =
            ceil(major).toInt()

        if (steps <= 0) {

            return
        }

        val rayLength = sqrt(
            dx * dx +
            dy * dy
        )

        val stepDistance =
            rayLength / steps

        if (stepDistance <= EPSILON) {

            return
        }

        val span =
            length.toDouble() / stepDistance

        if (span <= 0.000001) {

            return
        }

        val integerSpan = min(
            steps,
            floor(span).toInt()
        )

        val fractionalSpan = if (
            span >= steps
        ) {

            0

        } else {

            (
                (span - integerSpan) *
                FIXED_ONE
            ).roundToInt().coerceIn(
                0,
                FIXED_ONE
            )
        }

        val fading =
            scratch.decay > 0.0

        val decayPerStep = if (fading) {

            scratch.decay / span

        } else {

            0.0
        }

        val fadeIndexScale =
            FADE_STEPS / span

        val stepX = dx / steps

        val stepY = dy / steps

        val lastX = width - 1

        val lastY = height - 1

        val source =
            scratch.sourceAlpha

        val destination =
            scratch.shadowAlpha

        val positions =
            scratch.queuePositions

        val values =
            scratch.queueValues

        val scores =
            scratch.queueScores

        val fadeLut =
            scratch.attenuationLut

        var head = 0

        var tail = 0

        var t = 0

        // Forward: center -> edge
        // Reverse: edge -> center

        while (t <= steps) {

            val sample = if (reverse) {

                steps - t

            } else {

                t
            }

            val x = (
                centerX +
                stepX * sample +
                0.5f
            ).toInt().coerceIn(
                0,
                lastX
            )

            val y = (
                centerY +
                stepY * sample +
                0.5f
            ).toInt().coerceIn(
                0,
                lastY
            )

            val index = y * width + x

            val sourceValue =
                source[index].toInt() and 255

            val cutoff =
                t - integerSpan

            var projected = 0

            // Remove expired samples.

            while (
                head < tail &&
                positions[head] < cutoff
            ) {

                if (
                    fractionalSpan > 0 &&
                    positions[head] == cutoff - 1
                ) {

                    var edge =
                        values[head]

                    if (fading) {

                        edge = (
                            edge *
                            fadeLut[FADE_STEPS] +
                            32768
                        ) ushr 16
                    }

                    projected = (
                        edge *
                        fractionalSpan +
                        32768
                    ) ushr 16
                }

                head++
            }

            // Insert only original source samples.
            // Never feed projected shadow back into
            // the source alpha field.

            if (sourceValue > 0) {

                if (fading) {

                    val score =
                        alphaLog[sourceValue] +
                        decayPerStep * t

                    while (
                        tail > head &&
                        scores[tail - 1] <= score
                    ) {

                        tail--
                    }

                    scores[tail] = score

                } else {

                    while (
                        tail > head &&
                        values[tail - 1] <= sourceValue
                    ) {

                        tail--
                    }
                }

                positions[tail] = t

                values[tail] = sourceValue

                tail++
            }

            // Maximum remaining shadow contribution.

            if (head < tail) {

                var contribution =
                    values[head]

                if (fading) {

                    val distance =
                        t - positions[head]

                    val fadeIndex = (
                        distance *
                        fadeIndexScale +
                        0.5
                    ).toInt().coerceIn(
                        0,
                        FADE_STEPS
                    )

                    contribution = (
                        contribution *
                        fadeLut[fadeIndex] +
                        32768
                    ) ushr 16
                }

                if (contribution > projected) {

                    projected = contribution
                }
            }

            if (projected > 0) {

                val existing =
                    destination[index]
                        .toInt() and 255

                if (projected > existing) {

                    destination[index] =
                        projected.toByte()
                }
            }

            t++
        }
    }

    // ========================================================
    // COMPLETE RADIAL PROJECTION
    // IMAGE-PERIMETER RAY FAN
    // ========================================================

    private fun projectRadialShadow(
        scratch: Scratch,
        width: Int,
        height: Int,
        centerX: Float,
        centerY: Float,
        length: Float,
        reverse: Boolean
    ) {

        val lastX = width - 1

        val lastY = height - 1

        val count = width * height

        // Preserve the original silhouette.

        System.arraycopy(
            scratch.sourceAlpha,
            0,
            scratch.shadowAlpha,
            0,
            count
        )

        if (length <= EPSILON) {

            return
        }

        if (scratch.fullyOpaque) {

            return
        }

        // Top and bottom boundary rays.

        var x = 0

        while (x < width) {

            projectRay(
                scratch = scratch,
                width = width,
                height = height,
                centerX = centerX,
                centerY = centerY,
                endX = x,
                endY = 0,
                length = length,
                reverse = reverse
            )

            if (lastY > 0) {

                projectRay(
                    scratch = scratch,
                    width = width,
                    height = height,
                    centerX = centerX,
                    centerY = centerY,
                    endX = x,
                    endY = lastY,
                    length = length,
                    reverse = reverse
                )
            }

            x++
        }

        // Left and right boundary rays.
        // Corner endpoints are not processed twice.

        var y = 1

        while (y < lastY) {

            projectRay(
                scratch = scratch,
                width = width,
                height = height,
                centerX = centerX,
                centerY = centerY,
                endX = 0,
                endY = y,
                length = length,
                reverse = reverse
            )

            if (lastX > 0) {

                projectRay(
                    scratch = scratch,
                    width = width,
                    height = height,
                    centerX = centerX,
                    centerY = centerY,
                    endX = lastX,
                    endY = y,
                    length = length,
                    reverse = reverse
                )
            }

            y++
        }
    }

    // ========================================================
    // FRACTIONAL SLIDING WINDOW BLUR
    // TRANSPARENT BOUNDARY CONDITIONS
    // ========================================================

    private fun blurLine(
        input: IntArray,
        output: IntArray,
        size: Int,
        radius: Int,
        fraction: Int
    ) {

        if (
            radius <= 0 &&
            fraction <= 0
        ) {

            System.arraycopy(
                input,
                0,
                output,
                0,
                size
            )

            return
        }

        val denominator =
            (radius * 2 + 1) * 256 +
            fraction * 2

        val rounding =
            denominator / 2

        var sum = 0L

        val initialEnd = min(
            radius,
            size - 1
        )

        var i = 0

        while (i <= initialEnd) {

            sum += input[i]

            i++
        }

        i = 0

        while (i < size) {

            val outsideLeft =
                i - radius - 1

            val outsideRight =
                i + radius + 1

            var edge = 0

            if (fraction > 0) {

                if (outsideLeft >= 0) {

                    edge += input[outsideLeft]
                }

                if (outsideRight < size) {

                    edge += input[outsideRight]
                }
            }

            val value =
                sum * 256L +
                edge.toLong() * fraction

            output[i] = (
                (value + rounding) /
                denominator
            ).toInt()

            val remove =
                i - radius

            val add =
                i + radius + 1

            if (remove >= 0) {

                sum -= input[remove]
            }

            if (add < size) {

                sum += input[add]
            }

            i++
        }
    }

    // ========================================================
    // OPTIONAL SHADOW SOFTENING
    // IN-PLACE COMPACT ALPHA PROCESSING
    // ========================================================

    private fun softenAxis(
        scratch: Scratch,
        width: Int,
        height: Int,
        horizontal: Boolean,
        radius: Int,
        fraction: Int
    ) {

        val mask =
            scratch.shadowAlpha

        val lineA =
            scratch.blurLineA

        val lineB =
            scratch.blurLineB

        val lineSize =
            if (horizontal) width else height

        val lineCount =
            if (horizontal) height else width

        val stride =
            if (horizontal) 1 else width

        var line = 0

        while (line < lineCount) {

            val start =
                if (horizontal) {

                    line * width

                } else {

                    line
                }

            var i = 0

            var index = start

            var visible = false

            while (i < lineSize) {

                val value =
                    mask[index].toInt() and 255

                lineA[i] = value shl 6

                if (value != 0) {

                    visible = true
                }

                index += stride

                i++
            }

            if (!visible) {

                line++

                continue
            }

            // Two high-precision passes.

            blurLine(
                input = lineA,
                output = lineB,
                size = lineSize,
                radius = radius,
                fraction = fraction
            )

            blurLine(
                input = lineB,
                output = lineA,
                size = lineSize,
                radius = radius,
                fraction = fraction
            )

            index = start

            i = 0

            while (i < lineSize) {

                val value = (
                    (lineA[i] + 32) shr 6
                ).coerceIn(0, 255)

                mask[index] =
                    value.toByte()

                index += stride

                i++
            }

            line++
        }
    }

    private fun softenShadow(
        scratch: Scratch,
        width: Int,
        height: Int,
        softness: Float
    ) {

        val kernelRadius =
            softness * 0.65f

        val radius =
            floor(kernelRadius).toInt()

        val fraction = (
            (kernelRadius - radius) * 256f
        ).roundToInt().coerceIn(
            0,
            256
        )

        if (
            radius == 0 &&
            fraction == 0
        ) {

            return
        }

        softenAxis(
            scratch = scratch,
            width = width,
            height = height,
            horizontal = true,
            radius = radius,
            fraction = fraction
        )

        softenAxis(
            scratch = scratch,
            width = width,
            height = height,
            horizontal = false,
            radius = radius,
            fraction = fraction
        )
    }

    // ========================================================
    // COLORIZATION AND FINAL COMPOSITING
    // ========================================================

    private fun composite(
        src: Bitmap,
        scratch: Scratch,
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

        val mask =
            scratch.shadowAlpha

        val pixels =
            scratch.pixels

        val colorLut =
            scratch.colorLut

        var startY = 0

        while (startY < height) {

            val rows = min(
                TILE_ROWS,
                height - startY
            )

            val count =
                width * rows

            val base =
                startY * width

            var i = 0

            while (i < count) {

                val alpha =
                    mask[base + i].toInt() and 255

                pixels[i] =
                    colorLut[alpha]

                i++
            }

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

        if (!shadowOnly) {

            val canvas =
                scratch.canvas

            val rect =
                scratch.rect

            rect.set(
                0,
                0,
                width,
                height
            )

            canvas.setBitmap(output)

            try {

                canvas.drawBitmap(
                    src,
                    null,
                    rect,
                    scratch.sourcePaint
                )

            } finally {

                canvas.setBitmap(null)
            }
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

        val strength = param(
            p,
            "strength",
            0.8f,
            0f,
            1f
        )

        val color =
            c["color"] ?: DEFAULT_COLOR.toInt()

        val shadowOnly =
            b["shadow_only"] ?: false

        val colorAlpha =
            color ushr 24

        val actualAlpha = (
            colorAlpha * strength
        ).roundToInt()

        // Invisible shadow bypass.

        if (
            actualAlpha <= 0 ||
            strength <= EPSILON
        ) {

            return if (shadowOnly) {

                transparentOutput(src)

            } else {

                src
            }
        }

        // The original opaque layer covers
        // the complete same-sized shadow.

        if (
            !shadowOnly &&
            !src.hasAlpha()
        ) {

            return src
        }

        val length = param(
            p,
            "length",
            150f,
            0f,
            2000f
        )

        val softness = param(
            p,
            "softness",
            0f,
            0f,
            100f
        )

        val fade = param(
            p,
            "fade",
            0.3f,
            0f,
            1f
        )

        val centerX = param(
            p,
            "center_x",
            0.5f,
            0f,
            1f
        )

        val centerY = param(
            p,
            "center_y",
            0.5f,
            0f,
            1f
        )

        val reverse =
            b["reverse"] ?: false

        val width = src.width

        val height = src.height

        val longestEdge =
            max(width, height)

        val resolutionScale =
            longestEdge / REFERENCE_EDGE

        val scaledLength =
            length * resolutionScale

        val scaledSoftness =
            softness * resolutionScale

        val lightX =
            centerX * (width - 1)

        val lightY =
            centerY * (height - 1)

        if (
            scaledLength <= EPSILON &&
            scaledSoftness <= EPSILON &&
            !shadowOnly
        ) {

            return src
        }

        val holder =
            checkNotNull(scratchLocal.get())

        val scratch = holder.acquire(
            width * height
        )

        scratch.prepare(
            width = width,
            height = height,
            needsBlur =
                scaledSoftness > EPSILON
        )

        val visible = extractAlpha(
            src,
            scratch
        )

        // Completely transparent source.

        if (!visible) {

            return src
        }

        // Fully opaque image with original content visible.

        if (
            scratch.fullyOpaque &&
            !shadowOnly
        ) {

            return src
        }

        scratch.updateFade(
            fade
        )

        scratch.updateColor(
            color,
            strength
        )

        // Generate directional radial projection.

        projectRadialShadow(
            scratch = scratch,
            width = width,
            height = height,
            centerX = lightX,
            centerY = lightY,
            length = scaledLength,
            reverse = reverse
        )

        // Optional soft shadow distribution.

        if (scaledSoftness > EPSILON) {

            softenShadow(
                scratch = scratch,
                width = width,
                height = height,
                softness = scaledSoftness
            )
        }

        // Final shadow and original composition.

        return composite(
            src = src,
            scratch = scratch,
            shadowOnly = shadowOnly
        )
    }
}
