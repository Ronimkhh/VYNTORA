package com.example.engine.effects

import android.graphics.Bitmap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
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
    id = "bump_map_2",
    name = "Bump Map 2",
    category = EffectCategory.THREE_D,

    description = "Creates textured embossed surfaces with a movable point light, adjustable reflections and six surface materials.",

    params = listOf(

        FloatParam(
            "strength",
            "Strength",
            0f,
            3f,
            0.8f
        ),

        FloatParam(
            "depth",
            "Depth",
            0f,
            30f,
            5f
        ),

        PointParam(
            "highlight",
            "Highlight Position",
            0.5f,
            0.35f
        ),

        FloatParam(
            "light_height",
            "Light Height",
            0.05f,
            3f,
            0.6f
        ),

        EnumParam(
            "surface_texture",
            "Surface Texture",
            listOf(
                "Smooth",
                "Rough",
                "Brushed",
                "Ripple",
                "Hammered",
                "Grain"
            ),
            "Smooth"
        ),

        FloatParam(
            "texture_scale",
            "Texture Scale",
            0.1f,
            8f,
            1f
        ),

        FloatParam(
            "texture_strength",
            "Texture Strength",
            0f,
            2f,
            0.5f
        ),

        FloatParam(
            "specular",
            "Specular",
            0f,
            2f,
            0.6f
        ),

        FloatParam(
            "shininess",
            "Shininess",
            0f,
            1f,
            0.5f
        ),

        FloatParam(
            "ambient",
            "Ambient",
            0f,
            1f,
            0.3f
        ),

        FloatParam(
            "shadow",
            "Shadow",
            0f,
            2f,
            0.7f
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
    "id": "bump_map_2_001",
    "effectId": "bump_map_2",
    "displayName": "Bump Map 2",
    "enabled": true,
    "params": {
        "strength": {
            "kind": "float",
            "value": 0.8
        },
        "depth": {
            "kind": "float",
            "value": 5.0
        },
        "highlight": {
            "kind": "point",
            "x": 0.5,
            "y": 0.35
        },
        "light_height": {
            "kind": "float",
            "value": 0.6
        },
        "surface_texture": {
            "kind": "enum",
            "value": "Smooth"
        },
        "texture_scale": {
            "kind": "float",
            "value": 1.0
        },
        "texture_strength": {
            "kind": "float",
            "value": 0.5
        },
        "specular": {
            "kind": "float",
            "value": 0.6
        },
        "shininess": {
            "kind": "float",
            "value": 0.5
        },
        "ambient": {
            "kind": "float",
            "value": 0.3
        },
        "shadow": {
            "kind": "float",
            "value": 0.7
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
// BITMAP PROCESSOR
// ============================================================

internal object BumpMap2Effect {

    private const val TILE_ROWS = 32

    private const val TEXTURE_SIZE = 128

    private const val TEXTURE_MASK =
        TEXTURE_SIZE - 1

    private const val TEXTURE_PIXELS =
        TEXTURE_SIZE * TEXTURE_SIZE

    private const val REFERENCE_EDGE = 1080f

    private const val MAX_DISTANCE = 6

    private const val SPECULAR_STEPS = 1024

    private const val SMOOTH = 0

    private const val ROUGH = 1

    private const val BRUSHED = 2

    private const val RIPPLE = 3

    private const val HAMMERED = 4

    private const val GRAIN = 5

    // ========================================================
    // REUSABLE SCRATCH STATE
    // ========================================================

    private class Scratch {

        var source = IntArray(0)

        var heightMap = IntArray(0)

        var output = IntArray(0)

        var textureX = IntArray(0)

        var lightX = FloatArray(0)

        var lightX2 = FloatArray(0)

        val specularLut =
            FloatArray(SPECULAR_STEPS + 1)

        var shininessKey = -1

        var texture: ShortArray? = null

        var textureKey = -1

        fun prepare(
            width: Int,
            rows: Int,
            distance: Int,
            textured: Boolean
        ) {

            val inputSize =
                width * (rows + distance * 2)

            val outputSize =
                width * rows

            if (source.size < inputSize) {

                source = IntArray(inputSize)

                heightMap = IntArray(inputSize)
            }

            if (output.size < outputSize) {

                output = IntArray(outputSize)
            }

            if (lightX.size < width) {

                lightX = FloatArray(width)

                lightX2 = FloatArray(width)
            }

            if (
                textured &&
                textureX.size < width
            ) {

                textureX = IntArray(width)
            }
        }

        // ====================================================
        // SPECULAR RESPONSE CACHE
        // ====================================================

        fun updateSpecular(
            shininess: Float
        ) {

            val key = (
                shininess * 256f
            ).roundToInt().coerceIn(0, 256)

            if (shininessKey == key) {

                return
            }

            shininessKey = key

            val value = key / 256.0

            val exponent =
                4.0 + 124.0 * value * value

            var i = 0

            while (i <= SPECULAR_STEPS) {

                specularLut[i] = Math.pow(
                    i.toDouble() / SPECULAR_STEPS,
                    exponent
                ).toFloat()

                i++
            }
        }

        // ====================================================
        // PROCEDURAL TEXTURE CACHE
        // ====================================================

        fun updateTexture(
            type: Int
        ) {

            if (type == SMOOTH) {
                return
            }

            if (
                textureKey == type &&
                texture != null
            ) {
                return
            }

            val data =
                texture ?: ShortArray(TEXTURE_PIXELS)

            buildTexture(
                type,
                data
            )

            texture = data

            textureKey = type
        }

        fun release() {

            source = IntArray(0)

            heightMap = IntArray(0)

            output = IntArray(0)

            textureX = IntArray(0)

            lightX = FloatArray(0)

            lightX2 = FloatArray(0)

            texture = null

            textureKey = -1

            shininessKey = -1
        }
    }

    // ========================================================
    // THREAD-LOCAL MEMORY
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
    // SAFE PARAMETERS
    // ========================================================

    private fun param(
        p: Map<String, Float>,
        key: String,
        default: Float,
        minimum: Float,
        maximum: Float
    ): Float {

        val value = p[key] ?: default

        return if (value.isFinite()) {

            value.coerceIn(minimum, maximum)

        } else {

            default
        }
    }

    // ========================================================
    // DETERMINISTIC HASH
    // ========================================================

    private fun hash(
        x: Int,
        y: Int,
        seed: Int
    ): Float {

        var value =
            x * 374761393 +
            y * 668265263 +
            seed * 1274126177

        value =
            (value xor (value ushr 13)) *
            1274126177

        value =
            value xor (value ushr 16)

        return (
            value and 65535
        ) / 32767.5f - 1f
    }

    // ========================================================
    // PERIODIC VALUE NOISE
    // ========================================================

    private fun noise(
        x: Float,
        y: Float,
        periodX: Int,
        periodY: Int,
        seed: Int
    ): Float {

        val px = floor(x).toInt()

        val py = floor(y).toInt()

        val fx = x - px

        val fy = y - py

        val sx = fx * fx * (3f - 2f * fx)

        val sy = fy * fy * (3f - 2f * fy)

        val x0 = px and (periodX - 1)

        val y0 = py and (periodY - 1)

        val x1 = (px + 1) and (periodX - 1)

        val y1 = (py + 1) and (periodY - 1)

        val a = hash(x0, y0, seed)

        val b = hash(x1, y0, seed)

        val c = hash(x0, y1, seed)

        val d = hash(x1, y1, seed)

        val upper = a + (b - a) * sx

        val lower = c + (d - c) * sx

        return upper + (lower - upper) * sy
    }

    // ========================================================
    // PERIODIC HAMMERED SURFACE
    // ========================================================

    private fun hammered(
        u: Float,
        v: Float
    ): Float {

        val px = u * 8f

        val py = v * 8f

        val cellX = floor(px).toInt()

        val cellY = floor(py).toInt()

        var nearest = Float.MAX_VALUE

        var oy = -1

        while (oy <= 1) {

            var ox = -1

            while (ox <= 1) {

                val cx = cellX + ox

                val cy = cellY + oy

                val wrappedX = cx and 7

                val wrappedY = cy and 7

                val jitterX = hash(
                    wrappedX,
                    wrappedY,
                    31
                ) * 0.28f

                val jitterY = hash(
                    wrappedX,
                    wrappedY,
                    71
                ) * 0.28f

                val dx =
                    px - (cx + 0.5f + jitterX)

                val dy =
                    py - (cy + 0.5f + jitterY)

                val distance =
                    dx * dx + dy * dy

                if (distance < nearest) {

                    nearest = distance
                }

                ox++
            }

            oy++
        }

        val value =
            (nearest * 1.7f).coerceIn(0f, 1f)

        return value * 2f - 1f
    }

    // ========================================================
    // SIX SURFACE MATERIALS
    // ========================================================

    private fun buildTexture(
        type: Int,
        data: ShortArray
    ) {

        val tau = (PI * 2.0).toFloat()

        var index = 0

        var y = 0

        while (y < TEXTURE_SIZE) {

            val v =
                y.toFloat() / TEXTURE_SIZE

            var x = 0

            while (x < TEXTURE_SIZE) {

                val u =
                    x.toFloat() / TEXTURE_SIZE

                val value = when (type) {

                    ROUGH -> {

                        val coarse = noise(
                            u * 8f,
                            v * 8f,
                            8,
                            8,
                            11
                        )

                        val medium = noise(
                            u * 16f,
                            v * 16f,
                            16,
                            16,
                            23
                        )

                        val fine = noise(
                            u * 32f,
                            v * 32f,
                            32,
                            32,
                            37
                        )

                        coarse * 0.5f +
                        medium * 0.32f +
                        fine * 0.18f
                    }

                    BRUSHED -> {

                        val streaks = noise(
                            u * 4f,
                            v * 64f,
                            4,
                            64,
                            53
                        )

                        val fine = noise(
                            u * 8f,
                            v * 32f,
                            8,
                            32,
                            67
                        )

                        streaks * 0.7f +
                        fine * 0.3f
                    }

                    RIPPLE -> {

                        val a = sin(
                            tau * u * 4f +
                            sin(tau * v * 3f)
                        )

                        val b = cos(
                            tau * v * 5f +
                            sin(tau * u * 2f)
                        )

                        a * 0.55f +
                        b * 0.45f
                    }

                    HAMMERED -> {

                        hammered(u, v)
                    }

                    GRAIN -> {

                        val grain = noise(
                            u * 64f,
                            v * 64f,
                            64,
                            64,
                            97
                        )

                        val detail = hash(
                            x,
                            y,
                            101
                        )

                        grain * 0.75f +
                        detail * 0.25f
                    }

                    else -> 0f
                }

                data[index] = (
                    value * 127f
                ).roundToInt()
                    .coerceIn(-127, 127)
                    .toShort()

                index++

                x++
            }

            y++
        }
    }

    // ========================================================
    // BILINEAR PERIODIC TEXTURE SAMPLING
    // ========================================================

    private fun sampleTexture(
        texture: ShortArray,
        xFixed: Int,
        yFixed: Int
    ): Int {

        val x0 =
            (xFixed ushr 8) and TEXTURE_MASK

        val y0 =
            (yFixed ushr 8) and TEXTURE_MASK

        val x1 =
            (x0 + 1) and TEXTURE_MASK

        val y1 =
            (y0 + 1) and TEXTURE_MASK

        val fx = xFixed and 255

        val fy = yFixed and 255

        val row0 = y0 * TEXTURE_SIZE

        val row1 = y1 * TEXTURE_SIZE

        val a = texture[row0 + x0].toInt()

        val b = texture[row0 + x1].toInt()

        val c = texture[row1 + x0].toInt()

        val d = texture[row1 + x1].toInt()

        val upper =
            a * 256 + (b - a) * fx

        val lower =
            c * 256 + (d - c) * fx

        return (
            upper * (256 - fy) +
            lower * fy +
            32768
        ) shr 16
    }

    // ========================================================
    // HEIGHT FIELD EXTRACTION
    // ========================================================

    private fun generateHeightMap(
        scratch: Scratch,
        width: Int,
        sourceRows: Int,
        sourceStartY: Int,
        texture: ShortArray?,
        textureStrength256: Int,
        textureStep: Float
    ) {

        val source = scratch.source

        val heightMap = scratch.heightMap

        val textureX = scratch.textureX

        var index = 0

        var row = 0

        while (row < sourceRows) {

            val textureY = (
                (sourceStartY + row) *
                textureStep
            ).roundToInt()

            var x = 0

            while (x < width) {

                val pixel = source[index]

                val alpha = pixel ushr 24

                if (alpha == 0) {

                    heightMap[index] = 0

                    index++

                    x++

                    continue
                }

                val red =
                    (pixel ushr 16) and 255

                val green =
                    (pixel ushr 8) and 255

                val blue =
                    pixel and 255

                var height = (
                    54 * red +
                    183 * green +
                    19 * blue +
                    128
                ) ushr 8

                if (texture != null) {

                    val displacement =
                        sampleTexture(
                            texture,
                            textureX[x],
                            textureY
                        )

                    height += (
                        displacement *
                        textureStrength256 +
                        128
                    ) shr 8
                }

                heightMap[index] =
                    if (alpha == 255) {

                        height

                    } else {

                        height * alpha / 255
                    }

                index++

                x++
            }

            row++
        }
    }

    // ========================================================
    // POINT LIGHT + SURFACE NORMAL SHADING
    // ========================================================

    private fun shadeTile(
        scratch: Scratch,
        width: Int,
        imageHeight: Int,
        sourceStartY: Int,
        tileStartY: Int,
        tileHeight: Int,
        distance: Int,
        depthScale: Float,
        centerY: Float,
        inverseEdge: Float,
        lightZ: Float,
        strength: Float,
        ambient: Float,
        specular: Float,
        shadow: Float,
        opacity256: Int
    ) {

        val source = scratch.source

        val heightMap = scratch.heightMap

        val output = scratch.output

        val lightX = scratch.lightX

        val lightX2 = scratch.lightX2

        val specularLut = scratch.specularLut

        val lastX = width - 1

        val lastY = imageHeight - 1

        val lightZ2 = lightZ * lightZ

        val shadowGain =
            shadow * (1f - ambient)

        var localY = 0

        var outIndex = 0

        while (localY < tileHeight) {

            val y = tileStartY + localY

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

            val ly =
                (centerY - y) * inverseEdge

            val yzSquared =
                ly * ly + lightZ2

            var x = 0

            while (x < width) {

                val index = row + x

                val pixel = source[index]

                val alpha = pixel ushr 24

                if (alpha == 0) {

                    output[outIndex] = 0

                    outIndex++

                    x++

                    continue
                }

                val leftX =
                    max(0, x - distance)

                val rightX =
                    min(lastX, x + distance)

                val gx =
                    heightMap[row + rightX] -
                    heightMap[row + leftX]

                val gy =
                    heightMap[lowerRow + x] -
                    heightMap[upperRow + x]

                val lx = lightX[x]

                val inverseLightLength =
                    1f / sqrt(
                        lightX2[x] + yzSquared
                    )

                val normalizedLightZ =
                    lightZ * inverseLightLength

                val normalX = -gx * depthScale

                val normalY = -gy * depthScale

                val normalZ = if (
                    gx == 0 && gy == 0
                ) {

                    1f

                } else {

                    1f / sqrt(
                        normalX * normalX +
                        normalY * normalY +
                        1f
                    )
                }

                // Normalized Lambertian light response.

                val dot = (
                    (
                        normalX * lx +
                        normalY * ly +
                        lightZ
                    ) *
                    normalZ *
                    inverseLightLength
                ).coerceIn(0f, 1f)

                // Relative diffuse lighting.

                val diffuse =
                    dot - normalizedLightZ

                var illumination = if (
                    diffuse >= 0f
                ) {

                    diffuse * strength

                } else {

                    diffuse * strength * shadowGain
                }

                // Phong reflection with cached response.

                if (
                    specular > 0.001f &&
                    dot > 0f
                ) {

                    val reflectionZ = (
                        2f * dot * normalZ -
                        normalizedLightZ
                    ).coerceIn(0f, 1f)

                    if (reflectionZ > 0f) {

                        val specularIndex = (
                            reflectionZ *
                            SPECULAR_STEPS +
                            0.5f
                        ).toInt().coerceIn(
                            0,
                            SPECULAR_STEPS
                        )

                        illumination +=
                            specularLut[specularIndex] *
                            specular *
                            strength
                    }
                }

                if (
                    illumination > -0.001f &&
                    illumination < 0.001f
                ) {

                    output[outIndex] = pixel

                    outIndex++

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

                if (illumination > 0f) {

                    val amount = (
                        min(illumination, 1f) *
                        opacity256
                    ).roundToInt()

                    finalRed = red + (
                        ((255 - red) * amount + 128)
                            shr 8
                    )

                    finalGreen = green + (
                        ((255 - green) * amount + 128)
                            shr 8
                    )

                    finalBlue = blue + (
                        ((255 - blue) * amount + 128)
                            shr 8
                    )

                } else {

                    val amount = (
                        min(-illumination, 1f) *
                        opacity256
                    ).roundToInt()

                    val remaining =
                        256 - amount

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

                output[outIndex] =
                    (alpha shl 24) or
                    (finalRed shl 16) or
                    (finalGreen shl 8) or
                    finalBlue

                outIndex++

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

        val strength = param(
            p,
            "strength",
            0.8f,
            0f,
            3f
        )

        val opacity = param(
            p,
            "opacity",
            1f,
            0f,
            1f
        )

        if (
            strength <= 0.001f ||
            opacity <= 0.001f
        ) {

            return src
        }

        val depth = param(
            p,
            "depth",
            5f,
            0f,
            30f
        )

        val specular = param(
            p,
            "specular",
            0.6f,
            0f,
            2f
        )

        if (
            depth <= 0.001f &&
            specular <= 0.001f
        ) {

            return src
        }

        val lightX = param(
            p,
            "highlight_x",
            0.5f,
            -2f,
            3f
        )

        val lightY = param(
            p,
            "highlight_y",
            0.35f,
            -2f,
            3f
        )

        val lightHeight = param(
            p,
            "light_height",
            0.6f,
            0.05f,
            3f
        )

        val surfaceTexture = param(
            p,
            "surface_texture",
            0f,
            0f,
            5f
        ).roundToInt()

        val textureScale = param(
            p,
            "texture_scale",
            1f,
            0.1f,
            8f
        )

        val textureStrength = param(
            p,
            "texture_strength",
            0.5f,
            0f,
            2f
        )

        val shininess = param(
            p,
            "shininess",
            0.5f,
            0f,
            1f
        )

        val ambient = param(
            p,
            "ambient",
            0.3f,
            0f,
            1f
        )

        val shadow = param(
            p,
            "shadow",
            0.7f,
            0f,
            2f
        )

        val invert =
            b["invert"] ?: false

        val width = src.width

        val height = src.height

        val longestEdge = max(
            width,
            height
        )

        val inverseEdge =
            1f / longestEdge

        val distance = (
            2f * longestEdge / REFERENCE_EDGE
        ).roundToInt().coerceIn(
            1,
            MAX_DISTANCE
        )

        val textured =
            surfaceTexture != SMOOTH &&
            textureStrength > 0.001f &&
            depth > 0.001f

        val tileRows =
            min(TILE_ROWS, height)

        val scratch =
            checkNotNull(scratchLocal.get())

        scratch.prepare(
            width,
            tileRows,
            distance,
            textured
        )

        if (specular > 0.001f) {

            scratch.updateSpecular(shininess)
        }

        if (textured) {

            scratch.updateTexture(
                surfaceTexture
            )
        }

        val texture = if (textured) {

            scratch.texture

        } else {

            null
        }

        val centerX =
            lightX * (width - 1)

        val centerY =
            lightY * (height - 1)

        val texturePeriod = max(
            8f,
            longestEdge * 0.24f * textureScale
        )

        val textureStep =
            TEXTURE_SIZE * 256f / texturePeriod

        val textureStrength256 = (
            textureStrength * 128f
        ).roundToInt()

        val depthScale = (
            depth / 255f
        ) * if (invert) -1f else 1f

        val opacity256 = (
            opacity * 256f
        ).roundToInt().coerceIn(0, 256)

        if (opacity256 == 0) {

            return src
        }

        // Horizontal coordinate precomputation.
        // No width-by-height lighting table rebuild.

        var x = 0

        while (x < width) {

            val lx =
                (centerX - x) * inverseEdge

            scratch.lightX[x] = lx

            scratch.lightX2[x] = lx * lx

            if (textured) {

                scratch.textureX[x] = (
                    x * textureStep
                ).roundToInt()
            }

            x++
        }

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        var startY = 0

        // ====================================================
        // TILE-BASED FULL-RESOLUTION PROCESSING
        // ====================================================

        while (startY < height) {

            val currentRows = min(
                tileRows,
                height - startY
            )

            val sourceStartY = max(
                0,
                startY - distance
            )

            val sourceEndY = min(
                height,
                startY +
                currentRows +
                distance
            )

            val sourceRows =
                sourceEndY - sourceStartY

            src.getPixels(
                scratch.source,
                0,
                width,
                0,
                sourceStartY,
                width,
                sourceRows
            )

            generateHeightMap(
                scratch = scratch,
                width = width,
                sourceRows = sourceRows,
                sourceStartY = sourceStartY,
                texture = texture,
                textureStrength256 =
                    textureStrength256,
                textureStep = textureStep
            )

            shadeTile(
                scratch = scratch,
                width = width,
                imageHeight = height,
                sourceStartY = sourceStartY,
                tileStartY = startY,
                tileHeight = currentRows,
                distance = distance,
                depthScale = depthScale,
                centerY = centerY,
                inverseEdge = inverseEdge,
                lightZ = lightHeight,
                strength = strength,
                ambient = ambient,
                specular = specular,
                shadow = shadow,
                opacity256 = opacity256
            )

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
