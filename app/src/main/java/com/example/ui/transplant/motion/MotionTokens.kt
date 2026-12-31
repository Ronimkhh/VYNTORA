/*
 * Adapted from AbsentMotion 6.1.1 (Apache-2.0), shared/kotlin/app/absentmotion/ui/theme/Motion.kt.
 * Only timing/easing tokens are ported; all animations remain Compose primitives in TARGET and
 * honour LocalAnimationSpeed and LocalReduceMotion from ui/theme/Theme.kt.
 * See THIRD_PARTY_NOTICES.md and docs/ui-transplant/SOURCE_PIN.md.
 */
package com.example.ui.transplant.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.model.AnimationSpeed

/**
 * SOURCE motion token names and values. Call [scaled] / [enter] / [exit] / [fast] inside a
 * composition so animation speed and reduce-motion preferences are applied consistently.
 */
data class MotionTokens(
    val fastMs: Int = 150,
    val enterMs: Int = 210,
    val exitMs: Int = 150,
    val windowFadeMs: Int = 140,
    val screenFadeMs: Int = 260,
    val easeOut: Easing = CubicBezierEasing(0f, 0f, 0.2f, 1f),
    val easeIn: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)
) {
    fun scaled(baseMs: Int, speed: AnimationSpeed, reduceMotion: Boolean): Int {
        if (reduceMotion) return (baseMs * 0.35f).toInt().coerceAtLeast(1)
        return (baseMs * speed.scale).toInt().coerceAtLeast(1)
    }

    fun <T> enter(speed: AnimationSpeed, reduceMotion: Boolean): TweenSpec<T> =
        tween(scaled(enterMs, speed, reduceMotion), easing = easeOut)

    fun <T> exit(speed: AnimationSpeed, reduceMotion: Boolean): TweenSpec<T> =
        tween(scaled(exitMs, speed, reduceMotion), easing = easeIn)

    fun <T> fast(speed: AnimationSpeed, reduceMotion: Boolean): TweenSpec<T> =
        tween(scaled(fastMs, speed, reduceMotion), easing = easeOut)

    /** Returns a reduced-motion-safe spec for comprehension-critical transitions. */
    fun <T> stateChange(speed: AnimationSpeed, reduceMotion: Boolean): FiniteAnimationSpec<T> =
        if (reduceMotion) {
            tween(scaled(exitMs, AnimationSpeed.FAST, false), easing = easeOut)
        } else {
            tween(scaled(enterMs, speed, false), easing = easeOut)
        }
}

val DefaultMotionTokens = MotionTokens()

val LocalMotionTokens = staticCompositionLocalOf { DefaultMotionTokens }
