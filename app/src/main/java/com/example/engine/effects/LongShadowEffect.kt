package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// ============================================================
// EFFECT CATALOG DEFINITION
// ============================================================

/*

EffectDefinition(
    id = "long_shadow",
    name = "Long Shadow",
    category = EffectCategory.GLOW_LIGHT,

    description = "Projects a continuous directional shadow from the opaque and translucent regions of a layer with adjustable length, angle, fading and softness.",

    params = listOf(

        FloatParam(
            "length",
            "Length",
            0f,
            2000f,
            150f
        ),

        FloatParam(
            "angle",
            "Angle",
            -3600f,
            3600f,
            45f,
            "deg"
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
            0.75f
        ),

        FloatParam(
            "fade",
            "Fade",
            0f,
            1f,
            0f
        ),

        FloatParam(
            "softness",
            "Softness",
            0f,
            100f,
            0f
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
    "id": "long_shadow_001",
    "effectId": "long_shadow",
    "displayName": "Long Shadow",
    "enabled": true,
    "params": {
        "length": {
            "kind": "float",
            "value": 150.0
        },
        "angle": {
            "kind": "float",
            "value": 45.0
        },
        "color": {
            "kind": "color",
            "argb": -16777216
        },
        "alpha": {
            "kind": "float",
            "value": 0.75
        },
        "fade": {
            "kind": "float",
            "value": 0.0
        },
        "softness": {
            "kind": "float",
            "value": 0.0
        },
        "shadow_only": {
            "kind": "bool",
            "value": false
        }
    }
}

*/

// ============================================================
// LONG SHADOW PROCESSOR
// DIRECTIONAL ALPHA PROJECTION
// MONOTONIC SLIDING MAXIMUM
// SHARED PREVIEW + EXPORT
// ============================================================

internal object LongShadowEffect {

    private const val REFERENCE_EDGE = 1080f

    private const val TILE_ROWS = 32

    private const val DEFAULT_COLOR =
        0xFF000000L

    private const val DEG_TO_RAD =
        0.017453292519943295

    private const val EPSILON = 0.0001f

    // ========================================================
    // IMMUTABLE LOGARITHMIC ALPHA LUT
    // ========================================================

    private val logAlpha = DoubleArray(256).apply {

        this[0] = Double.NEGATIVE_INFINITY

        var i = 1

        while (i < 256) {

            this[i] = ln(i.toDouble())

            i++
        }
    }

    // ========================================================
    // REUSABLE PROCESSING STATE
    // ========================================================

    private class Scratch {

        var mask = ByteArray(0)

        var pixels = IntArray(0)

        var line = IntArray(0)

        var offsets = IntArray(0)

        var queuePosition = IntArray(0)

        var queueAlpha = IntArray(0)

        var queueScore = DoubleArray(0)

        var attenuation = IntArray(0)

        val colorLut = IntArray(256)

        var cachedColor = 0

        var cachedAlpha = -1

        var cachedFade = -1f

        var cachedLength = -1.0

        var cachedDecay = 0.0

        var cachedSlope = Double.NaN

        var cachedMajorSize = -1

        val canvas = Canvas()

        val sourceRect = Rect()

        val sourcePaint = Paint()

        // ====================================================
        // BUFFER MANAGEMENT
        // ====================================================

        fun prepare(
            width: Int,
            height: Int
        ) {

            val count = width * height

            val longest = max(width, height)

            val tileSize =
                width * min(TILE_ROWS, height)

            if (mask.size < count) {

                mask = ByteArray(count)
            }

            if (pixels.size < tileSize) {

                pixels = IntArray(tileSize)
            }

            if (line.size < longest) {

                line = IntArray(longest)
            }

            if (offsets.size < longest) {

                offsets = IntArray(longest)

                cachedMajorSize = -1
            }

            if (queuePosition.size < longest) {

                queuePosition = IntArray(longest)

                queueAlpha = IntArray(longest)

                queueScore = DoubleArray(longest)
            }

            if (attenuation.size < longest + 1) {

                attenuation = IntArray(longest + 1)

                cachedLength = -1.0
            }
        }

        // ====================================================
        // CACHED DIRECTION OFFSETS
        // ====================================================

        fun updateOffsets(
            majorSize: Int,
            slope: Double
        ) {

            if (
                cachedMajorSize == majorSize &&
                cachedSlope == slope
            ) {

                return
            }

            cachedMajorSize = majorSize

            cachedSlope = slope

            var i = 0

            while (i < majorSize) {

                offsets[i] =
                    (i * slope).roundToInt()

                i++
            }
        }

        // ====================================================
        // CACHED DISTANCE ATTENUATION
        // ====================================================

        fun updateAttenuation(
            length: Double,
            fade: Float
        ): Double {

            if (
                cachedLength == length &&
                cachedFade == fade
            ) {

                return cachedDecay
            }

            cachedLength = length

            cachedFade = fade

            val limit = min(
                attenuation.lastIndex,
                floor(length).toInt() + 1
            )

            if (fade <= EPSILON) {

                java.util.Arrays.fill(
                    attenuation,
                    0,
                    limit + 1,
                    65536
                )

                cachedDecay = 0.0

                return 0.0
            }

            val endTransmission = max(
                1.0 / 65536.0,
                1.0 - fade.toDouble()
            )

            val decay =
                -ln(endTransmission) /
                max(length, 0.000001)

            cachedDecay = decay

            val ratio = Math.exp(-decay)

            var transmission = 1.0

            var i = 0

            while (i <= limit) {

                attenuation[i] = (
                    transmission * 65536.0
                ).roundToInt().coerceIn(
                    0,
                    65536
                )

                transmission *= ratio

                i++
            }

            return decay
        }

        // ====================================================
        // CACHED SHADOW COLOR LOOKUP TABLE
        // ====================================================

        fun updateColor(
            color: Int,
            alpha: Float
        ) {

            val alphaKey = (
                alpha * 65536f
            ).roundToInt().coerceIn(
                0,
                65536
            )

            if (
                cachedColor == color &&
                cachedAlpha == alphaKey
            ) {

                return
            }

            cachedColor = color

            cachedAlpha = alphaKey

            val colorAlpha = color ushr 24

            val rgb = color and 0x00FFFFFF

            val effectiveAlpha = (
                colorAlpha * alphaKey + 32768
            ) ushr 16

            var i = 0

            while (i < 256) {

                val outputAlpha = (
                    i * effectiveAlpha + 127
                ) / 255

                colorLut[i] = if (
                    outputAlpha == 0
                ) {

                    0

                } else {

                    (outputAlpha shl 24) or rgb
                }

                i++
            }
        }

        // ====================================================
        // MEMORY CLEANUP
        // ====================================================

        fun release() {

            canvas.setBitmap(null)

            mask = ByteArray(0)

            pixels = IntArray(0)

            line = IntArray(0)

            offsets = IntArray(0)

            queuePosition = IntArray(0)

            queueAlpha = IntArray(0)

            queueScore = DoubleArray(0)

            attenuation = IntArray(0)

            cachedMajorSize = -1

            cachedLength = -1.0

            cachedAlpha = -1
        }
    }

    // ========================================================
    // THREAD-LOCAL STATE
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
    // TILE-BASED ALPHA EXTRACTION
    // ========================================================

    private fun extractAlpha(
        src: Bitmap,
        scratch: Scratch
    ): Boolean {

        val width = src.width

        val height = src.height

        val pixels = scratch.pixels

        val mask = scratch.mask

        var visible = false

        var startY = 0

        while (startY < height) {

            val rows = min(
                TILE_ROWS,
                height - startY
            )

            val count = width * rows

            src.getPixels(
                pixels,
                0,
                width,
                0,
                startY,
                width,
                rows
            )

            val base = startY * width

            var i = 0

            while (i < count) {

                val alpha = pixels[i] ushr 24

                mask[base + i] =
                    alpha.toByte()

                if (alpha != 0) {

                    visible = true
                }

                i++
            }

            startY += rows
        }

        return visible
    }

    // ========================================================
    // DIRECTIONAL PROJECTION
    // MONOTONIC QUEUE
    // ========================================================

    private fun projectShadow(
        scratch: Scratch,
        width: Int,
        height: Int,
        directionX: Double,
        directionY: Double,
        length: Double,
        fade: Float
    ) {

        val absoluteX = abs(directionX)

        val absoluteY = abs(directionY)

        val horizontal =
            absoluteX >= absoluteY

        val majorSize =
            if (horizontal) width else height

        val minorSize =
            if (horizontal) height else width

        if (majorSize <= 1) {

            return
        }

        val majorDirection =
            if (horizontal) directionX else directionY

        val minorDirection =
            if (horizontal) directionY else directionX

        val majorMagnitude =
            max(absoluteX, absoluteY)

        val slope = (
            minorDirection / majorMagnitude
        ).coerceIn(-1.0, 1.0)

        val majorLength =
            length * majorMagnitude

        if (majorLength <= 0.000001) {

            return
        }

        val integerLength = min(
            majorSize - 1,
            floor(majorLength).toInt()
        )

        val fraction = if (
            majorLength >= majorSize - 1
        ) {

            0

        } else {

            (
                (majorLength - integerLength) *
                65536.0
            ).roundToInt().coerceIn(
                0,
                65536
            )
        }

        scratch.updateOffsets(
            majorSize,
            slope
        )

        val fading = fade > EPSILON

        val decay = if (fading) {

            scratch.updateAttenuation(
                majorLength,
                fade
            )

        } else {

            0.0
        }

        val mask = scratch.mask

        val offsets = scratch.offsets

        val queuePosition =
            scratch.queuePosition

        val queueAlpha =
            scratch.queueAlpha

        val queueScore =
            scratch.queueScore

        val attenuation =
            scratch.attenuation

        val finalOffset =
            offsets[majorSize - 1]

        val firstLane =
            -max(0, finalOffset)

        val lastLane =
            minorSize - 1 - min(0, finalOffset)

        val positiveMajor =
            majorDirection >= 0.0

        val majorStride =
            if (horizontal) 1 else width

        val minorStride =
            if (horizontal) width else 1

        val startMajor = if (positiveMajor) {

            0

        } else {

            majorSize - 1
        }

        val majorIncrement =
            if (positiveMajor) 1 else -1

        var lane = firstLane

        while (lane <= lastLane) {

            var head = 0

            var tail = 0

            var t = 0

            var major = startMajor

            while (t < majorSize) {

                val minor = lane + offsets[t]

                if (
                    minor >= 0 &&
                    minor < minorSize
                ) {

                    val index =
                        major * majorStride +
                        minor * minorStride

                    val originalAlpha =
                        mask[index].toInt() and 255

                    val cutoff =
                        t - integerLength

                    var fractionalAlpha = 0

                    // Remove expired source samples.

                    while (
                        head < tail &&
                        queuePosition[head] < cutoff
                    ) {

                        val oldPosition =
                            queuePosition[head]

                        if (
                            fraction > 0 &&
                            oldPosition == cutoff - 1
                        ) {

                            val distance =
                                t - oldPosition

                            val oldAlpha =
                                queueAlpha[head]

                            val attenuated = if (
                                fading
                            ) {

                                (
                                    oldAlpha *
                                    attenuation[distance] +
                                    32768
                                ) ushr 16

                            } else {

                                oldAlpha
                            }

                            fractionalAlpha = (
                                attenuated *
                                fraction +
                                32768
                            ) ushr 16
                        }

                        head++
                    }

                    // Append original alpha only.
                    // Previously projected alpha never becomes
                    // a new source, preventing infinite trails.

                    if (originalAlpha > 0) {

                        if (fading) {

                            val score =
                                logAlpha[originalAlpha] +
                                decay * t

                            while (
                                tail > head &&
                                queueScore[tail - 1] <= score
                            ) {

                                tail--
                            }

                            queueScore[tail] = score

                        } else {

                            while (
                                tail > head &&
                                queueAlpha[tail - 1] <=
                                originalAlpha
                            ) {

                                tail--
                            }
                        }

                        queuePosition[tail] = t

                        queueAlpha[tail] =
                            originalAlpha

                        tail++
                    }

                    var projected = fractionalAlpha

                    if (head < tail) {

                        val maximum =
                            queueAlpha[head]

                        val effective = if (fading) {

                            val distance =
                                t - queuePosition[head]

                            (
                                maximum *
                                attenuation[distance] +
                                32768
                            ) ushr 16

                        } else {

                            maximum
                        }

                        if (effective > projected) {

                            projected = effective
                        }
                    }

                    mask[index] =
                        projected.toByte()
                }

                major += majorIncrement

                t++
            }

            lane++
        }
    }

    // ========================================================
    // OPTIONAL SHADOW SOFTNESS
    // IN-PLACE SEPARABLE SLIDING WINDOW BLUR
    // ========================================================

    private fun blurLine(
        mask: ByteArray,
        line: IntArray,
        start: Int,
        stride: Int,
        size: Int,
        radius: Int
    ) {

        if (size <= 1 || radius <= 0) {

            return
        }

        val r = min(radius, size - 1)

        val window = r * 2 + 1

        val half = window / 2

        val last = size - 1

        var i = 0

        var index = start

        while (i < size) {

            line[i] =
                mask[index].toInt() and 255

            index += stride

            i++
        }

        var sum = line[0] * (r + 1)

        i = 1

        while (i <= r) {

            sum += line[i]

            i++
        }

        i = 0

        index = start

        while (i < size) {

            mask[index] = (
                (sum + half) / window
            ).toByte()

            val removeIndex =
                max(0, i - r)

            val addIndex =
                min(last, i + r + 1)

            sum +=
                line[addIndex] -
                line[removeIndex]

            index += stride

            i++
        }
    }

    private fun softenShadow(
        scratch: Scratch,
        width: Int,
        height: Int,
        radius: Int
    ) {

        if (radius <= 0) {

            return
        }

        val mask = scratch.mask

        val line = scratch.line

        val passes =
            if (radius >= 3) 2 else 1

        val passRadius = if (passes == 2) {

            max(
                1,
                (radius * 0.7f).roundToInt()
            )

        } else {

            radius
        }

        var pass = 0

        while (pass < passes) {

            var y = 0

            while (y < height) {

                blurLine(
                    mask = mask,
                    line = line,
                    start = y * width,
                    stride = 1,
                    size = width,
                    radius = passRadius
                )

                y++
            }

            var x = 0

            while (x < width) {

                blurLine(
                    mask = mask,
                    line = line,
                    start = x,
                    stride = width,
                    size = height,
                    radius = passRadius
                )

                x++
            }

            pass++
        }
    }

    // ========================================================
    // SHADOW COLORIZATION AND COMPOSITING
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

        val pixels = scratch.pixels

        val mask = scratch.mask

        val colorLut = scratch.colorLut

        var startY = 0

        while (startY < height) {

            val rows = min(
                TILE_ROWS,
                height - startY
            )

            val count = width * rows

            val base = startY * width

            var i = 0

            while (i < count) {

                val value =
                    mask[base + i].toInt() and 255

                pixels[i] = colorLut[value]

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

        // Draw original layer over the shadow.

        if (!shadowOnly) {

            val canvas = scratch.canvas

            val rect = scratch.sourceRect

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

        val length = param(
            p,
            "length",
            150f,
            0f,
            2000f
        )

        val alpha = param(
            p,
            "alpha",
            0.75f,
            0f,
            1f
        )

        val shadowOnly =
            b["shadow_only"] ?: false

        val color =
            c["color"] ?: DEFAULT_COLOR.toInt()

        val colorAlpha = color ushr 24

        // Invisible shadow bypass.

        if (
            alpha <= EPSILON ||
            colorAlpha == 0
        ) {

            return if (shadowOnly) {

                transparentOutput(src)

            } else {

                src
            }
        }

        val softness = param(
            p,
            "softness",
            0f,
            0f,
            100f
        )

        if (
            length <= EPSILON &&
            softness <= EPSILON &&
            !shadowOnly
        ) {

            return src
        }

        val angle = param(
            p,
            "angle",
            45f,
            -3600f,
            3600f
        )

        val fade = param(
            p,
            "fade",
            0f,
            0f,
            1f
        )

        val width = src.width

        val height = src.height

        val longestEdge =
            max(width, height)

        val resolutionScale =
            longestEdge / REFERENCE_EDGE

        val scaledLength =
            length * resolutionScale

        val scaledSoftness = (
            softness * resolutionScale
        ).roundToInt().coerceAtLeast(0)

        val normalizedAngle =
            ((angle % 360f) + 360f) % 360f

        val radians =
            normalizedAngle * DEG_TO_RAD

        var dx = cos(radians)

        var dy = sin(radians)

        // Stabilize exact horizontal and vertical angles.

        if (abs(dx) < 0.0000001) {

            dx = 0.0
        }

        if (abs(dy) < 0.0000001) {

            dy = 0.0
        }

        val scratch =
            checkNotNull(scratchLocal.get())

        scratch.prepare(
            width,
            height
        )

        // Read only source alpha into a compact mask.

        val hasContent = extractAlpha(
            src,
            scratch
        )

        if (!hasContent) {

            return src
        }

        scratch.updateColor(
            color,
            alpha
        )

        // Directional alpha extrusion.

        if (scaledLength > EPSILON) {

            projectShadow(
                scratch = scratch,
                width = width,
                height = height,
                directionX = dx,
                directionY = dy,
                length = scaledLength.toDouble(),
                fade = fade
            )
        }

        // Optional softness processing.

        if (scaledSoftness > 0) {

            softenShadow(
                scratch = scratch,
                width = width,
                height = height,
                radius = scaledSoftness
            )
        }

        // Return final composited output.

        return composite(
            src = src,
            scratch = scratch,
            shadowOnly = shadowOnly
        )
    }
}
