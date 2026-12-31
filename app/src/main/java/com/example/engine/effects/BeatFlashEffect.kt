package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt


/*
 * ============================================================
 * 3. SHARED BEAT ENVELOPE
 *
 * Reusable by:
 * - Beat Flash
 * - Beat Glow
 * - Future marker-driven effects
 *
 * Stateless and deterministic.
 *
 * Keep this object in this file.
 * Do not duplicate it in BeatGlowEffect.kt.
 * ============================================================
 */

internal object MotionBeatEnvelope {

    private const val EPSILON = 0.0001f

    private const val CURVE_SMOOTH = 0

    private const val CURVE_LINEAR = 1

    private const val CURVE_PUNCH = 2

    private const val CURVE_EXPONENTIAL = 3

    /*
     * exp(-6)
     *
     * Used to normalize the exponential response so the
     * envelope reaches exactly zero at the decay endpoint.
     */

    private const val EXP_END = 0.0024787521766663585


    // --------------------------------------------------------
    // Safe parameter reading
    // --------------------------------------------------------

    fun parameter(
        params: Map<String, Float>,
        key: String,
        defaultValue: Float,
        minimum: Float,
        maximum: Float
    ): Float {

        val value = params[key] ?: return defaultValue

        return if (value.isFinite()) {

            value.coerceIn(minimum, maximum)

        } else {

            defaultValue
        }
    }


    // --------------------------------------------------------
    // Temporal interpolation functions
    // --------------------------------------------------------

    private fun smoothstep(
        value: Float
    ): Float {

        return value * value * (3f - 2f * value)
    }


    private fun decayResponse(
        progress: Float,
        curve: Int,
        falloff: Float
    ): Float {

        if (progress <= 0f) {

            return 1f
        }

        if (progress >= 1f) {

            return 0f
        }

        val remaining = 1f - progress

        val response = when (curve) {

            CURVE_LINEAR -> {

                remaining
            }

            CURVE_PUNCH -> {

                /*
                 * Strong initial impact.
                 * Rapid fade with a short soft tail.
                 */

                remaining * remaining * remaining
            }

            CURVE_EXPONENTIAL -> {

                /*
                 * Normalized exponential attenuation.
                 */

                (
                    (exp(-6.0 * progress) - EXP_END) /
                        (1.0 - EXP_END)
                ).toFloat()
            }

            else -> {

                /*
                 * Smooth Hermite interpolation.
                 * Zero slope at both endpoints.
                 */

                smoothstep(remaining)
            }
        }.coerceIn(0f, 1f)

        /*
         * This calculation happens at most once for the
         * active decay candidate, never per image pixel.
         */

        if (
            falloff > 1f - EPSILON &&
            falloff < 1f + EPSILON
        ) {

            return response
        }

        return response.toDouble()
            .pow(falloff.toDouble())
            .toFloat()
            .coerceIn(0f, 1f)
    }


    // --------------------------------------------------------
    // Real beat marker evaluation
    // --------------------------------------------------------

    fun evaluate(
        timeMs: Long,
        beatTimes: List<Long>,
        attackMs: Float,
        holdMs: Float,
        decayMs: Float,
        falloff: Float,
        offsetMs: Float,
        curve: Int
    ): Float {

        if (beatTimes.isEmpty()) {

            return 0f
        }

        /*
         * Positive offset delays the flash.
         * Negative offset advances the flash.
         *
         * Double precision preserves fractional keyframed
         * time offsets across long project timelines.
         */

        val sampleTime =
            timeMs.toDouble() - offsetMs.toDouble()

        val attack = attackMs.coerceIn(0f, 300f)

        val hold = holdMs.coerceIn(0f, 500f)

        val decay = decayMs.coerceIn(10f, 2000f)

        val shape = falloff.coerceIn(0.25f, 5f)

        val endAge = hold.toDouble() + decay.toDouble()

        /*
         * Monotonic envelopes need only:
         *
         * 1. Closest preceding beat.
         * 2. Closest upcoming beat during attack.
         *
         * Marker ordering is not assumed.
         * Duplicate markers cannot multiply brightness.
         */

        var closestPastAge = Double.POSITIVE_INFINITY

        var closestFutureDistance = Double.POSITIVE_INFINITY

        for (beat in beatTimes) {

            val distance = sampleTime - beat.toDouble()

            if (distance >= 0.0) {

                /*
                 * Full-strength plateau.
                 * Nothing can exceed this response.
                 */

                if (distance <= hold.toDouble()) {

                    return 1f
                }

                if (
                    distance < endAge &&
                    distance < closestPastAge
                ) {

                    closestPastAge = distance
                }

            } else if (attack > EPSILON) {

                val upcoming = -distance

                if (
                    upcoming < attack.toDouble() &&
                    upcoming < closestFutureDistance
                ) {

                    closestFutureDistance = upcoming
                }
            }
        }

        var decayStrength = 0f

        var attackStrength = 0f

        /*
         * Evaluate only the strongest preceding candidate.
         */

        if (closestPastAge.isFinite()) {

            val progress = (
                (closestPastAge - hold.toDouble()) /
                    decay.toDouble()
            ).toFloat().coerceIn(0f, 1f)

            decayStrength = decayResponse(
                progress = progress,
                curve = curve,
                falloff = shape
            )
        }

        /*
         * Optional pre-beat attack.
         * The flash reaches peak exactly at the marker.
         */

        if (
            attack > EPSILON &&
            closestFutureDistance.isFinite()
        ) {

            val progress = (
                1.0 -
                    closestFutureDistance /
                    attack.toDouble()
            ).toFloat().coerceIn(0f, 1f)

            attackStrength = smoothstep(progress)
        }

        /*
         * Max-envelope composition:
         *
         * - Prevents additive overexposure.
         * - Handles closely spaced beats.
         * - Handles overlapping attack and decay.
         * - Handles duplicate markers.
         */

        return max(
            decayStrength,
            attackStrength
        ).coerceIn(0f, 1f)
    }


    // --------------------------------------------------------
    // Shared parameter-driven evaluation
    // --------------------------------------------------------

    fun evaluate(
        timeMs: Long,
        beatTimes: List<Long>,
        params: Map<String, Float>
    ): Float {

        if (beatTimes.isEmpty()) {

            return 0f
        }

        val attack = parameter(
            params,
            "attack",
            0f,
            0f,
            300f
        )

        val hold = parameter(
            params,
            "hold",
            35f,
            0f,
            500f
        )

        val decay = parameter(
            params,
            "decay",
            180f,
            10f,
            2000f
        )

        val falloff = parameter(
            params,
            "falloff",
            1.8f,
            0.25f,
            5f
        )

        val offset = parameter(
            params,
            "offset",
            0f,
            -1000f,
            1000f
        )

        val curve = parameter(
            params,
            "fade_curve",
            0f,
            0f,
            3f
        ).roundToInt()

        return evaluate(
            timeMs = timeMs,
            beatTimes = beatTimes,
            attackMs = attack,
            holdMs = hold,
            decayMs = decay,
            falloff = falloff,
            offsetMs = offset,
            curve = curve
        )
    }
}


/*
 * ============================================================
 * 4. BEAT FLASH PROCESSOR
 * ============================================================
 */

internal object BeatFlashEffect {

    private const val EPSILON = 0.0001f


    // --------------------------------------------------------
    // Thread-local reusable Canvas resources
    // --------------------------------------------------------

    private class Scratch {

        val canvas = Canvas()

        val bounds = Rect()

        val sourcePaint = Paint().apply {

            isAntiAlias = false

            isFilterBitmap = false

            isDither = false
        }

        /*
         * SRC_ATOP preserves existing layer alpha.
         *
         * Output RGB:
         * original * (1 - flashAlpha)
         * + flashColor * flashAlpha
         *
         * Output alpha:
         * original alpha
         */

        val flashPaint = Paint().apply {

            style = Paint.Style.FILL

            isAntiAlias = false

            isFilterBitmap = false

            isDither = false

            xfermode = PorterDuffXfermode(
                PorterDuff.Mode.SRC_ATOP
            )
        }
    }


    private val scratchLocal =
        object : ThreadLocal<Scratch>() {

            override fun initialValue(): Scratch {

                return Scratch()
            }
        }


    fun releaseCurrentThread() {

        scratchLocal.get()?.canvas?.setBitmap(null)

        scratchLocal.remove()
    }


    // --------------------------------------------------------
    // Main effect entry point
    // --------------------------------------------------------

    fun apply(
        src: Bitmap,
        p: Map<String, Float>,
        c: Map<String, Int>,
        timeMs: Long,
        beatTimes: List<Long>
    ): Bitmap {

        /*
         * No beat markers = no effect.
         *
         * No fake BPM fallback.
         * No bitmap allocation.
         */

        if (beatTimes.isEmpty()) {

            return src
        }

        if (src.isRecycled) {

            return src
        }

        val width = src.width

        val height = src.height

        if (width <= 0 || height <= 0) {

            return src
        }

        val intensity = MotionBeatEnvelope.parameter(
            p,
            "intensity",
            0.85f,
            0f,
            2f
        )

        val opacity = MotionBeatEnvelope.parameter(
            p,
            "opacity",
            1f,
            0f,
            1f
        )

        if (
            intensity <= EPSILON ||
            opacity <= EPSILON
        ) {

            return src
        }

        val color = c["color"] ?: 0xFFFFFFFF.toInt()

        val colorAlpha = color ushr 24

        if (colorAlpha == 0) {

            return src
        }

        /*
         * Evaluate marker timing before touching pixels.
         */

        val envelope = MotionBeatEnvelope.evaluate(
            timeMs = timeMs,
            beatTimes = beatTimes,
            params = p
        )

        /*
         * Inactive beat interval.
         *
         * Returns the original Bitmap directly.
         * No Canvas work.
         * No output Bitmap.
         */

        if (envelope <= EPSILON) {

            return src
        }

        /*
         * Intensity above 1.0 increases saturation time
         * around the beat peak.
         *
         * User opacity and color alpha remain authoritative.
         */

        val strength = (
            envelope * intensity
        ).coerceIn(0f, 1f)

        val flashAlpha = (
            colorAlpha * strength * opacity
        ).roundToInt().coerceIn(0, 255)

        /*
         * Skip visually unrepresentable 8-bit values.
         */

        if (flashAlpha == 0) {

            return src
        }

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        val bounds = scratch.bounds

        bounds.set(
            0,
            0,
            width,
            height
        )

        /*
         * Replace the original color alpha with the final,
         * already-computed envelope alpha.
         */

        val flashColor =
            (color and 0x00FFFFFF) or
                (flashAlpha shl 24)

        val flashPaint = scratch.flashPaint

        flashPaint.color = flashColor

        /*
         * The only full-resolution Bitmap allocation.
         */

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        output.density = src.density

        val canvas = scratch.canvas

        try {

            canvas.setBitmap(output)

            /*
             * Draw 1:
             * Preserve the original image.
             */

            canvas.drawBitmap(
                src,
                bounds,
                bounds,
                scratch.sourcePaint
            )

            /*
             * Draw 2:
             * Apply the beat-driven colored flash.
             *
             * Transparent areas remain transparent.
             * Existing semi-transparent edges keep alpha.
             */

            canvas.drawRect(
                bounds,
                flashPaint
            )

        } finally {

            /*
             * Do not retain the returned Bitmap.
             */

            canvas.setBitmap(null)
        }

        return output
    }
}
