package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

// ============================================================
// 1. EFFECT CATALOG DEFINITION
// Add to EffectCatalogPart1.kt or EffectCatalogPart2.kt
// ============================================================
/*

EffectDefinition(
    id = "stroke_taper",
    name = "Stroke Taper",
    category = EffectCategory.DRAWING_EDGE,

    description = "Tapers the start and end of strokes into fine points.",

    params = listOf(

        FloatParam(
            "start",
            "Start Taper",
            0f,
            1f,
            0f
        ),

        FloatParam(
            "end",
            "End Taper",
            0f,
            1f,
            1f
        ),

        FloatParam(
            "squeeze",
            "Squeeze",
            0f,
            100f,
            0f
        ),

        EnumParam(
            "style",
            "Style",
            listOf(
                "Classic",
                "Standard"
            ),
            "Classic"
        ),

        FloatParam(
            "length",
            "Taper Length",
            0.05f,
            0.9f,
            0.4f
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
    "id": "stroke_taper_001",
    "effectId": "stroke_taper",
    "displayName": "Stroke Taper",
    "enabled": true,
    "params": {
        "start": {
            "kind": "float",
            "value": 0.0
        },
        "end": {
            "kind": "float",
            "value": 1.0
        },
        "squeeze": {
            "kind": "float",
            "value": 0.0
        },
        "style": {
            "kind": "enum",
            "value": "Classic"
        },
        "length": {
            "kind": "float",
            "value": 0.4
        }
    }
}

*/

// ============================================================
// 3. STROKE TAPER PROCESSOR
// ============================================================
internal object StrokeTaperEffect {

    private const val REFERENCE_EDGE = 1080f

    // Work buffer cap. Tapering is a smooth shape operation, so a
    // bounded work resolution keeps thinning fast and memory small.
    private const val WORK_MAX_EDGE = 448

    // Distance unit: 16 = 1 work pixel.
    private const val DS_UNIT = 16
    private const val DS_DIAG = 23
    private const val INF = 1 shl 29

    private class Scratch {

        var workPixel = IntArray(0)

        var rowBuf = IntArray(0)

        var mask = ByteArray(0)

        var thin = ByteArray(0)

        var dBnd = IntArray(0)

        var dSkel = IntArray(0)

        var label = IntArray(0)

        var comp = IntArray(0)

        var geoCode = IntArray(0)

        var factor = FloatArray(0)

        var queue = IntArray(0)

        var cand = IntArray(0)

        var nextCand = IntArray(0)

        var del = IntArray(0)

        var skelList = IntArray(0)

        var epList = IntArray(0)

        fun ensure(
            n: Int,
            workSize: Int,
            rowW: Int
        ) {

            if (mask.size < n) {

                mask = ByteArray(n)

                thin = ByteArray(n)

                dBnd = IntArray(n)

                dSkel = IntArray(n)

                label = IntArray(n)

                comp = IntArray(n)

                geoCode = IntArray(n)

                factor = FloatArray(n)

                queue = IntArray(n)

                cand = IntArray(n)

                nextCand = IntArray(n)

                del = IntArray(n)

                skelList = IntArray(n)

                epList = IntArray(n)
            }

            if (workPixel.size < workSize) {

                workPixel = IntArray(workSize)
            }

            if (rowBuf.size < rowW) {

                rowBuf = IntArray(rowW)
            }
        }

        fun release() {

            workPixel = IntArray(0)

            rowBuf = IntArray(0)

            mask = ByteArray(0)

            thin = ByteArray(0)

            dBnd = IntArray(0)

            dSkel = IntArray(0)

            label = IntArray(0)

            comp = IntArray(0)

            geoCode = IntArray(0)

            factor = FloatArray(0)

            queue = IntArray(0)

            cand = IntArray(0)

            nextCand = IntArray(0)

            del = IntArray(0)

            skelList = IntArray(0)

            epList = IntArray(0)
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

    private fun isBoundary(
        thin: ByteArray,
        i: Int,
        pw: Int
    ): Boolean {

        return (
            thin[i - pw - 1].toInt() == 0 ||
            thin[i - pw].toInt() == 0 ||
            thin[i - pw + 1].toInt() == 0 ||
            thin[i - 1].toInt() == 0 ||
            thin[i + 1].toInt() == 0 ||
            thin[i + pw - 1].toInt() == 0 ||
            thin[i + pw].toInt() == 0 ||
            thin[i + pw + 1].toInt() == 0
        )
    }

    /**
     * Standard Zhang-Suen deletion test for sub-iteration 0 or 1.
     * Padded grid: neighbours always exist.
     */
    private fun canDelete(
        thin: ByteArray,
        i: Int,
        pw: Int,
        sub: Int
    ): Boolean {

        val p2 = thin[i - pw].toInt()

        val p3 = thin[i - pw + 1].toInt()

        val p4 = thin[i + 1].toInt()

        val p5 = thin[i + pw + 1].toInt()

        val p6 = thin[i + pw].toInt()

        val p7 = thin[i + pw - 1].toInt()

        val p8 = thin[i - 1].toInt()

        val p9 = thin[i - pw - 1].toInt()

        val b = p2 + p3 + p4 + p5 + p6 + p7 + p8 + p9

        if (b < 2 || b > 6) {

            return false
        }

        var a = 0

        if (p2 == 0 && p3 == 1) a++

        if (p3 == 0 && p4 == 1) a++

        if (p4 == 0 && p5 == 1) a++

        if (p5 == 0 && p6 == 1) a++

        if (p6 == 0 && p7 == 1) a++

        if (p7 == 0 && p8 == 1) a++

        if (p8 == 0 && p9 == 1) a++

        if (p9 == 0 && p2 == 1) a++

        if (a != 1) {

            return false
        }

        return if (sub == 0) {

            p2 * p4 * p6 == 0 && p4 * p6 * p8 == 0

        } else {

            p2 * p4 * p8 == 0 && p2 * p6 * p8 == 0
        }
    }

    private fun chamferFull(
        d: IntArray,
        pw: Int,
        ph: Int
    ) {

        // Forward pass over interior (border is zero source).
        var y = 1

        while (y < ph - 1) {

            val base = y * pw

            var x = 1

            while (x < pw - 1) {

                val i = base + x

                var best = d[i]

                if (best != 0) {

                    var v = d[i - 1] + DS_UNIT

                    if (v < best) best = v

                    v = d[i - pw - 1] + DS_DIAG

                    if (v < best) best = v

                    v = d[i - pw] + DS_UNIT

                    if (v < best) best = v

                    v = d[i - pw + 1] + DS_DIAG

                    if (v < best) best = v

                    d[i] = best
                }

                x++
            }

            y++
        }

        // Backward pass.
        y = ph - 2

        while (y >= 1) {

            val base = y * pw

            var x = pw - 2

            while (x >= 1) {

                val i = base + x

                var best = d[i]

                if (best != 0) {

                    var v = d[i + 1] + DS_UNIT

                    if (v < best) best = v

                    v = d[i + pw + 1] + DS_DIAG

                    if (v < best) best = v

                    v = d[i + pw] + DS_UNIT

                    if (v < best) best = v

                    v = d[i + pw - 1] + DS_DIAG

                    if (v < best) best = v

                    d[i] = best
                }

                x--
            }

            y--
        }
    }

    fun apply(
        src: Bitmap,
        p: Map<String, Float>
    ): Bitmap {

        if (
            src.isRecycled ||
            src.width <= 0 ||
            src.height <= 0
        ) {

            return src
        }

        val startAmt = pf(
            p, "start", 0f, 0f, 1f
        )

        val endAmt = pf(
            p, "end", 1f, 0f, 1f
        )

        val squeeze = pf(
            p, "squeeze", 0f, 0f, 100f
        )

        // Enum index: 0 = Classic (smooth), 1 = Standard (power).
        val style = pf(
            p, "style", 0f, 0f, 1f
        ).roundToInt().coerceIn(0, 1)

        val lengthParam = pf(
            p, "length", 0.4f, 0.05f, 0.9f
        )

        if (
            startAmt <= 0.001f &&
            endAmt <= 0.001f
        ) {

            return src
        }

        val w = src.width

        val h = src.height

        val workScale = min(
            1f,
            WORK_MAX_EDGE.toFloat() / max(w, h)
        )

        val ww = max(
            1, (w * workScale).roundToInt()
        )

        val wh = max(
            1, (h * workScale).roundToInt()
        )

        val pw = ww + 2

        val ph = wh + 2

        val n = pw * ph

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        scratch.ensure(
            n = n,
            workSize = ww * wh,
            rowW = ww
        )

        // 1) Work-resolution alpha mask (padded with a zero border).
        val scaled = if (ww == w && wh == h) {

            src

        } else {

            Bitmap.createScaledBitmap(
                src, ww, wh, false
            )
        }

        scaled.getPixels(
            scratch.workPixel, 0, ww, 0, 0, ww, wh
        )

        if (scaled !== src) {

            scaled.recycle()
        }

        var maxA = 0

        val workCount = ww * wh

        val wp = scratch.workPixel

        var k = 0

        while (k < workCount) {

            val a = wp[k] ushr 24

            if (a > maxA) maxA = a

            k++
        }

        if (maxA == 0) {

            return src
        }

        val alphaThr = max(8, maxA / 2)

        val mask = scratch.mask

        val thin = scratch.thin

        java.util.Arrays.fill(
            mask, 0, n, 0.toByte()
        )

        java.util.Arrays.fill(
            thin, 0, n, 0.toByte()
        )

        var opaqueCount = 0

        var y = 0

        while (y < wh) {

            val srcBase = y * ww

            val dstBase = (y + 1) * pw + 1

            var x = 0

            while (x < ww) {

                if ((wp[srcBase + x] ushr 24) >= alphaThr) {

                    mask[dstBase + x] = 1

                    opaqueCount++
                }

                x++
            }

            y++
        }

        if (opaqueCount < 2) {

            return src
        }

        System.arraycopy(mask, 0, thin, 0, n)

        // 2) Zhang-Suen thinning with a boundary candidate list.
        val stamp = scratch.comp

        var cand = scratch.cand

        var nextCand = scratch.nextCand

        val del = scratch.del

        java.util.Arrays.fill(stamp, 0, n, 0)

        var candCount = 0

        y = 1

        while (y <= wh) {

            var x = 1

            while (x <= ww) {

                val i = y * pw + x

                if (
                    thin[i].toInt() != 0 &&
                    isBoundary(thin, i, pw)
                ) {

                    cand[candCount++] = i
                }

                x++
            }

            y++
        }

        val offs = intArrayOf(
            -pw - 1, -pw, -pw + 1, -1, 1, pw - 1, pw, pw + 1
        )

        var gen = 0

        var removing = true

        var iter = 0

        while (removing && iter < 1200 && candCount > 0) {

            removing = false

            var sub = 0

            while (sub < 2) {

                var dc = 0

                k = 0

                while (k < candCount) {

                    val i = cand[k]

                    if (
                        thin[i].toInt() != 0 &&
                        canDelete(thin, i, pw, sub)
                    ) {

                        del[dc++] = i
                    }

                    k++
                }

                if (dc > 0) {

                    removing = true

                    k = 0

                    while (k < dc) {

                        thin[del[k]] = 0

                        k++
                    }

                    gen++

                    var nc = 0

                    // Surviving candidates that remain boundary pixels.
                    k = 0

                    while (k < candCount) {

                        val i = cand[k]

                        if (
                            thin[i].toInt() != 0 &&
                            isBoundary(thin, i, pw) &&
                            stamp[i] != gen
                        ) {

                            stamp[i] = gen

                            nextCand[nc++] = i
                        }

                        k++
                    }

                    // New boundary pixels exposed by deletions.
                    k = 0

                    while (k < dc) {

                        val base = del[k]

                        var o = 0

                        while (o < 8) {

                            val j = base + offs[o]

                            if (
                                thin[j].toInt() != 0 &&
                                isBoundary(thin, j, pw) &&
                                stamp[j] != gen
                            ) {

                                stamp[j] = gen

                                nextCand[nc++] = j
                            }

                            o++
                        }

                        k++
                    }

                    val tmp = cand

                    cand = nextCand

                    nextCand = tmp

                    candCount = nc
                }

                sub++
            }

            iter++
        }

        // 3) Boundary distance field (stroke radius at skeleton).
        val dBnd = scratch.dBnd

        k = 0

        while (k < n) {

            dBnd[k] = if (mask[k].toInt() != 0) {

                INF

            } else {

                0
            }

            k++
        }

        chamferFull(dBnd, pw, ph)

        // 4) Seed skeleton labels + initialize skeleton distance.
        val label = scratch.label

        val dSkel = scratch.dSkel

        val skelList = scratch.skelList

        java.util.Arrays.fill(label, 0, n, -1)

        k = 0

        while (k < n) {

            dSkel[k] = INF

            k++
        }

        var skelCount = 0

        y = 1

        while (y <= wh) {

            var x = 1

            while (x <= ww) {

                val i = y * pw + x

                if (thin[i].toInt() != 0) {

                    label[i] = i

                    dSkel[i] = 0

                    skelList[skelCount++] = i
                }

                x++
            }

            y++
        }

        if (skelCount == 0) {

            return src
        }

        // 5) Nearest-skeleton Voronoi field (chamfer + label pull).
        y = 1

        while (y <= wh) {

            val base = y * pw

            var x = 1

            while (x <= ww) {

                val i = base + x

                if (mask[i].toInt() != 0) {

                    var best = dSkel[i]

                    var lbl = label[i]

                    var j = i - 1

                    if (label[j] != -1) {

                        val v = dSkel[j] + DS_UNIT

                        if (v < best) {

                            best = v

                            lbl = label[j]
                        }
                    }

                    j = i - pw - 1

                    if (label[j] != -1) {

                        val v = dSkel[j] + DS_DIAG

                        if (v < best) {

                            best = v

                            lbl = label[j]
                        }
                    }

                    j = i - pw

                    if (label[j] != -1) {

                        val v = dSkel[j] + DS_UNIT

                        if (v < best) {

                            best = v

                            lbl = label[j]
                        }
                    }

                    j = i - pw + 1

                    if (label[j] != -1) {

                        val v = dSkel[j] + DS_DIAG

                        if (v < best) {

                            best = v

                            lbl = label[j]
                        }
                    }

                    dSkel[i] = best

                    label[i] = lbl
                }

                x++
            }

            y++
        }

        y = wh

        while (y >= 1) {

            val base = y * pw

            var x = ww

            while (x >= 1) {

                val i = base + x

                if (mask[i].toInt() != 0) {

                    var best = dSkel[i]

                    var lbl = label[i]

                    var j = i + 1

                    if (label[j] != -1) {

                        val v = dSkel[j] + DS_UNIT

                        if (v < best) {

                            best = v

                            lbl = label[j]
                        }
                    }

                    j = i + pw + 1

                    if (label[j] != -1) {

                        val v = dSkel[j] + DS_DIAG

                        if (v < best) {

                            best = v

                            lbl = label[j]
                        }
                    }

                    j = i + pw

                    if (label[j] != -1) {

                        val v = dSkel[j] + DS_UNIT

                        if (v < best) {

                            best = v

                            lbl = label[j]
                        }
                    }

                    j = i + pw - 1

                    if (label[j] != -1) {

                        val v = dSkel[j] + DS_DIAG

                        if (v < best) {

                            best = v

                            lbl = label[j]
                        }
                    }

                    dSkel[i] = best

                    label[i] = lbl
                }

                x--
            }

            y--
        }

        // 6) Per-component geodesic taper analysis.
        val comp = scratch.comp

        val geo = scratch.geoCode

        val factor = scratch.factor

        val compList = scratch.queue

        val bfsQ = del

        val epList = scratch.epList

        java.util.Arrays.fill(comp, 0, n, -1)

        java.util.Arrays.fill(geo, 0, n, 0)

        java.util.Arrays.fill(factor, 0, n, 1f)

        val exponent = 1f + squeeze * 0.05f

        var taperedAny = false

        var compId = 0

        var si = 0

        while (si < skelCount) {

            val startPix = skelList[si]

            if (comp[startPix] != -1) {

                si++

                continue
            }

            // Collect component pixels + endpoints.
            var cHead = 0

            var cTail = 0

            compList[cTail++] = startPix

            comp[startPix] = compId

            var epCount = 0

            while (cHead < cTail) {

                val cur = compList[cHead++]

                var nbCount = 0

                var o = 0

                while (o < 8) {

                    val j = cur + offs[o]

                    if (thin[j].toInt() != 0) {

                        nbCount++

                        if (comp[j] == -1) {

                            comp[j] = compId

                            compList[cTail++] = j
                        }
                    }

                    o++
                }

                if (nbCount == 1) {

                    epList[epCount++] = cur
                }
            }

            val compSize = cTail

            if (epCount >= 2) {

                // BFS #1 from first endpoint -> diameter endpoint E1.
                var qh = 0

                var qt = 0

                val e0 = epList[0]

                geo[e0] = 1

                bfsQ[qt++] = e0

                while (qh < qt) {

                    val cur = bfsQ[qh++]

                    val code = geo[cur] + 1

                    var o = 0

                    while (o < 8) {

                        val j = cur + offs[o]

                        if (comp[j] == compId && geo[j] == 0) {

                            geo[j] = code

                            bfsQ[qt++] = j
                        }

                        o++
                    }
                }

                var e1 = e0

                var bestD = -1

                k = 0

                while (k < epCount) {

                    val e = epList[k]

                    val d = geo[e] - 1

                    if (d > bestD) {

                        bestD = d

                        e1 = e
                    }

                    k++
                }

                k = 0

                while (k < compSize) {

                    geo[compList[k]] = 0

                    k++
                }

                // BFS #2 from E1 -> E2 + geodesic diameter + centroid.
                qh = 0

                qt = 1

                geo[e1] = 1

                bfsQ[0] = e1

                var sumX = 0L

                var sumY = 0L

                while (qh < qt) {

                    val cur = bfsQ[qh++]

                    sumX += cur % pw

                    sumY += cur / pw

                    val code = geo[cur] + 1

                    var o = 0

                    while (o < 8) {

                        val j = cur + offs[o]

                        if (comp[j] == compId && geo[j] == 0) {

                            geo[j] = code

                            bfsQ[qt++] = j
                        }

                        o++
                    }
                }

                var e2 = e1

                bestD = 0

                k = 0

                while (k < epCount) {

                    val e = epList[k]

                    val d = geo[e] - 1

                    if (d > bestD) {

                        bestD = d

                        e2 = e
                    }

                    k++
                }

                val diameter = bestD

                val cx = sumX.toFloat() / compSize

                val cy = sumY.toFloat() / compSize

                val ax = (
                    e2 % pw
                ).toFloat() - (e1 % pw)

                val ay = (
                    e2 / pw
                ).toFloat() - (e1 / pw)

                val axisLen2 = ax * ax + ay * ay

                k = 0

                while (k < compSize) {

                    geo[compList[k]] = 0

                    k++
                }

                if (diameter >= 1 && axisLen2 > 0.001f) {

                    val taperLen = max(
                        1f,
                        lengthParam * diameter
                    )

                    // BFS #3 multi-source from all endpoints.
                    qh = 0

                    qt = 0

                    k = 0

                    while (k < epCount) {

                        val e = epList[k]

                        val ex = (
                            e % pw
                        ).toFloat() - cx

                        val ey = (
                            e / pw
                        ).toFloat() - cy

                        val dot = ex * ax + ey * ay

                        geo[e] = if (dot <= 0f) -1 else 1

                        bfsQ[qt++] = e

                        k++
                    }

                    while (qh < qt) {

                        val cur = bfsQ[qh++]

                        val code = geo[cur]

                        val g = abs(code) - 1

                        val isStart = code < 0

                        val amt = if (isStart) {

                            startAmt

                        } else {

                            endAmt
                        }

                        var f = 1f

                        if (
                            amt > 0.001f &&
                            g.toFloat() < taperLen
                        ) {

                            val t = (
                                g.toFloat() / taperLen
                            ).coerceIn(0f, 1f)

                            val tp = t.pow(exponent)

                            val shape = if (style == 0) {

                                tp * tp * (3f - 2f * tp)

                            } else {

                                tp
                            }

                            f = (
                                1f - amt * (1f - shape)
                            ).coerceIn(0f, 1f)

                            if (f < 0.999f) {

                                taperedAny = true
                            }
                        }

                        factor[cur] = f

                        val sign = if (isStart) -1 else 1

                        val nextCode = sign * (
                            abs(code) + 1
                        )

                        var o = 0

                        while (o < 8) {

                            val j = cur + offs[o]

                            if (
                                comp[j] == compId &&
                                geo[j] == 0
                            ) {

                                geo[j] = nextCode

                                bfsQ[qt++] = j
                            }

                            o++
                        }
                    }
                }
            }

            compId++

            // Advance si past this component's first pixel; the loop
            // skips the rest because their comp != -1.
            si++
        }

        if (!taperedAny) {

            return src
        }

        // 7) Reconstruct tapered alpha mask at work resolution.
        val maskBmp = Bitmap.createBitmap(
            ww, wh, Bitmap.Config.ARGB_8888
        )

        val rowBuf = scratch.rowBuf

        y = 0

        while (y < wh) {

            val base = (y + 1) * pw + 1

            var x = 0

            while (x < ww) {

                val i = base + x

                var px = 0

                if (mask[i].toInt() != 0) {

                    val s = label[i]

                    if (s < 0) {

                        px = 0xFFFFFFFF.toInt()

                    } else {

                        val f = factor[s]

                        if (f >= 0.9995f) {

                            px = 0xFFFFFFFF.toInt()

                        } else {

                            val rEff = (
                                dBnd[s] / DS_UNIT.toFloat()
                            ) * f

                            val dist = (
                                dSkel[i] / DS_UNIT.toFloat()
                            )

                            var cov = (
                                rEff - dist + 0.5f
                            ).coerceIn(0f, 1f)

                            if (rEff < 0.5f) {

                                cov *= (
                                    rEff * 2f
                                ).coerceIn(0f, 1f)
                            }

                            val a = (
                                cov * 255f
                            ).roundToInt().coerceIn(0, 255)

                            px = if (a == 0) {

                                0

                            } else {

                                (
                                    a shl 24
                                ) or 0x00FFFFFF
                            }
                        }
                    }
                }

                rowBuf[x] = px

                x++
            }

            maskBmp.setPixels(
                rowBuf, 0, ww, 0, y, ww, 1
            )

            y++
        }

        // 8) Multiply tapered alpha into the untouched source.
        val out = Bitmap.createBitmap(
            w, h, Bitmap.Config.ARGB_8888
        )

        out.density = src.density

        val canvas = Canvas(out)

        canvas.drawBitmap(src, 0f, 0f, null)

        val paint = Paint(
            Paint.FILTER_BITMAP_FLAG or
            Paint.ANTI_ALIAS_FLAG
        )

        paint.xfermode = PorterDuffXfermode(
            PorterDuff.Mode.DST_IN
        )

        canvas.drawBitmap(
            maskBmp,
            Rect(0, 0, ww, wh),
            Rect(0, 0, w, h),
            paint
        )

        maskBmp.recycle()

        return out
    }
}
