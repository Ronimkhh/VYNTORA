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
    id = "rays",
    name = "Rays",
    category = EffectCategory.GLOW_LIGHT,

    description = "Projects atmospheric light rays outward from bright image regions using a movable light center, radial light accumulation and adjustable illumination decay.",

    params = listOf(

        PointParam(
            "center",
            "Center",
            0.5f,
            0.5f
        ),

        FloatParam(
            "length",
            "Length",
            0f,
            1f,
            0.65f
        ),

        FloatParam(
            "intensity",
            "Intensity",
            0f,
            5f,
            1.5f
        ),

        FloatParam(
            "threshold",
            "Brightness Threshold",
            0f,
            1f,
            0.55f
        ),

        FloatParam(
            "soft_knee",
            "Soft Knee",
            0f,
            1f,
            0.25f
        ),

        FloatParam(
            "decay",
            "Decay",
            0f,
            1f,
            0.5f
        ),

        ColorParam(
            "color",
            "Color",
            0xFFFFFFFFL
        ),

        FloatParam(
            "colorize",
            "Colorize",
            0f,
            1f,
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

        BoolParam(
            "rays_only",
            "Rays Only",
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
    "id": "rays_001",
    "effectId": "rays",
    "displayName": "Rays",
    "enabled": true,
    "params": {
        "center": {
            "kind": "point",
            "x": 0.5,
            "y": 0.5
        },
        "length": {
            "kind": "float",
            "value": 0.65
        },
        "intensity": {
            "kind": "float",
            "value": 1.5
        },
        "threshold": {
            "kind": "float",
            "value": 0.55
        },
        "soft_knee": {
            "kind": "float",
            "value": 0.25
        },
        "decay": {
            "kind": "float",
            "value": 0.5
        },
        "color": {
            "kind": "color",
            "argb": -1
        },
        "colorize": {
            "kind": "float",
            "value": 1.0
        },
        "blend_mode": {
            "kind": "enum",
            "value": "Screen"
        },
        "rays_only": {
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
// RAYS PROCESSOR
// PROGRESSIVE RADIAL LIGHT INTEGRATION
// SHARED PREVIEW AND EXPORT
// ============================================================

internal object RaysEffect {

    private const val MAX_WORK_EDGE = 384

    private const val MAX_WORK_PIXELS =
        MAX_WORK_EDGE * MAX_WORK_EDGE

    private const val TILE_ROWS = 24

    private const val PASS_COUNT = 6

    private const val SAMPLE_COUNT =
        1 shl PASS_COUNT

    private const val PRECISION = 64

    private const val MAX_LIGHT =
        255 * PRECISION

    private const val DEFAULT_COLOR =
        0xFFFFFFFFL

    private const val EPSILON = 0.0001f

    private const val SCREEN = 0

    private const val ADD = 1

    // ========================================================
    // REUSABLE PROCESSING BUFFERS
    // ========================================================

    private class Scratch {

        var fieldA = IntArray(0)

        var fieldB = IntArray(0)

        var tile = IntArray(0)

        var sourceX = IntArray(0)

        var sourceY = IntArray(0)

        var binWidth = IntArray(0)

        var binHeight = IntArray(0)

        var sampleX0 = IntArray(0)

        var sampleX1 = IntArray(0)

        var fractionX = IntArray(0)

        var sampleY0 = IntArray(0)

        var sampleY1 = IntArray(0)

        var fractionY = IntArray(0)

        val brightnessLut = IntArray(256)

        val passScale = FloatArray(PASS_COUNT)

        val passWeight = IntArray(PASS_COUNT)

        val colorLut = IntArray(MAX_LIGHT + 1)

        var workBitmap: Bitmap? = null

        val canvas = Canvas()

        val outputRect = Rect()

        val sourcePaint = Paint().apply {

            isFilterBitmap = true

            xfermode = PorterDuffXfermode(
                PorterDuff.Mode.SRC
            )
        }

        val raysPaint = Paint().apply {

            isFilterBitmap = true
        }

        val screenMode = PorterDuffXfermode(
            PorterDuff.Mode.SCREEN
        )

        val addMode = PorterDuffXfermode(
            PorterDuff.Mode.ADD
        )

        var thresholdKey = -1

        var kneeKey = -1

        var lengthKey = -1

        var decayKey = -1

        var sourceWidthKey = -1

        var sourceHeightKey = -1

        var workWidthKey = -1

        var workHeightKey = -1

        var colorKey = 0

        var colorizeKey = -1

        var intensityKey = -1

        var opacityKey = -1

        // ====================================================
        // BUFFER MANAGEMENT
        // ====================================================

        fun prepare(
            width: Int,
            height: Int,
            workWidth: Int,
            workHeight: Int
        ) {

            val count =
                workWidth * workHeight

            if (fieldA.size < count) {

                val capacity = max(
                    count,
                    min(
                        MAX_WORK_PIXELS,
                        fieldA.size + fieldA.size / 2
                    )
                )

                fieldA = IntArray(capacity)

                fieldB = IntArray(capacity)
            }

            val tileSize =
                width * min(height, TILE_ROWS)

            if (tile.size < tileSize) {

                tile = IntArray(tileSize)
            }

            if (sourceX.size < width) {

                sourceX = IntArray(width)
            }

            if (sourceY.size < height) {

                sourceY = IntArray(height)
            }

            if (binWidth.size < workWidth) {

                binWidth = IntArray(workWidth)

                sampleX0 = IntArray(workWidth)

                sampleX1 = IntArray(workWidth)

                fractionX = IntArray(workWidth)
            }

            if (binHeight.size < workHeight) {

                binHeight = IntArray(workHeight)

                sampleY0 = IntArray(workHeight)

                sampleY1 = IntArray(workHeight)

                fractionY = IntArray(workHeight)
            }

            prepareSourceMapping(
                width,
                height,
                workWidth,
                workHeight
            )
        }

        // ====================================================
        // REUSABLE LOW-RESOLUTION BITMAP
        // ====================================================

        fun obtainBitmap(
            width: Int,
            height: Int
        ): Bitmap {

            val existing = workBitmap

            val required =
                width * height * 4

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

                if (
                    existing.isMutable &&
                    existing.allocationByteCount >= required
                ) {

                    existing.reconfigure(
                        width,
                        height,
                        Bitmap.Config.ARGB_8888
                    )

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

            return created
        }

        // ====================================================
        // SOURCE-TO-WORK RESOLUTION MAPPING
        // ====================================================

        private fun prepareSourceMapping(
            width: Int,
            height: Int,
            workWidth: Int,
            workHeight: Int
        ) {

            if (
                sourceWidthKey == width &&
                sourceHeightKey == height &&
                workWidthKey == workWidth &&
                workHeightKey == workHeight
            ) {

                return
            }

            sourceWidthKey = width

            sourceHeightKey = height

            workWidthKey = workWidth

            workHeightKey = workHeight

            java.util.Arrays.fill(
                binWidth,
                0,
                workWidth,
                0
            )

            java.util.Arrays.fill(
                binHeight,
                0,
                workHeight,
                0
            )

            var x = 0

            while (x < width) {

                val mapped = (
                    (2 * x + 1) *
                    workWidth /
                    (2 * width)
                ).coerceAtMost(workWidth - 1)

                sourceX[x] = mapped

                binWidth[mapped]++

                x++
            }

            var y = 0

            while (y < height) {

                val mapped = (
                    (2 * y + 1) *
                    workHeight /
                    (2 * height)
                ).coerceAtMost(workHeight - 1)

                sourceY[y] = mapped

                binHeight[mapped]++

                y++
            }
        }

        // ====================================================
        // BRIGHTNESS EXTRACTION LOOKUP TABLE
        // ====================================================

        fun updateBrightness(
            threshold: Float,
            softKnee: Float
        ) {

            val thresholdInt = (
                threshold * 255f
            ).roundToInt().coerceIn(0, 255)

            val kneeInt = (
                softKnee * 255f
            ).roundToInt().coerceIn(0, 255)

            if (
                thresholdKey == thresholdInt &&
                kneeKey == kneeInt
            ) {

                return
            }

            thresholdKey = thresholdInt

            kneeKey = kneeInt

            val transition = (
                (255 - thresholdInt) *
                (kneeInt / 255f)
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
                            i *
                            PRECISION *
                            smooth
                        ).roundToInt()
                            .coerceIn(0, MAX_LIGHT)
                    }
                }

                i++
            }
        }

        // ====================================================
        // PROGRESSIVE RADIAL INTEGRATION COEFFICIENTS
        // ====================================================

        fun updateIntegration(
            length: Float,
            decay: Float
        ) {

            val newLengthKey = (
                length * 16384f
            ).roundToInt()

            val newDecayKey = (
                decay * 4096f
            ).roundToInt()

            if (
                lengthKey == newLengthKey &&
                decayKey == newDecayKey
            ) {

                return
            }

            lengthKey = newLengthKey

            decayKey = newDecayKey

            val normalizedLength =
                newLengthKey / 16384.0

            val normalizedDecay =
                newDecayKey / 4096.0

            // Minimum remaining radial scale.
            // Prevents singular sampling at the center.

            val endScale = max(
                0.015625,
                1.0 - normalizedLength * 0.984375
            )

            var scale = Math.pow(
                endScale,
                1.0 / (SAMPLE_COUNT - 1)
            )

            // Distance attenuation for successive samples.

            var attenuation = Math.exp(
                -normalizedDecay * 7.0 /
                (SAMPLE_COUNT - 1)
            )

            var pass = 0

            while (pass < PASS_COUNT) {

                passScale[pass] =
                    scale.toFloat()

                // Normalized weighted block combination.

                passWeight[pass] = (
                    attenuation /
                    (1.0 + attenuation) *
                    16384.0
                ).roundToInt().coerceIn(
                    0,
                    8192
                )

                // Double the integration span.

                scale *= scale

                attenuation *= attenuation

                pass++
            }
        }

        // ====================================================
        // CACHED COLOR AND INTENSITY RESPONSE
        // ====================================================

        fun updateColor(
            color: Int,
            colorize: Float,
            intensity: Float,
            opacity: Float
        ) {

            val tintKey = (
                colorize * 1024f
            ).roundToInt()

            val gainKey = (
                intensity * 1024f
            ).roundToInt()

            val alphaKey = (
                opacity * 1024f
            ).roundToInt()

            if (
                colorKey == color &&
                colorizeKey == tintKey &&
                intensityKey == gainKey &&
                opacityKey == alphaKey
            ) {

                return
            }

            colorKey = color

            colorizeKey = tintKey

            intensityKey = gainKey

            opacityKey = alphaKey

            val tint = tintKey / 1024f

            val sourceRed =
                (color ushr 16) and 255

            val sourceGreen =
                (color ushr 8) and 255

            val sourceBlue =
                color and 255

            val red = (
                255f +
                (sourceRed - 255f) * tint
            ).roundToInt().coerceIn(0, 255)

            val green = (
                255f +
                (sourceGreen - 255f) * tint
            ).roundToInt().coerceIn(0, 255)

            val blue = (
                255f +
                (sourceBlue - 255f) * tint
            ).roundToInt().coerceIn(0, 255)

            val packedColor =
                (red shl 16) or
                (green shl 8) or
                blue

            val colorAlpha =
                color ushr 24

            val gain =
                gainKey / 1024f

            val globalOpacity =
                alphaKey / 1024f *
                colorAlpha / 255f

            var i = 0

            while (i <= MAX_LIGHT) {

                val value = min(
                    255f,
                    i * gain / PRECISION
                )

                val alpha = (
                    value * globalOpacity
                ).roundToInt().coerceIn(
                    0,
                    255
                )

                colorLut[i] = if (alpha > 0) {

                    (alpha shl 24) or packedColor

                } else {

                    0
                }

                i++
            }
        }

        // ====================================================
        // RESOURCE RELEASE
        // ====================================================

        fun release() {

            canvas.setBitmap(null)

            workBitmap?.let {

                if (!it.isRecycled) {

                    it.recycle()
                }
            }

            workBitmap = null

            fieldA = IntArray(0)

            fieldB = IntArray(0)

            tile = IntArray(0)

            sourceX = IntArray(0)

            sourceY = IntArray(0)

            binWidth = IntArray(0)

            binHeight = IntArray(0)

            sampleX0 = IntArray(0)

            sampleX1 = IntArray(0)

            fractionX = IntArray(0)

            sampleY0 = IntArray(0)

            sampleY1 = IntArray(0)

            fractionY = IntArray(0)

            raysPaint.xfermode = null

            sourceWidthKey = -1

            sourceHeightKey = -1

            workWidthKey = -1

            workHeightKey = -1
        }
    }

    // ========================================================
    // THREAD-LOCAL RESOURCE MANAGEMENT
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
    // BRIGHT-PASS EXTRACTION AND AREA DOWNSAMPLING
    // ========================================================

    private fun extractLight(
        src: Bitmap,
        scratch: Scratch,
        workWidth: Int,
        workHeight: Int
    ): Boolean {

        val width = src.width

        val height = src.height

        val tile = scratch.tile

        val light = scratch.fieldA

        val brightnessLut =
            scratch.brightnessLut

        val sourceX = scratch.sourceX

        val sourceY = scratch.sourceY

        val binWidth = scratch.binWidth

        val binHeight = scratch.binHeight

        val count =
            workWidth * workHeight

        java.util.Arrays.fill(
            light,
            0,
            count,
            0
        )

        var hasLight = false

        var startY = 0

        while (startY < height) {

            val rows = min(
                TILE_ROWS,
                height - startY
            )

            src.getPixels(
                tile,
                0,
                width,
                0,
                startY,
                width,
                rows
            )

            var row = 0

            var sourceIndex = 0

            while (row < rows) {

                val destinationRow =
                    sourceY[startY + row] *
                    workWidth

                var x = 0

                while (x < width) {

                    val pixel =
                        tile[sourceIndex]

                    val alpha =
                        pixel ushr 24

                    if (alpha != 0) {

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

                        val extracted =
                            brightnessLut[luminance]

                        if (extracted > 0) {

                            val contribution =
                                if (alpha == 255) {

                                    extracted

                                } else {

                                    (
                                        extracted * alpha +
                                        127
                                    ) / 255
                                }

                            if (contribution > 0) {

                                val destination =
                                    destinationRow +
                                    sourceX[x]

                                light[destination] +=
                                    contribution

                                hasLight = true
                            }
                        }
                    }

                    sourceIndex++

                    x++
                }

                row++
            }

            startY += rows
        }

        if (!hasLight) {

            return false
        }

        // Normalize each sampling bin.
        // Brightness threshold is evaluated BEFORE averaging.

        if (
            width != workWidth ||
            height != workHeight
        ) {

            var y = 0

            var index = 0

            while (y < workHeight) {

                val binRows =
                    binHeight[y]

                var x = 0

                while (x < workWidth) {

                    val value =
                        light[index]

                    if (value > 0) {

                        val divisor =
                            binWidth[x] * binRows

                        light[index] = (
                            value + divisor / 2
                        ) / divisor
                    }

                    index++

                    x++
                }

                y++
            }
        }

        return true
    }

    // ========================================================
    // BILINEAR RADIAL SAMPLING COORDINATES
    // ========================================================

    private fun prepareAxis(
        first: IntArray,
        second: IntArray,
        fraction: IntArray,
        size: Int,
        center: Float,
        scale: Float,
        stride: Int
    ) {

        val last = size - 1

        var i = 0

        while (i < size) {

            val position = (
                center +
                (i - center) * scale
            ).coerceIn(
                0f,
                last.toFloat()
            )

            val base = position.toInt()

            val next = min(
                last,
                base + 1
            )

            first[i] = base * stride

            second[i] = next * stride

            fraction[i] = (
                (position - base) * 256f
            ).roundToInt().coerceIn(
                0,
                256
            )

            i++
        }
    }

    // ========================================================
    // SINGLE RADIAL INTEGRATION PASS
    // ========================================================

    private fun integratePass(
        input: IntArray,
        output: IntArray,
        scratch: Scratch,
        width: Int,
        height: Int,
        centerX: Float,
        centerY: Float,
        scale: Float,
        secondaryWeight: Int
    ) {

        val x0 = scratch.sampleX0

        val x1 = scratch.sampleX1

        val fx = scratch.fractionX

        val y0 = scratch.sampleY0

        val y1 = scratch.sampleY1

        val fy = scratch.fractionY

        prepareAxis(
            first = x0,
            second = x1,
            fraction = fx,
            size = width,
            center = centerX,
            scale = scale,
            stride = 1
        )

        prepareAxis(
            first = y0,
            second = y1,
            fraction = fy,
            size = height,
            center = centerY,
            scale = scale,
            stride = width
        )

        val primaryWeight =
            16384 - secondaryWeight

        var index = 0

        var y = 0

        while (y < height) {

            val upperRow = y0[y]

            val lowerRow = y1[y]

            val verticalFraction = fy[y]

            val inverseVertical =
                256 - verticalFraction

            var x = 0

            while (x < width) {

                val left = x0[x]

                val right = x1[x]

                val horizontalFraction =
                    fx[x]

                val inverseHorizontal =
                    256 - horizontalFraction

                val topLeft =
                    input[upperRow + left]

                val topRight =
                    input[upperRow + right]

                val bottomLeft =
                    input[lowerRow + left]

                val bottomRight =
                    input[lowerRow + right]

                val upper =
                    topLeft * inverseHorizontal +
                    topRight * horizontalFraction

                val lower =
                    bottomLeft * inverseHorizontal +
                    bottomRight * horizontalFraction

                // High-precision bilinear interpolation.

                val sampled = (
                    upper * inverseVertical +
                    lower * verticalFraction +
                    32768
                ) ushr 16

                // Combine the existing and expanded
                // radial integration intervals.

                output[index] = (
                    input[index] * primaryWeight +
                    sampled * secondaryWeight +
                    8192
                ) ushr 14

                index++

                x++
            }

            y++
        }
    }

    // ========================================================
    // PROGRESSIVE MULTI-PASS LIGHT ACCUMULATION
    // ========================================================

    private fun integrateRays(
        scratch: Scratch,
        width: Int,
        height: Int,
        centerX: Float,
        centerY: Float
    ): IntArray {

        var input = scratch.fieldA

        var output = scratch.fieldB

        var pass = 0

        while (pass < PASS_COUNT) {

            val scale =
                scratch.passScale[pass]

            val weight =
                scratch.passWeight[pass]

            if (
                weight > 0 &&
                scale < 1f
            ) {

                integratePass(
                    input = input,
                    output = output,
                    scratch = scratch,
                    width = width,
                    height = height,
                    centerX = centerX,
                    centerY = centerY,
                    scale = scale,
                    secondaryWeight = weight
                )

                val swap = input

                input = output

                output = swap
            }

            pass++
        }

        return input
    }

    // ========================================================
    // LIGHT COLORIZATION
    // ========================================================

    private fun colorize(
        field: IntArray,
        colorLut: IntArray,
        count: Int
    ): Boolean {

        var visible = false

        var i = 0

        while (i < count) {

            val light = field[i]

            if (light > 0) {

                val color =
                    colorLut[light]

                field[i] = color

                if (color != 0) {

                    visible = true
                }

            } else {

                field[i] = 0
            }

            i++
        }

        return visible
    }

    // ========================================================
    // FINAL COMPOSITING
    // ========================================================

    private fun composite(
        src: Bitmap,
        rays: Bitmap,
        scratch: Scratch,
        blendMode: Int,
        raysOnly: Boolean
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

        val rect = scratch.outputRect

        val paint = scratch.raysPaint

        rect.set(
            0,
            0,
            width,
            height
        )

        canvas.setBitmap(output)

        try {

            // Original layer.

            if (!raysOnly) {

                canvas.drawBitmap(
                    src,
                    null,
                    rect,
                    scratch.sourcePaint
                )
            }

            // Real compositing modes.

            paint.xfermode = if (raysOnly) {

                null

            } else {

                when (blendMode) {

                    SCREEN ->
                        scratch.screenMode

                    ADD ->
                        scratch.addMode

                    else -> null
                }
            }

            canvas.drawBitmap(
                rays,
                null,
                rect,
                paint
            )

        } finally {

            paint.xfermode = null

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

        val length = param(
            p,
            "length",
            0.65f,
            0f,
            1f
        )

        val intensity = param(
            p,
            "intensity",
            1.5f,
            0f,
            5f
        )

        val opacity = param(
            p,
            "opacity",
            1f,
            0f,
            1f
        )

        val threshold = param(
            p,
            "threshold",
            0.55f,
            0f,
            1f
        )

        val raysOnly =
            b["rays_only"] ?: false

        val color =
            c["color"] ?: DEFAULT_COLOR.toInt()

        val colorAlpha =
            color ushr 24

        // Inactive effect bypass.

        if (
            length <= EPSILON ||
            intensity <= EPSILON ||
            opacity <= EPSILON ||
            threshold >= 1f ||
            colorAlpha == 0
        ) {

            return if (raysOnly) {

                transparentOutput(src)

            } else {

                src
            }
        }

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

        val softKnee = param(
            p,
            "soft_knee",
            0.25f,
            0f,
            1f
        )

        val decay = param(
            p,
            "decay",
            0.5f,
            0f,
            1f
        )

        val colorizeAmount = param(
            p,
            "colorize",
            1f,
            0f,
            1f
        )

        val blendMode = param(
            p,
            "blend_mode",
            0f,
            0f,
            2f
        ).roundToInt()

        val width = src.width

        val height = src.height

        val longestEdge =
            max(width, height)

        // Bounded intermediate processing resolution.
        // Final output remains full resolution.

        val workScale = min(
            1f,
            MAX_WORK_EDGE.toFloat() /
            longestEdge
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

        val scratch =
            checkNotNull(scratchLocal.get())

        scratch.prepare(
            width = width,
            height = height,
            workWidth = workWidth,
            workHeight = workHeight
        )

        scratch.updateBrightness(
            threshold,
            softKnee
        )

        // Detect bright regions before downsampling.

        val hasHighlights = extractLight(
            src = src,
            scratch = scratch,
            workWidth = workWidth,
            workHeight = workHeight
        )

        if (!hasHighlights) {

            return if (raysOnly) {

                transparentOutput(src)

            } else {

                src
            }
        }

        scratch.updateIntegration(
            length,
            decay
        )

        scratch.updateColor(
            color = color,
            colorize = colorizeAmount,
            intensity = intensity,
            opacity = opacity
        )

        val lightCenterX =
            centerX * (workWidth - 1)

        val lightCenterY =
            centerY * (workHeight - 1)

        // Generate radial light distribution.

        val accumulated = integrateRays(
            scratch = scratch,
            width = workWidth,
            height = workHeight,
            centerX = lightCenterX,
            centerY = lightCenterY
        )

        // Convert accumulated light into colored rays.

        val visible = colorize(
            field = accumulated,
            colorLut = scratch.colorLut,
            count = workWidth * workHeight
        )

        if (!visible) {

            return if (raysOnly) {

                transparentOutput(src)

            } else {

                src
            }
        }

        val raysBitmap = scratch.obtainBitmap(
            workWidth,
            workHeight
        )

        raysBitmap.setPixels(
            accumulated,
            0,
            workWidth,
            0,
            0,
            workWidth,
            workHeight
        )

        return composite(
            src = src,
            rays = raysBitmap,
            scratch = scratch,
            blendMode = blendMode,
            raysOnly = raysOnly
        )
    }
}
