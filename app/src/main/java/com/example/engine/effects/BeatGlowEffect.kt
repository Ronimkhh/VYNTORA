package com.example.engine.effects

import android.graphics.Bitmap
import kotlin.math.roundToInt


/*
 * ============================================================
 * 3. BEAT GLOW PROCESSOR
 * ============================================================
 */

internal object BeatGlowEffect {

    private const val EPSILON = 0.0001f

    /*
     * Conservative upper bounds for the shared glow processor.
     *
     * During integration, verify these against the actual
     * LightGlowEffect.kt parameter clamps.
     */

    private const val MAX_INTENSITY = 4f

    private const val MAX_RADIUS = 200f


    // --------------------------------------------------------
    // Thread-local parameter bridge
    // --------------------------------------------------------

    private class Scratch {

        /*
         * Reuse map storage instead of building a fresh
         * mapOf(...) and multiple Pair objects every frame.
         *
         * The processor never stores the caller's maps.
         *
         * Float writes to a generic Kotlin map may still
         * involve primitive boxing.
         */

        val glowParams = HashMap<String, Float>(16).apply {

            put("intensity", 0f)

            put("radius", 0f)

            put("threshold", 0.65f)

            put("soft_knee", 0.45f)

            put("colorize", 0.85f)

            put("blend_mode", 0f)

            put("opacity", 1f)
        }

        val glowColors = HashMap<String, Int>(4).apply {

            put("color", 0xFFFFFFFF.toInt())
        }

        /*
         * Avoid rewriting unchanged static parameters.
         */

        var lastIntensity = Float.NaN

        var lastRadius = Float.NaN

        var lastThreshold = Float.NaN

        var lastSoftKnee = Float.NaN

        var lastColorize = Float.NaN

        var lastBlendMode = Float.NaN

        var lastOpacity = Float.NaN

        var lastColor = 0xFFFFFFFF.toInt()


        fun update(
            intensity: Float,
            radius: Float,
            threshold: Float,
            softKnee: Float,
            colorize: Float,
            blendMode: Float,
            opacity: Float,
            color: Int
        ) {

            if (intensity != lastIntensity) {

                glowParams["intensity"] = intensity

                lastIntensity = intensity
            }

            if (radius != lastRadius) {

                glowParams["radius"] = radius

                lastRadius = radius
            }

            if (threshold != lastThreshold) {

                glowParams["threshold"] = threshold

                lastThreshold = threshold
            }

            if (softKnee != lastSoftKnee) {

                glowParams["soft_knee"] = softKnee

                lastSoftKnee = softKnee
            }

            if (colorize != lastColorize) {

                glowParams["colorize"] = colorize

                lastColorize = colorize
            }

            if (blendMode != lastBlendMode) {

                glowParams["blend_mode"] = blendMode

                lastBlendMode = blendMode
            }

            if (opacity != lastOpacity) {

                glowParams["opacity"] = opacity

                lastOpacity = opacity
            }

            if (color != lastColor) {

                glowColors["color"] = color

                lastColor = color
            }
        }
    }


    private val scratchLocal =
        object : ThreadLocal<Scratch>() {

            override fun initialValue(): Scratch {

                return Scratch()
            }
        }


    /*
     * Only releases this processor's parameter bridge.
     *
     * The shared LightGlowEffect scratch resources remain
     * owned by LightGlowEffect.
     */

    fun releaseCurrentThread() {

        scratchLocal.remove()
    }


    // --------------------------------------------------------
    // Safe parameter access
    // --------------------------------------------------------

    private fun parameter(
        params: Map<String, Float>,
        key: String,
        defaultValue: Float,
        minimum: Float,
        maximum: Float
    ): Float {

        return MotionBeatEnvelope.parameter(
            params = params,
            key = key,
            defaultValue = defaultValue,
            minimum = minimum,
            maximum = maximum
        )
    }


    // --------------------------------------------------------
    // Beat envelope
    // --------------------------------------------------------

    private fun evaluateEnvelope(
        timeMs: Long,
        beatTimes: List<Long>,
        p: Map<String, Float>
    ): Float {

        if (beatTimes.isEmpty()) {

            return 0f
        }

        /*
         * Beat Glow deliberately uses a longer default
         * decay than Beat Flash.
         *
         * Explicit defaults ensure missing parameters
         * remain consistent with this effect's catalog.
         */

        val attack = parameter(
            p,
            "attack",
            20f,
            0f,
            300f
        )

        val hold = parameter(
            p,
            "hold",
            45f,
            0f,
            500f
        )

        val decay = parameter(
            p,
            "decay",
            320f,
            10f,
            2000f
        )

        val falloff = parameter(
            p,
            "falloff",
            1.35f,
            0.25f,
            5f
        )

        val offset = parameter(
            p,
            "offset",
            0f,
            -1000f,
            1000f
        )

        val curve = parameter(
            p,
            "fade_curve",
            0f,
            0f,
            3f
        ).roundToInt()

        return MotionBeatEnvelope.evaluate(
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


    // --------------------------------------------------------
    // Radius modulation
    // --------------------------------------------------------

    private fun calculateRadius(
        baseRadius: Float,
        pulse: Float,
        envelope: Float
    ): Float {

        if (pulse <= EPSILON || envelope <= EPSILON) {

            return baseRadius
        }

        /*
         * Smoothstep spatial modulation.
         *
         * Brightness follows the original beat envelope.
         * Radius follows a second smooth interpolation.
         *
         * This avoids directly mapping abrupt envelope
         * changes into proportional radius changes.
         */

        val spatialEnvelope =
            envelope * envelope * (3f - 2f * envelope)

        val expansion =
            1f + pulse * spatialEnvelope

        return (
            baseRadius * expansion
        ).coerceIn(0f, MAX_RADIUS)
    }


    // --------------------------------------------------------
    // Intensity modulation
    // --------------------------------------------------------

    private fun calculateIntensity(
        baseIntensity: Float,
        beatIntensity: Float,
        envelope: Float
    ): Float {

        /*
         * Preserve the ambient glow between beats.
         *
         * Combine baseline and beat energy before rendering,
         * instead of rendering two separate glow effects.
         */

        val availableHeadroom =
            MAX_INTENSITY - baseIntensity

        val effectiveBeatIntensity =
            beatIntensity.coerceAtMost(availableHeadroom)

        return (
            baseIntensity +
                effectiveBeatIntensity * envelope
        ).coerceIn(0f, MAX_INTENSITY)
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

        if (src.isRecycled) {

            return src
        }

        if (src.width <= 0 || src.height <= 0) {

            return src
        }

        /*
         * Read inexpensive identity parameters first.
         */

        val opacity = parameter(
            p,
            "opacity",
            1f,
            0f,
            1f
        )

        if (opacity <= EPSILON) {

            return src
        }

        val baseIntensity = parameter(
            p,
            "base_intensity",
            0f,
            0f,
            2f
        )

        val beatIntensity = parameter(
            p,
            "intensity",
            1.8f,
            0f,
            MAX_INTENSITY
        )

        if (
            baseIntensity <= EPSILON &&
            beatIntensity <= EPSILON
        ) {

            return src
        }

        /*
         * No markers and no ambient glow.
         *
         * No blur.
         * No output Bitmap.
         * No intermediate glow mask.
         */

        if (
            beatTimes.isEmpty() &&
            baseIntensity <= EPSILON
        ) {

            return src
        }

        val baseRadius = parameter(
            p,
            "radius",
            45f,
            0f,
            MAX_RADIUS
        )

        if (baseRadius <= EPSILON) {

            return src
        }

        val radiusPulse = parameter(
            p,
            "radius_pulse",
            0.65f,
            0f,
            2f
        )

        /*
         * Marker evaluation is unnecessary if neither
         * intensity nor radius responds to beats.
         */

        val needsBeatEvaluation =
            beatIntensity > EPSILON ||
                (
                    baseIntensity > EPSILON &&
                    radiusPulse > EPSILON
                )

        val envelope = if (
            needsBeatEvaluation &&
            beatTimes.isNotEmpty()
        ) {

            evaluateEnvelope(
                timeMs = timeMs,
                beatTimes = beatTimes,
                p = p
            )

        } else {

            0f
        }

        /*
         * Early exit between beats.
         */

        if (
            envelope <= EPSILON &&
            baseIntensity <= EPSILON
        ) {

            return src
        }

        val effectiveIntensity = calculateIntensity(
            baseIntensity = baseIntensity,
            beatIntensity = beatIntensity,
            envelope = envelope
        )

        if (effectiveIntensity <= EPSILON) {

            return src
        }

        val effectiveRadius = calculateRadius(
            baseRadius = baseRadius,
            pulse = radiusPulse,
            envelope = envelope
        )

        if (effectiveRadius <= EPSILON) {

            return src
        }

        /*
         * Read glow-specific parameters only after
         * confirming that a render is required.
         */

        val threshold = parameter(
            p,
            "threshold",
            0.65f,
            0f,
            1f
        )

        val softKnee = parameter(
            p,
            "soft_knee",
            0.45f,
            0f,
            1f
        )

        val colorize = parameter(
            p,
            "colorize",
            0.85f,
            0f,
            1f
        )

        val blendMode = parameter(
            p,
            "blend_mode",
            0f,
            0f,
            2f
        ).roundToInt().toFloat()

        val color = c["color"] ?: 0xFFFFFFFF.toInt()

        /*
         * Prepare the shared processor's parameter map.
         *
         * Do not modify caller-owned parameter maps.
         */

        val scratch = checkNotNull(
            scratchLocal.get()
        )

        scratch.update(
            intensity = effectiveIntensity,
            radius = effectiveRadius,
            threshold = threshold,
            softKnee = softKnee,
            colorize = colorize,
            blendMode = blendMode,
            opacity = opacity,
            color = color
        )

        /*
         * SINGLE GLOW RENDER
         *
         * The shared LightGlowEffect is responsible for:
         *
         * - Highlight extraction
         * - Soft threshold
         * - Alpha-aware luminance processing
         * - Reduced-resolution glow mask
         * - Fast blur
         * - Glow tint
         * - Blend mode
         * - Full-resolution compositing
         *
         * No second glow render.
         * No additional full-size Bitmap in this wrapper.
         *
         * Call the processor directly.
         * Never redispatch through the effect engine.
         */

        return LightGlowEffect.apply(
            src,
            scratch.glowParams,
            scratch.glowColors
        )
    }
}
