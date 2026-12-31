package com.example.engine.effects

import android.graphics.Bitmap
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
    id = "rgb_split",
    name = "RGB Split",
    category = EffectCategory.COLOR_LIGHT,

    description = "Separates red, green and blue image channels using independently adjustable directional offsets, smooth subpixel sampling and transparent edge handling.",

    params = listOf(

        FloatParam(
            "distance",
            "Distance",
            0f,
            500f,
            10f
        ),

        FloatParam(
            "angle",
            "Angle",
            -3600f,
            3600f,
            0f,
            "deg"
        ),

        FloatParam(
            "red_offset",
            "Red Offset",
            -3f,
            3f,
            1f
        ),

        FloatParam(
            "green_offset",
            "Green Offset",
            -3f,
            3f,
            0f
        ),

        FloatParam(
            "blue_offset",
            "Blue Offset",
            -3f,
            3f,
            -1f
        ),

        EnumParam(
            "edge_mode",
            "Edge Mode",
            listOf(
                "Transparent",
                "Clamp",
                "Mirror",
                "Repeat"
            ),
            "Transparent"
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
    "id": "rgb_split_001",
    "effectId": "rgb_split",
    "displayName": "RGB Split",
    "enabled": true,
    "params": {
        "distance": {
            "kind": "float",
            "value": 10.0
        },
        "angle": {
            "kind": "float",
            "value": 0.0
        },
        "red_offset": {
            "kind": "float",
            "value": 1.0
        },
        "green_offset": {
            "kind": "float",
            "value": 0.0
        },
        "blue_offset": {
            "kind": "float",
            "value": -1.0
        },
        "edge_mode": {
            "kind": "enum",
            "value": "Transparent"
        },
        "opacity": {
            "kind": "float",
            "value": 1.0
        }
    }
}

*/

// ============================================================
// RGB SPLIT PROCESSOR
// TILE-BASED CHANNEL DISPLACEMENT
// SHARED PREVIEW AND EXPORT
// ============================================================

internal object RGBSplitEffect {

    private const val TILE_ROWS = 24

    private const val REFERENCE_EDGE = 1080f

    private const val DEG_TO_RAD =
        0.017453292519943295

    private const val EPSILON = 0.0001f

    private const val TRANSPARENT = 0

    private const val CLAMP = 1

    private const val MIRROR = 2

    private const val REPEAT = 3

    // Seven-bit fractional sampling precision.
    // Keeps interpolation arithmetic within signed Int.

    private const val SUBPIXEL = 128

    private const val SUBPIXEL_SHIFT = 7

    private const val WEIGHT_SHIFT = 14

    private const val WEIGHT_HALF = 8192

    // ========================================================
    // COORDINATE BOUNDARY HANDLING
    // ========================================================

    private fun resolveCoordinate(
        coordinate: Int,
        size: Int,
        edgeMode: Int
    ): Int {

        if (
            coordinate >= 0 &&
            coordinate < size
        ) {

            return coordinate
        }

        return when (edgeMode) {

            CLAMP -> {

                coordinate.coerceIn(
                    0,
                    size - 1
                )
            }

            MIRROR -> {

                if (size <= 1) {

                    0

                } else {

                    val period =
                        (size - 1) * 2

                    var value =
                        coordinate % period

                    if (value < 0) {

                        value += period
                    }

                    if (value < size) {

                        value

                    } else {

                        period - value
                    }
                }
            }

            REPEAT -> {

                val value = coordinate % size

                if (value < 0) {

                    value + size

                } else {

                    value
                }
            }

            else -> -1
        }
    }

    // ========================================================
    // INDIVIDUAL CHANNEL SAMPLER
    // ========================================================

    private class ChannelSampler {

        var data = IntArray(0)

        var x0 = IntArray(0)

        var x1 = IntArray(0)

        var row0 = IntArray(TILE_ROWS)

        var row1 = IntArray(TILE_ROWS)

        var offsetX = 0

        var offsetY = 0

        var fractionX = 0

        var fractionY = 0

        var weight00 = 16384

        var weight10 = 0

        var weight01 = 0

        var weight11 = 0

        var integerSampling = true

        var cachedWidth = -1

        var cachedOffsetX = Int.MIN_VALUE

        var cachedEdgeMode = -1

        var cachedFractionalX = false

        var currentWidth = 0

        var currentHeight = 0

        var currentEdgeMode = TRANSPARENT

        var stride = 0

        var transparentRow = 0

        // ====================================================
        // BOUNDED TILE BUFFER MANAGEMENT
        // ====================================================

        fun prepare(
            width: Int
        ) {

            val newStride = width + 1

            val required =
                newStride * (TILE_ROWS + 2)

            if (data.size < required) {

                data = IntArray(required)
            }

            if (x0.size < width) {

                x0 = IntArray(width)

                x1 = IntArray(width)

                cachedWidth = -1
            }

            stride = newStride

            transparentRow =
                (TILE_ROWS + 1) * stride

            java.util.Arrays.fill(
                data,
                transparentRow,
                transparentRow + stride,
                0
            )
        }

        // ====================================================
        // SUBPIXEL OFFSET PRECOMPUTATION
        // ====================================================

        fun configure(
            width: Int,
            height: Int,
            displacementX: Float,
            displacementY: Float,
            edgeMode: Int
        ) {

            prepare(width)

            currentWidth = width

            currentHeight = height

            currentEdgeMode = edgeMode

            // Inverse mapping.
            // Positive displacement moves the visible
            // channel toward the positive direction.

            val sampleX = -displacementX

            val sampleY = -displacementY

            var baseX =
                floor(sampleX).toInt()

            var baseY =
                floor(sampleY).toInt()

            var fx = (
                (sampleX - baseX) * SUBPIXEL
            ).roundToInt()

            var fy = (
                (sampleY - baseY) * SUBPIXEL
            ).roundToInt()

            if (fx >= SUBPIXEL) {

                baseX++

                fx = 0
            }

            if (fy >= SUBPIXEL) {

                baseY++

                fy = 0
            }

            offsetX = baseX

            offsetY = baseY

            fractionX = fx.coerceIn(
                0,
                SUBPIXEL - 1
            )

            fractionY = fy.coerceIn(
                0,
                SUBPIXEL - 1
            )

            integerSampling =
                fractionX == 0 &&
                fractionY == 0

            val inverseX =
                SUBPIXEL - fractionX

            val inverseY =
                SUBPIXEL - fractionY

            weight00 = inverseX * inverseY

            weight10 = fractionX * inverseY

            weight01 = inverseX * fractionY

            weight11 = fractionX * fractionY

            val fractionalX =
                fractionX != 0

            if (
                cachedWidth == width &&
                cachedOffsetX == offsetX &&
                cachedEdgeMode == edgeMode &&
                cachedFractionalX == fractionalX
            ) {

                return
            }

            cachedWidth = width

            cachedOffsetX = offsetX

            cachedEdgeMode = edgeMode

            cachedFractionalX = fractionalX

            // Precompute horizontal sampling coordinates.
            // No modulo or boundary checks in pixel loops.

            var x = 0

            while (x < width) {

                val first = resolveCoordinate(
                    x + offsetX,
                    width,
                    edgeMode
                )

                val second = if (fractionalX) {

                    resolveCoordinate(
                        x + offsetX + 1,
                        width,
                        edgeMode
                    )

                } else {

                    first
                }

                // The extra column is always transparent.

                x0[x] = if (first < 0) {

                    width

                } else {

                    first
                }

                x1[x] = if (second < 0) {

                    width

                } else {

                    second
                }

                x++
            }
        }

        // ====================================================
        // TILE SOURCE LOADING
        // ====================================================

        fun loadTile(
            src: Bitmap,
            startY: Int,
            rows: Int
        ) {

            val width = currentWidth

            val height = currentHeight

            val firstY = startY + offsetY

            val requiredRows =
                rows + if (fractionY != 0) 1 else 0

            val lastY =
                firstY + requiredRows - 1

            // Fast path: entire source area is in bounds.

            if (
                firstY >= 0 &&
                lastY < height
            ) {

                src.getPixels(
                    data,
                    0,
                    stride,
                    0,
                    firstY,
                    width,
                    requiredRows
                )

                var row = 0

                while (row < requiredRows) {

                    data[row * stride + width] = 0

                    row++
                }

                row = 0

                while (row < rows) {

                    val base = row * stride

                    row0[row] = base

                    row1[row] = if (
                        fractionY == 0
                    ) {

                        base

                    } else {

                        base + stride
                    }

                    row++
                }

                return
            }

            // Boundary path.
            // Handles transparent, clamp, mirror and repeat.

            var row = 0

            var previousSourceY = Int.MIN_VALUE

            var previousBase = -1

            while (row < requiredRows) {

                val sourceY = resolveCoordinate(
                    firstY + row,
                    height,
                    currentEdgeMode
                )

                val base = row * stride

                if (sourceY < 0) {

                    java.util.Arrays.fill(
                        data,
                        base,
                        base + stride,
                        0
                    )

                } else if (
                    sourceY == previousSourceY &&
                    previousBase >= 0
                ) {

                    System.arraycopy(
                        data,
                        previousBase,
                        data,
                        base,
                        stride
                    )

                } else {

                    src.getPixels(
                        data,
                        base,
                        stride,
                        0,
                        sourceY,
                        width,
                        1
                    )

                    data[base + width] = 0
                }

                previousSourceY = sourceY

                previousBase = base

                row++
            }

            row = 0

            while (row < rows) {

                val base = row * stride

                row0[row] = base

                row1[row] = if (
                    fractionY == 0
                ) {

                    base

                } else {

                    base + stride
                }

                row++
            }
        }

        // ====================================================
        // INTEGER SAMPLING
        // ====================================================

        fun pixel(
            x: Int,
            row: Int
        ): Int {

            return data[
                row0[row] + x0[x]
            ]
        }

        // ====================================================
        // ALPHA-AWARE SUBPIXEL CHANNEL SAMPLING
        //
        // Packed result:
        // Upper 16 bits = interpolated alpha
        // Lower 16 bits = channel * alpha
        // ====================================================

        fun sample(
            x: Int,
            row: Int,
            shift: Int
        ): Int {

            val left = x0[x]

            val upper = row0[row]

            val p00 = data[upper + left]

            val a00 = p00 ushr 24

            val c00 =
                (p00 ushr shift) and 255

            if (integerSampling) {

                return (
                    (a00 shl 16) or
                    (c00 * a00)
                )
            }

            // Single-axis horizontal interpolation.

            if (fractionY == 0) {

                val p10 =
                    data[upper + x1[x]]

                val a10 = p10 ushr 24

                val c10 =
                    (p10 ushr shift) and 255

                val inverse =
                    SUBPIXEL - fractionX

                val alpha = (
                    a00 * inverse +
                    a10 * fractionX +
                    64
                ) shr SUBPIXEL_SHIFT

                val contribution = (
                    c00 * a00 * inverse +
                    c10 * a10 * fractionX +
                    64
                ) shr SUBPIXEL_SHIFT

                return (
                    (alpha shl 16) or
                    contribution
                )
            }

            val lower = row1[row]

            val p01 = data[lower + left]

            val a01 = p01 ushr 24

            val c01 =
                (p01 ushr shift) and 255

            // Single-axis vertical interpolation.

            if (fractionX == 0) {

                val inverse =
                    SUBPIXEL - fractionY

                val alpha = (
                    a00 * inverse +
                    a01 * fractionY +
                    64
                ) shr SUBPIXEL_SHIFT

                val contribution = (
                    c00 * a00 * inverse +
                    c01 * a01 * fractionY +
                    64
                ) shr SUBPIXEL_SHIFT

                return (
                    (alpha shl 16) or
                    contribution
                )
            }

            // Full bilinear interpolation.

            val right = x1[x]

            val p10 = data[upper + right]

            val p11 = data[lower + right]

            val a10 = p10 ushr 24

            val a11 = p11 ushr 24

            val c10 =
                (p10 ushr shift) and 255

            val c11 =
                (p11 ushr shift) and 255

            val alpha = (
                a00 * weight00 +
                a10 * weight10 +
                a01 * weight01 +
                a11 * weight11 +
                WEIGHT_HALF
            ) shr WEIGHT_SHIFT

            val contribution = (
                c00 * a00 * weight00 +
                c10 * a10 * weight10 +
                c01 * a01 * weight01 +
                c11 * a11 * weight11 +
                WEIGHT_HALF
            ) shr WEIGHT_SHIFT

            return (
                (alpha shl 16) or
                contribution
            )
        }

        // ====================================================
        // RESOURCE CLEANUP
        // ====================================================

        fun release() {

            data = IntArray(0)

            x0 = IntArray(0)

            x1 = IntArray(0)

            cachedWidth = -1

            cachedOffsetX = Int.MIN_VALUE

            cachedEdgeMode = -1
        }
    }

    // ========================================================
    // REUSABLE THREAD-LOCAL STATE
    // ========================================================

    private class Scratch {

        val red = ChannelSampler()

        val green = ChannelSampler()

        val blue = ChannelSampler()

        var output = IntArray(0)

        var original = IntArray(0)

        var cachedAngle = Double.NaN

        var directionX = 1f

        var directionY = 0f

        fun prepare(
            width: Int,
            rows: Int,
            needsOriginal: Boolean
        ) {

            val required = width * rows

            if (output.size < required) {

                output = IntArray(required)
            }

            if (
                needsOriginal &&
                original.size < required
            ) {

                original = IntArray(required)
            }
        }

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

        fun release() {

            red.release()

            green.release()

            blue.release()

            output = IntArray(0)

            original = IntArray(0)

            cachedAngle = Double.NaN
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
    // INTEGER CHANNEL FAST PATH
    // FULL EFFECT OPACITY
    // ========================================================

    private fun processIntegerTile(
        scratch: Scratch,
        width: Int,
        rows: Int
    ) {

        val red = scratch.red

        val green = scratch.green

        val blue = scratch.blue

        val output = scratch.output

        var index = 0

        var row = 0

        while (row < rows) {

            val redBase = red.row0[row]

            val greenBase = green.row0[row]

            val blueBase = blue.row0[row]

            var x = 0

            while (x < width) {

                val rp =
                    red.data[redBase + red.x0[x]]

                val gp =
                    green.data[greenBase + green.x0[x]]

                val bp =
                    blue.data[blueBase + blue.x0[x]]

                // Fast path for fully opaque samples.

                if (
                    ((rp and gp and bp) ushr 24) == 255
                ) {

                    output[index] =
                        0xFF000000.toInt() or
                        (rp and 0x00FF0000) or
                        (gp and 0x0000FF00) or
                        (bp and 0x000000FF)

                    index++

                    x++

                    continue
                }

                val ar = rp ushr 24

                val ag = gp ushr 24

                val ab = bp ushr 24

                val alpha = max(
                    ar,
                    max(ag, ab)
                )

                if (alpha == 0) {

                    output[index] = 0

                    index++

                    x++

                    continue
                }

                val cr =
                    (rp ushr 16) and 255

                val cg =
                    (gp ushr 8) and 255

                val cb =
                    bp and 255

                val half = alpha / 2

                val finalRed =
                    (cr * ar + half) / alpha

                val finalGreen =
                    (cg * ag + half) / alpha

                val finalBlue =
                    (cb * ab + half) / alpha

                output[index] =
                    (alpha shl 24) or
                    (finalRed shl 16) or
                    (finalGreen shl 8) or
                    finalBlue

                index++

                x++
            }

            row++
        }
    }

    // ========================================================
    // SUBPIXEL AND OPACITY-AWARE PROCESSING
    // ========================================================

    private fun processFilteredTile(
        scratch: Scratch,
        width: Int,
        rows: Int,
        opacity256: Int
    ) {

        val red = scratch.red

        val green = scratch.green

        val blue = scratch.blue

        val output = scratch.output

        val original = scratch.original

        val inverseOpacity =
            256 - opacity256

        val fullOpacity =
            opacity256 == 256

        var index = 0

        var row = 0

        while (row < rows) {

            var x = 0

            while (x < width) {

                val redSample =
                    red.sample(x, row, 16)

                val greenSample =
                    green.sample(x, row, 8)

                val blueSample =
                    blue.sample(x, row, 0)

                val redAlpha =
                    redSample ushr 16

                val greenAlpha =
                    greenSample ushr 16

                val blueAlpha =
                    blueSample ushr 16

                val effectAlpha = max(
                    redAlpha,
                    max(
                        greenAlpha,
                        blueAlpha
                    )
                )

                val redContribution =
                    redSample and 65535

                val greenContribution =
                    greenSample and 65535

                val blueContribution =
                    blueSample and 65535

                if (fullOpacity) {

                    if (effectAlpha == 0) {

                        output[index] = 0

                    } else {

                        val half =
                            effectAlpha / 2

                        val cr = (
                            (redContribution + half) /
                            effectAlpha
                        ).coerceAtMost(255)

                        val cg = (
                            (greenContribution + half) /
                            effectAlpha
                        ).coerceAtMost(255)

                        val cb = (
                            (blueContribution + half) /
                            effectAlpha
                        ).coerceAtMost(255)

                        output[index] =
                            (effectAlpha shl 24) or
                            (cr shl 16) or
                            (cg shl 8) or
                            cb
                    }

                } else {

                    // Alpha-aware original/effect mixing.

                    val originalPixel =
                        original[index]

                    val originalAlpha =
                        originalPixel ushr 24

                    val originalWeight =
                        originalAlpha *
                        inverseOpacity

                    val totalWeight =
                        effectAlpha * opacity256 +
                        originalWeight

                    val finalAlpha = (
                        totalWeight + 128
                    ) shr 8

                    if (
                        totalWeight == 0 ||
                        finalAlpha == 0
                    ) {

                        output[index] = 0

                    } else {

                        val originalRed =
                            (originalPixel ushr 16) and 255

                        val originalGreen =
                            (originalPixel ushr 8) and 255

                        val originalBlue =
                            originalPixel and 255

                        val half =
                            totalWeight / 2

                        val finalRed = (
                            (
                                redContribution *
                                opacity256 +
                                originalRed *
                                originalWeight +
                                half
                            ) / totalWeight
                        ).coerceAtMost(255)

                        val finalGreen = (
                            (
                                greenContribution *
                                opacity256 +
                                originalGreen *
                                originalWeight +
                                half
                            ) / totalWeight
                        ).coerceAtMost(255)

                        val finalBlue = (
                            (
                                blueContribution *
                                opacity256 +
                                originalBlue *
                                originalWeight +
                                half
                            ) / totalWeight
                        ).coerceAtMost(255)

                        output[index] =
                            (finalAlpha shl 24) or
                            (finalRed shl 16) or
                            (finalGreen shl 8) or
                            finalBlue
                    }
                }

                index++

                x++
            }

            row++
        }
    }

    // ========================================================
    // MAIN EFFECT ENTRY
    // ========================================================

    fun apply(
        src: Bitmap,
        p: Map<String, Float>
    ): Bitmap {

        val distance = param(
            p,
            "distance",
            10f,
            0f,
            500f
        )

        val opacity = param(
            p,
            "opacity",
            1f,
            0f,
            1f
        )

        // Inactive effect bypass.

        if (
            distance <= EPSILON ||
            opacity <= EPSILON
        ) {

            return src
        }

        val redOffset = param(
            p,
            "red_offset",
            1f,
            -3f,
            3f
        )

        val greenOffset = param(
            p,
            "green_offset",
            0f,
            -3f,
            3f
        )

        val blueOffset = param(
            p,
            "blue_offset",
            -1f,
            -3f,
            3f
        )

        if (
            redOffset == 0f &&
            greenOffset == 0f &&
            blueOffset == 0f
        ) {

            return src
        }

        val angle = param(
            p,
            "angle",
            0f,
            -3600f,
            3600f
        )

        val edgeMode = param(
            p,
            "edge_mode",
            0f,
            0f,
            3f
        ).roundToInt()

        val width = src.width

        val height = src.height

        val longestEdge =
            max(width, height)

        val scaledDistance =
            distance * longestEdge /
            REFERENCE_EDGE

        val opacity256 = (
            opacity * 256f
        ).roundToInt().coerceIn(
            0,
            256
        )

        if (opacity256 == 0) {

            return src
        }

        val scratch =
            checkNotNull(scratchLocal.get())

        scratch.updateDirection(
            angle
        )

        val dx =
            scratch.directionX *
            scaledDistance

        val dy =
            scratch.directionY *
            scaledDistance

        val red = scratch.red

        val green = scratch.green

        val blue = scratch.blue

        // Configure independent channel displacement.

        red.configure(
            width = width,
            height = height,
            displacementX = dx * redOffset,
            displacementY = dy * redOffset,
            edgeMode = edgeMode
        )

        green.configure(
            width = width,
            height = height,
            displacementX = dx * greenOffset,
            displacementY = dy * greenOffset,
            edgeMode = edgeMode
        )

        blue.configure(
            width = width,
            height = height,
            displacementX = dx * blueOffset,
            displacementY = dy * blueOffset,
            edgeMode = edgeMode
        )

        // Skip displacements smaller than
        // the supported sampling precision.

        if (
            red.integerSampling &&
            green.integerSampling &&
            blue.integerSampling &&
            red.offsetX == 0 &&
            red.offsetY == 0 &&
            green.offsetX == 0 &&
            green.offsetY == 0 &&
            blue.offsetX == 0 &&
            blue.offsetY == 0
        ) {

            return src
        }

        val integerFastPath =
            opacity256 == 256 &&
            red.integerSampling &&
            green.integerSampling &&
            blue.integerSampling

        val needsOriginal =
            opacity256 < 256

        val tileRows = min(
            TILE_ROWS,
            height
        )

        scratch.prepare(
            width = width,
            rows = tileRows,
            needsOriginal = needsOriginal
        )

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        var startY = 0

        // ====================================================
        // TILE-BASED RENDERING
        // ====================================================

        while (startY < height) {

            val rows = min(
                tileRows,
                height - startY
            )

            // Cache source rows for each channel.

            red.loadTile(
                src,
                startY,
                rows
            )

            // Avoid repeated bitmap reads where channels
            // use identical vertical sampling coordinates.

            if (
                green.offsetY == red.offsetY &&
                (green.fractionY == 0) ==
                (red.fractionY == 0)
            ) {

                val sourceRows =
                    rows +
                    if (green.fractionY != 0) 1 else 0

                System.arraycopy(
                    red.data,
                    0,
                    green.data,
                    0,
                    sourceRows * red.stride
                )

                System.arraycopy(
                    red.row0,
                    0,
                    green.row0,
                    0,
                    rows
                )

                System.arraycopy(
                    red.row1,
                    0,
                    green.row1,
                    0,
                    rows
                )

            } else {

                green.loadTile(
                    src,
                    startY,
                    rows
                )
            }

            if (
                blue.offsetY == red.offsetY &&
                (blue.fractionY == 0) ==
                (red.fractionY == 0)
            ) {

                val sourceRows =
                    rows +
                    if (blue.fractionY != 0) 1 else 0

                System.arraycopy(
                    red.data,
                    0,
                    blue.data,
                    0,
                    sourceRows * red.stride
                )

                System.arraycopy(
                    red.row0,
                    0,
                    blue.row0,
                    0,
                    rows
                )

                System.arraycopy(
                    red.row1,
                    0,
                    blue.row1,
                    0,
                    rows
                )

            } else if (
                blue.offsetY == green.offsetY &&
                (blue.fractionY == 0) ==
                (green.fractionY == 0)
            ) {

                val sourceRows =
                    rows +
                    if (blue.fractionY != 0) 1 else 0

                System.arraycopy(
                    green.data,
                    0,
                    blue.data,
                    0,
                    sourceRows * green.stride
                )

                System.arraycopy(
                    green.row0,
                    0,
                    blue.row0,
                    0,
                    rows
                )

                System.arraycopy(
                    green.row1,
                    0,
                    blue.row1,
                    0,
                    rows
                )

            } else {

                blue.loadTile(
                    src,
                    startY,
                    rows
                )
            }

            // Original pixels are required only for
            // partial effect opacity.

            if (needsOriginal) {

                if (
                    green.offsetY == 0 &&
                    green.fractionY == 0
                ) {

                    var row = 0

                    while (row < rows) {

                        System.arraycopy(
                            green.data,
                            row * green.stride,
                            scratch.original,
                            row * width,
                            width
                        )

                        row++
                    }

                } else {

                    src.getPixels(
                        scratch.original,
                        0,
                        width,
                        0,
                        startY,
                        width,
                        rows
                    )
                }
            }

            // Select optimized processing path.

            if (integerFastPath) {

                processIntegerTile(
                    scratch = scratch,
                    width = width,
                    rows = rows
                )

            } else {

                processFilteredTile(
                    scratch = scratch,
                    width = width,
                    rows = rows,
                    opacity256 = opacity256
                )
            }

            // Bulk output write.

            output.setPixels(
                scratch.output,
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
