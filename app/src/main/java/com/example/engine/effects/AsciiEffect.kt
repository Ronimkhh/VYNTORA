package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// ============================================================
// 1. EFFECT CATALOG DEFINITION
// Add to EffectCatalogPart1.kt or EffectCatalogPart2.kt
// ============================================================
/*

EffectDefinition(
    id = "ascii",
    name = "ASCII",
    category = EffectCategory.DRAWING_EDGE,

    description = "Rebuilds the layer with characters and symbols; brighter areas get denser characters.",

    params = listOf(

        FloatParam(
            "cell",
            "Cell Size",
            4f,
            200f,
            12f,
            "px"
        ),

        EnumParam(
            "charset",
            "Character Set",
            listOf(
                "Detailed",
                "Simple",
                "Blocks",
                "Binary",
                "Custom"
            ),
            "Detailed"
        ),

        EnumParam(
            "colorMode",
            "Color Mode",
            listOf(
                "Original",
                "Single Color"
            ),
            "Original"
        ),

        ColorParam(
            "textColor",
            "Text Color",
            0xFFFFFFFFL
        ),

        EnumParam(
            "backgroundMode",
            "Background",
            listOf(
                "None",
                "Color"
            ),
            "Color"
        ),

        ColorParam(
            "background",
            "Background Color",
            0xFF000000L
        ),

        FloatParam(
            "contrast",
            "Contrast",
            0f,
            4f,
            1.2f
        ),

        FloatParam(
            "brightness",
            "Brightness",
            -1f,
            1f,
            0f
        ),

        BoolParam(
            "invert",
            "Invert",
            false
        ),

        FloatParam(
            "edges",
            "Edge Lines",
            0f,
            1f,
            0f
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
    supportLevel = EffectSupportLevel.FULL
)

*/

// ============================================================
// 2. RUNTIME EFFECT INSTANCE JSON REFERENCE
// ============================================================
/*

{
    "id": "ascii_001",
    "effectId": "ascii",
    "displayName": "ASCII",
    "enabled": true,
    "params": {
        "cell": {
            "kind": "float",
            "value": 12.0
        },
        "charset": {
            "kind": "enum",
            "value": "Detailed"
        },
        "colorMode": {
            "kind": "enum",
            "value": "Original"
        },
        "textColor": {
            "kind": "color",
            "argb": -1
        },
        "backgroundMode": {
            "kind": "enum",
            "value": "Color"
        },
        "background": {
            "kind": "color",
            "argb": -16777216
        },
        "contrast": {
            "kind": "float",
            "value": 1.2
        },
        "brightness": {
            "kind": "float",
            "value": 0.0
        },
        "invert": {
            "kind": "bool",
            "value": false
        },
        "edges": {
            "kind": "float",
            "value": 0.0
        },
        "opacity": {
            "kind": "float",
            "value": 1.0
        }
    }
}

*/

// ============================================================
// 3. ASCII PROCESSOR
// ============================================================
internal object AsciiEffect {

    private const val REFERENCE_EDGE = 1080f

    // Ramps are ordered from sparse (dark) to dense (bright).
    private const val RAMP_DETAILED =
        " .'`^\",:;Il!i~+_-?][}{1)(|\\/tfjrxnuvczXYUJCLQ0OZmwqpdbkhao*#MW&8%B@\$"

    private const val RAMP_SIMPLE = " .oO@"

    private const val RAMP_BLOCKS = " ░▒▓█"

    private const val RAMP_BINARY = "01"

    private const val RAMP_CUSTOM =
        " .,:;irsXA253hMHGS#9B&@"

    private class Scratch {

        var rowBuf = IntArray(0)

        var xCell = IntArray(0)

        var sumRA = FloatArray(0)

        var sumGA = FloatArray(0)

        var sumBA = FloatArray(0)

        var sumA = FloatArray(0)

        var cellLuma = IntArray(0)

        var cellRGB = IntArray(0)

        fun ensure(
            width: Int,
            cells: Int
        ) {

            if (rowBuf.size < width) {

                rowBuf = IntArray(width)
            }

            if (xCell.size < width) {

                xCell = IntArray(width)

                sumRA = FloatArray(cells)

                sumGA = FloatArray(cells)

                sumBA = FloatArray(cells)

                sumA = FloatArray(cells)

                cellLuma = IntArray(cells)

                cellRGB = IntArray(cells)

            } else {

                if (sumRA.size < cells) {

                    sumRA = FloatArray(cells)

                    sumGA = FloatArray(cells)

                    sumBA = FloatArray(cells)

                    sumA = FloatArray(cells)

                    cellLuma = IntArray(cells)

                    cellRGB = IntArray(cells)
                }
            }
        }

        fun release() {

            rowBuf = IntArray(0)

            xCell = IntArray(0)

            sumRA = FloatArray(0)

            sumGA = FloatArray(0)

            sumBA = FloatArray(0)

            sumA = FloatArray(0)

            cellLuma = IntArray(0)

            cellRGB = IntArray(0)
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

    private fun pf(
        p: Map<String, Float>,
        key: String,
        def: Float,
        minimum: Float,
        maximum: Float
    ): Float {

        val v = p[key] ?: def

        return if (v.isFinite()) {

            v.coerceIn(minimum, maximum)

        } else {

            def
        }
    }

    private fun pc(
        c: Map<String, Int>,
        key: String,
        def: Int
    ): Int {

        return c[key] ?: def
    }

    private fun pb(
        b: Map<String, Boolean>,
        key: String,
        def: Boolean
    ): Boolean {

        return b[key] ?: def
    }

    private fun lumaAt(
        arr: IntArray,
        gw: Int,
        x: Int,
        y: Int
    ): Float {

        val v = arr[y * gw + x]

        return if (v < 0) 0f else v.toFloat()
    }

    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        c: Map<String, Int>,
        b: Map<String, Boolean>
    ): Bitmap {

        if (
            src.isRecycled ||
            src.width <= 0 ||
            src.height <= 0
        ) {

            return src
        }

        val w = src.width

        val h = src.height

        val refScale = (
            max(w, h) / REFERENCE_EDGE
        ).coerceAtLeast(0.25f)

        val cellPx = max(
            3f,
            pf(p, "cell", 12f, 4f, 200f) * refScale
        )

        // Enum indices.
        val charset = pf(
            p, "charset", 0f, 0f, 4f
        ).roundToInt().coerceIn(0, 4)

        val colorMode = pf(
            p, "colorMode", 0f, 0f, 1f
        ).roundToInt().coerceIn(0, 1)

        val bgMode = pf(
            p, "backgroundMode", 1f, 0f, 1f
        ).roundToInt().coerceIn(0, 1)

        val contrast = pf(
            p, "contrast", 1.2f, 0f, 4f
        )

        val brightness = pf(
            p, "brightness", 0f, -1f, 1f
        )

        val invert = pb(
            b, "invert", false
        )

        val edges = pf(
            p, "edges", 0f, 0f, 1f
        )

        val opacity = pf(
            p, "opacity", 1f, 0f, 1f
        )

        val textColor = pc(
            c, "textColor", 0xFFFFFFFF.toInt()
        )

        val bgColor = pc(
            c, "background", 0xFF000000.toInt()
        )

        if (opacity <= 0.001f) {

            return src
        }

        val ramp = when (charset) {

            0 -> RAMP_DETAILED

            1 -> RAMP_SIMPLE

            2 -> RAMP_BLOCKS

            3 -> RAMP_BINARY

            else -> RAMP_CUSTOM
        }

        // Monospace text paint: cell height = cellPx, width = advance.
        val paint = Paint(
            Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG
        )

        paint.typeface = Typeface.MONOSPACE

        paint.textSize = cellPx * 1.15f

        paint.style = Paint.Style.FILL

        val cellW = max(
            1f, paint.measureText("M")
        )

        val fm = paint.fontMetrics

        val textHeight = fm.descent - fm.ascent

        val topOffset = (
            cellPx - textHeight
        ) * 0.5f

        val gridW = max(
            1, ceil(w / cellW).toInt()
        )

        val gridH = max(
            1, ceil(h / cellPx).toInt()
        )

        val cellCount = gridW * gridH

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        scratch.ensure(w, cellCount)

        val rowBuf = scratch.rowBuf

        val xCell = scratch.xCell

        val sumRA = scratch.sumRA

        val sumGA = scratch.sumGA

        val sumBA = scratch.sumBA

        val sumA = scratch.sumA

        val cellLuma = scratch.cellLuma

        val cellRGB = scratch.cellRGB

        java.util.Arrays.fill(
            sumRA, 0, cellCount, 0f
        )

        java.util.Arrays.fill(
            sumGA, 0, cellCount, 0f
        )

        java.util.Arrays.fill(
            sumBA, 0, cellCount, 0f
        )

        java.util.Arrays.fill(
            sumA, 0, cellCount, 0f
        )

        var x = 0

        while (x < w) {

            xCell[x] = min(
                gridW - 1,
                floor(x / cellW).toInt()
            )

            x++
        }

        // 1) Alpha-weighted per-cell colour and luminance averages.
        var y = 0

        while (y < h) {

            src.getPixels(rowBuf, 0, w, 0, y, w, 1)

            val gy = min(
                gridH - 1,
                floor(y / cellPx).toInt()
            )

            val rowBase = gy * gridW

            var xx = 0

            while (xx < w) {

                val px = rowBuf[xx]

                val a = px ushr 24

                if (a > 0) {

                    val idx = rowBase + xCell[xx]

                    val af = a.toFloat()

                    sumRA[idx] += (
                        ((px ushr 16) and 255) * af
                    )

                    sumGA[idx] += (
                        ((px ushr 8) and 255) * af
                    )

                    sumBA[idx] += (
                        (px and 255) * af
                    )

                    sumA[idx] += af
                }

                xx++
            }

            y++
        }

        // 2) Resolve cell averages + adjusted brightness.
        var idx = 0

        while (idx < cellCount) {

            val sa = sumA[idx]

            if (sa <= 0.0001f) {

                cellLuma[idx] = -1

                cellRGB[idx] = 0

            } else {

                val inv = 1f / sa

                val r = (
                    sumRA[idx] * inv
                ).roundToInt().coerceIn(0, 255)

                val g = (
                    sumGA[idx] * inv
                ).roundToInt().coerceIn(0, 255)

                val bl = (
                    sumBA[idx] * inv
                ).roundToInt().coerceIn(0, 255)

                val luma = (
                    77 * r + 150 * g + 29 * bl
                ) ushr 8

                cellLuma[idx] = luma

                cellRGB[idx] = (
                    0xFF000000.toInt() or
                    (r shl 16) or
                    (g shl 8) or
                    bl
                )
            }

            idx++
        }

        // 3) Render text to a clean ARGB_8888 bitmap.
        val out = Bitmap.createBitmap(
            w, h, Bitmap.Config.ARGB_8888
        )

        out.density = src.density

        val canvas = Canvas(out)

        if (bgMode == 1) {

            canvas.drawColor(bgColor)
        }

        val edgeThreshold = (
            0.05f + (1f - edges) * 0.55f
        )

        val edgeThicknessOn = edges > 0.001f

        var gy = 0

        while (gy < gridH) {

            val baseline = (
                gy * cellPx + topOffset - fm.ascent
            )

            val rowBase = gy * gridW

            var gx = 0

            while (gx < gridW) {

                val ci = rowBase + gx

                val rawLuma = cellLuma[ci]

                if (rawLuma >= 0) {

                    var l = rawLuma / 255f

                    l = (
                        (l - 0.5f) * contrast + 0.5f +
                        brightness
                    ).coerceIn(0f, 1f)

                    if (invert) {

                        l = 1f - l
                    }

                    var drawEdge = false

                    var edgeChar = "-"

                    if (edgeThicknessOn) {

                        val xm = if (gx > 0) gx - 1 else gx

                        val xp = if (gx < gridW - 1) gx + 1 else gx

                        val ym = if (gy > 0) gy - 1 else gy

                        val yp = if (gy < gridH - 1) gy + 1 else gy

                        val a = lumaAt(
                            cellLuma, gridW, xm, ym
                        )

                        val b0 = lumaAt(
                            cellLuma, gridW, gx, ym
                        )

                        val c0 = lumaAt(
                            cellLuma, gridW, xp, ym
                        )

                        val d0 = lumaAt(
                            cellLuma, gridW, xm, gy
                        )

                        val f0 = lumaAt(
                            cellLuma, gridW, xp, gy
                        )

                        val g0 = lumaAt(
                            cellLuma, gridW, xm, yp
                        )

                        val h0 = lumaAt(
                            cellLuma, gridW, gx, yp
                        )

                        val i0 = lumaAt(
                            cellLuma, gridW, xp, yp
                        )

                        val gxv = (
                            c0 + 2f * f0 + i0
                        ) - (
                            a + 2f * d0 + g0
                        )

                        val gyv = (
                            g0 + 2f * h0 + i0
                        ) - (
                            a + 2f * b0 + c0
                        )

                        val magNorm = (
                            sqrt(gxv * gxv + gyv * gyv) /
                            1020f
                        ).coerceIn(0f, 1f)

                        if (magNorm > edgeThreshold) {

                            val deg = (
                                Math.toDegrees(
                                    atan2(
                                        gyv.toDouble(),
                                        gxv.toDouble()
                                    )
                                ).toFloat()
                            ) + 90f

                            var dir = deg % 180f

                            if (dir < 0f) dir += 180f

                            edgeChar = when {

                                dir < 22.5f || dir >= 157.5f -> "-"

                                dir < 67.5f -> "/"

                                dir < 112.5f -> "|"

                                else -> "\\"
                            }

                            drawEdge = true
                        }
                    }

                    paint.color = if (colorMode == 0) {

                        cellRGB[ci]

                    } else {

                        textColor
                    }

                    val tx = gx * cellW

                    if (drawEdge) {

                        canvas.drawText(
                            edgeChar, tx, baseline, paint
                        )

                    } else {

                        val rampIdx = (
                            l * (ramp.length - 1) + 0.5f
                        ).toInt().coerceIn(
                            0, ramp.length - 1
                        )

                        if (ramp[rampIdx] != ' ') {

                            canvas.drawText(
                                ramp,
                                rampIdx,
                                rampIdx + 1,
                                tx,
                                baseline,
                                paint
                            )
                        }
                    }
                }

                gx++
            }

            gy++
        }

        // 4) Mask the text/background to the source silhouette alpha.
        val maskPaint = Paint()

        maskPaint.xfermode = PorterDuffXfermode(
            PorterDuff.Mode.DST_IN
        )

        canvas.drawBitmap(src, 0f, 0f, maskPaint)

        // 5) Opacity blend with original.
        if (opacity < 0.999f) {

            val mixed = Bitmap.createBitmap(
                w, h, Bitmap.Config.ARGB_8888
            )

            mixed.density = src.density

            val mixCanvas = Canvas(mixed)

            mixCanvas.drawBitmap(src, 0f, 0f, null)

            val alphaPaint = Paint()

            alphaPaint.alpha = (
                opacity * 255f
            ).roundToInt().coerceIn(0, 255)

            mixCanvas.drawBitmap(
                out, 0f, 0f, alphaPaint
            )

            out.recycle()

            return mixed
        }

        return out
    }
}
