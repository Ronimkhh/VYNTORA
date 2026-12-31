package com.example.engine.effects

import android.graphics.Bitmap
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ============================================================
// EFFECT CATALOG DEFINITION
// ============================================================

/*

EffectDefinition(
    id = "bump_map",
    name = "Bump Map",
    category = EffectCategory.DRAWING_EDGE,

    description = "Uses image brightness as surface height to create embossed lighting, highlights and dimensional shadows.",

    params = listOf(

        FloatParam(
            "strength",
            "Strength",
            0f,
            3f,
            0.7f
        ),

        FloatParam(
            "depth",
            "Depth",
            0f,
            30f,
            5f
        ),

        FloatParam(
            "light_angle",
            "Light Angle",
            -3600f,
            3600f,
            45f,
            "deg"
        ),

        FloatParam(
            "light_elevation",
            "Light Elevation",
            0f,
            90f,
            45f,
            "deg"
        ),

        FloatParam(
            "ambient",
            "Ambient",
            0f,
            1f,
            0.3f
        ),

        FloatParam(
            "highlight",
            "Highlight",
            0f,
            2f,
            0.8f
        ),

        FloatParam(
            "shadow",
            "Shadow",
            0f,
            2f,
            0.6f
        ),

        BoolParam(
            "invert",
            "Invert",
            false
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
    "id": "bump_map_001",
    "effectId": "bump_map",
    "displayName": "Bump Map",
    "enabled": true,
    "params": {
        "strength": {
            "kind": "float",
            "value": 0.7
        },
        "depth": {
            "kind": "float",
            "value": 5.0
        },
        "light_angle": {
            "kind": "float",
            "value": 45.0
        },
        "light_elevation": {
            "kind": "float",
            "value": 45.0
        },
        "ambient": {
            "kind": "float",
            "value": 0.3
        },
        "highlight": {
            "kind": "float",
            "value": 0.8
        },
        "shadow": {
            "kind": "float",
            "value": 0.6
        },
        "invert": {
            "kind": "bool",
            "value": false
        },
        "opacity": {
            "kind": "float",
            "value": 1.0
        }
    }
}

*/

// ============================================================
// BUMP MAP PROCESSOR
// LUMINANCE HEIGHT FIELD + NORMAL BASED LIGHTING
// SHARED PREVIEW AND EXPORT
// ============================================================

internal object BumpMapEffect {

    private const val TILE_ROWS = 32

    private const val REFERENCE_EDGE = 1080f

    private const val MAX_SAMPLE_DISTANCE = 6

    private const val GRADIENT_LIMIT = 128

    private const val LUT_SIZE = 257

    private const val LUT_LENGTH =
        LUT_SIZE * LUT_SIZE

    private const val DEG_TO_RAD =
        0.017453292519943295f

    // ========================================================
    // THREAD-LOCAL REUSABLE SCRATCH BUFFERS
    // ========================================================

    private class Scratch {

        var source = IntArray(0)

        var luminance = IntArray(0)

        var output = IntArray(0)

        val lightingLut =
            ShortArray(LUT_LENGTH)

        var depthKey = Int.MIN_VALUE

        var angleKey = Int.MIN_VALUE

        var elevationKey = Int.MIN_VALUE

        var invertKey = false

        // ====================================================
        // BOUNDED TILE BUFFER MANAGEMENT
        // ====================================================

        fun prepare(
            width: Int,
            rows: Int,
            sampleDistance: Int
        ) {

            val sourceSize =
                width * (rows + sampleDistance * 2)

            val outputSize =
                width * rows

            if (source.size < sourceSize) {

                source = IntArray(sourceSize)

                luminance = IntArray(sourceSize)
            }

            if (output.size < outputSize) {

                output = IntArray(outputSize)
            }
        }

        // ====================================================
        // NORMAL LIGHTING LOOKUP TABLE
        // ====================================================

        fun updateLightingLut(
            depth: Float,
            angle: Float,
            elevation: Float,
            invert: Boolean
        ) {

            val normalizedAngle =
                ((angle % 360f) + 360f) % 360f

            val newDepthKey =
                (depth * 128f).roundToInt()

            val newAngleKey =
                (normalizedAngle * 4f).roundToInt()

            val newElevationKey =
                (elevation * 4f).roundToInt()

            if (
                depthKey == newDepthKey &&
                angleKey == newAngleKey &&
                elevationKey == newElevationKey &&
                invertKey == invert
            ) {

                return
            }

            depthKey = newDepthKey

            angleKey = newAngleKey

            elevationKey = newElevationKey

            invertKey = invert

            val angleRad =
                (newAngleKey / 4f) * DEG_TO_RAD

            val elevationRad =
                (newElevationKey / 4f) * DEG_TO_RAD

            val horizontal =
                cos(elevationRad)

            val lightX =
                cos(angleRad) * horizontal

            val lightY =
                sin(angleRad) * horizontal

            val lightZ =
                sin(elevationRad)

            val depthScale = (
                (newDepthKey / 128f) / 255f
            ) * if (invert) -1f else 1f

            var gy = -GRADIENT_LIMIT

            var index = 0

            while (gy <= GRADIENT_LIMIT) {

                val normalY =
                    -gy * 2f * depthScale

                val normalY2 =
                    normalY * normalY

                var gx = -GRADIENT_LIMIT

                while (gx <= GRADIENT_LIMIT) {

                    if (gx == 0 && gy == 0) {

                        lightingLut[index] = 0

                    } else {

                        val normalX =
                            -gx * 2f * depthScale

                        val magnitude = sqrt(
                            normalX * normalX +
                            normalY2 +
                            1f
                        )

                        val lightDot = (
                            normalX * lightX +
                            normalY * lightY +
                            lightZ
                        ) / magnitude

                        // Relative surface illumination.

                        val lighting =
                            lightDot - lightZ

                        lightingLut[index] = (
                            lighting * 1024f
                        ).roundToInt()
                            .coerceIn(-2048, 1024)
                            .toShort()
                    }

                    index++

                    gx++
                }

                gy++
            }
        }

        // ====================================================
        // RESOURCE CLEANUP
        // ====================================================

        fun release() {

            source = IntArray(0)

            luminance = IntArray(0)

            output = IntArray(0)

            depthKey = Int.MIN_VALUE

            angleKey = Int.MIN_VALUE

            elevationKey = Int.MIN_VALUE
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
    // LUMINANCE HEIGHT FIELD EXTRACTION
    // ========================================================

    private fun extractLuminance(
        source: IntArray,
        luminance: IntArray,
        count: Int
    ) {

        var i = 0

        while (i < count) {

            val pixel = source[i]

            val alpha = pixel ushr 24

            if (alpha == 0) {

                luminance[i] = 0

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

            luminance[i] = if (alpha == 255) {

                brightness

            } else {

                (brightness * alpha + 127) / 255
            }

            i++
        }
    }

    // ========================================================
    // EMBOSSED SURFACE LIGHTING
    // ========================================================

    private fun processTile(
        scratch: Scratch,
        width: Int,
        imageHeight: Int,
        startY: Int,
        tileHeight: Int,
        sourceStartY: Int,
        distance: Int,
        highlightGain: Int,
        shadowGain: Int,
        effectOpacity: Int
    ) {

        val source = scratch.source

        val luminance = scratch.luminance

        val output = scratch.output

        val lightingLut = scratch.lightingLut

        val lastX = width - 1

        val lastY = imageHeight - 1

        var localY = 0

        var outputIndex = 0

        while (localY < tileHeight) {

            val y = startY + localY

            val row =
                (y - sourceStartY) * width

            val upperRow = (
                max(0, y - distance) -
                sourceStartY
            ) * width

            val lowerRow = (
                min(lastY, y + distance) -
                sourceStartY
            ) * width

            var x = 0

            while (x < width) {

                val index = row + x

                val pixel = source[index]

                val alpha = pixel ushr 24

                // Transparent pixel bypass.

                if (alpha == 0) {

                    output[outputIndex] = 0

                    outputIndex++

                    x++

                    continue
                }

                val leftX =
                    max(0, x - distance)

                val rightX =
                    min(lastX, x + distance)

                // Central difference gradient.

                val gradientX =
                    luminance[row + rightX] -
                    luminance[row + leftX]

                val gradientY =
                    luminance[lowerRow + x] -
                    luminance[upperRow + x]

                // Flat surface bypass.

                if (
                    gradientX == 0 &&
                    gradientY == 0
                ) {

                    output[outputIndex] = pixel

                    outputIndex++

                    x++

                    continue
                }

                // Signed gradient quantization.

                val gx = if (gradientX >= 0) {

                    (gradientX + 1) shr 1

                } else {

                    -((-gradientX + 1) shr 1)
                }

                val gy = if (gradientY >= 0) {

                    (gradientY + 1) shr 1

                } else {

                    -((-gradientY + 1) shr 1)
                }

                val lutIndex =
                    (gy + GRADIENT_LIMIT) *
                    LUT_SIZE +
                    gx +
                    GRADIENT_LIMIT

                val lighting =
                    lightingLut[lutIndex].toInt()

                if (lighting == 0) {

                    output[outputIndex] = pixel

                    outputIndex++

                    x++

                    continue
                }

                val red =
                    (pixel ushr 16) and 255

                val green =
                    (pixel ushr 8) and 255

                val blue =
                    pixel and 255

                val finalRed: Int

                val finalGreen: Int

                val finalBlue: Int

                if (lighting > 0) {

                    // Highlight illumination.

                    val amount = (
                        (lighting * highlightGain + 512)
                            shr 10
                    ).coerceIn(0, 256)

                    val mix = (
                        amount * effectOpacity + 128
                    ) shr 8

                    finalRed = red + (
                        ((255 - red) * mix + 128)
                            shr 8
                    )

                    finalGreen = green + (
                        ((255 - green) * mix + 128)
                            shr 8
                    )

                    finalBlue = blue + (
                        ((255 - blue) * mix + 128)
                            shr 8
                    )

                } else {

                    // Directional shadow shading.

                    val amount = (
                        ((-lighting) * shadowGain + 512)
                            shr 10
                    ).coerceIn(0, 256)

                    val mix = (
                        amount * effectOpacity + 128
                    ) shr 8

                    val remaining = 256 - mix

                    finalRed = (
                        red * remaining + 128
                    ) shr 8

                    finalGreen = (
                        green * remaining + 128
                    ) shr 8

                    finalBlue = (
                        blue * remaining + 128
                    ) shr 8
                }

                // Preserve original layer alpha.

                output[outputIndex] =
                    (alpha shl 24) or
                    (finalRed shl 16) or
                    (finalGreen shl 8) or
                    finalBlue

                outputIndex++

                x++
            }

            localY++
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

        val strength = parameter(
            p,
            "strength",
            0.7f,
            0f,
            3f
        )

        val depth = parameter(
            p,
            "depth",
            5f,
            0f,
            30f
        )

        val opacity = parameter(
            p,
            "opacity",
            1f,
            0f,
            1f
        )

        // Inactive effect bypass.

        if (
            strength <= 0.001f ||
            depth <= 0.001f ||
            opacity <= 0.001f
        ) {

            return src
        }

        val angle = parameter(
            p,
            "light_angle",
            45f,
            -3600f,
            3600f
        )

        val elevation = parameter(
            p,
            "light_elevation",
            45f,
            0f,
            90f
        )

        val ambient = parameter(
            p,
            "ambient",
            0.3f,
            0f,
            1f
        )

        val highlight = parameter(
            p,
            "highlight",
            0.8f,
            0f,
            2f
        )

        val shadow = parameter(
            p,
            "shadow",
            0.6f,
            0f,
            2f
        )

        val invert = b["invert"] ?: false

        if (
            highlight <= 0.001f &&
            shadow <= 0.001f
        ) {

            return src
        }

        val width = src.width

        val height = src.height

        if (width == 1 && height == 1) {

            return src
        }

        val longestEdge = max(
            width,
            height
        )

        val sampleDistance = (
            2f * longestEdge / REFERENCE_EDGE
        ).roundToInt().coerceIn(
            1,
            MAX_SAMPLE_DISTANCE
        )

        // Fixed-point illumination gains.

        val highlightGain = (
            highlight *
            strength *
            256f
        ).roundToInt()

        val shadowGain = (
            shadow *
            strength *
            (1f - ambient) *
            256f
        ).roundToInt()

        val effectOpacity = (
            opacity * 256f
        ).roundToInt().coerceIn(
            0,
            256
        )

        if (
            effectOpacity == 0 ||
            (
                highlightGain == 0 &&
                shadowGain == 0
            )
        ) {

            return src
        }

        val scratch =
            checkNotNull(scratchLocal.get())

        val tileRows = min(
            TILE_ROWS,
            height
        )

        scratch.prepare(
            width = width,
            rows = tileRows,
            sampleDistance = sampleDistance
        )

        // Rebuild lighting table only when necessary.

        scratch.updateLightingLut(
            depth = depth,
            angle = angle,
            elevation = elevation,
            invert = invert
        )

        // Required output bitmap.

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        var startY = 0

        // ====================================================
        // TILE-BASED LOW-MEMORY PROCESSING
        // ====================================================

        while (startY < height) {

            val currentRows = min(
                tileRows,
                height - startY
            )

            val sourceStartY = max(
                0,
                startY - sampleDistance
            )

            val sourceEndY = min(
                height,
                startY +
                currentRows +
                sampleDistance
            )

            val sourceRows =
                sourceEndY - sourceStartY

            val sourcePixelCount =
                width * sourceRows

            // Bulk pixel access.

            src.getPixels(
                scratch.source,
                0,
                width,
                0,
                sourceStartY,
                width,
                sourceRows
            )

            // Generate surface height field.

            extractLuminance(
                source = scratch.source,
                luminance = scratch.luminance,
                count = sourcePixelCount
            )

            // Apply normal-based directional lighting.

            processTile(
                scratch = scratch,
                width = width,
                imageHeight = height,
                startY = startY,
                tileHeight = currentRows,
                sourceStartY = sourceStartY,
                distance = sampleDistance,
                highlightGain = highlightGain,
                shadowGain = shadowGain,
                effectOpacity = effectOpacity
            )

            // Bulk output write.

            output.setPixels(
                scratch.output,
                0,
                width,
                0,
                startY,
                width,
                currentRows
            )

            startY += currentRows
        }

        return output
    }
}
